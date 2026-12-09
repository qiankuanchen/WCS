package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.dto.RobotModelSaveReq;
import com.qingcang.wcs.dto.RobotModelVO;
import com.qingcang.wcs.dto.RobotTargetSaveReq;
import com.qingcang.wcs.dto.RobotTargetVO;
import com.qingcang.wcs.entity.CarrierType;
import com.qingcang.wcs.entity.PileType;
import com.qingcang.wcs.entity.Robot;
import com.qingcang.wcs.entity.RobotModel;
import com.qingcang.wcs.entity.RobotTarget;
import com.qingcang.wcs.mapper.CarrierTypeMapper;
import com.qingcang.wcs.mapper.PileTypeMapper;
import com.qingcang.wcs.mapper.RobotMapper;
import com.qingcang.wcs.mapper.RobotModelMapper;
import com.qingcang.wcs.mapper.RobotTargetMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 机器人型号 + 目标对象配置（原型 P12 / P27）。
 * 型号被机器人台账或目标对象引用时禁止删除；目标对象按 型号 × 载具类型 唯一。
 */
@Service
@RequiredArgsConstructor
public class RobotModelService {

    private final RobotModelMapper modelMapper;
    private final RobotTargetMapper targetMapper;
    private final RobotMapper robotMapper;
    private final PileTypeMapper pileTypeMapper;
    private final CarrierTypeMapper carrierTypeMapper;

    /** 目标对象特殊值：表示该型号可搬全部载具类型（虚拟枚举，不落载具类型表） */
    static final String ALL_CARRIER = "ALL";
    static final String ALL_CARRIER_NAME = "ALL（全部载具）";

    // ---------------- 机器人型号 ----------------

    public List<RobotModelVO> listModels(String keyword, String status, String chargeMode) {
        LambdaQueryWrapper<RobotModel> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            w.and(q -> q.like(RobotModel::getCode, kw).or().like(RobotModel::getName, kw));
        }
        if (StringUtils.hasText(status)) {
            w.eq(RobotModel::getStatus, status);
        }
        if (StringUtils.hasText(chargeMode)) {
            w.eq(RobotModel::getChargeMode, chargeMode);
        }
        // 列表统一按创建时间倒序
        List<RobotModel> list = modelMapper.selectList(w.orderByDesc(RobotModel::getCreatedAt)
                .orderByDesc(RobotModel::getCode));

        Map<String, Long> robotCounts = new HashMap<>();
        robotMapper.selectList(null).forEach(r ->
                robotCounts.merge(r.getModelCode(), 1L, Long::sum));
        Map<String, Long> targetCounts = new HashMap<>();
        targetMapper.selectList(null).forEach(t ->
                targetCounts.merge(t.getModelCode(), 1L, Long::sum));
        Map<String, String> pileNames = pileTypeMapper.selectList(null).stream()
                .collect(Collectors.toMap(PileType::getCode, PileType::getName, (a, b) -> a));
        Map<String, String> cargoScopes = buildCargoScopes();

        return list.stream().map(m -> toModelVO(m,
                pileNames.get(m.getFitPileModel()),
                robotCounts.getOrDefault(m.getCode(), 0L).intValue(),
                targetCounts.getOrDefault(m.getCode(), 0L).intValue(),
                cargoScopes.get(m.getCode()))).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public RobotModelVO createModel(RobotModelSaveReq req, String operator) {
        String code = req.getCode() == null ? null : req.getCode().trim();
        if (!StringUtils.hasText(code)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "型号编码不能为空");
        }
        if (modelMapper.selectById(code) != null) {
            throw BizException.of(ErrCode.ROBOT_MODEL_CODE_EXISTS, "机器人型号 " + code + " 已存在");
        }
        RobotModel m = new RobotModel();
        m.setCode(code);
        fillModel(m, req);
        m.setOperator(operator);
        modelMapper.insert(m);
        return toModelVO(m, pileName(m.getFitPileModel()), 0, 0, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public RobotModelVO updateModel(String code, RobotModelSaveReq req, String operator) {
        RobotModel m = getModel(code);
        // 用显式 set，保证清空可空字段（充电位、匹配桩型号、备注）能落库
        modelMapper.update(null, new LambdaUpdateWrapper<RobotModel>()
                .eq(RobotModel::getCode, code)
                .set(RobotModel::getName, req.getName().trim())
                .set(RobotModel::getWheelType, req.getWheelType())
                .set(RobotModel::getSizeMm, req.getSizeMm())
                .set(RobotModel::getChassisRotateMm, req.getChassisRotateMm())
                .set(RobotModel::getTopIdleMm, req.getTopIdleMm())
                .set(RobotModel::getTopWorkMm, req.getTopWorkMm())
                .set(RobotModel::getRatedLoadKg, req.getRatedLoadKg())
                .set(RobotModel::getSpeedMps, req.getSpeedMps())
                .set(RobotModel::getAccelMps2, req.getAccelMps2() == null
                        ? new java.math.BigDecimal("0.50") : req.getAccelMps2())
                .set(RobotModel::getDecelMps2, req.getDecelMps2() == null
                        ? new java.math.BigDecimal("0.50") : req.getDecelMps2())
                .set(RobotModel::getChargeMode, req.getChargeMode())
                .set(RobotModel::getChargePosition, req.getChargePosition())
                .set(RobotModel::getFitPileModel, req.getFitPileModel())
                .set(RobotModel::getAutoDispatch, StringUtils.hasText(req.getAutoDispatch()) ? req.getAutoDispatch() : "是")
                .set(RobotModel::getRemark, req.getRemark())
                .set(StringUtils.hasText(req.getStatus()), RobotModel::getStatus, req.getStatus())
                .set(RobotModel::getOperator, operator));
        RobotModel now = getModel(code);
        long robots = robotMapper.selectCount(new LambdaQueryWrapper<Robot>().eq(Robot::getModelCode, code));
        long targets = targetMapper.selectCount(new LambdaQueryWrapper<RobotTarget>().eq(RobotTarget::getModelCode, code));
        return toModelVO(now, pileName(now.getFitPileModel()), (int) robots, (int) targets,
                cargoScopeOf(code));
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteModel(String code) {
        getModel(code);
        Long refs = robotMapper.selectCount(new LambdaQueryWrapper<Robot>().eq(Robot::getModelCode, code));
        if (refs != null && refs > 0) {
            throw BizException.of(ErrCode.ROBOT_MODEL_IN_USE,
                    "机器人型号 " + code + " 已被 " + refs + " 台机器人使用，禁止删除");
        }
        Long targets = targetMapper.selectCount(new LambdaQueryWrapper<RobotTarget>().eq(RobotTarget::getModelCode, code));
        if (targets != null && targets > 0) {
            throw BizException.of(ErrCode.ROBOT_MODEL_IN_USE,
                    "机器人型号 " + code + " 仍有 " + targets + " 条目标对象配置，请先删除配置");
        }
        modelMapper.deleteById(code);
    }

    // ---------------- 目标对象配置 ----------------

    public List<RobotTargetVO> listTargets(String modelCode, String carrierTypeCode, String status) {
        LambdaQueryWrapper<RobotTarget> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(modelCode)) {
            w.eq(RobotTarget::getModelCode, modelCode);
        }
        if (StringUtils.hasText(carrierTypeCode)) {
            w.eq(RobotTarget::getCarrierTypeCode, carrierTypeCode);
        }
        if (StringUtils.hasText(status)) {
            w.eq(RobotTarget::getStatus, status);
        }
        // 列表统一按创建时间倒序
        List<RobotTarget> list = targetMapper.selectList(w.orderByDesc(RobotTarget::getCreatedAt)
                .orderByDesc(RobotTarget::getModelCode));

        Map<String, RobotModel> models = modelMapper.selectList(null).stream()
                .collect(Collectors.toMap(RobotModel::getCode, Function.identity(), (a, b) -> a));
        Map<String, String> carrierNames = carrierTypeMapper.selectList(null).stream()
                .collect(Collectors.toMap(CarrierType::getCode, CarrierType::getName, (a, b) -> a));
        Map<String, String> carrierCargo = carrierTypeMapper.selectList(null).stream()
                .filter(c -> c.getCargoType() != null)
                .collect(Collectors.toMap(CarrierType::getCode, CarrierType::getCargoType, (a, b) -> a));

        return list.stream().map(t -> {
            RobotTargetVO vo = new RobotTargetVO();
            RobotModel m = models.get(t.getModelCode());
            vo.setId(t.getId());
            vo.setModelCode(t.getModelCode());
            vo.setModelName(m == null ? null : m.getName());
            vo.setCarrierTypeCode(t.getCarrierTypeCode());
            vo.setCarrierTypeName(ALL_CARRIER.equals(t.getCarrierTypeCode())
                    ? ALL_CARRIER_NAME
                    : carrierNames.get(t.getCarrierTypeCode()));
            // ALL 覆盖全部承载单位
            vo.setCargoType(ALL_CARRIER.equals(t.getCarrierTypeCode())
                    ? "整箱,整托"
                    : carrierCargo.get(t.getCarrierTypeCode()));
            vo.setRatedLoadKg(m == null ? null : m.getRatedLoadKg());
            vo.setStatus(t.getStatus());
            vo.setRemark(t.getRemark());
            vo.setOperator(t.getOperator());
            vo.setUpdatedAt(t.getUpdatedAt() == null ? LocalDateTime.now() : t.getUpdatedAt());
            return vo;
        }).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public RobotTargetVO createTarget(RobotTargetSaveReq req, String operator) {
        RobotModel model = getModel(req.getModelCode());
        // ALL = 全部载具类型，虚拟枚举不需要在 t_carrier_type 里存在
        boolean all = ALL_CARRIER.equals(req.getCarrierTypeCode());
        CarrierType type = all ? null : carrierTypeMapper.selectById(req.getCarrierTypeCode());
        if (!all && type == null) {
            throw BizException.of(ErrCode.CARRIER_TYPE_NOT_FOUND, "载具类型 " + req.getCarrierTypeCode() + " 不存在");
        }
        Long dup = targetMapper.selectCount(new LambdaQueryWrapper<RobotTarget>()
                .eq(RobotTarget::getModelCode, req.getModelCode())
                .eq(RobotTarget::getCarrierTypeCode, req.getCarrierTypeCode()));
        if (dup != null && dup > 0) {
            throw BizException.of(ErrCode.ROBOT_TARGET_EXISTS,
                    "型号 " + req.getModelCode() + " 已配置载具类型 " + req.getCarrierTypeCode());
        }
        RobotTarget t = new RobotTarget();
        t.setModelCode(model.getCode());
        t.setCarrierTypeCode(all ? ALL_CARRIER : type.getCode());
        t.setStatus(StringUtils.hasText(req.getStatus()) ? req.getStatus() : "启用");
        t.setRemark(req.getRemark());
        t.setOperator(operator);
        targetMapper.insert(t);
        return listTargets(model.getCode(), t.getCarrierTypeCode(), null).stream().findFirst()
                .orElseThrow(() -> BizException.of(ErrCode.ROBOT_TARGET_NOT_FOUND, "配置写入后回查失败"));
    }

    @Transactional(rollbackFor = Exception.class)
    public RobotTargetVO updateTarget(Long id, RobotTargetSaveReq req, String operator) {
        RobotTarget old = getTarget(id);
        RobotModel model = getModel(req.getModelCode());
        boolean all = ALL_CARRIER.equals(req.getCarrierTypeCode());
        CarrierType type = all ? null : carrierTypeMapper.selectById(req.getCarrierTypeCode());
        if (!all && type == null) {
            throw BizException.of(ErrCode.CARRIER_TYPE_NOT_FOUND, "载具类型 " + req.getCarrierTypeCode() + " 不存在");
        }
        Long dup = targetMapper.selectCount(new LambdaQueryWrapper<RobotTarget>()
                .eq(RobotTarget::getModelCode, req.getModelCode())
                .eq(RobotTarget::getCarrierTypeCode, req.getCarrierTypeCode())
                .ne(RobotTarget::getId, id));
        if (dup != null && dup > 0) {
            throw BizException.of(ErrCode.ROBOT_TARGET_EXISTS,
                    "型号 " + req.getModelCode() + " 已配置载具类型 " + req.getCarrierTypeCode());
        }
        targetMapper.update(null, new LambdaUpdateWrapper<RobotTarget>()
                .eq(RobotTarget::getId, old.getId())
                .set(RobotTarget::getModelCode, model.getCode())
                .set(RobotTarget::getCarrierTypeCode, all ? ALL_CARRIER : type.getCode())
                .set(RobotTarget::getRemark, req.getRemark())
                .set(StringUtils.hasText(req.getStatus()), RobotTarget::getStatus, req.getStatus())
                .set(RobotTarget::getOperator, operator));
        return listTargets(model.getCode(), type.getCode(), null).stream().findFirst()
                .orElseThrow(() -> BizException.of(ErrCode.ROBOT_TARGET_NOT_FOUND, "配置更新后回查失败"));
    }

    @Transactional(rollbackFor = Exception.class)
    public void changeTargetStatus(Long id, String status, String operator) {
        if (!"启用".equals(status) && !"停用".equals(status)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "状态只能是 启用 / 停用");
        }
        RobotTarget t = getTarget(id);
        targetMapper.update(null, new LambdaUpdateWrapper<RobotTarget>()
                .eq(RobotTarget::getId, t.getId())
                .set(RobotTarget::getStatus, status)
                .set(RobotTarget::getOperator, operator));
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteTarget(Long id) {
        getTarget(id);
        targetMapper.deleteById(id);
    }

    // ---------------- 内部 ----------------

    private void fillModel(RobotModel m, RobotModelSaveReq req) {
        m.setName(req.getName().trim());
        m.setWheelType(req.getWheelType());
        m.setSizeMm(req.getSizeMm());
        m.setChassisRotateMm(req.getChassisRotateMm());
        m.setTopIdleMm(req.getTopIdleMm());
        m.setTopWorkMm(req.getTopWorkMm());
        m.setRatedLoadKg(req.getRatedLoadKg());
        m.setSpeedMps(req.getSpeedMps());
        // 加减速度默认 0.5：现场多数机型未单独标定，留空按 0.5 落库，避免出现空值
        m.setAccelMps2(req.getAccelMps2() == null ? new java.math.BigDecimal("0.50") : req.getAccelMps2());
        m.setDecelMps2(req.getDecelMps2() == null ? new java.math.BigDecimal("0.50") : req.getDecelMps2());
        m.setChargeMode(req.getChargeMode());
        m.setChargePosition(req.getChargePosition());
        m.setFitPileModel(req.getFitPileModel());
        m.setAutoDispatch(StringUtils.hasText(req.getAutoDispatch()) ? req.getAutoDispatch() : "是");
        m.setStatus(StringUtils.hasText(req.getStatus()) ? req.getStatus() : "启用");
        m.setRemark(req.getRemark());
    }

    private RobotModel getModel(String code) {
        RobotModel m = modelMapper.selectById(code);
        if (m == null) {
            throw BizException.of(ErrCode.ROBOT_MODEL_NOT_FOUND, "机器人型号 " + code + " 不存在");
        }
        return m;
    }

    private RobotTarget getTarget(Long id) {
        RobotTarget t = targetMapper.selectById(id);
        if (t == null) {
            throw BizException.of(ErrCode.ROBOT_TARGET_NOT_FOUND, "目标对象配置 " + id + " 不存在");
        }
        return t;
    }

    private String pileName(String code) {
        if (!StringUtils.hasText(code)) {
            return null;
        }
        PileType p = pileTypeMapper.selectById(code);
        return p == null ? null : p.getName();
    }

    private RobotModelVO toModelVO(RobotModel m, String pileName, int robotCount, int targetCount,
                                   String cargoScope) {
        RobotModelVO vo = new RobotModelVO();
        vo.setCode(m.getCode());
        vo.setName(m.getName());
        vo.setWheelType(m.getWheelType());
        vo.setSizeMm(m.getSizeMm());
        vo.setChassisRotateMm(m.getChassisRotateMm());
        vo.setTopIdleMm(m.getTopIdleMm());
        vo.setTopWorkMm(m.getTopWorkMm());
        vo.setRatedLoadKg(m.getRatedLoadKg());
        vo.setSpeedMps(m.getSpeedMps());
        vo.setAccelMps2(m.getAccelMps2());
        vo.setDecelMps2(m.getDecelMps2());
        vo.setCargoScope(cargoScope);
        vo.setChargeMode(m.getChargeMode());
        vo.setChargePosition(m.getChargePosition());
        vo.setFitPileModel(m.getFitPileModel());
        vo.setFitPileModelName(pileName);
        vo.setAutoDispatch(m.getAutoDispatch());
        vo.setRobotCount(robotCount);
        vo.setTargetCount(targetCount);
        vo.setStatus(m.getStatus());
        vo.setRemark(m.getRemark());
        vo.setOperator(m.getOperator());
        vo.setUpdatedAt(m.getUpdatedAt() == null ? LocalDateTime.now() : m.getUpdatedAt());
        return vo;
    }

    /**
     * 型号可承接的承载单位：由启用的目标对象配置 × 载具类型推导。
     * 没有启用配置的型号返回 null（表示接不了任何任务），与派车口径一致。
     */
    private String cargoScopeOf(String modelCode) {
        return buildCargoScopes().get(modelCode);
    }

    /** 一次性算出所有型号 → 承载单位（整箱 / 整托 / 整箱,整托），避免逐行查库 */
    private Map<String, String> buildCargoScopes() {
        Map<String, String> typeCargo = carrierTypeMapper.selectList(null).stream()
                .filter(t -> t.getCargoType() != null)
                .collect(Collectors.toMap(CarrierType::getCode, CarrierType::getCargoType, (a, b) -> a));
        Map<String, java.util.LinkedHashSet<String>> acc = new HashMap<>();
        for (RobotTarget t : targetMapper.selectList(new LambdaQueryWrapper<RobotTarget>()
                .eq(RobotTarget::getStatus, "启用"))) {
            // ALL 覆盖全部承载单位
            if (ALL_CARRIER.equals(t.getCarrierTypeCode())) {
                acc.computeIfAbsent(t.getModelCode(), k -> new java.util.LinkedHashSet<>())
                        .addAll(List.of("整箱", "整托"));
                continue;
            }
            String cargo = typeCargo.get(t.getCarrierTypeCode());
            if (cargo != null) {
                acc.computeIfAbsent(t.getModelCode(), k -> new java.util.LinkedHashSet<>()).add(cargo);
            }
        }
        Map<String, String> result = new HashMap<>();
        acc.forEach((model, set) -> {
            // 固定顺序：整箱在前，整托在后，便于页面稳定展示
            List<String> ordered = new java.util.ArrayList<>();
            if (set.contains("整箱")) ordered.add("整箱");
            if (set.contains("整托")) ordered.add("整托");
            result.put(model, String.join(",", ordered));
        });
        return result;
    }
}
