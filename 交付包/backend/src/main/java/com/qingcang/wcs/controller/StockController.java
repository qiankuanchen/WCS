package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.OperatorHeader;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.StockAdjustReq;
import com.qingcang.wcs.dto.StockVO;
import com.qingcang.wcs.service.StockService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/stocks")
@RequiredArgsConstructor
public class StockController {

    private final StockService stockService;

    @GetMapping
    public ApiResult<PageResult<StockVO>> page(@RequestParam(required = false) String keyword,
                                               @RequestParam(required = false) String stockStatus,
                                               @RequestParam(required = false) String carrierType,
                                               @RequestParam(required = false) String zoneCode,
                                               @RequestParam(defaultValue = "1") long page,
                                               @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(stockService.page(keyword, stockStatus, carrierType, zoneCode, page, size));
    }

    /** 库存人工调整：盘盈 / 盘亏，调整后写作业日志 */
    @PostMapping("/adjust")
    public ApiResult<StockVO> adjust(@RequestBody @Valid StockAdjustReq req,
                                     @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(stockService.adjust(req, OperatorHeader.decode(operator)));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String keyword,
                                         @RequestParam(required = false) String stockStatus,
                                         @RequestParam(required = false) String carrierType,
                                         @RequestParam(required = false) String zoneCode) {
        String csv = stockService.exportCsv(keyword, stockStatus, carrierType, zoneCode);
        String filename = "stock-snapshot-" + LocalDate.now() + ".csv";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
                .body(csv.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}
