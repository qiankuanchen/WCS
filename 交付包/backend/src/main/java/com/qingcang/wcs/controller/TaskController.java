package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.BatchDeleteRunner;
import com.qingcang.wcs.common.OperatorHeader;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.BatchDeleteReq;
import com.qingcang.wcs.dto.ImportBatchSaveReq;
import com.qingcang.wcs.dto.TaskImportResultVO;
import com.qingcang.wcs.dto.TaskSaveReq;
import com.qingcang.wcs.dto.TaskStatsVO;
import com.qingcang.wcs.dto.TaskVO;
import com.qingcang.wcs.entity.ImportBatch;
import com.qingcang.wcs.service.TaskExcelService;
import com.qingcang.wcs.service.TaskService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * 任务域接口：任务池（P01）、手动建单批次（P02）。
 * 任务入池只有「上游下发」与「手动建单」两条通路；取消任务前必须结束其机器人任务，规则在 TaskService。
 */
@RestController
@RequestMapping("/api/v1/tasks")
@RequiredArgsConstructor
public class TaskController {

    private final TaskService taskService;
    private final TaskExcelService taskExcelService;

    @GetMapping
    public ApiResult<PageResult<TaskVO>> page(@RequestParam(required = false) String keyword,
                                              @RequestParam(required = false) String taskType,
                                              @RequestParam(required = false) String source,
                                              @RequestParam(required = false) String priority,
                                              @RequestParam(required = false) String reportStatus,
                                              @RequestParam(required = false) String taskStatus,
                                              @RequestParam(defaultValue = "1") long page,
                                              @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(taskService.pageTasks(keyword, taskType, source, priority,
                reportStatus, taskStatus, page, size));
    }

    /** 中控地图「今日任务统计」：按入池时间统计当日任务（取消 / 挂起计入异常） */
    @GetMapping("/stats/today")
    public ApiResult<TaskStatsVO> todayStats() {
        return ApiResult.ok(taskService.todayStats());
    }

    @PostMapping
    public ApiResult<TaskVO> create(@RequestBody @Valid TaskSaveReq req,
                                    @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(taskService.createTask(req, OperatorHeader.decode(operator)));
    }

    /* ---------------- 表格导入建单 ---------------- */

    /** 模板下载：xlsx，含表头、示例行与「填写说明」页 */
    @GetMapping("/import/template")
    public ResponseEntity<byte[]> template() {
        byte[] body = taskExcelService.template();
        String name = URLEncoder.encode("任务导入模板.xlsx", StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"template.xlsx\"; filename*=UTF-8''" + name)
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(body);
    }

    /**
     * 表格导入：dryRun=true 只校验并返回逐行结果，dryRun=false 才真正建单并生成批次。
     * 支持 .xlsx / .xls / .csv，单批上限 500 行。
     */
    @PostMapping("/import")
    public ApiResult<TaskImportResultVO> importExcel(@RequestPart("file") MultipartFile file,
                                                     @RequestParam(defaultValue = "false") boolean dryRun,
                                                     @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(taskService.importTasks(file, OperatorHeader.decode(operator), dryRun));
    }

    /** 重新回报上游系统（失败可重试，成功也允许重发，留痕） */
    @PostMapping("/{taskNo}/report")
    public ApiResult<TaskVO> report(@PathVariable String taskNo,
                                    @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(taskService.reportTask(taskNo, OperatorHeader.decode(operator)));
    }

    @PostMapping("/{taskNo}/cancel")
    public ApiResult<Void> cancel(@PathVariable String taskNo,
                                  @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        taskService.cancelTask(taskNo, OperatorHeader.decode(operator));
        return ApiResult.ok();
    }

    /** 批量取消：逐条执行单条取消规则，未结束机器人任务的行记入失败明细，其余照常取消 */
    @PostMapping("/cancel-batch")
    public ApiResult<BatchDeleteReq.Result> cancelBatch(@RequestBody @Valid BatchDeleteReq req,
                                                        @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        String op = OperatorHeader.decode(operator);
        return ApiResult.ok(BatchDeleteRunner.run(req.getCodes(), code -> taskService.cancelTask(code, op)));
    }

    /* ---------------- 手动建单批次 ---------------- */

    @GetMapping("/batches")
    public ApiResult<PageResult<ImportBatch>> pageBatches(@RequestParam(required = false) String keyword,
                                                          @RequestParam(required = false) String mode,
                                                          @RequestParam(required = false) String status,
                                                          @RequestParam(defaultValue = "1") long page,
                                                          @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(taskService.pageBatches(keyword, mode, status, page, size));
    }

    @PostMapping("/batches")
    public ApiResult<ImportBatch> createBatch(@RequestBody @Valid ImportBatchSaveReq req,
                                              @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(taskService.createBatch(req, OperatorHeader.decode(operator)));
    }
}
