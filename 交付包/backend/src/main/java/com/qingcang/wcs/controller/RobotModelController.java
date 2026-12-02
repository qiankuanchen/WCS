package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.BatchDeleteRunner;
import com.qingcang.wcs.common.OperatorHeader;
import com.qingcang.wcs.dto.BatchDeleteReq;
import com.qingcang.wcs.dto.RobotModelSaveReq;
import com.qingcang.wcs.dto.RobotModelVO;
import com.qingcang.wcs.dto.RobotTargetSaveReq;
import com.qingcang.wcs.dto.RobotTargetVO;
import com.qingcang.wcs.service.RobotModelService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 机器人型号（P12）与目标对象配置（P27） */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class RobotModelController {

    private final RobotModelService service;

    // ---------------- 机器人型号 ----------------

    @GetMapping("/robot-models")
    public ApiResult<List<RobotModelVO>> listModels(@RequestParam(required = false) String keyword,
                                                    @RequestParam(required = false) String status,
                                                    @RequestParam(required = false) String chargeMode) {
        return ApiResult.ok(service.listModels(keyword, status, chargeMode));
    }

    @PostMapping("/robot-models")
    public ApiResult<RobotModelVO> createModel(@RequestBody @Valid RobotModelSaveReq req,
                                               @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(service.createModel(req, OperatorHeader.decode(operator)));
    }

    @PutMapping("/robot-models/{code}")
    public ApiResult<RobotModelVO> updateModel(@PathVariable String code,
                                               @RequestBody @Valid RobotModelSaveReq req,
                                               @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(service.updateModel(code, req, OperatorHeader.decode(operator)));
    }

    @DeleteMapping("/robot-models/{code}")
    public ApiResult<Void> deleteModel(@PathVariable String code) {
        service.deleteModel(code);
        return ApiResult.ok();
    }

    // ---------------- 目标对象配置 ----------------

    @GetMapping("/robot-targets")
    public ApiResult<List<RobotTargetVO>> listTargets(@RequestParam(required = false) String modelCode,
                                                      @RequestParam(required = false) String carrierTypeCode,
                                                      @RequestParam(required = false) String status) {
        return ApiResult.ok(service.listTargets(modelCode, carrierTypeCode, status));
    }

    @PostMapping("/robot-targets")
    public ApiResult<RobotTargetVO> createTarget(@RequestBody @Valid RobotTargetSaveReq req,
                                                 @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(service.createTarget(req, OperatorHeader.decode(operator)));
    }

    @PutMapping("/robot-targets/{id}")
    public ApiResult<RobotTargetVO> updateTarget(@PathVariable Long id,
                                                 @RequestBody @Valid RobotTargetSaveReq req,
                                                 @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(service.updateTarget(id, req, OperatorHeader.decode(operator)));
    }

    @PatchMapping("/robot-targets/{id}/status")
    public ApiResult<Void> changeTargetStatus(@PathVariable Long id,
                                              @RequestBody Map<String, String> body,
                                              @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        service.changeTargetStatus(id, body.get("status"), OperatorHeader.decode(operator));
        return ApiResult.ok();
    }

    @DeleteMapping("/robot-targets/{id}")
    public ApiResult<Void> deleteTarget(@PathVariable Long id) {
        service.deleteTarget(id);
        return ApiResult.ok();
    }

    /** 批量删除机器人型号：被机器人或目标对象引用的逐条失败 */
    @PostMapping("/robot-models/batch-delete")
    public ApiResult<BatchDeleteReq.Result> batchDeleteModel(@RequestBody @Valid BatchDeleteReq req) {
        return ApiResult.ok(BatchDeleteRunner.run(req.getCodes(), service::deleteModel));
    }

    /** 批量删除目标对象配置：按 id 删除 */
    @PostMapping("/robot-targets/batch-delete")
    public ApiResult<BatchDeleteReq.Result> batchDeleteTarget(@RequestBody @Valid BatchDeleteReq req) {
        return ApiResult.ok(BatchDeleteRunner.run(req.getCodes(),
                code -> service.deleteTarget(Long.valueOf(code))));
    }
}
