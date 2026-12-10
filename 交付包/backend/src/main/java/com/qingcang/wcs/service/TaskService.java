package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dispatch.RobotSubtaskWriter;
import com.qingcang.wcs.dto.ImportBatchSaveReq;
import com.qingcang.wcs.dto.RobotTaskActionReq;
import com.qingcang.wcs.dto.RobotTaskBatchActionReq;
import com.qingcang.wcs.dto.RobotTaskVO;
import com.qingcang.wcs.dto.TaskImportResultVO;
import com.qingcang.wcs.dto.TaskImportRow;
import com.qingcang.wcs.dto.TaskPoolStatsVO;
import com.qingcang.wcs.dto.TaskSaveReq;
import com.qingcang.wcs.dto.TaskStatsVO;
import com.qingcang.wcs.dto.TaskVO;
import com.qingcang.wcs.entity.ApiLog;
import com.qingcang.wcs.entity.ImportBatch;
import com.qingcang.wcs.entity.JobLog;
import com.qingcang.wcs.entity.Location;
import com.qingcang.wcs.entity.Robot;
import com.qingcang.wcs.entity.RobotTask;
import com.qingcang.wcs.entity.Task;
import com.qingcang.wcs.mapper.ImportBatchMapper;
import com.qingcang.wcs.mapper.JobLogMapper;
import com.qingcang.wcs.mapper.LocationMapper;
import com.qingcang.wcs.mapper.RobotMapper;
import com.qingcang.wcs.mapper.RobotTaskMapper;
import com.qingcang.wcs.mapper.TaskMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 任务域：任务池（P01）、手动建单批次（P02）、机器人任务（P15）。
 * 机器人任务的挂起 / 人工完成 / 取消 / 重派均回写任务池状态并追加作业日志，保证可追溯。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class TaskService {

    private final TaskMapper taskMapper;
    private final RobotTaskMapper robotTaskMapper;
    private final ImportBatchMapper importBatchMapper;
    private final JobLogMapper jobLogMapper;
    private final LocationMapper locationMapper;
    private final RobotMapper robotMapper;
    private final TaskExcelService taskExcelService;
    private final TaskCarrierService taskCarrierService;
    private final RobotSubtaskWriter robotSubtaskWriter;
    private final ApiLogService apiLogService;
    private final com.qingcang.wcs.realtime.RealtimePublisher realtimePublisher;

    /**
     * 可建单的任务类型：与上游可下发范围一致，顺序即前端下拉顺序。
     * 出库 / 入库按承载单位细分（整箱 / 整托），另有拆码垛、整箱/整托移库与定向供包投线。
     */
    private static final List<String> TASK_TYPES = List.of(
            "整箱出库", "整箱入库",
            "整托出库", "整托入库",
            "单品拆码垛", "混合拆码垛",
            "整箱移库", "整托移库",
            "定向供包投线");

    /**
     * 任务类型 → 单号中的类型缩写。
     * 单号规则：WCS + 类型缩写 + 8 位日期 + 5 位流水，如 WCSCK2026120800001。
     * 缩写只用于单号可读性，不参与业务判断；未知类型统一用 OT。
     */
    private static final java.util.Map<String, String> TASK_TYPE_CODE = java.util.Map.ofEntries(
            java.util.Map.entry("整箱出库", "CK"),
            java.util.Map.entry("整箱入库", "RK"),
            java.util.Map.entry("整托出库", "CP"),
            java.util.Map.entry("整托入库", "RP"),
            java.util.Map.entry("单品拆码垛", "DM"),
            java.util.Map.entry("混合拆码垛", "HM"),
            java.util.Map.entry("整箱移库", "BX"),
            java.util.Map.entry("整托移库", "PX"),
            java.util.Map.entry("定向供包投线", "TB"));

    /**
     * 单号格式：WCS + 2 位类型 + yyyyMMdd + 5 位流水，共 18 位。
     * 兼容旧号（WCS-0001 形式）以便历史数据可继续被引用。
     */
    private static final Pattern TASK_NO_PATTERN =
            Pattern.compile("^WCS(?:-[0-9]{4,8}|[A-Z]{2}[0-9]{13})$");
    private static final java.time.format.DateTimeFormatter TASK_NO_DATE =
            java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final int IMPORT_MAX_ROWS = 500;

    // ---------------- 任务池 ----------------

    public PageResult<TaskVO> pageTasks(String keyword, String taskType, String source, String priority,
                                        String reportStatus, String taskStatus, long page, long size) {
        long current = Math.max(page, 1);
        long pageSize = Math.min(Math.max(size, 1), 500);

        LambdaQueryWrapper<Task> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            w.and(q -> q.like(Task::getTaskNo, kw).or().like(Task::getExternalNo, kw)
                    .or().like(Task::getLocationCode, kw));
        }
        if (StringUtils.hasText(taskType)) {
            w.eq(Task::getTaskType, taskType);
        }
        if (StringUtils.hasText(source)) {
            w.eq(Task::getSource, source);
        }
        if (StringUtils.hasText(priority)) {
            w.eq(Task::getPriority, priority);
        }
        if (StringUtils.hasText(reportStatus)) {
            w.eq(Task::getReportStatus, reportStatus);
        }
        if (StringUtils.hasText(taskStatus)) {
            w.eq(Task::getTaskStatus, taskStatus);
        }
        // 列表统一按创建时间倒序：新入池订单排在最前
        w.orderByDesc(Task::getCreatedAt).orderByDesc(Task::getTaskNo);

        Page<Task> p = taskMapper.selectPage(new Page<>(current, pageSize), w);

        List<String> locs = p.getRecords().stream().map(Task::getLocationCode)
                .filter(StringUtils::hasText).distinct().toList();
        // 库位编码 → 所属仓库：任务池直接显示「仓库」，与库位台账保持一致
        Map<String, String> locWarehouse = locs.isEmpty() ? Collections.emptyMap()
                : locationMapper.selectList(new LambdaQueryWrapper<Location>().in(Location::getCode, locs))
                .stream().collect(Collectors.toMap(Location::getCode,
                        x -> x.getWarehouseCode() == null ? "" : x.getWarehouseCode(), (a, b) -> a));

        List<TaskVO> vos = p.getRecords().stream().map(t -> {
            TaskVO vo = new TaskVO();
            vo.setTaskNo(t.getTaskNo());
            vo.setExternalNo(t.getExternalNo());
            vo.setSource(t.getSource());
            vo.setTaskType(t.getTaskType());
            vo.setLocationCode(t.getLocationCode());
            vo.setTargetLocationCode(t.getTargetLocationCode());
            vo.setWarehouseCode(locWarehouse.get(t.getLocationCode()));
            vo.setCargoType(t.getCargoType());
            vo.setCarrierCode(t.getCarrierCode());
            vo.setUnitWeightKg(t.getUnitWeightKg());
            vo.setSpec(t.getSpec());
            vo.setBoxCount(t.getBoxCount());
            vo.setPriority(t.getPriority());
            vo.setDeadlineTime(t.getDeadlineTime());
            vo.setAccessTime(t.getAccessTime());
            vo.setReportStatus(t.getReportStatus());
            vo.setRobotTaskCount(t.getRobotTaskCount());
            vo.setTaskStatus(t.getTaskStatus());
            vo.setRemark(t.getRemark());
            vo.setOperator(t.getOperator());
            vo.setUpdatedAt(t.getUpdatedAt());
            return vo;
        }).toList();

        PageResult<TaskVO> r = new PageResult<>();
        r.setTotal(p.getTotal());
        r.setPage(p.getCurrent());
        r.setSize(p.getSize());
        r.setRecords(vos);
        return r;
    }

    /**
     * 中控地图「今日任务统计」（原型 P14）：按订单任务入池时间统计当日任务。
     * 当日没有任务时回落到库内最近有任务的一天，并在返回值里标注 fallback，避免面板空白。
     */
    public TaskStatsVO todayStats() {
        LocalDate day = LocalDate.now();
        List<Task> list = tasksOfDay(day);
        boolean fallback = false;
        if (list.isEmpty()) {
            Task last = taskMapper.selectOne(new LambdaQueryWrapper<Task>()
                    .isNotNull(Task::getAccessTime)
                    .orderByDesc(Task::getAccessTime)
                    .last("limit 1"));
            if (last != null && last.getAccessTime() != null) {
                day = last.getAccessTime().toLocalDate();
                list = tasksOfDay(day);
                fallback = true;
            }
        }

        // 机器人任务异常 / 已挂起 → 所属订单任务计入异常（机器人任务用 wcsNo 关联任务池号）
        Set<String> suspended = robotTaskMapper.selectList(new LambdaQueryWrapper<RobotTask>()
                        .in(RobotTask::getStatus, "异常", "已挂起"))
                .stream().map(RobotTask::getWcsNo).filter(StringUtils::hasText)
                .collect(Collectors.toSet());

        List<String> pending = new ArrayList<>();
        List<String> assigned = new ArrayList<>();
        List<String> running = new ArrayList<>();
        List<String> finished = new ArrayList<>();
        List<String> abnormal = new ArrayList<>();
        for (Task t : list) {
            String no = t.getTaskNo();
            String st = t.getTaskStatus() == null ? "" : t.getTaskStatus();
            boolean hasRobotTask = t.getRobotTaskCount() != null && t.getRobotTaskCount() > 0;
            if ("已完成".equals(st)) {
                finished.add(no);
            } else if ("已取消".equals(st)) {
                abnormal.add(no);
            } else if ("执行中".equals(st)) {
                running.add(no);
            } else if (suspended.contains(no)) {
                abnormal.add(no);
            } else if (hasRobotTask) {
                assigned.add(no);
            } else {
                pending.add(no);
            }
        }

        TaskStatsVO vo = new TaskStatsVO();
        vo.setDate(day.toString());
        vo.setFallback(fallback);
        vo.setTotal(list.size());
        vo.getRows().add(new TaskStatsVO.Row("待分车", limitNos(pending)));
        vo.getRows().add(new TaskStatsVO.Row("已分车待执行", limitNos(assigned)));
        vo.getRows().add(new TaskStatsVO.Row("执行中", limitNos(running)));
        vo.getRows().add(new TaskStatsVO.Row("执行完成", limitNos(finished)));
        vo.getRows().add(new TaskStatsVO.Row("异常", limitNos(abnormal)));
        return vo;
    }

    private List<Task> tasksOfDay(LocalDate day) {
        return taskMapper.selectList(new LambdaQueryWrapper<Task>()
                .ge(Task::getAccessTime, day.atStartOfDay())
                .lt(Task::getAccessTime, day.plusDays(1).atStartOfDay())
                .orderByAsc(Task::getAccessTime));
    }

    /** 提示行只带前 20 个任务号，避免大列表撑爆响应 */
    private List<String> limitNos(List<String> nos) {
        return nos.size() > 20 ? new ArrayList<>(nos.subList(0, 20)) : nos;
    }

    /**
     * 任务池顶部统计：只统计今日入池（access_time 当天）的订单，按任务状态分组。
     * 不跟随页面筛选条件，也不回落到其它日期——口径就是「今天」。
     */
    public TaskPoolStatsVO poolStatsToday() {
        LocalDate day = LocalDate.now();
        // 固定顺序，未知状态追加在后面，保证前端顺序稳定
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String s : List.of("待执行", "执行中", "已完成", "已取消")) {
            counts.put(s, 0);
        }
        int total = 0;
        for (Task t : tasksOfDay(day)) {
            String st = StringUtils.hasText(t.getTaskStatus()) ? t.getTaskStatus() : "待执行";
            counts.merge(st, 1, Integer::sum);
            total++;
        }

        TaskPoolStatsVO vo = new TaskPoolStatsVO();
        vo.setDate(day.toString());
        vo.setTotal(total);
        counts.forEach((k, v) -> vo.getRows().add(new TaskPoolStatsVO.Row(k, v)));
        return vo;
    }

    @Transactional(rollbackFor = Exception.class)
    public TaskVO createTask(TaskSaveReq req, String operator) {
        // 任务类型必须在上游可下发的范围内，避免建单页与派车规则脱节
        if (!TASK_TYPES.contains(req.getTaskType())) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "任务类型「" + req.getTaskType() + "」不支持，可选 " + String.join(" / ", TASK_TYPES));
        }
        // t_location 的主键是自增 id，库位编码是业务唯一键，必须按 code 查
        if (locationMapper.selectOne(new LambdaQueryWrapper<Location>()
                .eq(Location::getCode, req.getLocationCode())) == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "作业库位 " + req.getLocationCode() + " 不存在");
        }
        // 目标库位必填：必须存在且不能与作业库位相同
        String target = req.getTargetLocationCode() == null ? "" : req.getTargetLocationCode().trim();
        if (!StringUtils.hasText(target)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "请选择目标库位");
        }
        if (locationMapper.selectOne(new LambdaQueryWrapper<Location>()
                .eq(Location::getCode, target)) == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "目标库位 " + target + " 不存在");
        }
        if (target.equals(req.getLocationCode())) {
            throw BizException.of(ErrCode.PARAM_INVALID, "目标库位不能与作业库位相同");
        }
        String no = StringUtils.hasText(req.getTaskNo())
                ? req.getTaskNo().trim()
                : nextTaskNo(req.getTaskType());
        if (taskMapper.selectById(no) != null) {
            throw BizException.of(ErrCode.TASK_NO_EXISTS, "WCS 订单号 " + no + " 已存在");
        }
        Task t = new Task();
        t.setTaskNo(no);
        t.setExternalNo(req.getExternalNo());
        t.setSource(req.getSource());
        t.setTaskType(req.getTaskType());
        t.setLocationCode(req.getLocationCode());
        t.setTargetLocationCode(target);
        t.setCargoType(StringUtils.hasText(req.getCargoType()) ? req.getCargoType() : "整箱");
        // 载具处理受策略开关控制：关闭时要求上游编号已登记，开启时可自动生成
        t.setCarrierCode(taskCarrierService.accept(req.getCarrierCode(), req.getLocationCode(), no, operator));
        t.setUnitWeightKg(req.getUnitWeightKg());
        t.setSpec(StringUtils.hasText(req.getSpec()) ? req.getSpec().trim() : null);
        t.setBoxCount(req.getBoxCount() == null ? 1 : req.getBoxCount());
        // 人工建单默认普通优先级：现场补单按常规排位，紧急插单需显式选择
        String priority = StringUtils.hasText(req.getPriority()) ? req.getPriority().trim() : "普通";
        if (!Set.of("紧急", "普通").contains(priority)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "优先级「" + priority + "」只能是 紧急 / 普通");
        }
        t.setPriority(priority);
        // 截止时间非必填：没传就保持 null，任务池对应单元格留空
        t.setDeadlineTime(parseDeadline(req.getDeadlineTime()));
        t.setAccessTime(LocalDateTime.now());
        t.setReportStatus("未回报");
        t.setRobotTaskCount(0);
        t.setTaskStatus("待执行");
        t.setRemark(req.getRemark());
        t.setOperator(operator);
        taskMapper.insert(t);

        appendLog(no, null, "操作", "INFO",
                "人工建立任务 " + no + "（" + t.getTaskType() + " · " + t.getCargoType() + "），作业库位 "
                        + t.getLocationCode()
                        + (t.getTargetLocationCode() == null ? "" : " → 目标库位 " + t.getTargetLocationCode())
                        + "，件数 " + t.getBoxCount()
                        + (t.getCarrierCode() == null ? "" : "，载具 " + t.getCarrierCode())
                        + (t.getDeadlineTime() == null ? "" : "，截止 " + t.getDeadlineTime().withNano(0)),
                "WCS", operator);

        TaskVO vo = taskView(no);
        realtimePublisher.taskChanged("created", no, vo);
        return vo;
    }

    /**
     * 表格导入建单：逐行校验后落库，失败行只记错误不阻塞其它行。
     * dryRun=true 只做校验并返回统计（前端「提交校验」），不写任务、不写批次。
     */
    @Transactional(rollbackFor = Exception.class)
    public TaskImportResultVO importTasks(MultipartFile file, String operator, boolean dryRun, String remark) {
        List<TaskImportRow> rows = taskExcelService.read(file);
        if (rows.isEmpty()) {
            throw BizException.of(ErrCode.PARAM_INVALID, "表格没有可导入的数据行（表头下方为空）");
        }
        if (rows.size() > IMPORT_MAX_ROWS) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "本批 " + rows.size() + " 行，超过单批上限 " + IMPORT_MAX_ROWS + " 行，请拆分后再导入");
        }

        // 库位一次性取出做存在性校验（作业库位 + 目标库位），避免每行一次查询
        List<String> locCodes = rows.stream()
                .flatMap(r -> java.util.stream.Stream.of(r.getLocationCode(), r.getTargetLocationCode()))
                .filter(StringUtils::hasText)
                .map(String::trim).distinct().toList();
        Set<String> existLocs = locCodes.isEmpty() ? Set.of()
                : locationMapper.selectList(new LambdaQueryWrapper<Location>().in(Location::getCode, locCodes))
                .stream().map(Location::getCode).collect(Collectors.toSet());

        // 已用订单号一次性取出，自动编号在内存里递增
        Set<String> usedNos = new HashSet<>();
        taskMapper.selectObjs(new LambdaQueryWrapper<Task>().select(Task::getTaskNo))
                .forEach(o -> usedNos.add(String.valueOf(o)));

        TaskImportResultVO result = new TaskImportResultVO();
        result.setDryRun(dryRun);
        result.setFileName(file.getOriginalFilename());
        result.setRowCount(rows.size());

        int ok = 0;
        int fail = 0;
        int dup = 0;
        try {
            for (TaskImportRow row : rows) {
                try {
                    Task t = buildImportedTask(row, existLocs, usedNos, operator);
                    ok++;
                    if (!dryRun) {
                        taskMapper.insert(t);
                        result.getCreated().add(t.getTaskNo());
                    }
                    usedNos.add(t.getTaskNo());
                } catch (ImportDup e) {
                    dup++;
                    result.getErrors().add(new TaskImportResultVO.RowError(row.getRowNo(), e.getMessage()));
                } catch (BizException e) {
                    fail++;
                    result.getErrors().add(new TaskImportResultVO.RowError(row.getRowNo(), e.getMessage()));
                }
            }
        } catch (RuntimeException e) {
            throw e;
        }

        result.setOkCount(ok);
        result.setFailCount(fail);
        result.setDupCount(dup);

        if (dryRun) {
            return result;
        }

        ImportBatch b = new ImportBatch();
        b.setBatchNo(nextBatchNo());
        b.setMode("Excel 导入");
        b.setRangeText(file.getOriginalFilename());
        b.setRowCount(rows.size());
        b.setOkCount(ok);
        b.setFailCount(fail);
        b.setDupCount(dup);
        b.setCreatedAt(LocalDateTime.now());
        b.setOperator(operator);
        b.setStatus(fail == 0 ? "已完成" : ok == 0 ? "失败" : "部分失败");
        // 结果说明由导入结果自动汇总（人工不可改），人工备注单独存，两者互不覆盖
        b.setFailReason(importReason(ok, fail, dup, result.getErrors()));
        b.setRemark(StringUtils.hasText(remark) ? remark.trim() : null);
        importBatchMapper.insert(b);
        result.setBatchNo(b.getBatchNo());

        appendLog(null, null, "操作", fail == 0 ? "INFO" : "WARN",
                "表格导入建单 " + file.getOriginalFilename() + "：通过 " + ok + " / 失败 " + fail
                        + " / 重复拦截 " + dup + "，批次 " + b.getBatchNo(),
                "WCS", operator);
        return result;
    }

    /** 行内重复：同一批次里订单号已经出现过，按重复拦截处理 */
    private static class ImportDup extends RuntimeException {
        ImportDup(String msg) {
            super(msg);
        }
    }

    private Task buildImportedTask(TaskImportRow row, Set<String> existLocs, Set<String> usedNos, String operator) {
        int rowNo = row.getRowNo();
        String type = trim(row.getTaskType());
        if (!StringUtils.hasText(type)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "第 " + rowNo + " 行：任务类型不能为空");
        }
        if (!TASK_TYPES.contains(type)) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "第 " + rowNo + " 行：任务类型「" + type + "」不支持，可选 " + String.join(" / ", TASK_TYPES));
        }
        String loc = trim(row.getLocationCode());
        if (!StringUtils.hasText(loc)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "第 " + rowNo + " 行：作业库位不能为空");
        }
        if (!existLocs.contains(loc)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "第 " + rowNo + " 行：作业库位 " + loc + " 不存在");
        }
        // 目标库位：必填，必须存在且不能与作业库位相同
        String target = trim(row.getTargetLocationCode());
        if (!StringUtils.hasText(target)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "第 " + rowNo + " 行：目标库位不能为空");
        }
        if (!existLocs.contains(target)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "第 " + rowNo + " 行：目标库位 " + target + " 不存在");
        }
        if (target.equals(loc)) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "第 " + rowNo + " 行：目标库位不能与作业库位相同");
        }

        // 承载单位：整箱 / 整托，留空按整箱（老模板不带该列时仍可导入）
        String cargoType = StringUtils.hasText(row.getCargoType()) ? row.getCargoType().trim() : "整箱";
        if (!Set.of("整箱", "整托").contains(cargoType)) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "第 " + rowNo + " 行：承载单位「" + cargoType + "」只能是 整箱 / 整托");
        }

        // 单件重量：选填，填了就必须是正数，用于派车重量校核
        java.math.BigDecimal unitWeight = null;
        if (StringUtils.hasText(row.getUnitWeightKg())) {
            try {
                unitWeight = new java.math.BigDecimal(row.getUnitWeightKg().trim().replace("kg", "").replace("KG", ""));
                if (unitWeight.signum() <= 0) {
                    throw new NumberFormatException("非正数");
                }
            } catch (NumberFormatException e) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "第 " + rowNo + " 行：单件重量「" + row.getUnitWeightKg() + "」需为大于 0 的数字（单位 kg）");
            }
        }

        int boxCount = 1;
        if (StringUtils.hasText(row.getBoxCount())) {
            try {
                boxCount = Integer.parseInt(row.getBoxCount().trim().replace(".0", ""));
            } catch (NumberFormatException e) {
                throw BizException.of(ErrCode.PARAM_INVALID, "第 " + rowNo + " 行：件数「" + row.getBoxCount() + "」不是整数");
            }
            if (boxCount < 1 || boxCount > 999) {
                throw BizException.of(ErrCode.PARAM_INVALID, "第 " + rowNo + " 行：件数需在 1 ~ 999 之间");
            }
        }

        String priority = StringUtils.hasText(row.getPriority()) ? row.getPriority().trim() : "普通";
        if (!Set.of("紧急", "普通").contains(priority)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "第 " + rowNo + " 行：优先级「" + priority + "」只能是 紧急 / 普通");
        }

        LocalDateTime deadline;
        try {
            deadline = parseDeadline(row.getDeadlineTime());
        } catch (BizException e) {
            throw BizException.of(ErrCode.PARAM_INVALID, "第 " + rowNo + " 行：截止时间格式应为 yyyy-MM-dd HH:mm:ss");
        }

        String no = trim(row.getTaskNo());
        if (StringUtils.hasText(no)) {
            if (!TASK_NO_PATTERN.matcher(no).matches()) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "第 " + rowNo + " 行：WCS 订单号「" + no + "」格式应为 WCS+类型+8位日期+5位流水（如 WCSPK2026120800001），或留空由系统生成");
            }
            if (usedNos.contains(no)) {
                throw new ImportDup("第 " + rowNo + " 行：WCS 订单号 " + no + " 已存在，已跳过");
            }
        } else {
            no = nextTaskNo(usedNos, type);
        }

        Task t = new Task();
        t.setTaskNo(no);
        t.setExternalNo(trim(row.getExternalNo()));
        t.setSource("Excel 导入");
        t.setTaskType(type);
        t.setLocationCode(loc);
        t.setTargetLocationCode(target);
        t.setCargoType(cargoType);
        // 导入同样走载具策略：开关关闭时编号必须已登记，开启时可自动生成
        t.setCarrierCode(taskCarrierService.accept(trim(row.getCarrierCode()), loc, no, operator));
        t.setUnitWeightKg(unitWeight);
        t.setSpec(StringUtils.hasText(row.getSpec()) ? row.getSpec().trim() : null);
        t.setBoxCount(boxCount);
        t.setPriority(priority);
        t.setDeadlineTime(deadline);
        t.setAccessTime(LocalDateTime.now());
        t.setReportStatus("未回报");
        t.setRobotTaskCount(0);
        t.setTaskStatus("待执行");
        t.setRemark(trim(row.getRemark()));
        t.setOperator(operator);
        return t;
    }

    private static String trim(String s) {
        return s == null ? null : s.trim();
    }

    /**
     * 汇总导入结果说明：有失败 / 重复时列出前 3 条逐行原因，其余给数量提示。
     * 写入 t_import_batch.fail_reason（上限 500），批次列表靠它追溯失败原因。
     */
    private static String importReason(int ok, int fail, int dup,
                                      List<TaskImportResultVO.RowError> errors) {
        if (errors.isEmpty()) {
            return ok > 0 ? "全部通过，共生成 " + ok + " 条任务" : "没有可导入的数据行";
        }
        StringBuilder sb = new StringBuilder();
        if (fail > 0) {
            sb.append("失败 ").append(fail).append(" 行");
        }
        if (dup > 0) {
            if (sb.length() > 0) {
                sb.append("、");
            }
            sb.append("重复拦截 ").append(dup).append(" 行");
        }
        if (sb.length() > 0) {
            sb.append("；");
        }
        int shown = 0;
        for (TaskImportResultVO.RowError e : errors) {
            if (shown >= 3) {
                break;
            }
            if (shown > 0) {
                sb.append("；");
            }
            sb.append(e.getMessage());
            shown++;
        }
        if (errors.size() > shown) {
            sb.append("；其余 ").append(errors.size() - shown).append(" 行见导入时的错误明细");
        }
        String s = sb.toString();
        return s.length() > 480 ? s.substring(0, 477) + "..." : s;
    }

    /** 导入时在内存里递增：同批内不重复，也不与库里已有单号冲突 */
    private String nextTaskNo(Set<String> usedNos, String taskType) {
        String prefix = "WCS" + typeCodeOf(taskType) + LocalDate.now().format(TASK_NO_DATE);
        int start = 1;
        // 已用单号里同前缀的最大流水往后接，避免每行从 1 试起
        for (String used : usedNos) {
            if (used != null && used.startsWith(prefix) && used.length() > prefix.length()) {
                try {
                    int n = Integer.parseInt(used.substring(prefix.length()));
                    if (n >= start) {
                        start = n + 1;
                    }
                } catch (NumberFormatException ignored) {
                    // 忽略非本规则的号
                }
            }
        }
        for (int i = start; i <= 99999; i++) {
            String candidate = prefix + String.format("%05d", i);
            if (!usedNos.contains(candidate)) {
                return candidate;
            }
        }
        throw BizException.of(ErrCode.TASK_NO_EXISTS, "当日 " + taskType + " 任务号流水已用尽（99999）");
    }

    /**
     * 取消 WCS 订单：同步取消该订单下未结束的机器人任务（系统取消，「已取消」），
     * 再把订单取消结果回报上游。已完成 / 已取消的订单拒绝重复取消。
     */
    @Transactional(rollbackFor = Exception.class)
    public void cancelTask(String taskNo, String operator) {
        Task t = getTask(taskNo);
        if ("已完成".equals(t.getTaskStatus())) {
            throw BizException.of(ErrCode.TASK_ALREADY_CLOSED, "任务 " + taskNo + " 已完成，不能取消");
        }
        if ("已取消".equals(t.getTaskStatus())) {
            throw BizException.of(ErrCode.TASK_ALREADY_CLOSED, "任务 " + taskNo + " 已取消，不能重复取消");
        }

        // 1) 同步取消未结束的机器人任务：系统取消 →「已取消」，与人工点的「人工取消」区分
        List<RobotTask> open = robotTaskMapper.selectList(new LambdaQueryWrapper<RobotTask>()
                .eq(RobotTask::getWcsNo, taskNo)
                .in(RobotTask::getStatus, "待分派", "已分派", "执行中", "已挂起", "异常")
                .orderByAsc(RobotTask::getSeq));
        LocalDateTime now = LocalDateTime.now();
        for (RobotTask rt : open) {
            robotTaskMapper.update(null, new LambdaUpdateWrapper<RobotTask>()
                    .eq(RobotTask::getId, rt.getId())
                    .set(RobotTask::getStatus, "已取消")
                    .set(RobotTask::getRemark, "WCS 订单取消，系统同步取消")
                    .set(RobotTask::getFinishAt, now)
                    .set(RobotTask::getOperator, operator));
            robotSubtaskWriter.finishAll(rt.getId(), "已取消", true, "WCS 订单取消，系统同步取消", operator);
            appendLog(taskNo, rt.getTaskNo(), rt.getRobotCode(), "任务", "WARN",
                    "机器人任务 " + rt.getTaskNo() + "（" + rt.getTaskType()
                            + "）随 WCS 订单取消，状态置为「已取消」（系统取消）",
                    "WCS", operator);
        }

        // 2) 订单置已取消
        taskMapper.update(null, new LambdaUpdateWrapper<Task>()
                .eq(Task::getTaskNo, taskNo)
                .set(Task::getTaskStatus, "已取消")
                .set(Task::getOperator, operator));

        appendLog(taskNo, null, "操作", "WARN",
                "人工取消任务 " + taskNo
                        + (open.isEmpty() ? "" : "，同步取消 " + open.size() + " 条未结束的机器人任务"),
                "WCS", operator);

        // 3) 回报上游：写接口交互记录（失败留痕，可在「日志管理 → 接口交互记录」重试）
        //    接口记录走独立事务，这里按结果回写订单回报状态，避免新事务争抢同一行锁
        ApiLog report = apiLogService.reportTaskStatus(taskNo, "已取消", operator);
        boolean reported = report != null && "成功".equals(report.getStatus());
        taskMapper.update(null, new LambdaUpdateWrapper<Task>()
                .eq(Task::getTaskNo, taskNo)
                .set(Task::getReportStatus, reported ? "已回报" : "回报失败"));

        realtimePublisher.taskChanged("cancelled", taskNo, thenView(taskNo));
    }

    /** 状态变更后取视图；查询失败返回 null，不能因为推送把业务回滚 */
    private TaskVO thenView(String taskNo) {
        try {
            return taskView(taskNo);
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ---------------- 导入批次 ----------------

    public PageResult<ImportBatch> pageBatches(String keyword, String mode, String status, long page, long size) {
        long current = Math.max(page, 1);
        long pageSize = Math.min(Math.max(size, 1), 500);
        LambdaQueryWrapper<ImportBatch> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            w.and(q -> q.like(ImportBatch::getBatchNo, kw).or().like(ImportBatch::getRangeText, kw));
        }
        if (StringUtils.hasText(mode)) {
            w.eq(ImportBatch::getMode, mode);
        }
        if (StringUtils.hasText(status)) {
            w.eq(ImportBatch::getStatus, status);
        }
        w.orderByDesc(ImportBatch::getCreatedAt);
        return PageResult.of(importBatchMapper.selectPage(new Page<>(current, pageSize), w));
    }

    @Transactional(rollbackFor = Exception.class)
    public ImportBatch createBatch(ImportBatchSaveReq req, String operator) {
        int ok = req.getOkCount() == null ? 0 : req.getOkCount();
        int fail = req.getFailCount() == null ? 0 : req.getFailCount();
        int dup = req.getDupCount() == null ? 0 : req.getDupCount();
        int rows = req.getRowCount() == null ? ok + fail + dup : req.getRowCount();
        if (ok + fail + dup > rows) {
            throw BizException.of(ErrCode.PARAM_INVALID, "通过 / 失败 / 重复行数之和不能大于提交行数");
        }

        ImportBatch b = new ImportBatch();
        b.setBatchNo(nextBatchNo());
        b.setMode(req.getMode());
        b.setRangeText(req.getRangeText());
        b.setRowCount(rows);
        b.setOkCount(ok);
        b.setFailCount(fail);
        b.setDupCount(dup);
        b.setCreatedAt(LocalDateTime.now());
        b.setOperator(operator);
        b.setStatus(fail == 0 ? "已完成" : ok == 0 ? "失败" : "部分失败");
        // 人工登记的批次没有逐行明细，失败 / 重复行在此给数量说明，保证原因列不留空
        if (fail > 0 || dup > 0) {
            b.setFailReason("失败 " + fail + " 行" + (dup > 0 ? "、重复拦截 " + dup + " 行" : "")
                    + "（批次为人工登记，未采集逐行原因）");
        }
        b.setRemark(req.getRemark());
        importBatchMapper.insert(b);
        return b;
    }

    // ---------------- 机器人任务 ----------------

    public PageResult<RobotTaskVO> pageRobotTasks(String keyword, String robotCode, String taskType,
                                                  String status, String wcsNo, long page, long size) {
        long current = Math.max(page, 1);
        long pageSize = Math.min(Math.max(size, 1), 500);
        LambdaQueryWrapper<RobotTask> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            w.and(q -> q.like(RobotTask::getTaskNo, kw).or().like(RobotTask::getWcsNo, kw));
        }
        if (StringUtils.hasText(robotCode)) {
            w.eq(RobotTask::getRobotCode, robotCode);
        }
        if (StringUtils.hasText(taskType)) {
            w.eq(RobotTask::getTaskType, taskType);
        }
        if (StringUtils.hasText(status)) {
            w.eq(RobotTask::getStatus, status);
        }
        if (StringUtils.hasText(wcsNo)) {
            w.eq(RobotTask::getWcsNo, wcsNo);
        }
        // 列表统一按创建时间倒序，新派发的机器人任务排在最前
        w.orderByDesc(RobotTask::getCreatedAt).orderByDesc(RobotTask::getId);

        Page<RobotTask> p = robotTaskMapper.selectPage(new Page<>(current, pageSize), w);
        List<String> robots = p.getRecords().stream().map(RobotTask::getRobotCode)
                .filter(StringUtils::hasText).distinct().toList();
        Map<String, String> robotNames = robots.isEmpty() ? Collections.emptyMap()
                : robotMapper.selectList(new LambdaQueryWrapper<Robot>().in(Robot::getCode, robots))
                .stream().collect(Collectors.toMap(Robot::getCode, Robot::getName, (a, b) -> a));

        List<RobotTaskVO> vos = p.getRecords().stream().map(t -> {
            RobotTaskVO vo = new RobotTaskVO();
            vo.setId(t.getId());
            vo.setTaskNo(t.getTaskNo());
            vo.setSeq(t.getSeq());
            vo.setWcsNo(t.getWcsNo());
            vo.setRobotCode(t.getRobotCode());
            vo.setRobotName(robotNames.get(t.getRobotCode()));
            vo.setTaskType(t.getTaskType());
            vo.setFromPoint(t.getFromPoint());
            vo.setToPoint(t.getToPoint());
            vo.setStatus(t.getStatus());
            vo.setDispatchAt(t.getDispatchAt());
            vo.setFinishAt(t.getFinishAt());
            vo.setPathNodes(t.getPathNodes());
            vo.setRemark(t.getRemark());
            vo.setOperator(t.getOperator());
            vo.setUpdatedAt(t.getUpdatedAt());
            return vo;
        }).toList();

        PageResult<RobotTaskVO> r = new PageResult<>();
        r.setTotal(p.getTotal());
        r.setPage(p.getCurrent());
        r.setSize(p.getSize());
        r.setRecords(vos);
        return r;
    }

    /** 机器人任务动作：挂起 / 恢复 / 人工完成 / 人工取消 / 重派 */
    @Transactional(rollbackFor = Exception.class)
    public void actRobotTask(Long id, RobotTaskActionReq req, String operator) {
        RobotTask rt = robotTaskMapper.selectById(id);
        if (rt == null) {
            throw BizException.of(ErrCode.ROBOT_TASK_NOT_FOUND, "机器人任务 " + id + " 不存在");
        }
        boolean terminal = "已完成".equals(rt.getStatus()) || "人工完成".equals(rt.getStatus())
                || "已取消".equals(rt.getStatus()) || "人工取消".equals(rt.getStatus());
        if (terminal) {
            throw BizException.of(ErrCode.ROBOT_TASK_CLOSED,
                    "机器人任务 " + rt.getTaskNo() + " 已结束（" + rt.getStatus() + "），不能再次操作");
        }
        String status = req.getStatus();
        // 只有真在执行的（含异常停摆）任务需要挂起；待分派 / 已分派直接派发即可
        if ("已挂起".equals(status) && !"执行中".equals(rt.getStatus()) && !"异常".equals(rt.getStatus())) {
            throw BizException.of(ErrCode.ROBOT_TASK_CLOSED,
                    "机器人任务 " + rt.getTaskNo() + " 当前为「" + rt.getStatus() + "」，只有执行中 / 异常的任务可以挂起");
        }
        // 人工收尾必须先挂起：避免误点把正在跑的任务直接判死，也保证操作前现场已停车
        if (("人工完成".equals(status) || "人工取消".equals(status)) && !"已挂起".equals(rt.getStatus())) {
            throw BizException.of(ErrCode.ROBOT_TASK_CLOSED,
                    "机器人任务 " + rt.getTaskNo() + " 当前为「" + rt.getStatus() + "」，请先挂起再执行"
                            + ("人工完成".equals(status) ? "人工完成" : "人工取消"));
        }
        LambdaUpdateWrapper<RobotTask> u = new LambdaUpdateWrapper<RobotTask>()
                .eq(RobotTask::getId, id)
                .set(RobotTask::getStatus, status)
                .set(RobotTask::getRemark, req.getRemark())
                .set(RobotTask::getOperator, operator);
        // 挂起 / 恢复代表任务仍在途，清掉上一次遗留的完成时间
        if ("已挂起".equals(status) || "执行中".equals(status)) {
            u.set(RobotTask::getFinishAt, null);
        }

        // 重派会给机器人任务换新号，留痕要与库里最终的任务号一致
        String robotTaskNo = rt.getTaskNo();
        String robotCode = rt.getRobotCode();
        if ("执行中".equals(status)) {
            if (StringUtils.hasText(req.getRobotCode()) && !req.getRobotCode().equals(rt.getRobotCode())) {
                ensureRobotFree(req.getRobotCode(), id);
                robotTaskNo = nextRobotTaskNo();
                robotCode = req.getRobotCode();
                u.set(RobotTask::getRobotCode, robotCode);
                u.set(RobotTask::getTaskNo, robotTaskNo);
                u.set(RobotTask::getDispatchAt, LocalDateTime.now());
                u.set(RobotTask::getFinishAt, null);
            }
        } else if ("已完成".equals(status) || "人工完成".equals(status) || "人工取消".equals(status)
                || "已取消".equals(status) || "异常".equals(status)) {
            u.set(RobotTask::getFinishAt, LocalDateTime.now());
        }
        robotTaskMapper.update(null, u);

        // 子任务跟随主任务收尾：挂起暂停、恢复继续、完成/取消/异常结束
        if ("已挂起".equals(status)) {
            robotSubtaskWriter.finishAll(id, "已跳过", true, "主任务挂起，本段未执行", operator);
        } else if ("执行中".equals(status)) {
            robotSubtaskWriter.startFirst(id, operator);
        } else if ("已完成".equals(status) || "人工完成".equals(status)) {
            robotSubtaskWriter.finishAll(id, "已完成", false, null, operator);
        } else if ("人工取消".equals(status) || "已取消".equals(status)) {
            robotSubtaskWriter.finishAll(id, "已取消", true, "主任务" + status, operator);
        } else if ("异常".equals(status)) {
            robotSubtaskWriter.finishAll(id, "异常", false,
                    StringUtils.hasText(req.getRemark()) ? req.getRemark() : "主任务置为异常", operator);
        }

        syncTaskStatus(rt.getWcsNo());
        appendLog(rt.getWcsNo(), robotTaskNo, robotCode, "任务",
                "异常".equals(status) ? "ERROR" : "已挂起".equals(status) ? "WARN" : "INFO",
                "机器人任务 " + robotTaskNo + "（" + rt.getTaskType() + "）由人工置为 " + status
                        + (StringUtils.hasText(req.getRemark()) ? "；备注：" + req.getRemark() : ""),
                "WCS", operator);
    }

    /**
     * 机器人任务批量动作：挂起 / 恢复 / 人工完成 / 人工取消。
     * 逐条独立处理，单条失败（已结束、状态不支持等）只记录原因，不影响其它条。
     */
    @Transactional(rollbackFor = Exception.class)
    public RobotTaskBatchActionReq.Result batchActRobotTask(RobotTaskBatchActionReq req, String operator) {
        List<Long> ids = req.getIds().stream().distinct().toList();
        RobotTaskBatchActionReq.Result result = new RobotTaskBatchActionReq.Result();
        result.setTotal(ids.size());

        // 目标状态决定合法的来源状态：挂起只能挂执行中，恢复只能恢复已挂起，
        // 人工完成 / 人工取消必须先挂起（与单条动作同一口径）
        java.util.Set<String> allowedFrom = switch (req.getStatus()) {
            case "已挂起" -> java.util.Set.of("执行中", "异常");
            case "执行中" -> java.util.Set.of("已挂起");
            default -> java.util.Set.of("已挂起");
        };

        int ok = 0;
        for (Long id : ids) {
            RobotTask rt = robotTaskMapper.selectById(id);
            if (rt == null) {
                result.addFailure(id, null, "机器人任务不存在");
                continue;
            }
            if (!allowedFrom.contains(rt.getStatus())) {
                result.addFailure(id, rt.getTaskNo(),
                        "当前状态「" + rt.getStatus() + "」不支持该操作（仅 " + String.join(" / ", allowedFrom) + "）");
                continue;
            }
            // 逐条走单条动作，保证状态机、留痕、任务池回写与单条操作完全一致
            try {
                RobotTaskActionReq one = new RobotTaskActionReq();
                one.setStatus(req.getStatus());
                one.setRemark(req.getRemark());
                actRobotTask(id, one, operator);
                ok++;
            } catch (BizException e) {
                result.addFailure(id, rt.getTaskNo(), e.getMessage());
            } catch (Exception e) {
                result.addFailure(id, rt.getTaskNo(), "操作失败：" + e.getMessage());
            }
        }
        result.setSuccessCount(ok);
        result.setFailCount(result.getFailures().size());
        log.info("batch robot task action: status={}, total={}, ok={}, fail={}, operator={}",
                req.getStatus(), ids.size(), ok, result.getFailCount(), operator);
        return result;
    }

    // ---------------- 内部 ----------------

    private TaskVO taskView(String taskNo) {
        return pageTasks(taskNo, null, null, null, null, null, 1, 1).getRecords().stream().findFirst()
                .orElseThrow(() -> BizException.of(ErrCode.TASK_NOT_FOUND, "任务 " + taskNo + " 回查失败"));
    }

    private void ensureRobotFree(String robotCode, Long excludeId) {
        Robot robot = robotMapper.selectById(robotCode);
        if (robot == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "机器人 " + robotCode + " 不存在");
        }
        Long busy = robotTaskMapper.selectCount(new LambdaQueryWrapper<RobotTask>()
                .eq(RobotTask::getRobotCode, robotCode)
                .in(RobotTask::getStatus, "执行中", "已挂起")
                .ne(RobotTask::getId, excludeId));
        if (busy != null && busy > 0) {
            throw BizException.of(ErrCode.ROBOT_TASK_ROBOT_BUSY,
                    "机器人 " + robotCode + " 仍有 " + busy + " 条未结束任务，不能重派");
        }
    }

    /** 由机器人任务状态汇总回写任务池：有执行中 → 执行中，全部结束 → 已完成 */
    private void syncTaskStatus(String wcsNo) {
        if (!StringUtils.hasText(wcsNo)) {
            return;
        }
        Task t = taskMapper.selectById(wcsNo);
        if (t == null || "已取消".equals(t.getTaskStatus())) {
            return;
        }
        List<RobotTask> all = robotTaskMapper.selectList(new LambdaQueryWrapper<RobotTask>()
                .eq(RobotTask::getWcsNo, wcsNo));
        long open = all.stream().filter(x -> "执行中".equals(x.getStatus()) || "已挂起".equals(x.getStatus())).count();
        String status = open > 0 ? "执行中" : "已完成";
        taskMapper.update(null, new LambdaUpdateWrapper<Task>()
                .eq(Task::getTaskNo, wcsNo)
                .set(Task::getTaskStatus, status)
                .set(Task::getRobotTaskCount, all.size()));
        // 出库类任务完成时回收系统自动生成的载具；入库/移库不动，载具仍在库里
        if ("已完成".equals(status) && isOutboundType(t.getTaskType())) {
            taskCarrierService.releaseIfAutoGenerated(t.getCarrierCode(), wcsNo, "system");
        }
    }

    /** 出库类任务：完成即离开仓库，自动生成的载具随之回收 */
    private static boolean isOutboundType(String taskType) {
        return taskType != null && (taskType.contains("出库") || "空箱回收".equals(taskType));
    }

    private void appendLog(String taskNo, String deviceCode, String logType, String level,
                           String content, String source, String operator) {
        appendLog(taskNo, null, deviceCode, logType, level, content, source, operator);
    }

    /** 带机器人任务号的留痕：订单级操作传 null，机器人任务级操作传 RTK 号 */
    private void appendLog(String taskNo, String robotTaskNo, String deviceCode, String logType, String level,
                           String content, String source, String operator) {
        JobLog log = new JobLog();
        log.setLogTime(LocalDateTime.now());
        log.setDeviceCode(deviceCode);
        log.setTaskNo(taskNo);
        log.setRobotTaskNo(robotTaskNo);
        log.setLogType(logType);
        log.setLevel(level);
        log.setContent(content);
        log.setSource(source);
        log.setOperator(operator);
        jobLogMapper.insert(log);
    }

    private Task getTask(String taskNo) {
        Task t = taskMapper.selectById(taskNo);
        if (t == null) {
            throw BizException.of(ErrCode.TASK_NOT_FOUND, "任务 " + taskNo + " 不存在");
        }
        return t;
    }

    /**
     * 截止时间解析：非必填，空白返回 null；
     * 兼容上游 / Excel 常见的 yyyy-MM-dd HH:mm(:ss)、ISO 和纯日期三种写法。
     */
    private LocalDateTime parseDeadline(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String v = raw.trim().replace('T', ' ');
        if (v.length() == 10) {
            v = v + " 00:00:00";
        } else if (v.length() == 16) {
            v = v + ":00";
        }
        try {
            return LocalDateTime.parse(v.replace(' ', 'T'));
        } catch (Exception e) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "截止时间格式应为 yyyy-MM-dd HH:mm:ss，当前为 " + raw);
        }
    }

    /**
     * 生成单号：WCS + 类型缩写 + yyyyMMdd + 5 位流水（当日同类型内递增）。
     * 只查当天同前缀的既有单号取最大流水，避免全表扫描。
     */
    private String nextTaskNo(String taskType) {
        String prefix = "WCS" + typeCodeOf(taskType) + LocalDate.now().format(TASK_NO_DATE);
        String maxNo = taskMapper.selectObjs(new LambdaQueryWrapper<Task>()
                        .select(Task::getTaskNo)
                        .likeRight(Task::getTaskNo, prefix)
                        .orderByDesc(Task::getTaskNo)
                        .last("limit 1"))
                .stream().findFirst().map(String::valueOf).orElse(null);
        int seq = 1;
        if (maxNo != null && maxNo.length() > prefix.length()) {
            try {
                seq = Integer.parseInt(maxNo.substring(prefix.length())) + 1;
            } catch (NumberFormatException ignored) {
                seq = 1;
            }
        }
        if (seq > 99999) {
            throw BizException.of(ErrCode.TASK_NO_EXISTS, "当日 " + taskType + " 任务号流水已用尽（99999）");
        }
        return prefix + String.format("%05d", seq);
    }

    /** 任务类型 → 单号缩写（未知类型用 OT，保证仍能出号） */
    private static String typeCodeOf(String taskType) {
        if (taskType == null) {
            return "OT";
        }
        return TASK_TYPE_CODE.getOrDefault(taskType.trim(), "OT");
    }

    /** 机器人任务号：使用 32 位 UID（如重派时换新号） */
    private String nextRobotTaskNo() {
        return com.qingcang.wcs.common.Uid.next();
    }

    private String nextBatchNo() {
        String prefix = "IMP-" + LocalDateTime.now().toLocalDate().toString().replace("-", "");
        for (int i = 1; i <= 99; i++) {
            String candidate = String.format("%s-%02d", prefix, i);
            if (importBatchMapper.selectById(candidate) == null) {
                return candidate;
            }
        }
        throw BizException.of(ErrCode.IMPORT_BATCH_EXISTS, "当日导入批次号已用尽");
    }
}
