package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.BatchDeleteRunner;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.BatchDeleteReq;
import com.qingcang.wcs.dto.LocationGenReq;
import com.qingcang.wcs.dto.LocationSaveReq;
import com.qingcang.wcs.entity.Location;
import com.qingcang.wcs.service.LocationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/locations")
@RequiredArgsConstructor
public class LocationController {

    private final LocationService locationService;

    @GetMapping
    public ApiResult<PageResult<Location>> page(@RequestParam(required = false) String keyword,
                                                @RequestParam(required = false) String zoneCode,
                                                @RequestParam(required = false) String warehouseCode,
                                                @RequestParam(required = false) String shelfCode,
                                                @RequestParam(required = false) String locType,
                                                @RequestParam(required = false) String bindStatus,
                                                @RequestParam(defaultValue = "1") long page,
                                                @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(locationService.page(keyword, zoneCode, shelfCode, locType, bindStatus,
                warehouseCode, page, size));
    }

    @GetMapping("/{code}")
    public ApiResult<Location> detail(@PathVariable String code) {
        return ApiResult.ok(locationService.get(code));
    }

    @PostMapping
    public ApiResult<Location> create(@RequestBody @Valid LocationSaveReq req) {
        return ApiResult.ok(locationService.create(req));
    }

    /** 手动新增库位：库位类型 + 前缀 + 排 / 位（位数可配）批量展开，返回本次新增条数 */
    @PostMapping("/generate")
    public ApiResult<Integer> generate(@RequestBody @Valid LocationGenReq req) {
        return ApiResult.ok(locationService.generateByRule(req));
    }

    @PutMapping("/{code}")
    public ApiResult<Location> update(@PathVariable String code, @RequestBody @Valid LocationSaveReq req) {
        return ApiResult.ok(locationService.update(code, req));
    }

    @DeleteMapping("/{code}")
    public ApiResult<Void> delete(@PathVariable String code) {
        locationService.delete(code);
        return ApiResult.ok();
    }

    /** 批量删除库位：有库存或在途任务的逐条失败，其余照常删除 */
    @PostMapping("/batch-delete")
    public ApiResult<BatchDeleteReq.Result> batchDelete(@RequestBody @Valid BatchDeleteReq req) {
        return ApiResult.ok(BatchDeleteRunner.run(req.getCodes(), locationService::delete));
    }
}
