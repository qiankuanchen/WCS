package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.OperatorHeader;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.AisleBindGenReq;
import com.qingcang.wcs.dto.BatchBindReq;
import com.qingcang.wcs.dto.BatchBindResp;
import com.qingcang.wcs.dto.BatchUnbindReq;
import com.qingcang.wcs.dto.BindPointReq;
import com.qingcang.wcs.dto.ImportBindReq;
import com.qingcang.wcs.dto.LocationBindVO;
import com.qingcang.wcs.dto.MapPointBrief;
import com.qingcang.wcs.entity.Location;
import com.qingcang.wcs.entity.MapPoint;
import com.qingcang.wcs.service.AisleBindGenService;
import com.qingcang.wcs.service.LocationBindListService;
import com.qingcang.wcs.service.PointBindService;
import com.qingcang.wcs.service.ShelfPointPathBindService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class PointBindController {

    private final PointBindService pointBindService;
    private final AisleBindGenService aisleBindGenService;
    private final ShelfPointPathBindService shelfPointPathBindService;
    private final LocationBindListService locationBindListService;

    /**
     * 绑定列表：一行 = 一个库位 + 一个作业点 + 一个作业面。
     * 左右两侧是不同库位，分两行返回，不合并成一条。
     */
    @GetMapping("/loc-point-binds")
    public ApiResult<PageResult<LocationBindVO>> bindList(@RequestParam(required = false) String keyword,
                                                          @RequestParam(required = false) String warehouseCode,
                                                          @RequestParam(required = false) String side,
                                                          @RequestParam(required = false) String aisleCode,
                                                          @RequestParam(required = false) String pointCode,
                                                          @RequestParam(required = false) String locType,
                                                          @RequestParam(defaultValue = "1") long page,
                                                          @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(locationBindListService.page(keyword, warehouseCode, side, aisleCode, pointCode, locType, page, size));
    }

    /**
     * 批量删除绑定：按库位编码批量解绑（清空作业点、作业面、巷道）。
     * 列表上勾选多行后一次删除，替代原先逐行解绑。
     */
    @PostMapping("/loc-point-binds:batch-delete")
    public ApiResult<Integer> batchDeleteBinds(@RequestBody @Valid BatchUnbindReq req,
                                               @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(pointBindService.batchUnbind(req.getLocCodes(), OperatorHeader.decode(operator)));
    }

    /** 按模板生成绑定：点位数量 = 库位列数，第 k 个点位服务左右第 k 列 */
    @PostMapping("/loc-point-binds:generate")
    public ApiResult<AisleBindGenReq.Result> generate(@RequestBody @Valid AisleBindGenReq req,
                                                      @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(aisleBindGenService.generate(req, OperatorHeader.decode(operator)));
    }

    /**
     * 模板导入：按库位类型分流。
     * <ul>
     *   <li>多层货架：按「巷道 + 起始点位 → 终点点位」的线边路径推列，点位链长度须等于货架列数</li>
     *   <li>地堆库位：按 点位ID + 左右库位编码 逐行绑定</li>
     * </ul>
     * 都不需要指定仓库，由编码自身归属推导。
     */
    @PostMapping("/loc-point-binds:import")
    public ApiResult<AisleBindGenReq.Result> importBinds(@RequestBody @Valid AisleBindGenReq req,
                                                         @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        String op = OperatorHeader.decode(operator);
        if ("地堆库位".equals(req.getLocType())) {
            return ApiResult.ok(aisleBindGenService.generateImport(req, op));
        }
        return ApiResult.ok(shelfPointPathBindService.generateImport(req, op));
    }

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

    /**
     * 全部可绑定点位编码（跨所有生效地图）。
     * 模板导入的前端预校验用：不传仓库，因此不受「先选仓库」限制。
     */
    @GetMapping("/map-points/codes")
    public ApiResult<java.util.Set<String>> allPointCodes() {
        return ApiResult.ok(pointBindService.allBindableCodes());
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
