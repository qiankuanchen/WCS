package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.MapPointSaveReq;
import com.qingcang.wcs.dto.MapPointVO;
import com.qingcang.wcs.service.MapPointService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 地图点位台账（管理视角）。
 * 注意：可绑定点位搜索沿用 PointBindController 的 GET /api/v1/map-points，
 * 此处分页全量清单用 /map-points/all，避免同路径冲突。
 */
@RestController
@RequestMapping("/api/v1/map-points")
@RequiredArgsConstructor
public class MapPointController {

    private final MapPointService mapPointService;

    @GetMapping("/all")
    public ApiResult<PageResult<MapPointVO>> page(@RequestParam(required = false) String warehouseCode,
                                                  @RequestParam(required = false) Long versionId,
                                                  @RequestParam(required = false) String pointType,
                                                  @RequestParam(required = false) String state,
                                                  @RequestParam(required = false) String keyword,
                                                  @RequestParam(defaultValue = "1") long page,
                                                  @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(mapPointService.page(warehouseCode, versionId, pointType, state, keyword, page, size));
    }

    @GetMapping("/{id}")
    public ApiResult<MapPointVO> detail(@PathVariable Long id) {
        return ApiResult.ok(mapPointService.detail(id));
    }

    @PostMapping
    public ApiResult<MapPointVO> create(@RequestBody @Valid MapPointSaveReq req) {
        return ApiResult.ok(mapPointService.create(req));
    }

    @PutMapping("/{id}")
    public ApiResult<MapPointVO> update(@PathVariable Long id, @RequestBody @Valid MapPointSaveReq req) {
        return ApiResult.ok(mapPointService.update(id, req));
    }

    @PatchMapping("/{id}/state")
    public ApiResult<MapPointVO> changeState(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return ApiResult.ok(mapPointService.changeState(id, body.get("state")));
    }

    @DeleteMapping("/{id}")
    public ApiResult<Void> delete(@PathVariable Long id) {
        mapPointService.delete(id);
        return ApiResult.ok();
    }
}
