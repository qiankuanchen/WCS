package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.ImportBatchSaveReq;
import com.qingcang.wcs.dto.RobotTaskActionReq;
import com.qingcang.wcs.dto.RobotTaskVO;
import com.qingcang.wcs.dto.TaskImportResultVO;
import com.qingcang.wcs.dto.TaskImportRow;
import com.qingcang.wcs.dto.TaskSaveReq;
import com.qingcang.wcs.dto.TaskStatsVO;
import com.qingcang.wcs.dto.TaskVO;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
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
@RequiredArgsConstructor
public class TaskService {

    private final TaskMapper taskMapper;
    private final RobotTaskMapper robotTaskMapper;
    private final ImportBatchMapper importBatchMapper;
    private final JobLogMapper jobLogMapper;
    private final LocationMapper locationMapper;
    private final RobotMapper robotMapper;
    private final TaskExcelService taskExcelService;

    /** 可建单的任务类型：与建单页下拉保持一致，另外允许现场用的 移库 / 盘点 */
    private static final Set<String> TASK_TYPES = Set.of("拣货出库", "补货入库", "空箱回收", "移库", "盘点");
    private static final Pattern TASK_NO_PATTERN = Pattern.compile("^WCS-[0-9]{4,8}$");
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
            vo.setWarehouseCode(locWarehouse.get(t.getLocationCode()));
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

    @Transactional(rollbackFor = Exception.class)
    public TaskVO createTask(TaskSaveReq req, String operator) {
        // t_location 的主键是自增 id，库位编码是业务唯一键，必须按 code 查
        if (locationMapper.selectOne(new LambdaQueryWrapper<Location>()
                .eq(Location::getCode, req.getLocationCode())) == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "作业库位 " + req.getLocationCode() + " 不存在");
        }
        String no = StringUtils.hasText(req.getTaskNo()) ? req.getTaskNo().trim() : nextTaskNo();
        if (taskMapper.selectById(no) != null) {
            throw BizException.of(ErrCode.TASK_NO_EXISTS, "WCS 订单号 " + no + " 已存在");
        }
        Task t = new Task();
        t.setTaskNo(no);
        t.setExternalNo(req.getExternalNo());
        t.setSource(req.getSource());
        t.setTaskType(req.getTaskType());
        t.setLocationCode(req.getLocationCode());
        t.setBoxCount(req.getBoxCount() == null ? 1 : req.getBoxCount());
        t.setPriority(StringUtils.hasText(req.getPriority()) ? req.getPriority() : "中");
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
                "人工建立任务 " + no + "（" + t.getTaskType() + "），作业库位 " + t.getLocationCode()
                        + "，箱数 " + t.getBoxCount()
                        + (t.getDeadlineTime() == null ? "" : "，截止 " + t.getDeadlineTime().withNano(0)),
                "WCS", operator);

        return taskView(no);
    }

    /**
     * 表格导入建单：逐行校验后落库，失败行只记错误不阻塞其它行。
     * dryRun=true 只做校验并返回统计（前端「提交校验」），不写任务、不写批次。
     */
    @Transactional(rollbackFor = Exception.class)
    public TaskImportResultVO importTasks(MultipartFile file, String operator, boolean dryRun) {
        List<TaskImportRow> rows = taskExcelService.read(file);
        if (rows.isEmpty()) {
            throw BizException.of(ErrCode.PARAM_INVALID, "表格没有可导入的数据行（表头下方为空）");
        }
        if (rows.size() > IMPORT_MAX_ROWS) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "本批 " + rows.size() + " 行，超过单批上限 " + IMPORT_MAX_ROWS + " 行，请拆分后再导入");
        }

        // 库位一次性取出做存在性校验，避免每行一次查询
        List<String> locCodes = rows.stream().map(TaskImportRow::getLocationCode)
                .filter(StringUtils::hasText).distinct().toList();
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
        b.setRemark("表格导入：" + file.getOriginalFilename());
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
                    "第 " + rowNo + " 行：任务类型「" + type + "」不支持，可选 拣货出库 / 补货入库 / 空箱回收 / 移库 / 盘点");
        }
        String loc = trim(row.getLocationCode());
        if (!StringUtils.hasText(loc)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "第 " + rowNo + " 行：作业库位不能为空");
        }
        if (!existLocs.contains(loc)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "第 " + rowNo + " 行：作业库位 " + loc + " 不存在");
        }

        int boxCount = 1;
        if (StringUtils.hasText(row.getBoxCount())) {
            try {
                boxCount = Integer.parseInt(row.getBoxCount().trim().replace(".0", ""));
            } catch (NumberFormatException e) {
                throw BizException.of(ErrCode.PARAM_INVALID, "第 " + rowNo + " 行：箱数「" + row.getBoxCount() + "」不是整数");
            }
            if (boxCount < 1 || boxCount > 999) {
                throw BizException.of(ErrCode.PARAM_INVALID, "第 " + rowNo + " 行：箱数需在 1 ~ 999 之间");
            }
        }

        String priority = StringUtils.hasText(row.getPriority()) ? row.getPriority().trim() : "中";
        if (!Set.of("高", "中", "低").contains(priority)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "第 " + rowNo + " 行：优先级「" + priority + "」只能是 高 / 中 / 低");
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
                throw BizException.of(ErrCode.PARAM_INVALID, "第 " + rowNo + " 行：WCS 订单号「" + no + "」格式应为 WCS-0001");
            }
            if (usedNos.contains(no)) {
                throw new ImportDup("第 " + rowNo + " 行：WCS 订单号 " + no + " 已存在，已跳过");
            }
        } else {
            no = nextTaskNo(usedNos);
        }

        Task t = new Task();
        t.setTaskNo(no);
        t.setExternalNo(trim(row.getExternalNo()));
        t.setSource("Excel 导入");
        t.setTaskType(type);
        t.setLocationCode(loc);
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

    private String nextTaskNo(Set<String> usedNos) {
        for (int i = 1; i <= 9999; i++) {
            String candidate = String.format("WCS-%04d", i);
            if (!usedNos.contains(candidate)) {
                return candidate;
            }
        }
        throw BizException.of(ErrCode.TASK_NO_EXISTS, "WCS 订单号已用尽");
    }

    /** 重新回报 WMS：模拟回报成功并留痕 */
    @Transactional(rollbackFor = Exception.class)
    public TaskVO reportTask(String taskNo, String operator) {
        Task t = getTask(taskNo);
        if ("已取消".equals(t.getTaskStatus())) {
            throw BizException.of(ErrCode.TASK_ALREADY_CLOSED, "任务 " + taskNo + " 已取消，不能回报");
        }
        taskMapper.update(null, new LambdaUpdateWrapper<Task>()
                .eq(Task::getTaskNo, taskNo)
                .set(Task::getReportStatus, "已回报")
                .set(Task::getOperator, operator));
        appendLog(taskNo, null, "操作", "INFO",
                "人工触发重新回报，WCS 订单 " + taskNo + " 状态已回传上游系统", "WCS", operator);
        return taskView(taskNo);
    }

    /** 取消任务：存在未结束的机器人任务时拒绝 */
    @Transactional(rollbackFor = Exception.class)
    public void cancelTask(String taskNo, String operator) {
        Task t = getTask(taskNo);
        if ("已完成".equals(t.getTaskStatus()) || "已取消".equals(t.getTaskStatus())) {
            throw BizException.of(ErrCode.TASK_ALREADY_CLOSED, "任务 " + taskNo + " 已结束（" + t.getTaskStatus() + "）");
        }
        Long running = robotTaskMapper.selectCount(new LambdaQueryWrapper<RobotTask>()
                .eq(RobotTask::getWcsNo, taskNo)
                .in(RobotTask::getStatus, "执行中", "已挂起"));
        if (running != null && running > 0) {
            throw BizException.of(ErrCode.TASK_ALREADY_CLOSED,
                    "任务 " + taskNo + " 仍有 " + running + " 条机器人任务未结束，请先取消机器人任务");
        }
        taskMapper.update(null, new LambdaUpdateWrapper<Task>()
                .eq(Task::getTaskNo, taskNo)
                .set(Task::getTaskStatus, "已取消")
                .set(Task::getOperator, operator));
        appendLog(taskNo, null, "操作", "WARN", "人工取消任务 " + taskNo, "WCS", operator);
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
                || "已取消".equals(rt.getStatus());
        if (terminal) {
            throw BizException.of(ErrCode.ROBOT_TASK_CLOSED,
                    "机器人任务 " + rt.getTaskNo() + " 已结束（" + rt.getStatus() + "），不能再次操作");
        }
        String status = req.getStatus();
        LambdaUpdateWrapper<RobotTask> u = new LambdaUpdateWrapper<RobotTask>()
                .eq(RobotTask::getId, id)
                .set(RobotTask::getStatus, status)
                .set(RobotTask::getRemark, req.getRemark())
                .set(RobotTask::getOperator, operator);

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
        } else if ("已完成".equals(status) || "人工完成".equals(status) || "已取消".equals(status)
                || "异常".equals(status)) {
            u.set(RobotTask::getFinishAt, LocalDateTime.now());
        }
        robotTaskMapper.update(null, u);

        syncTaskStatus(rt.getWcsNo());
        appendLog(rt.getWcsNo(), robotTaskNo, robotCode, "任务",
                "异常".equals(status) ? "ERROR" : "已挂起".equals(status) ? "WARN" : "INFO",
                "机器人任务 " + robotTaskNo + "（" + rt.getTaskType() + "）由人工置为 " + status
                        + (StringUtils.hasText(req.getRemark()) ? "；备注：" + req.getRemark() : ""),
                "WCS", operator);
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

    private String nextTaskNo() {
        for (int i = 1; i <= 9999; i++) {
            String candidate = String.format("WCS-%04d", i);
            if (taskMapper.selectById(candidate) == null) {
                return candidate;
            }
        }
        throw BizException.of(ErrCode.TASK_NO_EXISTS, "WCS 订单号已用尽");
    }

    private String nextRobotTaskNo() {
        for (int i = 1; i <= 9999; i++) {
            String candidate = String.format("RTK-%04d", i);
            Long c = robotTaskMapper.selectCount(new LambdaQueryWrapper<RobotTask>().eq(RobotTask::getTaskNo, candidate));
            if (c == null || c == 0) {
                return candidate;
            }
        }
        throw BizException.of(ErrCode.PARAM_INVALID, "机器人任务号已用尽");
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
