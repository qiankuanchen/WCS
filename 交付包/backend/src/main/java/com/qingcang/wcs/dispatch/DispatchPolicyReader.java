package com.qingcang.wcs.dispatch;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qingcang.wcs.entity.CarrierType;
import com.qingcang.wcs.entity.DispatchPolicy;
import com.qingcang.wcs.entity.RobotTarget;
import com.qingcang.wcs.entity.SelfSlot;
import com.qingcang.wcs.mapper.CarrierTypeMapper;
import com.qingcang.wcs.mapper.DispatchPolicyMapper;
import com.qingcang.wcs.mapper.RobotTargetMapper;
import com.qingcang.wcs.mapper.SelfSlotMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 调度策略参数读取：t_dispatch_policy 是 key-value 结构，未落库的键取调用方给的基线值。
 * 每次调度读一次并缓存于本轮，避免逐条查库。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DispatchPolicyReader {

    private final DispatchPolicyMapper policyMapper;
    private final SelfSlotMapper selfSlotMapper;
    private final RobotTargetMapper robotTargetMapper;
    private final CarrierTypeMapper carrierTypeMapper;

    /** 读取某仓库全部参数（key → value） */
    public Map<String, String> loadAll(String whCode) {
        Map<String, String> map = new HashMap<>();
        try {
            List<DispatchPolicy> rows = policyMapper.selectList(
                    new LambdaQueryWrapper<DispatchPolicy>().eq(DispatchPolicy::getWhCode, whCode));
            rows.forEach(r -> {
                if (r.getItemKey() != null) {
                    map.put(r.getItemKey(), r.getItemValue());
                }
            });
        } catch (Exception e) {
            log.warn("读取调度策略失败，使用基线值：{}", e.getMessage());
        }
        return map;
    }

    public boolean booleanOf(String key, boolean def) {
        String v = loadAll("WH-01").get(key);
        if (!StringUtils.hasText(v)) return def;
        return "true".equalsIgnoreCase(v.trim()) || "1".equals(v.trim()) || "是".equals(v.trim());
    }

    public int intOf(String key, int def) {
        String v = loadAll("WH-01").get(key);
        if (!StringUtils.hasText(v)) return def;
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /**
     * 该机器人的载货位格数（自身库按台配置）。
     * 单趟容量的直接依据是这台车实际有几个格位，所以按机器人编码取；
     * 没配自身库的车返回 0，由调用方按策略基线兜底。
     */
    public int slotCountOfRobot(String robotCode) {
        if (!StringUtils.hasText(robotCode)) return 0;
        try {
            Long n = selfSlotMapper.selectCount(new LambdaQueryWrapper<SelfSlot>()
                    .eq(SelfSlot::getRobotCode, robotCode));
            return n == null ? 0 : n.intValue();
        } catch (Exception e) {
            return 0;
        }
    }

    /** 该型号下任一机器人的格数（型号级兜底：取该型号已配置的最大格数） */
    public int slotCountOfModel(String modelCode) {
        if (!StringUtils.hasText(modelCode)) return 0;
        try {
            Long n = selfSlotMapper.selectCount(new LambdaQueryWrapper<SelfSlot>()
                    .eq(SelfSlot::getModelCode, modelCode));
            return n == null ? 0 : n.intValue();
        } catch (Exception e) {
            return 0;
        }
    }

    /** 常驻锁定的格位不参与自动分配（按机器人，锁定是单台车的实际约束） */
    public Set<String> lockedSlotCodes(String robotCode) {
        try {
            return selfSlotMapper.selectList(new LambdaQueryWrapper<SelfSlot>()
                            .eq(SelfSlot::getRobotCode, robotCode)
                            .eq(SelfSlot::getLockRule, "常驻锁定"))
                    .stream().map(SelfSlot::getSlotCode).collect(java.util.stream.Collectors.toSet());
        } catch (Exception e) {
            return Set.of();
        }
    }

    /**
     * 该机型可承接的承载单位集合（整箱 / 整托）。
     * <p>
     * 唯一来源是「机器人目标对象配置」：型号 × 载具类型（启用）⇒ 该型号能搬这类载具，
     * 而载具类型自身带承载单位（t_carrier_type.cargo_type）。
     * 没有启用配置的型号返回空集合——接不了任何任务，与页面提示一致。
     */
    public Set<String> cargoScopeOfModel(String modelCode) {
        if (!StringUtils.hasText(modelCode)) {
            return Set.of();
        }
        try {
            List<RobotTarget> targets = robotTargetMapper.selectList(new LambdaQueryWrapper<RobotTarget>()
                    .eq(RobotTarget::getModelCode, modelCode)
                    .eq(RobotTarget::getStatus, "启用"));
            if (targets.isEmpty()) {
                return Set.of();
            }
            List<String> typeCodes = targets.stream().map(RobotTarget::getCarrierTypeCode)
                    .filter(StringUtils::hasText).distinct().toList();
            if (typeCodes.isEmpty()) {
                return Set.of();
            }
            // ALL = 全部载具类型，直接覆盖整箱 + 整托，不再查载具类型表
            if (typeCodes.contains("ALL")) {
                return Set.of("整箱", "整托");
            }
            return carrierTypeMapper.selectList(new LambdaQueryWrapper<CarrierType>()
                            .in(CarrierType::getCode, typeCodes))
                    .stream().map(CarrierType::getCargoType)
                    .filter(StringUtils::hasText)
                    .collect(java.util.stream.Collectors.toSet());
        } catch (Exception e) {
            log.warn("读取机型承载能力失败，本机型按不可派处理：{}", e.getMessage());
            return Set.of();
        }
    }
}
