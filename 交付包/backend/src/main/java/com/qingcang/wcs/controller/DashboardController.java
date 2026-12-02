package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.dto.DashboardUsageVO;
import com.qingcang.wcs.service.DashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 运营仪表盘（P26）：闲忙与使用率按状态时长累计 */
@RestController
@RequestMapping("/api/v1/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    @GetMapping("/usage")
    public ApiResult<DashboardUsageVO> usage(@RequestParam(required = false) String dateFrom,
                                             @RequestParam(required = false) String dateTo,
                                             @RequestParam(required = false) String warehouseCode) {
        return ApiResult.ok(dashboardService.usage(dateFrom, dateTo, warehouseCode));
    }
}
