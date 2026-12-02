package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.RobotStatusLogVO;
import com.qingcang.wcs.service.RobotStatusLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 机器人状态上报日志（P29）：只读流水查询 */
@RestController
@RequestMapping("/api/v1/robot-status-logs")
@RequiredArgsConstructor
public class RobotStatusLogController {

    private final RobotStatusLogService statusLogService;

    @GetMapping
    public ApiResult<PageResult<RobotStatusLogVO>> page(@RequestParam(required = false) String keyword,
                                                        @RequestParam(required = false) String robotCode,
                                                        @RequestParam(required = false) String level,
                                                        @RequestParam(required = false) String reportType,
                                                        @RequestParam(required = false) String dateFrom,
                                                        @RequestParam(required = false) String dateTo,
                                                        @RequestParam(defaultValue = "1") long page,
                                                        @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(statusLogService.page(keyword, robotCode, level, reportType,
                dateFrom, dateTo, page, size));
    }

    @GetMapping("/{id}")
    public ApiResult<RobotStatusLogVO> detail(@PathVariable Long id) {
        return ApiResult.ok(statusLogService.detail(id));
    }
}
