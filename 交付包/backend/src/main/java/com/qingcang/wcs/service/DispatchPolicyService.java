package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.dto.DispatchPolicySaveReq;
import com.qingcang.wcs.dto.DispatchPolicyVO;
import com.qingcang.wcs.entity.DispatchPolicy;
import com.qingcang.wcs.entity.JobLog;
import com.qingcang.wcs.mapper.DispatchPolicyMapper;
import com.qingcang.wcs.mapper.JobLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 调度策略设置（P10）。
 * 参数元数据（分组、控件、默认值、说明）固定在前端，后端只按「参数键 → 参数值」存储；
 * 未落库的参数表示仍取系统基线值，「恢复基线值」即删除本仓全部自定义值。
 */
@Service
@RequiredArgsConstructor
public class DispatchPolicyService {

    private final DispatchPolicyMapper policyMapper;
    private final JobLogMapper jobLogMapper;

    private static final String DEFAULT_WH = "WH-01";

    /** 电量类参数：取值必须是 0~100 的整数 */
    private static final java.util.Set<String> SOC_KEYS = java.util.Set.of("low_battery_soc", "charge_done_soc");

    public DispatchPolicyVO get(String whCode) {
        String wh = StringUtils.hasText(whCode) ? whCode : DEFAULT_WH;
        List<DispatchPolicy> rows = policyMapper.selectList(new LambdaQueryWrapper<DispatchPolicy>()
                .eq(DispatchPolicy::getWhCode, wh)
                .orderByAsc(DispatchPolicy::getId));
        Map<String, String> items = new LinkedHashMap<>();
        String by = null;
        LocalDateTime at = null;
        for (DispatchPolicy p : rows) {
            if (p.getItemValue() != null) {
                items.put(p.getItemKey(), p.getItemValue());
            }
            by = p.getUpdatedBy() == null ? by : p.getUpdatedBy();
            at = p.getUpdatedAt() == null ? at : p.getUpdatedAt();
        }
        DispatchPolicyVO vo = new DispatchPolicyVO();
        vo.setWhCode(wh);
        vo.setItems(items);
        vo.setUpdatedBy(by);
        vo.setUpdatedAt(at);
        return vo;
    }

    /** 读取单个参数值，未落库时返回默认值 */
    public String value(String key, String def) {
        DispatchPolicy p = policyMapper.selectOne(new LambdaQueryWrapper<DispatchPolicy>()
                .eq(DispatchPolicy::getWhCode, DEFAULT_WH)
                .eq(DispatchPolicy::getItemKey, key)
                .last("limit 1"));
        return p == null || p.getItemValue() == null ? def : p.getItemValue();
    }

    /** 写入单个参数值（不存在则新增，存在则更新） */
    @Transactional(rollbackFor = Exception.class)
    public void save(String key, String value, String operator) {
        DispatchPolicy p = policyMapper.selectOne(new LambdaQueryWrapper<DispatchPolicy>()
                .eq(DispatchPolicy::getWhCode, DEFAULT_WH)
                .eq(DispatchPolicy::getItemKey, key)
                .last("limit 1"));
        if (p == null) {
            DispatchPolicy np = new DispatchPolicy();
            np.setWhCode(DEFAULT_WH);
            np.setItemKey(key);
            np.setItemValue(value == null ? "" : value);
            np.setUpdatedBy(operator);
            policyMapper.insert(np);
        } else {
            policyMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<DispatchPolicy>()
                    .eq(DispatchPolicy::getId, p.getId())
                    .set(DispatchPolicy::getItemValue, value == null ? "" : value)
                    .set(DispatchPolicy::getUpdatedBy, operator)
                    .set(DispatchPolicy::getUpdatedAt, LocalDateTime.now()));
        }
    }

    /** 保存：全量覆盖本仓参数；pushOnly=true 时只下发上位机策略、不落库 */
    @Transactional(rollbackFor = Exception.class)
    public DispatchPolicyVO save(DispatchPolicySaveReq req, String operator) {
        String wh = StringUtils.hasText(req.getWhCode()) ? req.getWhCode() : DEFAULT_WH;
        Map<String, String> items = req.getItems() == null ? Map.of() : req.getItems();
        if (items.isEmpty() && !Boolean.TRUE.equals(req.getPushOnly())) {
            throw BizException.of(ErrCode.PARAM_INVALID, "没有需要保存的参数");
        }
        boolean pushOnly = Boolean.TRUE.equals(req.getPushOnly());

        // 电量类参数一律 0~100：这类值超界没有物理意义，且会让回充判定失真
        for (String socKey : SOC_KEYS) {
            String v = items.get(socKey);
            if (!StringUtils.hasText(v)) {
                continue;
            }
            int n;
            try {
                n = Integer.parseInt(v.trim());
            } catch (NumberFormatException e) {
                throw BizException.of(ErrCode.PARAM_INVALID, "参数 " + socKey + " 只能填 0~100 的正整数");
            }
            if (n < 0 || n > 100) {
                throw BizException.of(ErrCode.PARAM_INVALID, "参数 " + socKey + " 需在 0~100 之间");
            }
        }

        if (!pushOnly) {
            policyMapper.delete(new LambdaQueryWrapper<DispatchPolicy>().eq(DispatchPolicy::getWhCode, wh));
            items.forEach((k, v) -> {
                if (!StringUtils.hasText(k)) {
                    return;
                }
                DispatchPolicy p = new DispatchPolicy();
                p.setWhCode(wh);
                p.setItemKey(k);
                p.setItemValue(v == null ? "" : v);
                p.setUpdatedBy(operator);
                policyMapper.insert(p);
            });
        }

        JobLog log = new JobLog();
        log.setLogTime(LocalDateTime.now());
        log.setLogType("操作");
        log.setLevel("INFO");
        log.setContent((pushOnly ? "下发上位机策略参数 " : "保存调度策略参数 ") + items.size() + " 项（仓库 " + wh + "）"
                + (pushOnly ? "，WCS 侧参数未改动" : "，于下一个调度周期生效"));
        log.setSource("WCS");
        log.setOperator(operator);
        jobLogMapper.insert(log);

        return get(wh);
    }

    /** 恢复基线值：清空本仓自定义参数，全部回落到系统基线 */
    @Transactional(rollbackFor = Exception.class)
    public DispatchPolicyVO reset(String whCode, String operator) {
        String wh = StringUtils.hasText(whCode) ? whCode : DEFAULT_WH;
        Long n = policyMapper.selectCount(new LambdaQueryWrapper<DispatchPolicy>().eq(DispatchPolicy::getWhCode, wh));
        policyMapper.delete(new LambdaQueryWrapper<DispatchPolicy>().eq(DispatchPolicy::getWhCode, wh));

        JobLog log = new JobLog();
        log.setLogTime(LocalDateTime.now());
        log.setLogType("操作");
        log.setLevel("INFO");
        log.setContent("调度策略恢复基线值：清除 " + (n == null ? 0 : n) + " 项自定义参数（仓库 " + wh + "）");
        log.setSource("WCS");
        log.setOperator(operator);
        jobLogMapper.insert(log);

        return get(wh);
    }
}
