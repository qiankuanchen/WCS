package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.BatchDeleteRunner;
import com.qingcang.wcs.common.OperatorHeader;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.BatchDeleteReq;
import com.qingcang.wcs.dto.ChargeRuleSaveReq;
import com.qingcang.wcs.dto.ChargeRuleVO;
import com.qingcang.wcs.service.ChargeRuleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 智能充电配置（P13）：充电策略规则的查询 / 新增 / 编辑 / 启停 / 删除 */
@RestController
@RequestMapping("/api/v1/charge-rules")
@RequiredArgsConstructor
public class ChargeRuleController {

    private final ChargeRuleService chargeRuleService;

    @GetMapping
    public ApiResult<PageResult<ChargeRuleVO>> page(@RequestParam(required = false) String keyword,
                                                    @RequestParam(required = false) String modelCode,
                                                    @RequestParam(required = false) String preemptRule,
                                                    @RequestParam(required = false) String status,
                                                    @RequestParam(required = false) String whCode,
                                                    @RequestParam(defaultValue = "1") long page,
                                                    @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(chargeRuleService.page(keyword, modelCode, preemptRule, status, whCode, page, size));
    }

    @GetMapping("/{ruleCode}")
    public ApiResult<ChargeRuleVO> detail(@PathVariable String ruleCode) {
        return ApiResult.ok(chargeRuleService.detail(ruleCode));
    }

    @PostMapping
    public ApiResult<ChargeRuleVO> create(@RequestBody @Valid ChargeRuleSaveReq req,
                                          @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(chargeRuleService.save(null, req, OperatorHeader.decode(operator)));
    }

    @PutMapping("/{ruleCode}")
    public ApiResult<ChargeRuleVO> update(@PathVariable String ruleCode,
                                          @RequestBody @Valid ChargeRuleSaveReq req,
                                          @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(chargeRuleService.save(ruleCode, req, OperatorHeader.decode(operator)));
    }

    @PatchMapping("/{ruleCode}/status")
    public ApiResult<ChargeRuleVO> changeStatus(@PathVariable String ruleCode,
                                                @RequestBody Map<String, String> body,
                                                @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        boolean enable = "启用".equals(body.get("status"));
        return ApiResult.ok(chargeRuleService.toggle(ruleCode, enable, OperatorHeader.decode(operator)));
    }

    @DeleteMapping("/{ruleCode}")
    public ApiResult<Void> delete(@PathVariable String ruleCode,
                                  @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        chargeRuleService.delete(ruleCode, OperatorHeader.decode(operator));
        return ApiResult.ok();
    }

    /** 批量删除充电规则：正在生效的逐条失败，请先停用 */
    @PostMapping("/batch-delete")
    public ApiResult<BatchDeleteReq.Result> batchDelete(@RequestBody @Valid BatchDeleteReq req,
                                                        @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        String op = OperatorHeader.decode(operator);
        return ApiResult.ok(BatchDeleteRunner.run(req.getCodes(), code -> chargeRuleService.delete(code, op)));
    }
}
