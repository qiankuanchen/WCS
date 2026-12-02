package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.entity.LocPointBindLog;
import com.qingcang.wcs.service.BindLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/v1/bind-logs")
@RequiredArgsConstructor
public class BindLogController {

    private final BindLogService bindLogService;

    @GetMapping
    public ApiResult<PageResult<LocPointBindLog>> page(
            @RequestParam(required = false) String locCode,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) String operator,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime end,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(bindLogService.page(locCode, source, operator, start, end, page, size));
    }
}
