package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.BatchDeleteRunner;
import com.qingcang.wcs.common.OperatorHeader;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.BatchDeleteReq;
import com.qingcang.wcs.dto.ShelfBatchResultVO;
import com.qingcang.wcs.dto.ShelfBatchSaveReq;
import com.qingcang.wcs.dto.ShelfSaveReq;
import com.qingcang.wcs.dto.ShelfVO;
import com.qingcang.wcs.entity.Shelf;
import com.qingcang.wcs.service.ShelfService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/shelves")
@RequiredArgsConstructor
public class ShelfController {

    private final ShelfService shelfService;

    @GetMapping
    public ApiResult<PageResult<ShelfVO>> page(@RequestParam(required = false) String keyword,
                                               @RequestParam(required = false) String warehouseCode,
                                               @RequestParam(required = false) String zoneCode,
                                               @RequestParam(required = false) String modelCode,
                                               @RequestParam(required = false) String status,
                                               @RequestParam(defaultValue = "1") long page,
                                               @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(shelfService.page(keyword, warehouseCode, zoneCode, modelCode, status, page, size));
    }

    /** 下拉选项：库区 → 货架 联动 */
    @GetMapping("/options")
    public ApiResult<List<Shelf>> options(@RequestParam(required = false) String zoneCode) {
        return ApiResult.ok(shelfService.options(zoneCode));
    }

    @GetMapping("/{code}")
    public ApiResult<ShelfVO> detail(@PathVariable String code) {
        return ApiResult.ok(shelfService.detail(code));
    }

    @PostMapping
    public ApiResult<ShelfVO> create(@RequestBody @Valid ShelfSaveReq req,
                                     @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(shelfService.create(req, OperatorHeader.decode(operator)));
    }

    /** 批量建货架：前缀 + 流水生成编码，层数列数取货架类型，自动铺库位 */
    @PostMapping("/batch")
    public ApiResult<ShelfBatchResultVO> createBatch(@RequestBody @Valid ShelfBatchSaveReq req,
                                                     @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(shelfService.createBatch(req, OperatorHeader.decode(operator)));
    }

    @PutMapping("/{code}")
    public ApiResult<ShelfVO> update(@PathVariable String code,
                                     @RequestBody @Valid ShelfSaveReq req,
                                     @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(shelfService.update(code, req, OperatorHeader.decode(operator)));
    }

    @PatchMapping("/{code}/status")
    public ApiResult<ShelfVO> changeStatus(@PathVariable String code,
                                           @RequestBody Map<String, String> body,
                                           @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(shelfService.changeStatus(code, body.get("status"), OperatorHeader.decode(operator)));
    }

    /** 为已有货架补生成库位（按 层 × 列，已存在跳过），返回新增条数 */
    @PostMapping("/{code}/generate-locations")
    public ApiResult<Integer> generateLocations(@PathVariable String code) {
        return ApiResult.ok(shelfService.generateLocations(code));
    }

    @DeleteMapping("/{code}")
    public ApiResult<Void> delete(@PathVariable String code) {
        shelfService.delete(code);
        return ApiResult.ok();
    }

    /** 批量删除货架：仍有库位或库存的逐条失败 */
    @PostMapping("/batch-delete")
    public ApiResult<BatchDeleteReq.Result> batchDelete(@RequestBody @Valid BatchDeleteReq req) {
        return ApiResult.ok(BatchDeleteRunner.run(req.getCodes(), shelfService::delete));
    }
}
