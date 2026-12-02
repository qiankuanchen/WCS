package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.BatchDeleteRunner;
import com.qingcang.wcs.common.OperatorHeader;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.BatchDeleteReq;
import com.qingcang.wcs.dto.PileSaveReq;
import com.qingcang.wcs.dto.PileVO;
import com.qingcang.wcs.entity.Pile;
import com.qingcang.wcs.service.PileService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/piles")
@RequiredArgsConstructor
public class PileController {

    private final PileService pileService;

    @GetMapping
    public ApiResult<PageResult<PileVO>> page(@RequestParam(required = false) String keyword,
                                              @RequestParam(required = false) String typeCode,
                                              @RequestParam(required = false) String status,
                                              @RequestParam(required = false) String pointCode,
                                              @RequestParam(defaultValue = "1") long page,
                                              @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(pileService.page(keyword, typeCode, status, pointCode, page, size));
    }

    @GetMapping("/{code}")
    public ApiResult<PileVO> detail(@PathVariable String code) {
        return ApiResult.ok(pileService.detail(code));
    }

    @PostMapping
    public ApiResult<PileVO> create(@RequestBody @Valid PileSaveReq req,
                                    @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(pileService.create(req, OperatorHeader.decode(operator)));
    }

    @PutMapping("/{code}")
    public ApiResult<PileVO> update(@PathVariable String code,
                                    @RequestBody @Valid PileSaveReq req,
                                    @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(pileService.update(code, req, OperatorHeader.decode(operator)));
    }

    /** 状态流转：空闲（上线）/ 停用（下线）/ 故障（人工标记） */
    @PutMapping("/{code}/state")
    public ApiResult<Pile> changeState(@PathVariable String code, @RequestBody Map<String, String> body) {
        return ApiResult.ok(pileService.changeState(code, body.get("state"), body.get("remark")));
    }

    @DeleteMapping("/{code}")
    public ApiResult<Void> delete(@PathVariable String code) {
        pileService.delete(code);
        return ApiResult.ok();
    }

    /** 批量删除充电桩：充电中或仍占用机器人的逐条失败，其余照常删除 */
    @PostMapping("/batch-delete")
    public ApiResult<BatchDeleteReq.Result> batchDelete(@RequestBody @Valid BatchDeleteReq req) {
        return ApiResult.ok(BatchDeleteRunner.run(req.getCodes(), pileService::delete));
    }
}
