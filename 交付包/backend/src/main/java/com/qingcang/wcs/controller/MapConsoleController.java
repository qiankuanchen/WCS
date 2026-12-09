package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.OperatorHeader;
import com.qingcang.wcs.dto.MapConsoleDispatchReq;
import com.qingcang.wcs.dto.MapConsoleVO;
import com.qingcang.wcs.dto.MapLayoutSaveReq;
import com.qingcang.wcs.service.MapConsoleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 中控地图（原型 P14）：整版布局读取、编辑态保存、点位禁用开关。
 */
@RestController
@RequestMapping("/api/v1/map-console")
@RequiredArgsConstructor
public class MapConsoleController {

    private final MapConsoleService mapConsoleService;

    @GetMapping
    public ApiResult<MapConsoleVO> overview(@RequestParam(required = false) Long versionId,
                                            @RequestParam(required = false) String warehouseCode) {
        return ApiResult.ok(mapConsoleService.overview(versionId, warehouseCode));
    }

    @PutMapping("/layout")
    public ApiResult<MapConsoleVO> saveLayout(@RequestBody @Valid MapLayoutSaveReq req,
                                              @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(mapConsoleService.saveLayout(req, OperatorHeader.decode(operator)));
    }

    @PostMapping("/points/{code}/toggle")
    public ApiResult<MapConsoleVO.Point> togglePoint(@PathVariable String code,
                                                     @RequestParam boolean disabled,
                                                     @RequestParam(required = false) Long versionId) {
        return ApiResult.ok(mapConsoleService.togglePoint(code, disabled, versionId));
    }

    /** 充电桩点位在线 / 离线：与充电桩基础数据的 status 联动 */
    @PostMapping("/piles/{code}/online")
    public ApiResult<MapConsoleVO.Point> setPileOnline(@PathVariable String code,
                                                       @RequestParam boolean online,
                                                       @RequestParam(required = false) Long versionId,
                                                       @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(mapConsoleService.setPileOnline(code, online, versionId,
                OperatorHeader.decode(operator)));
    }

    /** 机器人抽屉「手动调度」：点位下发 / 充电下发 */
    @PostMapping("/robots/{code}/dispatch")
    public ApiResult<Map<String, Object>> dispatchRobot(@PathVariable String code,
                                                        @RequestBody MapConsoleDispatchReq req,
                                                        @RequestParam(required = false) Long versionId,
                                                        @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(mapConsoleService.dispatch(code, req, versionId, OperatorHeader.decode(operator)));
    }

    @GetMapping("/zone-code")
    public ApiResult<String> zoneCode(@RequestParam String zoneType) {
        return ApiResult.ok(mapConsoleService.nextZoneCode(zoneType));
    }

    /** 地图比例：1 米 = 多少画布像素，线边长度据此换算为实际米数 */
    @PutMapping("/scale")
    public ApiResult<java.math.BigDecimal> updateScale(@RequestParam(required = false) Long versionId,
                                                       @RequestParam java.math.BigDecimal pxPerMeter) {
        return ApiResult.ok(mapConsoleService.updateScale(versionId, pxPerMeter));
    }

    /**
     * 路径规划：按线边有向通行能力求最短路，并回传每段的执行车头朝向。
     * 用于联调核对「A→B 能不能走、B→A 是否要单独建反向线边」。
     */
    @GetMapping("/route")
    public ApiResult<Map<String, Object>> route(@RequestParam String from,
                                                @RequestParam String to,
                                                @RequestParam(required = false) Long versionId) {
        return ApiResult.ok(mapConsoleService.route(from, to, versionId));
    }
}
