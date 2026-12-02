package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.OperatorHeader;
import com.qingcang.wcs.dto.BatchBindReq;
import com.qingcang.wcs.dto.BatchBindResp;
import com.qingcang.wcs.dto.BatchUnbindReq;
import com.qingcang.wcs.dto.BindPointReq;
import com.qingcang.wcs.dto.ImportBindReq;
import com.qingcang.wcs.dto.MapPointBrief;
import com.qingcang.wcs.entity.Location;
import com.qingcang.wcs.entity.MapPoint;
import com.qingcang.wcs.service.PointBindService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class PointBindController {

    private final PointBindService pointBindService;

    /** 单个绑定 / 换绑 */
    @PutMapping("/locations/{code}/point")
    public ApiResult<Location> bind(@PathVariable String code,
                                    @RequestBody @Valid BindPointReq req,
                                    @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(pointBindService.bindOne(code, req.getPointCode(), OperatorHeader.decode(operator)));
    }

    /** 解绑 */
    @DeleteMapping("/locations/{code}/point")
    public ApiResult<Void> unbind(@PathVariable String code,
                                  @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        pointBindService.batchUnbind(List.of(code), OperatorHeader.decode(operator));
        return ApiResult.ok();
    }

    /** 批量绑定：多个库位绑同一点位 */
    @PostMapping("/locations/points:batch-bind")
    public ApiResult<BatchBindResp> batchBind(@RequestBody @Valid BatchBindReq req,
                                              @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(pointBindService.batchBind(req, OperatorHeader.decode(operator)));
    }

    /** 批量解绑 */
    @PostMapping("/locations/points:batch-unbind")
    public ApiResult<Integer> batchUnbind(@RequestBody @Valid BatchUnbindReq req,
                                          @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(pointBindService.batchUnbind(req.getLocCodes(), OperatorHeader.decode(operator)));
    }

    /** 表格导入绑定：库位编码 + 点位ID，逐行处理、不校验点位唯一性 */
    @PostMapping("/locations/points:import")
    public ApiResult<ImportBindReq.Result> importBind(@RequestBody @Valid ImportBindReq req,
                                                      @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(pointBindService.importBinds(req, OperatorHeader.decode(operator)));
    }

    /** 可绑定点位枚举（可搜索） */
    @GetMapping("/map-points")
    public ApiResult<List<MapPointBrief>> points(@RequestParam(required = false) String warehouseCode,
                                                 @RequestParam(required = false) String keyword) {
        List<MapPoint> list = pointBindService.searchBindable(warehouseCode, keyword);
        List<MapPointBrief> briefs = list.stream().map(p -> {
            MapPointBrief b = new MapPointBrief();
            b.setCode(p.getCode());
            b.setName(p.getName());
            b.setType(p.getPointType());
            b.setZone(p.getZone());
            b.setX(p.getX());
            b.setY(p.getY());
            b.setDisplayY(p.getDisplayY());
            return b;
        }).toList();
        return ApiResult.ok(briefs);
    }
}
