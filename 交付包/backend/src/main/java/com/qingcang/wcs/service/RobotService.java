package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.RobotSaveReq;
import com.qingcang.wcs.entity.JobLog;
import com.qingcang.wcs.entity.MapPoint;
import com.qingcang.wcs.entity.Robot;
import com.qingcang.wcs.entity.RobotTask;
import com.qingcang.wcs.entity.Warehouse;
import com.qingcang.wcs.entity.Zone;
import com.qingcang.wcs.mapper.JobLogMapper;
import com.qingcang.wcs.mapper.MapPointMapper;
import com.qingcang.wcs.mapper.RobotMapper;
import com.qingcang.wcs.mapper.RobotTaskMapper;
import com.qingcang.wcs.mapper.WarehouseMapper;
import com.qingcang.wcs.mapper.ZoneMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class RobotService {

    private final RobotMapper robotMapper;
    private final MapPointMapper mapPointMapper;
    private final JobLogMapper jobLogMapper;
    private final RobotTaskMapper robotTaskMapper;
    private final WarehouseMapper warehouseMapper;
    private final ZoneMapper zoneMapper;
    private final WarehouseResolver warehouseResolver;
    private final com.qingcang.wcs.realtime.RealtimePublisher realtimePublisher;

    public PageResult<Robot> page(String keyword, String runState, Boolean online, String warehouseCode,
                                  long page, long size) {
        long current = Math.max(1, page);
        long pageSize = Math.min(Math.max(1, size), 200);
        LambdaQueryWrapper<Robot> w = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.trim();
            w.and(q -> q.like(Robot::getCode, k).or().like(Robot::getName, k).or().like(Robot::getSerialNo, k));
        }
        if (runState != null && !runState.isBlank()) {
            w.eq(Robot::getRunState, runState);
        }
        if (online != null) {
            w.eq(Robot::getOnline, online);
        }
        if (warehouseCode != null && !warehouseCode.isBlank()) {
            w.eq(Robot::getWarehouseCode, warehouseCode);
        }
        // 列表统一按创建时间倒序，新入册的机器人排在最前
        w.orderByDesc(Robot::getCreatedAt).orderByDesc(Robot::getCode);

        Page<Robot> p = robotMapper.selectPage(new Page<>(current, pageSize), w);
        PageResult<Robot> r = new PageResult<>();
        r.setTotal(p.getTotal());
        r.setPage(current);
        r.setSize(pageSize);
        r.setRecords(p.getRecords());
        return r;
    }

    public List<Robot> options() {
        return robotMapper.selectList(new LambdaQueryWrapper<Robot>()
                .eq(Robot::getRunState, "空闲").orderByAsc(Robot::getCode));
    }

    public Robot detail(String code) {
        return mustGet(code);
    }

    /**
     * 本体能力指令（中控地图机器人抽屉底部按钮）：
     * 急停 / 恢复 / 清错 / 重试 / 结束任务 / 上线 / 下线。
     * WCS 只发起调度指令并落作业日志，不直接控制本体动作；
     * 每个动作都做前置状态校验，避免"看起来能点、点了没反应或乱改状态"。
     */
    @Transactional
    public Robot command(String code, String action, String operator) {
        Robot r = mustGet(code);
        boolean online = Boolean.TRUE.equals(r.getOnline());
        String runState = r.getRunState();
        boolean hasTask = r.getCurrentTask() != null && !r.getCurrentTask().isBlank();
        String act = action == null ? "" : action.trim();

        LambdaUpdateWrapper<Robot> w = new LambdaUpdateWrapper<Robot>().eq(Robot::getCode, code);
        String logContent;
        switch (act) {
            case "急停":
                if (!online) {
                    throw BizException.of(ErrCode.PARAM_INVALID, "机器人 " + code + " 已离线，无法急停");
                }
                if ("异常".equals(runState)) {
                    throw BizException.of(ErrCode.PARAM_INVALID, "机器人 " + code + " 已处于异常态，无需重复急停");
                }
                // 急停：本体停住，任务与点位占用保持不释放；jobState 打「急停锁定」标记，
                // 与自然故障（作业异常）区分，便于全场急停判断与「恢复」精确识别
                w.set(Robot::getRunState, "异常").set(Robot::getJobState, "急停锁定");
                logContent = "急停：机器人 " + code + " 本体全部动作立即停止"
                        + (hasTask ? "，任务 " + r.getCurrentTask() + " 与点位占用保持不释放" : "");
                break;
            case "恢复":
                if (!"异常".equals(runState) && !isEstopLocked(r)) {
                    throw BizException.of(ErrCode.PARAM_INVALID, "机器人 " + code + " 不在异常态，无需恢复");
                }
                if (!online) {
                    throw BizException.of(ErrCode.PARAM_INVALID, "机器人 " + code + " 已离线，请先上线再恢复");
                }
                // 恢复：有未结束任务回到作业中，否则回到空闲
                w.set(Robot::getRunState, hasTask ? "作业中" : "空闲")
                        .set(Robot::getJobState, hasTask ? "待取箱" : null);
                logContent = "恢复：机器人 " + code + " 解除急停，运行态恢复为 " + (hasTask ? "作业中" : "空闲");
                break;
            case "清错":
                if (isEstopLocked(r)) {
                    throw BizException.of(ErrCode.PARAM_INVALID,
                            "机器人 " + code + " 处于急停锁定，请先「恢复」解除急停");
                }
                if (!"异常".equals(runState)) {
                    throw BizException.of(ErrCode.PARAM_INVALID, "机器人 " + code + " 不在异常态，无需清错");
                }
                w.set(Robot::getRunState, "空闲").set(Robot::getJobState, null);
                logContent = "清错：机器人 " + code + " 故障码已清除，运行态置为空闲待派";
                break;
            case "重试":
                if (!"异常".equals(runState) && !"作业异常".equals(r.getJobState())) {
                    throw BizException.of(ErrCode.PARAM_INVALID, "机器人 " + code + " 当前无异常，无需重试");
                }
                if (!hasTask) {
                    throw BizException.of(ErrCode.PARAM_INVALID, "机器人 " + code + " 没有未结束任务，重试无意义");
                }
                w.set(Robot::getRunState, "作业中").set(Robot::getJobState, "待取箱");
                logContent = "重试：机器人 " + code + " 对任务 " + r.getCurrentTask() + " 重新执行当前取放动作";
                break;
            case "结束任务":
                if (!hasTask) {
                    throw BizException.of(ErrCode.PARAM_INVALID, "机器人 " + code + " 当前没有执行中的任务");
                }
                // 结束任务：释放本体，任务侧状态由「机器人任务」页处理
                w.set(Robot::getCurrentTask, null).set(Robot::getJobState, null).set(Robot::getRunState, "空闲");
                logContent = "结束任务：机器人 " + code + " 结束任务 " + r.getCurrentTask()
                        + "，本体释放为 空闲；任务终态请在「机器人任务」中处理";
                break;
            case "上线":
                if (online) {
                    throw BizException.of(ErrCode.PARAM_INVALID, "机器人 " + code + " 已在线");
                }
                w.set(Robot::getOnline, true)
                        .set(Robot::getRunState, "作业中".equals(runState) ? "作业中" : "空闲");
                logContent = "上线：机器人 " + code + " 接入调度，可参与派单";
                break;
            case "下线":
                if (!online) {
                    throw BizException.of(ErrCode.PARAM_INVALID, "机器人 " + code + " 已离线");
                }
                if ("作业中".equals(runState) || "调度中".equals(runState)) {
                    throw BizException.of(ErrCode.PARAM_INVALID,
                            "机器人 " + code + " 正在执行任务，请先「结束任务」再下线");
                }
                w.set(Robot::getOnline, false).set(Robot::getRunState, "离线");
                logContent = "下线：机器人 " + code + " 退出调度，不再参与派单";
                break;
            default:
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "不支持的操作 " + act + "，可选：急停 / 恢复 / 清错 / 重试 / 结束任务 / 上线 / 下线");
        }

        w.set(Robot::getUpdatedAt, LocalDateTime.now());
        robotMapper.update(null, w);

        JobLog log = new JobLog();
        log.setLogTime(LocalDateTime.now());
        log.setDeviceCode(code);
        log.setTaskNo(hasTask ? r.getCurrentTask() : null);
        log.setRobotTaskNo(hasTask ? openRobotTaskNo(code) : null);
        log.setLogType("操作");
        log.setLevel("急停".equals(act) ? "WARN" : "INFO");
        log.setContent(logContent);
        log.setSource("WCS");
        log.setOperator(operator);
        jobLogMapper.insert(log);

        Robot updated = mustGet(code);
        // 实时推送：机器人状态变了，前端地图与台账无需等轮询
        realtimePublisher.robotChanged("status-changed", code, updated);
        return updated;
    }

    /** 本体当前未结束的机器人任务号：急停 / 重试等留痕要能落到具体 RTK，无则返回 null */
    private String openRobotTaskNo(String robotCode) {
        RobotTask open = robotTaskMapper.selectOne(new LambdaQueryWrapper<RobotTask>()
                .eq(RobotTask::getRobotCode, robotCode)
                .notIn(RobotTask::getStatus, "已完成", "人工完成", "已取消", "人工取消")
                .orderByDesc(RobotTask::getId)
                .last("limit 1"));
        return open == null ? null : open.getTaskNo();
    }

    /** 急停锁定：runState=异常 且 jobState=急停锁定（与自然故障区分） */
    private boolean isEstopLocked(Robot r) {
        return r != null && "异常".equals(r.getRunState()) && "急停锁定".equals(r.getJobState());
    }

    /**
     * 全场急停 / 全场恢复：对全部机器人逐台下发，单台失败只记入跳过明细，不影响其它台。
     * 急停跳过离线机与已急停机；恢复只处理处于急停锁定的机。
     */
    @Transactional
    public Map<String, Object> estopAll(String action, String operator) {
        boolean resume = "恢复".equals(action);
        List<Robot> all = robotMapper.selectList(new LambdaQueryWrapper<Robot>()
                .orderByAsc(Robot::getCode));
        int ok = 0;
        List<Map<String, String>> skips = new ArrayList<>();
        for (Robot r : all) {
            String code = r.getCode();
            try {
                if (resume) {
                    if (!isEstopLocked(r)) {
                        addSkip(skips, code, "当前不处于急停");
                        continue;
                    }
                } else {
                    if (!Boolean.TRUE.equals(r.getOnline())) {
                        addSkip(skips, code, "离线，无法接收急停");
                        continue;
                    }
                    if (isEstopLocked(r)) {
                        addSkip(skips, code, "已处于急停");
                        continue;
                    }
                }
                command(code, resume ? "恢复" : "急停", operator);
                ok++;
            } catch (BizException e) {
                addSkip(skips, code, e.getMessage());
            }
        }
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("action", resume ? "恢复" : "急停");
        res.put("total", all.size());
        res.put("successCount", ok);
        res.put("skipCount", skips.size());
        res.put("skips", skips);
        res.putAll(estopStatus());
        return res;
    }

    /** 全场急停状态：在线机中处于急停锁定的数量；无在线机在跑且存在锁定，视为「全场急停中」 */
    public Map<String, Object> estopStatus() {
        List<Robot> online = robotMapper.selectList(new LambdaQueryWrapper<Robot>()
                .eq(Robot::getOnline, true));
        long locked = online.stream().filter(this::isEstopLocked).count();
        // 仍在跑（空闲待派 / 作业中 / 调度中 / 充电）的在线机；自然故障机不等于急停锁定
        long running = online.stream().filter(r -> !"异常".equals(r.getRunState())).count();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("robotTotal", robotMapper.selectCount(null));
        m.put("onlineCount", online.size());
        m.put("lockedCount", locked);
        m.put("allStopped", !online.isEmpty() && locked > 0 && running == 0);
        return m;
    }

    private void addSkip(List<Map<String, String>> skips, String code, String reason) {
        Map<String, String> s = new LinkedHashMap<>();
        s.put("code", code);
        s.put("reason", reason);
        skips.add(s);
    }
    /**
     * 库区范围归一：空值 / ALL / 全部 → "ALL"；否则校验每个编码存在且属于同仓库，
     * 去重后按传入顺序拼成逗号串。库区与机器人不在同一仓库视为脏数据，直接拒绝。
     */
    private String checkZoneScope(String warehouseCode, String zoneScope) {
        if (!StringUtils.hasText(zoneScope) || "ALL".equalsIgnoreCase(zoneScope.trim())) {
            return "ALL";
        }
        List<String> codes = java.util.Arrays.stream(zoneScope.split(","))
                .map(String::trim).filter(StringUtils::hasText).distinct().toList();
        if (codes.isEmpty()) {
            return "ALL";
        }
        List<Zone> zones = zoneMapper.selectList(new LambdaQueryWrapper<Zone>().in(Zone::getCode, codes));
        Set<String> found = zones.stream().map(Zone::getCode).collect(java.util.stream.Collectors.toSet());
        for (String c : codes) {
            if (!found.contains(c)) {
                throw BizException.of(ErrCode.PARAM_INVALID, "库区 " + c + " 不存在，请到基础数据维护");
            }
        }
        for (Zone z : zones) {
            if (StringUtils.hasText(z.getWarehouseCode()) && !z.getWarehouseCode().equals(warehouseCode)) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "库区 " + z.getCode() + " 属于仓库 " + z.getWarehouseCode() + "，与机器人所属仓库不一致");
            }
        }
        return String.join(",", codes);
    }

    @Transactional
    public Robot create(RobotSaveReq req) {
        if (req.getCode() == null || req.getCode().isBlank()) {
            throw BizException.of(ErrCode.PARAM_INVALID, "机器人编码不能为空");
        }
        String code = req.getCode().trim();
        if (robotMapper.selectById(code) != null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "机器人编码 " + code + " 已存在");
        }
        checkSerial(req.getSerialNo(), null);
        checkParkingPoint(req.getParkingPoint());
        checkCurrentPoint(req.getCurrentPoint());
        String whCode = checkWarehouse(req.getWarehouseCode());
        Robot r = new Robot();
        r.setCode(code);
        fill(r, req);
        r.setWarehouseCode(whCode);
        r.setZoneScope(checkZoneScope(whCode, req.getZoneScope()));
        robotMapper.insert(r);
        return robotMapper.selectById(code);
    }

    @Transactional
    public Robot update(String code, RobotSaveReq req) {
        Robot r = mustGet(code);
        checkSerial(req.getSerialNo(), code);
        checkParkingPoint(req.getParkingPoint());
        checkCurrentPoint(req.getCurrentPoint());
        String whCode = checkWarehouse(req.getWarehouseCode());
        robotMapper.update(null, new LambdaUpdateWrapper<Robot>()
                .eq(Robot::getCode, code)
                .set(Robot::getName, req.getName().trim())
                .set(Robot::getModelCode, req.getModelCode())
                .set(Robot::getWarehouseCode, whCode)
                .set(Robot::getZoneScope, checkZoneScope(whCode, req.getZoneScope()))
                .set(Robot::getSlots, req.getSlots())
                .set(Robot::getSerialNo, blankToNull(req.getSerialNo()))
                .set(Robot::getIpAddress, blankToNull(req.getIpAddress()))
                .set(Robot::getDispatchPriority, req.getDispatchPriority() == null ? 50 : req.getDispatchPriority())
                .set(Robot::getRemark, req.getRemark())
                // 电量 / 在线状态是机器人上报的运行态：请求没带就保持原值，不能被覆盖成 null
                .set(req.getBattery() != null, Robot::getBattery, req.getBattery())
                .set(req.getOnline() != null, Robot::getOnline, req.getOnline())
                .set(Robot::getParkingPoint, blankToNull(req.getParkingPoint()))
                .set(StringUtils.hasText(req.getCurrentPoint()), Robot::getCurrentPoint,
                        blankToNull(req.getCurrentPoint())));
        // 运行态不随台账编辑改动：由上报、任务派发、急停指令驱动，上下线走 command 接口
        return robotMapper.selectById(code);
    }

    @Transactional
    public void delete(String code) {
        Robot r = mustGet(code);
        if ("作业中".equals(r.getRunState())) {
            throw BizException.of(ErrCode.ROBOT_BUSY, "机器人 " + code + " 正在执行任务，禁止删除");
        }
        robotMapper.deleteById(code);
    }

    /** 停放点位：只允许有空位的路径点 / 等待点，不能停在充电桩或库位上 */
    private void checkParkingPoint(String pointCode) {
        checkPoint(pointCode, "停放点位", List.of("路径点", "等待点"));
    }

    /**
     * 当前点位：机器人实际所在位置，允许停在路径点 / 等待点 / 充电桩 / 库位点 / 交接点。
     * 现场位置与系统不一致时由人工校正，因此不限制为仅路径点。
     */
    private void checkCurrentPoint(String pointCode) {
        checkPoint(pointCode, "当前点位", List.of("路径点", "等待点", "充电桩", "库位点", "交接点"));
    }

    /**
     * 点位校验：必须存在、未禁用，且类型在允许范围内。
     *
     * @param label   报错用的字段名（停放点位 / 当前点位），便于现场定位是哪个字段填错
     * @param allowed 允许的点位类型
     */
    private void checkPoint(String pointCode, String label, List<String> allowed) {
        String code = blankToNull(pointCode);
        if (code == null) {
            return;
        }
        // t_map_point 主键是自增 id，code 是业务键，必须按 code 查
        MapPoint p = mapPointMapper.selectOne(new LambdaQueryWrapper<MapPoint>()
                .eq(MapPoint::getCode, code).last("limit 1"));
        if (p == null) {
            throw BizException.of(ErrCode.POINT_NOT_FOUND, label + " " + code + " 不存在");
        }
        if (Boolean.TRUE.equals(p.getDisabled())) {
            throw BizException.of(ErrCode.PARAM_INVALID, label + " " + code + " 已禁用，不能使用");
        }
        if (!allowed.contains(p.getPointType())) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    label + " " + code + " 类型为「" + p.getPointType() + "」，只允许 " + String.join(" / ", allowed));
        }
    }

    /** 所属仓库校验：必须存在、启用；不传则落到当前仓库（单仓部署） */
    private String checkWarehouse(String warehouseCode) {
        String code = warehouseResolver.codeOrDefault(warehouseCode);
        Warehouse wh = warehouseMapper.selectById(code);
        if (wh == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "仓库 " + code + " 不存在");
        }
        if ("停用".equals(wh.getStatus())) {
            throw BizException.of(ErrCode.PARAM_INVALID, "仓库 " + wh.getCode() + " 已停用，不能挂载机器人");
        }
        return wh.getCode();
    }

    private String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private void checkSerial(String serialNo, String selfCode) {
        // 序列号非必填：留空直接跳过唯一性校验，避免多条空序列号互相冲突
        if (!StringUtils.hasText(serialNo)) {
            return;
        }
        LambdaQueryWrapper<Robot> w = new LambdaQueryWrapper<Robot>()
                .eq(Robot::getSerialNo, serialNo.trim());
        if (selfCode != null) {
            w.ne(Robot::getCode, selfCode);
        }
        Long dup = robotMapper.selectCount(w);
        if (dup != null && dup > 0) {
            throw BizException.of(ErrCode.ROBOT_SN_EXISTS, "序列号 " + serialNo + " 已被其他机器人占用");
        }
    }

    private Robot mustGet(String code) {
        Robot r = robotMapper.selectById(code);
        if (r == null) {
            throw BizException.of(ErrCode.ROBOT_NOT_FOUND, "机器人 " + code + " 不存在");
        }
        return r;
    }

    private void fill(Robot r, RobotSaveReq req) {
        r.setName(req.getName().trim());
        r.setModelCode(req.getModelCode());
        r.setWarehouseCode(req.getWarehouseCode());
        // 未指定时按全部库区，保持老数据的调度口径
        r.setZoneScope(StringUtils.hasText(req.getZoneScope()) ? req.getZoneScope() : "ALL");
        r.setSlots(req.getSlots());
        r.setSerialNo(blankToNull(req.getSerialNo()));
        r.setIpAddress(blankToNull(req.getIpAddress()));
        // 运行态不手工指定：新建默认空闲，操作者显式置离线则记为离线
        r.setRunState(Boolean.FALSE.equals(req.getOnline()) ? "离线" : "空闲");
        r.setBattery(req.getBattery() == null ? 100 : req.getBattery());
        r.setOnline(req.getOnline() == null ? Boolean.TRUE : req.getOnline());
        r.setDispatchPriority(req.getDispatchPriority() == null ? 50 : req.getDispatchPriority());
        r.setRemark(req.getRemark());
        r.setParkingPoint(blankToNull(req.getParkingPoint()));
        r.setCurrentPoint(blankToNull(req.getCurrentPoint()));
    }
}
