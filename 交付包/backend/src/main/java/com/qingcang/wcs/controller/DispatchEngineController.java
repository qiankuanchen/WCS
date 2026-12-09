package com.qingcang.wcs.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.OperatorHeader;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dispatch.DispatchEngine;
import com.qingcang.wcs.entity.DispatchPolicy;
import com.qingcang.wcs.entity.DispatchRun;
import com.qingcang.wcs.mapper.DispatchPolicyMapper;
import com.qingcang.wcs.mapper.DispatchRunMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

/**
 * 调度引擎运维接口：查看状态、手动触发一轮、开关自动派车、查看执行记录。
 */
@RestController
@RequestMapping("/api/v1/dispatch-engine")
@RequiredArgsConstructor
public class DispatchEngineController {

    private final DispatchEngine engine;
    private final DispatchRunMapper runMapper;
    private final DispatchPolicyMapper policyMapper;

    /** 引擎状态：是否开启、当前参数 */
    @GetMapping("/status")
    public ApiResult<Map<String, Object>> status() {
        Map<String, Object> m = new HashMap<>();
        m.put("enabled", engine.isEnabled());
        Map<String, String> params = new HashMap<>();
        policyMapper.selectList(new LambdaQueryWrapper<DispatchPolicy>().eq(DispatchPolicy::getWhCode, "WH-01"))
                .forEach(p -> params.put(p.getItemKey(), p.getItemValue()));
        m.put("params", params);
        Long total = runMapper.selectCount(null);
        m.put("runCount", total == null ? 0 : total);
        return ApiResult.ok(m);
    }

    /** 手动触发一轮（无视定时周期，仍受开关约束） */
    @PostMapping("/run")
    public ApiResult<DispatchRun> run(@RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(engine.runOnce("manual", OperatorHeader.decode(operator)));
    }

    /** 开 / 关自动派车（写策略表，重启后保持） */
    @PatchMapping("/toggle")
    public ApiResult<Map<String, Object>> toggle(@RequestBody Map<String, Boolean> body,
                                                 @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        Boolean on = body.get("enabled");
        boolean value = Boolean.TRUE.equals(on);
        upsert("dispatch_engine_enabled", String.valueOf(value), OperatorHeader.decode(operator));
        Map<String, Object> m = new HashMap<>();
        m.put("enabled", engine.isEnabled());
        return ApiResult.ok(m);
    }

    /** 调整派车参数：maxTasksPerTrip / slotsPerTripFactor */
    @PatchMapping("/params")
    public ApiResult<Map<String, Object>> params(@RequestBody Map<String, String> body,
                                                 @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        String op = OperatorHeader.decode(operator);
        if (body.containsKey("maxTasksPerTrip")) {
            upsert("max_tasks_per_trip", body.get("maxTasksPerTrip"), op);
        }
        if (body.containsKey("slotsPerTripFactor")) {
            upsert("slots_per_trip_factor", body.get("slotsPerTripFactor"), op);
        }
        return status();
    }

    /** 执行记录分页 */
    @GetMapping("/runs")
    public ApiResult<PageResult<DispatchRun>> runs(@RequestParam(required = false) String status,
                                                   @RequestParam(defaultValue = "1") long page,
                                                   @RequestParam(defaultValue = "20") long size) {
        LambdaQueryWrapper<DispatchRun> w = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank()) {
            w.eq(DispatchRun::getStatus, status);
        }
        w.orderByDesc(DispatchRun::getId);
        Page<DispatchRun> p = runMapper.selectPage(new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 200)), w);
        PageResult<DispatchRun> r = new PageResult<>();
        r.setTotal(p.getTotal());
        r.setPage(p.getCurrent());
        r.setSize(p.getSize());
        r.setRecords(p.getRecords());
        return ApiResult.ok(r);
    }

    private void upsert(String key, String value, String operator) {
        DispatchPolicy exist = policyMapper.selectOne(new LambdaQueryWrapper<DispatchPolicy>()
                .eq(DispatchPolicy::getWhCode, "WH-01")
                .eq(DispatchPolicy::getItemKey, key)
                .last("limit 1"));
        if (exist == null) {
            DispatchPolicy p = new DispatchPolicy();
            p.setWhCode("WH-01");
            p.setItemKey(key);
            p.setItemValue(value);
            p.setUpdatedBy(operator);
            policyMapper.insert(p);
        } else {
            policyMapper.update(null, new LambdaUpdateWrapper<DispatchPolicy>()
                    .eq(DispatchPolicy::getId, exist.getId())
                    .set(DispatchPolicy::getItemValue, value)
                    .set(DispatchPolicy::getUpdatedBy, operator));
        }
    }
}
