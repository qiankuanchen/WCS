package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.OperatorHeader;
import com.qingcang.wcs.dto.DispatchPolicySaveReq;
import com.qingcang.wcs.dto.DispatchPolicyVO;
import com.qingcang.wcs.service.DispatchPolicyService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** 调度策略设置（P10）：参数读取 / 保存并下发 / 下发上位机策略 / 恢复基线值 */
@RestController
@RequestMapping("/api/v1/policy/dispatch")
@RequiredArgsConstructor
public class DispatchPolicyController {

    private final DispatchPolicyService policyService;

    @GetMapping
    public ApiResult<DispatchPolicyVO> get(@RequestParam(required = false) String whCode) {
        return ApiResult.ok(policyService.get(whCode));
    }

    @PutMapping
    public ApiResult<DispatchPolicyVO> save(@RequestBody DispatchPolicySaveReq req,
                                            @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(policyService.save(req, OperatorHeader.decode(operator)));
    }

    /** 仅下发上位机策略：不落 WCS 参数 */
    @PostMapping("/push-upper")
    public ApiResult<DispatchPolicyVO> pushUpper(@RequestBody DispatchPolicySaveReq req,
                                                 @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        req.setPushOnly(true);
        return ApiResult.ok(policyService.save(req, OperatorHeader.decode(operator)));
    }

    @PostMapping("/reset")
    public ApiResult<DispatchPolicyVO> reset(@RequestParam(required = false) String whCode,
                                             @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(policyService.reset(whCode, OperatorHeader.decode(operator)));
    }
}
