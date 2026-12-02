package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.BatchDeleteRunner;
import com.qingcang.wcs.dto.BatchDeleteReq;
import com.qingcang.wcs.dto.MapVersionSaveReq;
import com.qingcang.wcs.entity.MapVersion;
import com.qingcang.wcs.service.MapVersionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1/map-versions")
@RequiredArgsConstructor
public class MapVersionController {

    private final MapVersionService mapVersionService;

    @GetMapping
    public ApiResult<List<MapVersion>> list(@RequestParam(required = false) String warehouseCode,
                                            @RequestParam(required = false) String status) {
        return ApiResult.ok(mapVersionService.list(warehouseCode, status));
    }

    /** 导入弹窗只读展示：按现有最大版本 +1 */
    @GetMapping("/next-version-no")
    public ApiResult<String> nextVersionNo() {
        return ApiResult.ok(mapVersionService.nextVersionNo());
    }

    /** 导入地图文件：拖拽 / 选择本地文件，入库即「失效」 */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResult<MapVersion> upload(@RequestPart("file") MultipartFile file,
                                        @RequestParam String warehouseCode,
                                        @RequestParam(required = false) String scanDevice,
                                        @RequestParam(required = false) String floor,
                                        @RequestParam(required = false) Integer pointCount,
                                        @RequestParam(required = false) Integer lineCount) {
        return ApiResult.ok(mapVersionService.upload(file, warehouseCode, scanDevice, floor, pointCount, lineCount));
    }

    @PostMapping
    public ApiResult<MapVersion> create(@RequestBody @Valid MapVersionSaveReq req) {
        return ApiResult.ok(mapVersionService.create(req));
    }

    @PostMapping("/{id}:activate")
    public ApiResult<MapVersion> activate(@PathVariable Long id) {
        return ApiResult.ok(mapVersionService.activate(id));
    }

    @PostMapping("/{id}:deactivate")
    public ApiResult<MapVersion> deactivate(@PathVariable Long id) {
        return ApiResult.ok(mapVersionService.deactivate(id));
    }

    @DeleteMapping("/{id}")
    public ApiResult<Void> delete(@PathVariable Long id) {
        mapVersionService.delete(id);
        return ApiResult.ok();
    }

    /** 批量删除地图版本：生效版本或仍被引用的逐条失败 */
    @PostMapping("/batch-delete")
    public ApiResult<BatchDeleteReq.Result> batchDelete(@RequestBody @Valid BatchDeleteReq req) {
        return ApiResult.ok(BatchDeleteRunner.run(req.getCodes(),
                code -> mapVersionService.delete(Long.valueOf(code))));
    }
}
