package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.BatchDeleteRunner;
import com.qingcang.wcs.common.OperatorHeader;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.BatchDeleteReq;
import com.qingcang.wcs.dto.WarehouseSaveReq;
import com.qingcang.wcs.dto.WarehouseVO;
import com.qingcang.wcs.service.WarehouseService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/warehouses")
@RequiredArgsConstructor
public class WarehouseController {

    private final WarehouseService warehouseService;

    @GetMapping
    public ApiResult<PageResult<WarehouseVO>> page(@RequestParam(required = false) String keyword,
                                                   @RequestParam(required = false) String status,
                                                   @RequestParam(required = false) String warehouseType,
                                                   @RequestParam(defaultValue = "1") long page,
                                                   @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(warehouseService.page(keyword, status, warehouseType, page, size));
    }

    @GetMapping("/{code}")
    public ApiResult<WarehouseVO> detail(@PathVariable String code) {
        return ApiResult.ok(warehouseService.detail(code));
    }

    @PostMapping
    public ApiResult<WarehouseVO> create(@RequestBody @Valid WarehouseSaveReq req,
                                         @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(warehouseService.create(req, OperatorHeader.decode(operator)));
    }

    @PutMapping("/{code}")
    public ApiResult<WarehouseVO> update(@PathVariable String code,
                                         @RequestBody @Valid WarehouseSaveReq req,
                                         @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(warehouseService.update(code, req, OperatorHeader.decode(operator)));
    }

    @PatchMapping("/{code}/status")
    public ApiResult<WarehouseVO> changeStatus(@PathVariable String code,
                                               @RequestBody Map<String, String> body,
                                               @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(warehouseService.changeStatus(code, body.get("status"), OperatorHeader.decode(operator)));
    }

    @DeleteMapping("/{code}")
    public ApiResult<Void> delete(@PathVariable String code) {
        warehouseService.delete(code);
        return ApiResult.ok();
    }

    /** 批量删除仓库：仍有库区/库位的逐条失败 */
    @PostMapping("/batch-delete")
    public ApiResult<BatchDeleteReq.Result> batchDelete(@RequestBody @Valid BatchDeleteReq req) {
        return ApiResult.ok(BatchDeleteRunner.run(req.getCodes(), warehouseService::delete));
    }
}
