package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.BatchDeleteRunner;
import com.qingcang.wcs.common.OperatorHeader;
import com.qingcang.wcs.dto.BatchDeleteReq;
import com.qingcang.wcs.dto.PileTypeSaveReq;
import com.qingcang.wcs.dto.ShelfModelSaveReq;
import com.qingcang.wcs.entity.PileType;
import com.qingcang.wcs.entity.ShelfModel;
import com.qingcang.wcs.service.ModelService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 型号配置：货架型号 + 充电桩型号 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ModelController {

    private final ModelService modelService;

    @GetMapping("/shelf-models")
    public ApiResult<List<ShelfModel>> listShelfModels(@RequestParam(required = false) String keyword,
                                                       @RequestParam(required = false) String status) {
        return ApiResult.ok(modelService.listShelfModels(keyword, status));
    }

    @PostMapping("/shelf-models")
    public ApiResult<ShelfModel> createShelfModel(@RequestBody @Valid ShelfModelSaveReq req,
                                                  @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(modelService.createShelfModel(req, OperatorHeader.decode(operator)));
    }

    @PutMapping("/shelf-models/{code}")
    public ApiResult<ShelfModel> updateShelfModel(@PathVariable String code,
                                                  @RequestBody @Valid ShelfModelSaveReq req,
                                                  @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(modelService.updateShelfModel(code, req, OperatorHeader.decode(operator)));
    }

    @DeleteMapping("/shelf-models/{code}")
    public ApiResult<Void> deleteShelfModel(@PathVariable String code) {
        modelService.deleteShelfModel(code);
        return ApiResult.ok();
    }

    /** 批量删除货架型号：被货架引用的逐条失败，其余照常删除 */
    @PostMapping("/shelf-models/batch-delete")
    public ApiResult<BatchDeleteReq.Result> batchDeleteShelfModel(@RequestBody @Valid BatchDeleteReq req) {
        return ApiResult.ok(BatchDeleteRunner.run(req.getCodes(), modelService::deleteShelfModel));
    }

    @GetMapping("/pile-types")
    public ApiResult<List<PileType>> listPileTypes(@RequestParam(required = false) String keyword,
                                                   @RequestParam(required = false) String status) {
        return ApiResult.ok(modelService.listPileTypes(keyword, status));
    }

    @PostMapping("/pile-types")
    public ApiResult<PileType> createPileType(@RequestBody @Valid PileTypeSaveReq req,
                                              @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(modelService.createPileType(req, OperatorHeader.decode(operator)));
    }

    @PutMapping("/pile-types/{code}")
    public ApiResult<PileType> updatePileType(@PathVariable String code,
                                              @RequestBody @Valid PileTypeSaveReq req,
                                              @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(modelService.updatePileType(code, req, OperatorHeader.decode(operator)));
    }

    @DeleteMapping("/pile-types/{code}")
    public ApiResult<Void> deletePileType(@PathVariable String code) {
        modelService.deletePileType(code);
        return ApiResult.ok();
    }

    /** 批量删除充电桩型号：被充电桩引用的逐条失败，其余照常删除 */
    @PostMapping("/pile-types/batch-delete")
    public ApiResult<BatchDeleteReq.Result> batchDeletePileType(@RequestBody @Valid BatchDeleteReq req) {
        return ApiResult.ok(BatchDeleteRunner.run(req.getCodes(), modelService::deletePileType));
    }
}
