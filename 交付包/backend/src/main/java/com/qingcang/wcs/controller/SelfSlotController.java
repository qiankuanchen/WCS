package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.BatchDeleteRunner;
import com.qingcang.wcs.common.OperatorHeader;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.BatchDeleteReq;
import com.qingcang.wcs.dto.SelfSlotSaveReq;
import com.qingcang.wcs.dto.SelfSlotVO;
import com.qingcang.wcs.service.SelfSlotService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 自身库配置（P05）：按机器人维护本体载货位。
 * 型号决定布局模板（层 × 每层行 × 每层列），载货位按台生成，编码 = 机器人编码-层-行-列。
 */
@RestController
@RequestMapping("/api/v1/self-slots")
@RequiredArgsConstructor
public class SelfSlotController {

    private final SelfSlotService selfSlotService;

    @GetMapping
    public ApiResult<PageResult<SelfSlotVO>> page(@RequestParam(required = false) String whCode,
                                                 @RequestParam(required = false) String robotCode,
                                                 @RequestParam(required = false) String modelCode,
                                                 @RequestParam(required = false) String keyword,
                                                 @RequestParam(defaultValue = "1") long page,
                                                 @RequestParam(defaultValue = "50") long size) {
        return ApiResult.ok(selfSlotService.page(whCode, robotCode, modelCode, keyword, page, size));
    }

    @PostMapping
    public ApiResult<SelfSlotVO> create(@RequestBody @Valid SelfSlotSaveReq req,
                                        @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(selfSlotService.save(null, req, OperatorHeader.decode(operator)));
    }

    /** 批量铺满：按所选机器人 × 「层数 × 每层行数 × 每层列数」生成，已存在的跳过 */
    @PostMapping("/generate")
    public ApiResult<Map<String, Object>> generate(@RequestBody @Valid SelfSlotSaveReq req,
                                                   @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(selfSlotService.generate(req, OperatorHeader.decode(operator)));
    }

    @PutMapping("/{slotCode}")
    public ApiResult<SelfSlotVO> update(@PathVariable String slotCode,
                                        @RequestBody @Valid SelfSlotSaveReq req,
                                        @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(selfSlotService.save(slotCode, req, OperatorHeader.decode(operator)));
    }

    /** 清空某台机器人的全部载货位（重新规划布局时先清再铺） */
    @DeleteMapping("/by-robot/{robotCode}")
    public ApiResult<Integer> deleteByRobot(@PathVariable String robotCode,
                                            @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(selfSlotService.deleteByRobot(robotCode, OperatorHeader.decode(operator)));
    }

    /** 清空某型号下全部机器人的载货位 */
    @DeleteMapping("/by-model/{modelCode}")
    public ApiResult<Integer> deleteByModel(@PathVariable String modelCode,
                                            @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(selfSlotService.deleteByModel(modelCode, OperatorHeader.decode(operator)));
    }

    @DeleteMapping("/{slotCode}")
    public ApiResult<Void> delete(@PathVariable String slotCode,
                                  @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        selfSlotService.delete(slotCode, OperatorHeader.decode(operator));
        return ApiResult.ok();
    }

    /** 批量删除自身库位 */
    @PostMapping("/batch-delete")
    public ApiResult<BatchDeleteReq.Result> batchDelete(@RequestBody @Valid BatchDeleteReq req,
                                                        @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        String op = OperatorHeader.decode(operator);
        return ApiResult.ok(BatchDeleteRunner.run(req.getCodes(), code -> selfSlotService.delete(code, op)));
    }
}
