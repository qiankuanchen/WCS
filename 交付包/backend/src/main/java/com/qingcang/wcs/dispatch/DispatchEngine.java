package com.qingcang.wcs.dispatch;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.qingcang.wcs.entity.DispatchRun;
import com.qingcang.wcs.entity.Robot;
import com.qingcang.wcs.entity.RobotTask;
import com.qingcang.wcs.entity.Task;
import com.qingcang.wcs.mapper.DispatchRunMapper;
import com.qingcang.wcs.mapper.RobotMapper;
import com.qingcang.wcs.mapper.RobotTaskMapper;
import com.qingcang.wcs.mapper.TaskMapper;
import com.qingcang.wcs.realtime.RealtimePublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 派车引擎：一轮调度 = 取待执行任务 + 选空闲车 + 按容量截断 + 生成机器人任务。
 * <p>
 * 口径（一期，见《11_自身库与任务组批设计》）：
 * <ul>
 *   <li>单趟任务数 = min(该车型载货位格数 × 每格容量系数, 硬上限, 候选任务数)</li>
 *   <li>不做三维装箱——那属上位机职责；一期用格数保守估算</li>
 *   <li>不按重量截断——库内暂无实测箱重</li>
 * </ul>
 * 安全约束：默认关闭，需显式开启；每轮最多给每台车派一趟，且同一任务不会被两轮重复派。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DispatchEngine {

    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final TaskMapper taskMapper;
    private final RobotMapper robotMapper;
    private final RobotTaskMapper robotTaskMapper;
    private final DispatchRunMapper dispatchRunMapper;
    private final RealtimePublisher realtimePublisher;
    private final DispatchPolicyReader policyReader;
    private final DispatchTaskWriter taskWriter;
    private final StackingPlanner stackingPlanner;

    @Value("${wcs.dispatch.max-tasks-per-trip:12}")
    private int defaultMaxPerTrip;

    @Value("${wcs.dispatch.slots-per-trip-factor:1}")
    private int defaultSlotsFactor;

    /** 配置里的总开关（与库里策略取"或"，任一开启即生效） */
    @Value("${wcs.dispatch.enabled:false}")
    private boolean configEnabled;

    /** 本轮是否已由别的线程执行，避免定时与手动触发并发跑 */
    private final java.util.concurrent.atomic.AtomicBoolean running =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    public boolean isEnabled() {
        return configEnabled || policyReader.booleanOf("dispatch_engine_enabled", false);
    }

    /**
     * 执行一轮调度。
     *
     * @param trigger auto / manual
     * @param operator 触发人，auto 传 scheduler
     * @return 执行记录（含统计与明细）
     */
    public DispatchRun runOnce(String trigger, String operator) {
        DispatchRun rec = new DispatchRun();
        rec.setStartedAt(LocalDateTime.now());
        rec.setTriggerType(trigger);
        rec.setStatus("running");
        rec.setOperator(operator);
        rec.setTaskPicked(0);
        rec.setRobotPicked(0);
        rec.setTripsCreated(0);
        rec.setTasksDispatched(0);

        if (!isEnabled()) {
            rec.setStatus("skipped");
            rec.setSkipReason("自动派车未开启（dispatch_engine_enabled=false）");
            rec.setFinishedAt(LocalDateTime.now());
            dispatchRunMapper.insert(rec);
            return rec;
        }
        if (!running.compareAndSet(false, true)) {
            rec.setStatus("skipped");
            rec.setSkipReason("上一轮调度尚未结束，本轮跳过");
            rec.setFinishedAt(LocalDateTime.now());
            dispatchRunMapper.insert(rec);
            return rec;
        }

        try {
            doDispatch(rec);
            rec.setStatus("success");
        } catch (Exception e) {
            log.error("调度执行失败", e);
            rec.setStatus("failed");
            rec.setSkipReason(truncate(e.getMessage(), 240));
        } finally {
            running.set(false);
            rec.setFinishedAt(LocalDateTime.now());
            dispatchRunMapper.insert(rec);
        }
        return rec;
    }

    /** 主流程：取任务 → 选车 → 逐车组趟 → 落库 */
    private void doDispatch(DispatchRun rec) {
        // 1) 待执行任务：优先级 紧急 > 普通，其次截止时间近的优先，再按接入时间
        List<Task> pending = taskMapper.selectList(new LambdaQueryWrapper<Task>()
                .eq(Task::getTaskStatus, "待执行")
                .and(w -> w.isNull(Task::getRobotTaskCount).or().eq(Task::getRobotTaskCount, 0))
                .orderByAsc(Task::getAccessTime)
                .last("limit 200"));
        pending.sort(Comparator
                .comparingInt((Task t) -> priorityWeight(t.getPriority()))
                .thenComparing(t -> t.getDeadlineTime() == null ? LocalDateTime.MAX : t.getDeadlineTime())
                .thenComparing(Task::getAccessTime));
        rec.setTaskPicked(pending.size());
        if (pending.isEmpty()) {
            rec.setSkipReason("没有待执行任务");
            return;
        }

        // 2) 空闲且在线的机器人，按派单优先级排序（数值小优先）
        List<Robot> idleRobots = robotMapper.selectList(new LambdaQueryWrapper<Robot>()
                .eq(Robot::getRunState, "空闲")
                .eq(Robot::getOnline, true)
                .orderByAsc(Robot::getDispatchPriority)
                .orderByAsc(Robot::getCode));
        // 过滤掉仍有未结束机器人任务的车，防止重复派
        idleRobots.removeIf(r -> hasOpenRobotTask(r.getCode()));
        rec.setRobotPicked(idleRobots.size());
        if (idleRobots.isEmpty()) {
            rec.setSkipReason("暂无空闲可用机器人（无可用机器人时任务保持待执行）");
            return;
        }

        int maxPerTrip = Math.max(1, policyReader.intOf("max_tasks_per_trip", defaultMaxPerTrip));
        int factor = Math.max(1, policyReader.intOf("slots_per_trip_factor", defaultSlotsFactor));

        List<Map<String, Object>> details = new ArrayList<>();
        // 未被匹配的任务保留在池里，等有对应能力的车再派
        List<Task> remain = new ArrayList<>(pending);
        int trips = 0;
        int dispatched = 0;
        int unmatchedCargo = 0;
        int skippedStacking = 0;

        for (Robot robot : idleRobots) {
            if (remain.isEmpty()) break;
            // 机型承载能力：K200 只整箱，K1000 可整托；不匹配的任务不能派给该车
            java.util.Set<String> scope = policyReader.cargoScopeOfModel(robot.getModelCode());
            List<Task> matched = remain.stream()
                    .filter(t -> scope.contains(t.getCargoType() == null ? "整箱" : t.getCargoType()))
                    .toList();
            unmatchedCargo += remain.size() - matched.size();
            if (matched.isEmpty()) {
                continue;
            }

            // 这台车实际有几个载货位（自身库按台配置），决定单趟上限；没配则按策略基线兜底
            int slots = policyReader.slotCountOfRobot(robot.getCode());
            int capacity = slots > 0 ? slots * factor : maxPerTrip;
            int n = Math.min(Math.min(capacity, maxPerTrip), matched.size());
            if (n <= 0) continue;

            List<Task> picked = matched.subList(0, n);
            // 码垛顺序：重量齐全时按重不压轻排序（重件先装在下层）；有缺重量则保持原顺序、不做该约束
            StackingPlanner.Plan stack = stackingPlanner.plan(picked);
            List<Task> batch = stack.ordered();

            String tripNo = buildTripNo(robot.getCode());
            List<String> taskNos = new ArrayList<>();
            for (int i = 0; i < batch.size(); i++) {
                Task t = batch.get(i);
                taskWriter.write(robot, t, tripNo, i + 1, operatorOrDefault(rec.getOperator()));
                taskNos.add(t.getTaskNo());
            }
            remain.removeAll(picked);
            trips++;
            dispatched += batch.size();
            if (stack.missingWeightCount() > 0) {
                skippedStacking += stack.missingWeightCount();
            }

            Map<String, Object> d = new LinkedHashMap<>();
            d.put("robotCode", robot.getCode());
            d.put("modelCode", robot.getModelCode());
            d.put("cargoScope", String.join("/", scope));
            d.put("slots", slots);
            d.put("tripNo", tripNo);
            d.put("tasks", taskNos);
            d.put("stackRule", stack.heavyLightApplied() ? "重不压轻" : "未执行（缺重量）");
            d.put("missingWeight", stack.missingWeightCount());
            details.add(d);
        }

        rec.setTripsCreated(trips);
        rec.setTasksDispatched(dispatched);
        rec.setDetail(toJson(details));
        if (dispatched == 0) {
            rec.setSkipReason(remain.isEmpty()
                    ? "候选任务与可用机器人无法匹配（检查机型载货位配置）"
                    : "剩余 " + remain.size() + " 条任务与当前空闲机型的承载能力不匹配（整托任务需 K1000 等支持整托的机型）");
        } else if (skippedStacking > 0) {
            // 有任务缺重量：本趟不遵守重不压轻，明确提示，避免现场误以为已按规则码垛
            rec.setSkipReason("已派 " + dispatched + " 条，其中 " + skippedStacking
                    + " 条未下发重量，未执行「重不压轻」码垛规则（重量由上游填写，非必填）");
        }
    }

    /** 该车是否还有未结束的机器人任务 */
    private boolean hasOpenRobotTask(String robotCode) {
        Long n = robotTaskMapper.selectCount(new LambdaQueryWrapper<RobotTask>()
                .eq(RobotTask::getRobotCode, robotCode)
                .in(RobotTask::getStatus, "待分派", "已分派", "执行中", "已挂起"));
        return n != null && n > 0;
    }

    private String buildTripNo(String robotCode) {
        // RBT01-20261203120000 形式：车号+时间戳，便于按车按趟追溯
        return robotCode.replace("-", "") + "-" + LocalDateTime.now().format(NO_FMT);
    }

    private int priorityWeight(String p) {
        return "紧急".equals(p) ? 0 : 1;
    }

    private String operatorOrDefault(String op) {
        return StringUtils.hasText(op) ? op : "scheduler";
    }

    private String toJson(Object o) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(o);
        } catch (Exception e) {
            return "[]";
        }
    }

    private String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
