package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.OperatorHeader;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.StockSnapshotConfig;
import com.qingcang.wcs.entity.StockSnapshot;
import com.qingcang.wcs.service.StockSnapshotService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * 库存快照记录（日志管理 → 库存快照记录）：
 * 每天定时生成一份 xlsx，支持配置生成时间、回下载与删除。
 */
@RestController
@RequestMapping("/api/v1/stock-snapshots")
@RequiredArgsConstructor
public class StockSnapshotController {

    private final StockSnapshotService snapshotService;

    @GetMapping
    public ApiResult<PageResult<StockSnapshot>> page(@RequestParam(required = false) String start,
                                                     @RequestParam(required = false) String end,
                                                     @RequestParam(defaultValue = "1") long page,
                                                     @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(snapshotService.page(start, end, page, size));
    }

    /** 下载快照 xlsx */
    @GetMapping("/{id}/download")
    public ResponseEntity<byte[]> download(@PathVariable Long id) {
        StockSnapshot s = snapshotService.download(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + java.net.URLEncoder.encode(s.getFileName(),
                                java.nio.charset.StandardCharsets.UTF_8) + "\"")
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(s.getFileContent());
    }

    /** 立即生成一份快照（手动触发，同一天覆盖） */
    @PostMapping("/generate")
    public ApiResult<StockSnapshot> generate(@RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        StockSnapshot s = snapshotService.generateNow(OperatorHeader.decode(operator));
        // 返回体不带文件内容，避免响应体过大
        s.setFileContent(null);
        return ApiResult.ok(s);
    }

    @DeleteMapping("/{id}")
    public ApiResult<Void> delete(@PathVariable Long id) {
        snapshotService.delete(id);
        return ApiResult.ok();
    }

    /** 快照定时配置 */
    @GetMapping("/config")
    public ApiResult<StockSnapshotConfig> getConfig() {
        return ApiResult.ok(snapshotService.getConfig());
    }

    @PutMapping("/config")
    public ApiResult<StockSnapshotConfig> saveConfig(@RequestBody StockSnapshotConfig cfg,
                                                     @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(snapshotService.saveConfig(cfg, OperatorHeader.decode(operator)));
    }
}
