package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.BatchDeleteRunner;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.common.OperatorHeader;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.BatchDeleteReq;
import com.qingcang.wcs.dto.RobotSaveReq;
import com.qingcang.wcs.entity.Robot;
import com.qingcang.wcs.service.RobotService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 机器人台账接口：列表、详情、增删改、运行态切换、指令下发、急停。
 * 热重载探针注释（改此行后 mvn compile，devtools 会自动重启）。
 */
@RestController
@RequestMapping("/api/v1/robots")
@RequiredArgsConstructor
public class RobotController {

    private final RobotService robotService;

    @GetMapping
    public ApiResult<PageResult<Robot>> page(@RequestParam(required = false) String keyword,
                                             @RequestParam(required = false) String runState,
                                             @RequestParam(required = false) Boolean online,
                                             @RequestParam(required = false) String warehouseCode,
                                             @RequestParam(defaultValue = "1") long page,
                                             @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(robotService.page(keyword, runState, online, warehouseCode, page, size));
    }

    /** 任务派发选机：仅空闲机器人 */
    @GetMapping("/options")
    public ApiResult<List<Robot>> options() {
        return ApiResult.ok(robotService.options());
    }

    @GetMapping("/{code}")
    public ApiResult<Robot> detail(@PathVariable String code) {
        return ApiResult.ok(robotService.detail(code));
    }

    @PostMapping
    public ApiResult<Robot> create(@RequestBody @Valid RobotSaveReq req) {
        return ApiResult.ok(robotService.create(req));
    }

    @PutMapping("/{code}")
    public ApiResult<Robot> update(@PathVariable String code, @RequestBody @Valid RobotSaveReq req) {
        return ApiResult.ok(robotService.update(code, req));
    }

    @PatchMapping("/{code}/run-state")
    public ApiResult<Robot> changeRunState(@PathVariable String code, @RequestBody Map<String, String> body) {
        throw BizException.of(ErrCode.PARAM_INVALID,
                "运行态由机器人上报与任务派发驱动，不支持人工修改；上下线请调用 /robots/" + code + "/command");
    }

    /** 本体能力指令：急停 / 恢复 / 清错 / 重试 / 结束任务 / 上线 / 下线（中控地图机器人抽屉） */
    @PostMapping("/{code}/command")
    public ApiResult<Robot> command(@PathVariable String code,
                                    @RequestBody Map<String, String> body,
                                    @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(robotService.command(code, body.get("action"), OperatorHeader.decode(operator)));
    }

    /** 全场急停 / 全场恢复：body { action: 急停 | 恢复 }，逐台下发并返回成功 / 跳过明细 */
    @PostMapping("/estop-all")
    public ApiResult<Map<String, Object>> estopAll(@RequestBody Map<String, String> body,
                                                   @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(robotService.estopAll(body.get("action"), OperatorHeader.decode(operator)));
    }

    /** 全场急停状态：在线机全部急停锁定时 allStopped=true（中控地图一键急停按钮回显） */
    @GetMapping("/estop-state")
    public ApiResult<Map<String, Object>> estopState() {
        return ApiResult.ok(robotService.estopStatus());
    }

    @DeleteMapping("/{code}")
    public ApiResult<Void> delete(@PathVariable String code) {
        robotService.delete(code);
        return ApiResult.ok();
    }

    /** 批量删除机器人：作业中或仍有任务关联的逐条失败，其余照常删除 */
    @PostMapping("/batch-delete")
    public ApiResult<BatchDeleteReq.Result> batchDelete(@RequestBody @Valid BatchDeleteReq req) {
        return ApiResult.ok(BatchDeleteRunner.run(req.getCodes(), robotService::delete));
    }
}
