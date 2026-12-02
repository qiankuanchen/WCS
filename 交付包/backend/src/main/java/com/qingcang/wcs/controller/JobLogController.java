package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.entity.JobLog;
import com.qingcang.wcs.service.OpsLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 作业日志查询（P03）：设备、任务、日志类型、等级、来源、时间段多条件检索。
 * 日志为只读流水，不允许修改与删除。
 */
@RestController
@RequestMapping("/api/v1/job-logs")
@RequiredArgsConstructor
public class JobLogController {

    private final OpsLogService opsLogService;

    @GetMapping
    public ApiResult<PageResult<JobLog>> page(@RequestParam(required = false) String keyword,
                                              @RequestParam(required = false) String deviceCode,
                                              @RequestParam(required = false) String taskNo,
                                              @RequestParam(required = false) String logType,
                                              @RequestParam(required = false) String level,
                                              @RequestParam(required = false) String source,
                                              @RequestParam(required = false) String dateFrom,
                                              @RequestParam(required = false) String dateTo,
                                              @RequestParam(defaultValue = "1") long page,
                                              @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(opsLogService.pageLogs(keyword, deviceCode, taskNo, logType, level,
                source, dateFrom, dateTo, page, size));
    }
}
