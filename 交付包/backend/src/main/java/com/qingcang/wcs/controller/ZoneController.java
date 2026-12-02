package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.BatchDeleteRunner;
import com.qingcang.wcs.common.OperatorHeader;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.BatchDeleteReq;
import com.qingcang.wcs.dto.ZoneSaveReq;
import com.qingcang.wcs.dto.ZoneVO;
import com.qingcang.wcs.entity.Zone;
import com.qingcang.wcs.service.ZoneService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/zones")
@RequiredArgsConstructor
public class ZoneController {

    private final ZoneService zoneService;

    @GetMapping
    public ApiResult<PageResult<ZoneVO>> page(@RequestParam(required = false) String keyword,
                                              @RequestParam(required = false) String warehouseCode,
                                              @RequestParam(required = false) String zoneType,
                                              @RequestParam(required = false) String status,
                                              @RequestParam(defaultValue = "1") long page,
                                              @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(zoneService.page(keyword, warehouseCode, zoneType, status, page, size));
    }

    /** 下拉选项：仓库 → 库区 联动 */
    @GetMapping("/options")
    public ApiResult<List<Zone>> options(@RequestParam(required = false) String warehouseCode) {
        return ApiResult.ok(zoneService.listByWarehouse(warehouseCode));
    }

    @GetMapping("/{code}")
    public ApiResult<ZoneVO> detail(@PathVariable String code) {
        return ApiResult.ok(zoneService.detail(code));
    }

    @PostMapping
    public ApiResult<ZoneVO> create(@RequestBody @Valid ZoneSaveReq req,
                                    @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(zoneService.create(req, OperatorHeader.decode(operator)));
    }

    @PutMapping("/{code}")
    public ApiResult<ZoneVO> update(@PathVariable String code,
                                    @RequestBody @Valid ZoneSaveReq req,
                                    @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(zoneService.update(code, req, OperatorHeader.decode(operator)));
    }

    @PatchMapping("/{code}/status")
    public ApiResult<ZoneVO> changeStatus(@PathVariable String code,
                                          @RequestBody Map<String, String> body,
                                          @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(zoneService.changeStatus(code, body.get("status"), OperatorHeader.decode(operator)));
    }

    @DeleteMapping("/{code}")
    public ApiResult<Void> delete(@PathVariable String code) {
        zoneService.delete(code);
        return ApiResult.ok();
    }

    /** 批量删除库区：仍有货架/库位的逐条失败 */
    @PostMapping("/batch-delete")
    public ApiResult<BatchDeleteReq.Result> batchDelete(@RequestBody @Valid BatchDeleteReq req) {
        return ApiResult.ok(BatchDeleteRunner.run(req.getCodes(), zoneService::delete));
    }
}
