package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.OperatorHeader;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.entity.ApiLog;
import com.qingcang.wcs.service.ApiLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 接口交互记录：与上游的每次接口交互留痕；失败的可人工重试。
 */
@RestController
@RequestMapping("/api/v1/api-logs")
@RequiredArgsConstructor
public class ApiLogController {

    private final ApiLogService apiLogService;

    @GetMapping
    public ApiResult<PageResult<ApiLog>> page(@RequestParam(required = false) String keyword,
                                              @RequestParam(required = false) String apiType,
                                              @RequestParam(required = false) String status,
                                              @RequestParam(defaultValue = "1") long page,
                                              @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(apiLogService.page(keyword, apiType, status, page, size));
    }

    /** 人工重试：仅失败记录可重试，成功记录会被拒绝，避免上游收到重复消息 */
    @PostMapping("/{id}/retry")
    public ApiResult<ApiLog> retry(@PathVariable Long id,
                                   @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(apiLogService.retry(id, OperatorHeader.decode(operator)));
    }
}
