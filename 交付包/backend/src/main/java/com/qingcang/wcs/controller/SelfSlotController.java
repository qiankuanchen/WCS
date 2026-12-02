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

/** 自身库配置（P05）：机器人本体载货位的查询 / 新增 / 编辑 / 清空 / 删除 */
@RestController
@RequestMapping("/api/v1/self-slots")
@RequiredArgsConstructor
public class SelfSlotController {

    private final SelfSlotService selfSlotService;

    @GetMapping
    public ApiResult<PageResult<SelfSlotVO>> page(@RequestParam(required = false) String whCode,
                                                 @RequestParam(required = false) String robotCode,
                                                 @RequestParam(required = false) String slotStatus,
                                                 @RequestParam(required = false) String keyword,
                                                 @RequestParam(defaultValue = "1") long page,
                                                 @RequestParam(defaultValue = "50") long size) {
        return ApiResult.ok(selfSlotService.page(whCode, robotCode, slotStatus, keyword, page, size));
    }

    @PostMapping
    public ApiResult<SelfSlotVO> create(@RequestBody @Valid SelfSlotSaveReq req,
                                        @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(selfSlotService.save(null, req, OperatorHeader.decode(operator)));
    }

    @PutMapping("/{slotCode}")
    public ApiResult<SelfSlotVO> update(@PathVariable String slotCode,
                                        @RequestBody @Valid SelfSlotSaveReq req,
                                        @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(selfSlotService.save(slotCode, req, OperatorHeader.decode(operator)));
    }

    @PostMapping("/{slotCode}/clear")
    public ApiResult<Void> clear(@PathVariable String slotCode,
                                 @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        selfSlotService.clear(slotCode, OperatorHeader.decode(operator));
        return ApiResult.ok();
    }

    @DeleteMapping("/{slotCode}")
    public ApiResult<Void> delete(@PathVariable String slotCode,
                                  @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        selfSlotService.delete(slotCode, OperatorHeader.decode(operator));
        return ApiResult.ok();
    }

    /** 批量删除自身库位：仍占用载具的逐条失败，需先清空 */
    @PostMapping("/batch-delete")
    public ApiResult<BatchDeleteReq.Result> batchDelete(@RequestBody @Valid BatchDeleteReq req,
                                                        @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        String op = OperatorHeader.decode(operator);
        return ApiResult.ok(BatchDeleteRunner.run(req.getCodes(), code -> selfSlotService.delete(code, op)));
    }
}
