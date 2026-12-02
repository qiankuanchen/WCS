package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.ChargeRuleSaveReq;
import com.qingcang.wcs.dto.ChargeRuleVO;
import com.qingcang.wcs.entity.ChargeRule;
import com.qingcang.wcs.entity.JobLog;
import com.qingcang.wcs.mapper.ChargeRuleMapper;
import com.qingcang.wcs.mapper.JobLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 智能充电配置（P13）：按机型维护充电触发、选桩、排队与接单口径。
 * 一条规则只对一个机型生效，同机型的多条规则按「编码升序」先命中先生效；
 * 「全部机型」为兜底规则，机型专属规则优先于兜底规则。
 */
@Service
@RequiredArgsConstructor
public class ChargeRuleService {

    private final ChargeRuleMapper ruleMapper;
    private final JobLogMapper jobLogMapper;

    private static final String DEFAULT_WH = "WH-01";

    public PageResult<ChargeRuleVO> page(String keyword, String modelCode, String preemptRule, String status,
                                         String whCode, long page, long size) {
        long current = Math.max(page, 1);
        long pageSize = Math.min(Math.max(size, 1), 200);
        LambdaQueryWrapper<ChargeRule> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(whCode)) {
            w.eq(ChargeRule::getWhCode, whCode);
        }
        if (StringUtils.hasText(keyword)) {
            String k = keyword.trim();
            w.and(q -> q.like(ChargeRule::getRuleCode, k).or().like(ChargeRule::getRuleName, k));
        }
        if (StringUtils.hasText(modelCode)) {
            w.eq(ChargeRule::getModelCode, modelCode);
        }
        if (StringUtils.hasText(preemptRule)) {
            w.eq(ChargeRule::getPreemptRule, preemptRule);
        }
        if (StringUtils.hasText(status)) {
            w.eq(ChargeRule::getStatus, status);
        }
        // 列表统一按创建时间倒序，新维护的充电策略排在最前
        w.orderByDesc(ChargeRule::getCreatedAt).orderByDesc(ChargeRule::getRuleCode);

        Page<ChargeRule> p = ruleMapper.selectPage(new Page<>(current, pageSize), w);
        PageResult<ChargeRuleVO> r = new PageResult<>();
        r.setTotal(p.getTotal());
        r.setPage(p.getCurrent());
        r.setSize(p.getSize());
        r.setRecords(p.getRecords().stream().map(this::toVO).toList());
        return r;
    }

    public ChargeRuleVO detail(String ruleCode) {
        ChargeRule rule = find(ruleCode);
        if (rule == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "充电策略规则 " + ruleCode + " 不存在");
        }
        return toVO(rule);
    }

    /** 新增（ruleCode 为空时自动生成 CHG-RUL-0xx）/ 编辑 */
    @Transactional(rollbackFor = Exception.class)
    public ChargeRuleVO save(String ruleCode, ChargeRuleSaveReq req, String operator) {
        String wh = StringUtils.hasText(req.getWhCode()) ? req.getWhCode() : DEFAULT_WH;
        Integer trigger = req.getTriggerSoc();
        Integer target = req.getTargetSoc();
        Integer minOrder = req.getMinOrderSoc();
        if (trigger != null && (trigger < 0 || trigger > 100)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "触发充电电量需在 0~100 之间");
        }
        if (target != null && (target < 0 || target > 100)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "目标充电电量需在 0~100 之间");
        }
        if (trigger != null && target != null && target <= trigger) {
            throw BizException.of(ErrCode.PARAM_INVALID, "目标电量需高于触发电量");
        }
        if (minOrder != null && (minOrder < 0 || minOrder > 100)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "最低接单电量需在 0~100 之间");
        }

        String code = StringUtils.hasText(ruleCode) ? ruleCode
                : StringUtils.hasText(req.getRuleCode()) ? req.getRuleCode().trim()
                : nextRuleCode(wh);

        ChargeRule exist = find(code);
        if (exist == null && StringUtils.hasText(ruleCode)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "充电策略规则 " + ruleCode + " 不存在");
        }
        // 同仓库内一个机型只允许一条启用规则，避免同一台机器人命中两条口径
        String model = StringUtils.hasText(req.getModelCode()) ? req.getModelCode() : "全部机型";
        String status = StringUtils.hasText(req.getStatus()) ? req.getStatus() : "启用";
        if ("启用".equals(status)) {
            ChargeRule dup = ruleMapper.selectOne(new LambdaQueryWrapper<ChargeRule>()
                    .eq(ChargeRule::getWhCode, wh)
                    .eq(ChargeRule::getModelCode, model)
                    .eq(ChargeRule::getStatus, "启用")
                    .ne(exist != null, ChargeRule::getRuleCode, code)
                    .last("limit 1"));
            if (dup != null) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "机型 " + model + " 已有启用中的规则 " + dup.getRuleCode() + "，请先停用后再切换");
            }
        }

        ChargeRule rule = exist == null ? new ChargeRule() : exist;
        rule.setWhCode(wh);
        rule.setRuleCode(code);
        rule.setRuleName(req.getRuleName().trim());
        rule.setModelCode(model);
        rule.setTriggerSoc(trigger);
        rule.setTargetSoc(target);
        rule.setMinOrderSoc(minOrder);
        rule.setPileModelScope(StringUtils.hasText(req.getPileModelScope()) ? req.getPileModelScope() : "不限型号");
        rule.setPileSelect(StringUtils.hasText(req.getPileSelect()) ? req.getPileSelect() : "就近空闲桩");
        rule.setMaxChargeMin(req.getMaxChargeMin());
        rule.setRetryTimes(req.getRetryTimes());
        rule.setRetryIntervalMin(req.getRetryIntervalMin());
        rule.setAllowOrderCharging(StringUtils.hasText(req.getAllowOrderCharging()) ? req.getAllowOrderCharging() : "否");
        rule.setPreemptRule(StringUtils.hasText(req.getPreemptRule()) ? req.getPreemptRule() : "不抢占");
        rule.setAfterFullAction(StringUtils.hasText(req.getAfterFullAction())
                ? req.getAfterFullAction() : "释放充电桩并归巢待命");
        rule.setForceCharge(StringUtils.hasText(req.getForceCharge()) ? req.getForceCharge() : "关闭");
        rule.setActivePeriod(StringUtils.hasText(req.getActivePeriod()) ? req.getActivePeriod() : "全天");
        rule.setStatus(status);
        rule.setRemark(req.getRemark());
        rule.setOperator(operator);

        if (exist == null) {
            ruleMapper.insert(rule);
        } else {
            ruleMapper.updateById(rule);
        }
        writeLog(exist == null ? "新增" : "编辑", code + " " + rule.getRuleName(), operator);
        return detail(code);
    }

    /** 启用 / 停用：停用不动其他规则，启用需保证同机型没有别的启用规则 */
    @Transactional(rollbackFor = Exception.class)
    public ChargeRuleVO toggle(String ruleCode, boolean enable, String operator) {
        ChargeRule rule = find(ruleCode);
        if (rule == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "充电策略规则 " + ruleCode + " 不存在");
        }
        String target = enable ? "启用" : "停用";
        if (enable) {
            ChargeRule dup = ruleMapper.selectOne(new LambdaQueryWrapper<ChargeRule>()
                    .eq(ChargeRule::getWhCode, rule.getWhCode())
                    .eq(ChargeRule::getModelCode, rule.getModelCode())
                    .eq(ChargeRule::getStatus, "启用")
                    .ne(ChargeRule::getRuleCode, ruleCode)
                    .last("limit 1"));
            if (dup != null) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "机型 " + rule.getModelCode() + " 已有启用中的规则 " + dup.getRuleCode() + "，请先停用");
            }
        }
        rule.setStatus(target);
        rule.setOperator(operator);
        ruleMapper.updateById(rule);
        writeLog(target, ruleCode + " " + rule.getRuleName(), operator);
        return toVO(rule);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(String ruleCode, String operator) {
        ChargeRule rule = find(ruleCode);
        if (rule == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "充电策略规则 " + ruleCode + " 不存在");
        }
        if ("启用".equals(rule.getStatus())) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "规则 " + ruleCode + " 启用中，请先停用再删除");
        }
        ruleMapper.deleteById(rule.getId());
        writeLog("删除", ruleCode + " " + rule.getRuleName(), operator);
    }

    private ChargeRule find(String ruleCode) {
        if (!StringUtils.hasText(ruleCode)) {
            return null;
        }
        List<ChargeRule> list = ruleMapper.selectList(new LambdaQueryWrapper<ChargeRule>()
                .eq(ChargeRule::getRuleCode, ruleCode)
                .orderByAsc(ChargeRule::getId));
        return list.isEmpty() ? null : list.get(0);
    }

    private String nextRuleCode(String wh) {
        Long max = ruleMapper.selectCount(new LambdaQueryWrapper<ChargeRule>().eq(ChargeRule::getWhCode, wh));
        long n = (max == null ? 0 : max) + 1;
        String code = String.format("CHG-RUL-%03d", n);
        while (find(code) != null) {
            n++;
            code = String.format("CHG-RUL-%03d", n);
        }
        return code;
    }

    private void writeLog(String act, String content, String operator) {
        JobLog log = new JobLog();
        log.setLogTime(LocalDateTime.now());
        log.setLogType("操作");
        log.setLevel("INFO");
        log.setContent("充电策略规则" + act + "：" + content);
        log.setSource("WCS");
        log.setOperator(operator);
        jobLogMapper.insert(log);
    }

    private ChargeRuleVO toVO(ChargeRule r) {
        ChargeRuleVO vo = new ChargeRuleVO();
        vo.setId(r.getId());
        vo.setWhCode(r.getWhCode());
        vo.setRuleCode(r.getRuleCode());
        vo.setRuleName(r.getRuleName());
        vo.setModelCode(r.getModelCode());
        vo.setTriggerSoc(r.getTriggerSoc());
        vo.setTargetSoc(r.getTargetSoc());
        vo.setMinOrderSoc(r.getMinOrderSoc());
        vo.setTriggerTarget((r.getTriggerSoc() == null ? "—" : "≤ " + r.getTriggerSoc() + "%")
                + " → " + (r.getTargetSoc() == null ? "—" : r.getTargetSoc() + "%"));
        vo.setPileModelScope(r.getPileModelScope());
        vo.setPileSelect(r.getPileSelect());
        vo.setPileSummary((r.getPileModelScope() == null ? "不限型号" : r.getPileModelScope())
                + " · " + (r.getPileSelect() == null ? "就近空闲桩" : r.getPileSelect()));
        vo.setMaxChargeMin(r.getMaxChargeMin());
        vo.setRetryTimes(r.getRetryTimes());
        vo.setRetryIntervalMin(r.getRetryIntervalMin());
        vo.setRetrySummary((r.getRetryTimes() == null ? "—" : r.getRetryTimes() + " 次")
                + " / " + (r.getRetryIntervalMin() == null ? "—" : r.getRetryIntervalMin() + " min"));
        vo.setAllowOrderCharging(r.getAllowOrderCharging());
        vo.setPreemptRule(r.getPreemptRule());
        vo.setAfterFullAction(r.getAfterFullAction());
        vo.setForceCharge(r.getForceCharge());
        vo.setActivePeriod(r.getActivePeriod());
        vo.setStatus(r.getStatus());
        vo.setRemark(r.getRemark());
        vo.setOperator(r.getOperator());
        vo.setCreatedAt(r.getCreatedAt());
        vo.setUpdatedAt(r.getUpdatedAt());
        return vo;
    }
}
