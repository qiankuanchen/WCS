package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.BatchDeleteRunner;
import com.qingcang.wcs.common.OperatorHeader;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.BatchDeleteReq;
import com.qingcang.wcs.dto.CarrierBatchGenReq;
import com.qingcang.wcs.dto.CarrierSaveReq;
import com.qingcang.wcs.dto.CarrierTypeSaveReq;
import com.qingcang.wcs.dto.CarrierVO;
import com.qingcang.wcs.entity.Carrier;
import com.qingcang.wcs.entity.CarrierType;
import com.qingcang.wcs.service.CarrierService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CarrierController {

    private final CarrierService carrierService;

    // ---------------- 载具类型 ----------------

    @GetMapping("/carrier-types")
    public ApiResult<List<CarrierType>> listTypes(@RequestParam(required = false) String keyword,
                                                  @RequestParam(required = false) String status) {
        return ApiResult.ok(carrierService.listTypes(keyword, status));
    }

    @PostMapping("/carrier-types")
    public ApiResult<CarrierType> createType(@RequestBody @Valid CarrierTypeSaveReq req,
                                             @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(carrierService.createType(req, OperatorHeader.decode(operator)));
    }

    @PutMapping("/carrier-types/{code}")
    public ApiResult<CarrierType> updateType(@PathVariable String code,
                                             @RequestBody @Valid CarrierTypeSaveReq req,
                                             @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(carrierService.updateType(code, req, OperatorHeader.decode(operator)));
    }

    @DeleteMapping("/carrier-types/{code}")
    public ApiResult<Void> deleteType(@PathVariable String code) {
        carrierService.deleteType(code);
        return ApiResult.ok();
    }

    // ---------------- 载具 ----------------

    @GetMapping("/carriers")
    public ApiResult<PageResult<CarrierVO>> page(@RequestParam(required = false) String keyword,
                                                 @RequestParam(required = false) String typeCode,
                                                 @RequestParam(required = false) String useStatus,
                                                 @RequestParam(required = false) String zoneCode,
                                                 @RequestParam(required = false) String enabled,
                                                 @RequestParam(defaultValue = "1") long page,
                                                 @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(carrierService.page(keyword, typeCode, useStatus, zoneCode, enabled, page, size));
    }

    @GetMapping("/carriers/options")
    public ApiResult<List<Carrier>> options(@RequestParam(required = false) String zoneCode) {
        return ApiResult.ok(carrierService.options(zoneCode));
    }

    @PostMapping("/carriers")
    public ApiResult<CarrierVO> create(@RequestBody @Valid CarrierSaveReq req,
                                       @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(carrierService.create(req, OperatorHeader.decode(operator)));
    }

    /**
     * 批量生成载具：前缀（选填）+ 起始序号 + 数字位数 + 生成数量，依次累计。
     * 位数限制编号上限（4 位 → 最大 9999），超限直接拒绝。
     */
    @PostMapping("/carriers/batch-generate")
    public ApiResult<Map<String, Object>> batchGenerate(@RequestBody @Valid CarrierBatchGenReq req,
                                                        @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(carrierService.batchGenerate(req, OperatorHeader.decode(operator)));
    }

    @PutMapping("/carriers/{code}")
    public ApiResult<CarrierVO> update(@PathVariable String code,
                                       @RequestBody @Valid CarrierSaveReq req,
                                       @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(carrierService.update(code, req, OperatorHeader.decode(operator)));
    }

    @PatchMapping("/carriers/{code}/enabled")
    public ApiResult<CarrierVO> changeEnabled(@PathVariable String code,
                                              @RequestBody Map<String, String> body,
                                              @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(carrierService.changeEnabled(code, body.get("enabled"), OperatorHeader.decode(operator)));
    }

    @DeleteMapping("/carriers/{code}")
    public ApiResult<Void> delete(@PathVariable String code) {
        carrierService.delete(code);
        return ApiResult.ok();
    }

    /** 批量删除载具类型：被载具引用的逐条失败 */
    @PostMapping("/carrier-types/batch-delete")
    public ApiResult<BatchDeleteReq.Result> batchDeleteType(@RequestBody @Valid BatchDeleteReq req) {
        return ApiResult.ok(BatchDeleteRunner.run(req.getCodes(), carrierService::deleteType));
    }

    /** 批量删除载具：仍被库存占用的逐条失败 */
    @PostMapping("/carriers/batch-delete")
    public ApiResult<BatchDeleteReq.Result> batchDelete(@RequestBody @Valid BatchDeleteReq req) {
        return ApiResult.ok(BatchDeleteRunner.run(req.getCodes(), carrierService::delete));
    }
}
