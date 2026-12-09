package com.qingcang.wcs.dispatch;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qingcang.wcs.entity.Location;
import com.qingcang.wcs.entity.RobotSubtask;
import com.qingcang.wcs.entity.RobotTask;
import com.qingcang.wcs.entity.Task;
import com.qingcang.wcs.mapper.LocationMapper;
import com.qingcang.wcs.mapper.RobotSubtaskMapper;
import com.qingcang.wcs.mapper.TaskMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 机器人子任务生成：把一条机器人任务（界面只显示 WCS 订单 + 起点终点）拆成分步执行明细。
 * <p>
 * 子任务类型按主任务类型决定，界面不展示，但必须落库：
 * <ul>
 *   <li>拣货出库 / 空箱回收 / 移动 → 移动 → 取货</li>
 *   <li>补货入库 / 移库 → 移动 → 放货（带货到库位，无取货动作）</li>
 *   <li>盘点 → 移动 → 盘点</li>
 *   <li>充电调度走 subtask_type=充电</li>
 * </ul>
 * 订单带目标库位且能解析到点位时，在取货后再补「移动到放货点 + 放货」两段，整条链就是
 * 移动 → 取货 → 移动 → 放货。
 */
@Component
@RequiredArgsConstructor
public class RobotSubtaskWriter {

    private final RobotSubtaskMapper robotSubtaskMapper;
    private final TaskMapper taskMapper;
    private final LocationMapper locationMapper;

    /** 取货类：到点位取箱（出库 / 拆码垛 / 定向供包投线 / 空箱回收 / 移动） */
    private static final Set<String> PICK_TYPES = Set.of(
            "整箱出库", "整托出库", "单品拆码垛", "混合拆码垛", "定向供包投线", "空箱回收", "移动");

    /**
     * 按主任务生成子任务。主任务必须已入库（有 id），子任务号依赖主任务主键。
     *
     * @param rt 已插入的机器人任务
     * @param t  对应 WCS 订单，可为空（手动调度无订单）
     * @param moveDone 首段移动是否立即完成：已分派/待分派为未完成，执行中及之后的历史数据为已完成
     */
    public List<RobotSubtask> write(RobotTask rt, Task t, String operator, boolean moveDone) {
        List<RobotSubtask> list = new ArrayList<>();
        if (rt == null || rt.getId() == null) {
            return list;
        }

        String orderType = t == null ? rt.getTaskType() : t.getTaskType();
        // 订单带了目标库位时，终点先落到取货点，之后再加一段到放货点
        String targetPoint = resolveTargetPoint(t);
        boolean hasDeliver = targetPoint != null;
        String workPoint = rt.getToPoint();

        // 1) 移动：机器人当前位置 → 取货点 / 首个作业点
        list.add(row(rt, 1, "移动", rt.getFromPoint(), workPoint,
                payloadOf(rt), moveDone ? "已完成" : "待执行",
                moveDone ? rt.getDispatchAt() : null,
                moveDone ? "移动到作业点" : "移动到作业点，等待下发", operator));

        // 2) 作业动作：取货 / 放货 / 盘点
        String actionType = actionTypeOf(orderType, hasDeliver);
        list.add(row(rt, 2, actionType, workPoint, workPoint,
                t == null ? "点位 " + workPoint
                        : (t.getLocationCode() == null ? "点位 " + workPoint : "库位 " + t.getLocationCode()),
                "待执行", null, actionType + "动作", operator));

        // 3) 取货后要送到目标库位：再补移动 + 放货
        if (hasDeliver) {
            list.add(row(rt, 3, "移动", workPoint, targetPoint,
                    "目标库位 " + t.getTargetLocationCode(), "待执行", null,
                    "移动到放货点", operator));
            list.add(row(rt, 4, "放货", targetPoint, targetPoint,
                    "目标库位 " + t.getTargetLocationCode(), "待执行", null,
                    "放货动作", operator));
        }

        for (RobotSubtask s : list) {
            robotSubtaskMapper.insert(s);
        }
        return list;
    }

    /**
     * 手动调度 / 手动充电下发：没有 WCS 订单，按调度动作直接生成子任务。
     * 充电 → 移动 + 充电；其余 → 移动 + 取货（取箱）/ 移动 + 放货（放箱）。
     *
     * @param jobType 中控下发的作业动作：取箱 / 放箱 / 移动
     * @param charge  是否为充电调度
     */
    public void writeManual(RobotTask rt, String jobType, boolean charge, String operator, boolean dispatched) {
        if (rt == null || rt.getId() == null) {
            return;
        }
        String action = charge ? "充电"
                : "放箱".equals(jobType) ? "放货"
                : "取箱".equals(jobType) ? "取货" : "移动";
        boolean moveOnly = "移动".equals(action);

        RobotSubtask move = row(rt, 1, "移动", rt.getFromPoint(), rt.getToPoint(),
                payloadOf(rt), dispatched ? "执行中" : "待执行",
                dispatched ? LocalDateTime.now() : null,
                charge ? "前往充电桩" : "手动调度移动到目标点位", operator);
        robotSubtaskMapper.insert(move);
        if (moveOnly) {
            return;
        }
        RobotSubtask act = row(rt, 2, action, rt.getToPoint(), rt.getToPoint(),
                payloadOf(rt), "待执行", null,
                ("充电".equals(action) ? "对接充电桩充电" : action + "动作"), operator);
        robotSubtaskMapper.insert(act);
    }

    /**
     * 主任务到达终态时，把未完成的子任务一并收尾，保证父子状态不会长期不一致。
     *
     * @param finalStatus 已完成 / 已取消 / 异常
     * @param skip 是否把未执行完的段标记为已跳过（取消场景）
     */
    public void finishAll(Long robotTaskId, String finalStatus, boolean skip, String reason, String operator) {
        if (robotTaskId == null) {
            return;
        }
        List<RobotSubtask> subs = robotSubtaskMapper.selectList(new LambdaQueryWrapper<RobotSubtask>()
                .eq(RobotSubtask::getRobotTaskId, robotTaskId)
                .notIn(RobotSubtask::getStatus, "已完成", "已跳过", "已取消", "异常")
                .orderByAsc(RobotSubtask::getSeq));
        LocalDateTime now = LocalDateTime.now();
        for (RobotSubtask s : subs) {
            s.setStatus(skip ? "已跳过" : finalStatus);
            s.setEndAt(now);
            if (s.getStartAt() != null) {
                s.setCostMs((int) java.time.Duration.between(s.getStartAt(), now).toMillis());
            }
            if (StringUtils.hasText(reason)) {
                s.setFailReason(reason);
            }
            s.setOperator(operator);
            robotSubtaskMapper.updateById(s);
        }
    }

    /** 主任务转为执行中：把第 1 段移动置为执行中并记开始时间 */
    public void startFirst(Long robotTaskId, String operator) {
        if (robotTaskId == null) {
            return;
        }
        RobotSubtask first = robotSubtaskMapper.selectOne(new LambdaQueryWrapper<RobotSubtask>()
                .eq(RobotSubtask::getRobotTaskId, robotTaskId)
                .eq(RobotSubtask::getSeq, 1)
                .last("limit 1"));
        if (first != null && "待执行".equals(first.getStatus())) {
            first.setStatus("执行中");
            first.setStartAt(LocalDateTime.now());
            first.setOperator(operator);
            robotSubtaskMapper.updateById(first);
        }
    }

    private RobotSubtask row(RobotTask rt, int seq, String type, String from, String to,
                             String payload, String status, LocalDateTime startAt,
                             String remark, String operator) {
        RobotSubtask s = new RobotSubtask();
        s.setSubtaskNo(String.format("RST-%05d-%02d", rt.getId(), seq));
        s.setRobotTaskId(rt.getId());
        s.setWcsNo(rt.getWcsNo());
        s.setRobotCode(rt.getRobotCode());
        s.setSeq(seq);
        s.setSubtaskType(type);
        s.setFromPoint(from);
        s.setToPoint(to);
        s.setPayload(payload);
        s.setStatus(status);
        s.setStartAt(startAt);
        s.setRemark(remark);
        s.setOperator(operator);
        return s;
    }

    /** 子任务载荷摘要：带上所属主任务号，便于按子任务反查主任务 */
    private String payloadOf(RobotTask rt) {
        return rt.getTaskNo() == null ? null : "主任务 " + rt.getTaskNo();
    }

    /**
     * 按任务类型决定作业动作：
     * 出库类取货、入库类放货、拆码垛取放、定向供包投线取货后投线。
     */
    private String actionTypeOf(String orderType, boolean hasDeliver) {
        if (orderType == null) {
            return hasDeliver ? "取货" : "放货";
        }
        return switch (orderType) {
            // 入库类：带货到库位，动作是放货
            case "整箱入库", "整托入库", "补货入库" -> "放货";
            // 拆码垛：从垛上取箱 / 往垛上放箱，统一按取货建模，后续按需细分
            case "单品拆码垛", "混合拆码垛" -> "取货";
            // 定向供包投线：取货后投到线边
            case "定向供包投线" -> "取货";
            case "盘点" -> "盘点";
            default -> "取货";
        };
    }

    /** 目标库位 → 绑定点位；没有目标库位或未绑定点位时返回 null */
    private String resolveTargetPoint(Task t) {
        if (t == null || !StringUtils.hasText(t.getTargetLocationCode())) {
            return null;
        }
        Location loc = locationMapper.selectOne(new LambdaQueryWrapper<Location>()
                .eq(Location::getCode, t.getTargetLocationCode())
                .last("limit 1"));
        return loc == null ? null : loc.getPointCode();
    }
}
