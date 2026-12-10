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
import com.qingcang.wcs.entity.Robot;
import com.qingcang.wcs.mapper.ChargeRuleMapper;
import com.qingcang.wcs.mapper.JobLogMapper;
import com.qingcang.wcs.mapper.RobotMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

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
    private final RobotMapper robotMapper;

    private static final String DEFAULT_WH = "WH-01";

    /** 自定义规则编码：字母 / 数字 / - / _，长度 2~32 */
    private static final Pattern RULE_CODE_PATTERN = Pattern.compile("[A-Za-z0-9_-]{2,32}");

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

    /** 新增（ruleCode 留空则自动生成 CHG-RUL-0xx，也可自定义）/ 编辑 */
    @Transactional(rollbackFor = Exception.class)
    public ChargeRuleVO save(String ruleCode, ChargeRuleSaveReq req, String operator) {
        String wh = StringUtils.hasText(req.getWhCode()) ? req.getWhCode() : DEFAULT_WH;
        Integer trigger = req.getTriggerSoc();
        Integer target = req.getTargetSoc();
        Integer minOrder = req.getMinOrderSoc();
        Integer idleSoc = req.getIdleChargeSoc();
        Integer idleMin = req.getIdleMinIdleMin();
        Integer forceSoc = req.getForceChargeSoc();
        Integer swapLow = req.getSwapLowSoc();
        Integer swapGap = req.getSwapGapSoc();

        checkSoc(trigger, "触发充电电量");
        checkSoc(target, "目标充电电量");
        checkSoc(minOrder, "最低接单电量");
        checkSoc(idleSoc, "闲时充电触发电量");
        checkSoc(forceSoc, "强制回充电量");
        checkSoc(swapLow, "紧急交换充电的当前电量阈值");
        checkSoc(swapGap, "紧急交换充电的电量差");
        checkPositive(idleMin, "闲时等待时长");
        checkPositive(req.getMaxChargeMin(), "充电时长上限");
        checkPositive(req.getRetryTimes(), "回充重试次数");
        checkPositive(req.getRetryIntervalSec(), "重试间隔");

        if (trigger != null && target != null && target <= trigger) {
            throw BizException.of(ErrCode.PARAM_INVALID, "目标电量需高于触发电量");
        }
        // 闲时充电：0 表示关闭，大于 0 时不能超过目标电量，否则「充到目标」永远触发不了补电
        if (idleSoc != null && idleSoc > 0 && target != null && idleSoc > target) {
            throw BizException.of(ErrCode.PARAM_INVALID, "闲时充电触发电量不能大于目标充电电量（" + target + "%）");
        }
        if (idleMin != null && idleMin < 0) {
            throw BizException.of(ErrCode.PARAM_INVALID, "闲时等待时长不能为负");
        }
        // 强制回充通常应早于正常触发线，否则强制与常规口径重合
        if (forceSoc != null && forceSoc > 0 && trigger != null && forceSoc > trigger) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "强制回充电量不应高于触发充电电量（" + trigger + "%），否则强制回充失去意义");
        }

        String code = StringUtils.hasText(ruleCode) ? ruleCode.trim()
                : StringUtils.hasText(req.getRuleCode()) ? req.getRuleCode().trim()
                : nextRuleCode(wh);
        // 规则编码允许自定义，但仍要限制字符与长度，避免出现空格 / 中文导致后续引用困难
        if (!RULE_CODE_PATTERN.matcher(code).matches()) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "规则编码「" + code + "」只能由字母、数字、- 和 _ 组成，长度 2~32");
        }

        ChargeRule exist = find(code);
        if (StringUtils.hasText(ruleCode) && exist == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "充电策略规则 " + ruleCode + " 不存在");
        }
        // 新增时自定义的编码若已存在，属于编码重复，不能静默覆盖已有规则
        if (!StringUtils.hasText(ruleCode) && exist != null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "规则编码 " + code + " 已存在，请换一个");
        }

        String model = StringUtils.hasText(req.getModelCode()) ? req.getModelCode() : "全部机型";
        String status = StringUtils.hasText(req.getStatus()) ? req.getStatus() : "启用";
        List<String> robots = normalizeRobotCodes(req.getRobotCodes());
        checkRobotScope(wh, model, robots);
        if ("启用".equals(status)) {
            checkEnabledConflict(wh, model, robots, code);
        }

        ChargeRule rule = exist == null ? new ChargeRule() : exist;
        rule.setWhCode(wh);
        rule.setRuleCode(code);
        rule.setRuleName(req.getRuleName().trim());
        rule.setModelCode(model);
        rule.setRobotCodes(robots.isEmpty() ? null : String.join(",", robots));
        rule.setTriggerSoc(trigger);
        rule.setTargetSoc(target);
        rule.setMinOrderSoc(minOrder);
        rule.setIdleChargeEnabled(yesNo(req.getIdleChargeEnabled(), "关闭"));
        rule.setIdleChargeSoc(idleSoc == null ? 60 : idleSoc);
        rule.setIdleMinIdleMin(idleMin == null ? 30 : idleMin);
        rule.setForceChargeSoc(forceSoc == null ? 20 : forceSoc);
        rule.setSwapLowSoc(swapLow == null ? 10 : swapLow);
        rule.setSwapGapSoc(swapGap == null ? 10 : swapGap);
        rule.setUnloadBeforeCharge(yesNo(req.getUnloadBeforeCharge(), "开启"));
        rule.setMaxChargeMin(req.getMaxChargeMin());
        rule.setRetryTimes(req.getRetryTimes() == null ? 3 : req.getRetryTimes());
        // 重试间隔按秒，未填默认 30s
        rule.setRetryIntervalSec(req.getRetryIntervalSec() == null ? 30 : req.getRetryIntervalSec());
        rule.setAllowOrderCharging(yesNo(req.getAllowOrderCharging(), "是"));
        rule.setPreemptRule(StringUtils.hasText(req.getPreemptRule()) ? req.getPreemptRule() : "不抢占");
        rule.setAfterFullAction(StringUtils.hasText(req.getAfterFullAction())
                ? req.getAfterFullAction() : "释放充电桩并归巢待命");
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
            checkEnabledConflict(rule.getWhCode(), rule.getModelCode(),
                    splitRobotCodes(rule.getRobotCodes()), ruleCode);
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

    private void checkSoc(Integer v, String label) {
        if (v != null && (v < 0 || v > 100)) {
            throw BizException.of(ErrCode.PARAM_INVALID, label + "需在 0~100 之间的正整数");
        }
    }

    /** 非百分比参数：只允许非负整数，出现负数直接拒绝（小数在此前的反序列化阶段已拦掉） */
    private void checkPositive(Integer v, String label) {
        if (v != null && v < 0) {
            throw BizException.of(ErrCode.PARAM_INVALID, label + "只能填正整数，不能为负");
        }
    }

    /** 开关型字段只接受「开启 / 关闭」，其余一律按默认值兜底 */
    private String yesNo(String v, String def) {
        if (!StringUtils.hasText(v)) {
            return def;
        }
        String t = v.trim();
        if ("开启".equals(t) || "关闭".equals(t)) {
            return t;
        }
        if ("是".equals(t)) return "开启";
        if ("否".equals(t)) return "关闭";
        return def;
    }

    /** 机器人编号去重、去空白；空集合表示适用机型下全部机器人 */
    private List<String> normalizeRobotCodes(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        return raw.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .distinct()
                .toList();
    }

    private List<String> splitRobotCodes(String csv) {
        if (!StringUtils.hasText(csv)) {
            return List.of();
        }
        return java.util.Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .toList();
    }

    /** 指定的机器人必须存在，且型号要与规则的适用机型一致，避免选出跨机型的车 */
    private void checkRobotScope(String wh, String model, List<String> robots) {
        if (robots.isEmpty()) {
            return;
        }
        List<Robot> found = robotMapper.selectList(new LambdaQueryWrapper<Robot>().in(Robot::getCode, robots));
        Set<String> exist = found.stream().map(Robot::getCode).collect(java.util.stream.Collectors.toSet());
        List<String> missing = robots.stream().filter(c -> !exist.contains(c)).toList();
        if (!missing.isEmpty()) {
            throw BizException.of(ErrCode.PARAM_INVALID, "机器人 " + String.join("、", missing) + " 不存在");
        }
        if (!"全部机型".equals(model)) {
            List<String> mismatch = found.stream()
                    .filter(r -> !model.equals(r.getModelCode()))
                    .map(Robot::getCode).toList();
            if (!mismatch.isEmpty()) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "机器人 " + String.join("、", mismatch) + " 不属于机型 " + model + "，请改选适用机型或调整机器人范围");
            }
        }
    }

    /**
     * 启用冲突：只校验「同一层级」的规则范围是否重叠。
     * <p>
     * 层级决定谁覆盖谁，跨层级不算冲突：
     * <ul>
     *   <li>0 级：全部机型且未指定机器人（最兜底）</li>
     *   <li>1 级：具体机型且未指定机器人（该机型兜底）</li>
     *   <li>2 级：指定了机器人（精确生效，可覆盖上面的兜底规则）</li>
     * </ul>
     * 同级之间范围重叠才拒绝，避免同一台机器人在同一层级上命中两条口径。
     */
    private void checkEnabledConflict(String wh, String model, List<String> robots, String selfCode) {
        int selfLevel = scopeLevel(model, robots);
        List<ChargeRule> enabled = ruleMapper.selectList(new LambdaQueryWrapper<ChargeRule>()
                .eq(ChargeRule::getWhCode, wh)
                .eq(ChargeRule::getStatus, "启用")
                .ne(ChargeRule::getRuleCode, selfCode));
        for (ChargeRule o : enabled) {
            List<String> otherRobots = splitRobotCodes(o.getRobotCodes());
            if (scopeLevel(o.getModelCode(), otherRobots) != selfLevel) {
                continue;
            }
            boolean conflict = switch (selfLevel) {
                case 0 -> true;
                case 1 -> model.equals(o.getModelCode());
                default -> robots.stream().anyMatch(otherRobots::contains);
            };
            if (conflict) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "规则 " + o.getRuleCode() + "（" + o.getRuleName()
                                + "）已对相同范围启用，请先停用后再切换");
            }
        }
    }

    /** 适用范围的层级：0 全部机型 / 1 指定机型 / 2 指定机器人 */
    private int scopeLevel(String model, List<String> robots) {
        if (robots != null && !robots.isEmpty()) {
            return 2;
        }
        return "全部机型".equals(model) ? 0 : 1;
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
        List<String> robots = splitRobotCodes(r.getRobotCodes());
        vo.setRobotCodes(robots);
        vo.setRobotSummary(robots.isEmpty() ? "全部机器人" : String.join("、", robots));
        vo.setTriggerSoc(r.getTriggerSoc());
        vo.setTargetSoc(r.getTargetSoc());
        vo.setMinOrderSoc(r.getMinOrderSoc());
        vo.setTriggerTarget((r.getTriggerSoc() == null ? "—" : "≤ " + r.getTriggerSoc() + "%")
                + " → " + (r.getTargetSoc() == null ? "—" : r.getTargetSoc() + "%"));

        vo.setIdleChargeEnabled(r.getIdleChargeEnabled());
        vo.setIdleChargeSoc(r.getIdleChargeSoc());
        vo.setIdleMinIdleMin(r.getIdleMinIdleMin());
        Integer idleSoc = r.getIdleChargeSoc();
        boolean idleOn = "开启".equals(r.getIdleChargeEnabled()) && idleSoc != null && idleSoc > 0;
        vo.setIdleSummary(idleOn
                ? "≤ " + idleSoc + "% 且空闲 ≥ " + (r.getIdleMinIdleMin() == null ? 30 : r.getIdleMinIdleMin()) + " min"
                : "已关闭");

        Integer forceSoc = r.getForceChargeSoc();
        vo.setForceChargeSoc(forceSoc);
        vo.setForceSummary(forceSoc == null || forceSoc <= 0 ? "未设置" : "≤ " + forceSoc + "% 强制回充");

        vo.setSwapLowSoc(r.getSwapLowSoc());
        vo.setSwapGapSoc(r.getSwapGapSoc());
        vo.setSwapSummary("< " + (r.getSwapLowSoc() == null ? 10 : r.getSwapLowSoc()) + "% 且对方高 "
                + (r.getSwapGapSoc() == null ? 10 : r.getSwapGapSoc()) + "% 时换车");

        vo.setUnloadBeforeCharge(r.getUnloadBeforeCharge());
        vo.setMaxChargeMin(r.getMaxChargeMin());
        vo.setRetryTimes(r.getRetryTimes());
        vo.setRetryIntervalSec(r.getRetryIntervalSec());
        vo.setRetrySummary((r.getRetryTimes() == null ? "—" : r.getRetryTimes() + " 次")
                + " / " + (r.getRetryIntervalSec() == null ? "—" : r.getRetryIntervalSec() + " s"));
        vo.setAllowOrderCharging(r.getAllowOrderCharging());
        vo.setPreemptRule(r.getPreemptRule());
        vo.setAfterFullAction(r.getAfterFullAction());
        vo.setActivePeriod(r.getActivePeriod());
        vo.setStatus(r.getStatus());
        vo.setRemark(r.getRemark());
        vo.setOperator(r.getOperator());
        vo.setCreatedAt(r.getCreatedAt());
        vo.setUpdatedAt(r.getUpdatedAt());
        return vo;
    }
}
