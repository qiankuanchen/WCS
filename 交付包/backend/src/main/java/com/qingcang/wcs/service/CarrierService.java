package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.CarrierBatchGenReq;
import com.qingcang.wcs.dto.CarrierSaveReq;
import com.qingcang.wcs.dto.CarrierTypeSaveReq;
import com.qingcang.wcs.dto.CarrierVO;
import com.qingcang.wcs.entity.Carrier;
import com.qingcang.wcs.entity.CarrierType;
import com.qingcang.wcs.entity.Location;
import com.qingcang.wcs.entity.Stock;
import com.qingcang.wcs.entity.Zone;
import com.qingcang.wcs.mapper.CarrierMapper;
import com.qingcang.wcs.mapper.CarrierTypeMapper;
import com.qingcang.wcs.mapper.LocationMapper;
import com.qingcang.wcs.mapper.StockMapper;
import com.qingcang.wcs.mapper.ZoneMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 载具域：载具类型（箱体规格底座）→ 载具台账。
 * 删除守卫：类型被载具引用禁止删；载具在车/在途或有库存禁止删。
 */
@Service
@RequiredArgsConstructor
public class CarrierService {

    private final CarrierTypeMapper typeMapper;
    private final CarrierMapper carrierMapper;
    private final ZoneMapper zoneMapper;
    private final LocationMapper locationMapper;
    private final StockMapper stockMapper;

    // ---------------- 载具类型 ----------------

    public List<CarrierType> listTypes(String keyword, String status) {
        LambdaQueryWrapper<CarrierType> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            w.and(q -> q.like(CarrierType::getCode, kw).or().like(CarrierType::getName, kw));
        }
        if (StringUtils.hasText(status)) {
            w.eq(CarrierType::getStatus, status);
        }
        // 列表统一按创建时间倒序
        return typeMapper.selectList(w.orderByDesc(CarrierType::getCreatedAt));
    }

    @Transactional(rollbackFor = Exception.class)
    public CarrierType createType(CarrierTypeSaveReq req, String operator) {
        String code = requireTypeCode(req.getCode());
        if (typeMapper.selectById(code) != null) {
            throw BizException.of(ErrCode.CARRIER_TYPE_CODE_EXISTS, "载具类型 " + code + " 已存在");
        }
        CarrierType t = new CarrierType();
        t.setCode(code);
        t.setName(req.getName().trim());
        t.setCargoType(StringUtils.hasText(req.getCargoType()) ? req.getCargoType() : "整箱");
        t.setSizeMm(req.getSizeMm());
        t.setRatedLoadKg(req.getRatedLoadKg());
        t.setStatus(StringUtils.hasText(req.getStatus()) ? req.getStatus() : "启用");
        t.setRemark(req.getRemark());
        t.setOperator(operator);
        typeMapper.insert(t);
        return t;
    }

    @Transactional(rollbackFor = Exception.class)
    public CarrierType updateType(String code, CarrierTypeSaveReq req, String operator) {
        getType(code);
        // 用显式 set，保证「清空备注 / 箱规」能落库
        typeMapper.update(null, new LambdaUpdateWrapper<CarrierType>()
                .eq(CarrierType::getCode, code)
                .set(CarrierType::getName, req.getName().trim())
                .set(StringUtils.hasText(req.getCargoType()), CarrierType::getCargoType, req.getCargoType())
                .set(CarrierType::getSizeMm, req.getSizeMm())
                .set(CarrierType::getRatedLoadKg, req.getRatedLoadKg())
                .set(CarrierType::getRemark, req.getRemark())
                .set(CarrierType::getOperator, operator)
                .set(StringUtils.hasText(req.getStatus()), CarrierType::getStatus, req.getStatus()));
        return getType(code);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteType(String code) {
        getType(code);
        Long refs = carrierMapper.selectCount(new LambdaQueryWrapper<Carrier>().eq(Carrier::getTypeCode, code));
        if (refs != null && refs > 0) {
            throw BizException.of(ErrCode.CARRIER_TYPE_IN_USE,
                    "载具类型 " + code + " 已被 " + refs + " 个载具引用，禁止删除");
        }
        typeMapper.deleteById(code);
    }

    // ---------------- 载具台账 ----------------

    public PageResult<CarrierVO> page(String keyword, String typeCode, String useStatus, String zoneCode,
                                      String enabled, long page, long size) {
        long current = Math.max(page, 1);
        long pageSize = Math.min(Math.max(size, 1), 200);

        LambdaQueryWrapper<Carrier> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            w.and(q -> q.like(Carrier::getCode, kw)
                    .or().like(Carrier::getName, kw)
                    .or().like(Carrier::getLocationCode, kw));
        }
        if (StringUtils.hasText(typeCode)) {
            w.eq(Carrier::getTypeCode, typeCode);
        }
        if (StringUtils.hasText(useStatus)) {
            w.eq(Carrier::getUseStatus, useStatus);
        }
        if (StringUtils.hasText(zoneCode)) {
            w.eq(Carrier::getZoneCode, zoneCode);
        }
        if (StringUtils.hasText(enabled)) {
            w.eq(Carrier::getEnabled, enabled);
        }
        // 列表统一按创建时间倒序，新维护的载具排在最前
        w.orderByDesc(Carrier::getCreatedAt).orderByDesc(Carrier::getCode);

        Page<Carrier> p = carrierMapper.selectPage(new Page<>(current, pageSize), w);

        Map<String, String> typeNames = names(
                p.getRecords().stream().map(Carrier::getTypeCode).distinct().toList(),
                codes -> typeMapper.selectList(new LambdaQueryWrapper<CarrierType>().in(CarrierType::getCode, codes)),
                CarrierType::getCode, CarrierType::getName);
        Map<String, String> zoneNames = names(
                p.getRecords().stream().map(Carrier::getZoneCode).filter(StringUtils::hasText).distinct().toList(),
                codes -> zoneMapper.selectList(new LambdaQueryWrapper<Zone>().in(Zone::getCode, codes)),
                Zone::getCode, Zone::getName);

        List<CarrierVO> vos = p.getRecords().stream()
                .map(c -> toVO(c, typeNames.get(c.getTypeCode()), zoneNames.get(c.getZoneCode())))
                .toList();
        PageResult<CarrierVO> r = new PageResult<>();
        r.setTotal(p.getTotal());
        r.setPage(p.getCurrent());
        r.setSize(p.getSize());
        r.setRecords(vos);
        return r;
    }

    public List<Carrier> options(String zoneCode) {
        LambdaQueryWrapper<Carrier> w = new LambdaQueryWrapper<Carrier>()
                .eq(Carrier::getEnabled, "启用");
        if (StringUtils.hasText(zoneCode)) {
            w.eq(Carrier::getZoneCode, zoneCode);
        }
        return carrierMapper.selectList(w.orderByAsc(Carrier::getCode));
    }

    @Transactional(rollbackFor = Exception.class)
    public CarrierVO create(CarrierSaveReq req, String operator) {
        CarrierType type = getType(req.getTypeCode());
        String code = StringUtils.hasText(req.getCode()) ? req.getCode().trim() : nextCode();
        if (carrierMapper.selectById(code) != null) {
            throw BizException.of(ErrCode.CARRIER_CODE_EXISTS, "载具编号 " + code + " 已存在");
        }
        Carrier c = new Carrier();
        c.setCode(code);
        c.setName(req.getName().trim());
        c.setTypeCode(type.getCode());
        // 外形尺寸 / 载重未填时继承类型，保证台账口径一致
        c.setSizeMm(StringUtils.hasText(req.getSizeMm()) ? req.getSizeMm() : type.getSizeMm());
        c.setRatedLoadKg(req.getRatedLoadKg() != null ? req.getRatedLoadKg() : type.getRatedLoadKg());
        c.setZoneCode(req.getZoneCode());
        // 使用状态由库存 / 搬运任务驱动，建档统一为空闲；当前库位不在此维护
        c.setUseStatus("空闲");
        c.setEnabled(StringUtils.hasText(req.getEnabled()) ? req.getEnabled() : "启用");
        c.setRemark(req.getRemark());
        c.setOperator(operator);
        carrierMapper.insert(c);
        return toVO(c, type.getName(), zoneName(c.getZoneCode()));
    }

    /**
     * 批量生成载具：编号 = 前缀（选填）+ 起始序号按位数补零，依次累计。
     * 例：前缀 CR-、起始 1、位数 4、数量 10 → CR-0001 ~ CR-0010。
     * 位数决定上限：位数 4 时序号最大 9999，起始 + 数量 - 1 超限直接拒绝。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> batchGenerate(CarrierBatchGenReq req, String operator) {
        CarrierType type = getType(req.getTypeCode());
        Zone zone = zoneMapper.selectById(req.getZoneCode());
        if (zone == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "库区 " + req.getZoneCode() + " 不存在");
        }

        int digits = req.getDigits();
        int start = req.getStartSeq();
        int count = req.getCount();
        // 位数上限：10^digits - 1
        long maxSeq = (long) Math.pow(10, digits) - 1;
        long endSeq = (long) start + count - 1;
        if (endSeq > maxSeq) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "按「" + digits + " 位数字」编号最大到 " + maxSeq + "，当前起始 " + start
                            + " + 数量 " + count + " = 到 " + endSeq + "，已超出位数上限，请调大位数或减小数量");
        }
        if (start > maxSeq) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "起始序号 " + start + " 超过「" + digits + " 位数字」的上限 " + maxSeq);
        }

        String prefix = req.getCodePrefix() == null ? "" : req.getCodePrefix().trim();
        String namePrefix = StringUtils.hasText(req.getNamePrefix())
                ? req.getNamePrefix().trim()
                : type.getName();
        String seqFmt = "%0" + digits + "d";

        List<Carrier> toInsert = new java.util.ArrayList<>();
        List<String> codes = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) {
            int seq = start + i;
            String seqText = String.format(seqFmt, seq);
            String code = prefix + seqText;
            codes.add(code);
        }
        // 一次性查重，避免逐条查库
        java.util.Set<String> exist = carrierMapper
                .selectObjs(new LambdaQueryWrapper<Carrier>()
                        .select(Carrier::getCode)
                        .in(Carrier::getCode, codes))
                .stream().map(String::valueOf).collect(Collectors.toSet());
        if (!exist.isEmpty()) {
            List<String> dup = codes.stream().filter(exist::contains).limit(5).toList();
            throw BizException.of(ErrCode.CARRIER_CODE_EXISTS,
                    "以下编号已存在（共 " + exist.size() + " 个），请调整前缀或起始序号：" + String.join("、", dup)
                            + (exist.size() > dup.size() ? " 等" : ""));
        }

        for (int i = 0; i < count; i++) {
            int seq = start + i;
            String seqText = String.format(seqFmt, seq);
            Carrier c = new Carrier();
            c.setCode(prefix + seqText);
            c.setName(namePrefix + " " + seqText);
            c.setTypeCode(type.getCode());
            c.setSizeMm(type.getSizeMm());
            c.setRatedLoadKg(type.getRatedLoadKg());
            c.setZoneCode(zone.getCode());
            c.setUseStatus("空闲");
            c.setEnabled("启用");
            c.setRemark(req.getRemark());
            c.setOperator(operator);
            toInsert.add(c);
        }
        for (Carrier c : toInsert) {
            carrierMapper.insert(c);
        }

        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("created", toInsert.size());
        result.put("firstCode", toInsert.get(0).getCode());
        result.put("lastCode", toInsert.get(toInsert.size() - 1).getCode());
        result.put("digits", digits);
        result.put("startSeq", start);
        result.put("count", count);
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public CarrierVO update(String code, CarrierSaveReq req, String operator) {
        get(code);
        CarrierType type = getType(req.getTypeCode());
        carrierMapper.update(null, new LambdaUpdateWrapper<Carrier>()
                .eq(Carrier::getCode, code)
                .set(Carrier::getName, req.getName().trim())
                .set(Carrier::getTypeCode, type.getCode())
                .set(Carrier::getSizeMm, StringUtils.hasText(req.getSizeMm()) ? req.getSizeMm() : type.getSizeMm())
                .set(Carrier::getRatedLoadKg, req.getRatedLoadKg() != null ? req.getRatedLoadKg() : type.getRatedLoadKg())
                .set(Carrier::getZoneCode, req.getZoneCode())
                .set(Carrier::getRemark, req.getRemark())
                .set(StringUtils.hasText(req.getEnabled()), Carrier::getEnabled, req.getEnabled())
                .set(Carrier::getOperator, operator));
        Carrier now = get(code);
        return toVO(now, type.getName(), zoneName(now.getZoneCode()));
    }

    /** 启用 / 停用：在车、在途的载具不允许停用（仍在执行搬运） */
    @Transactional(rollbackFor = Exception.class)
    public CarrierVO changeEnabled(String code, String enabled, String operator) {
        if (!"启用".equals(enabled) && !"停用".equals(enabled)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "启用状态只能是 启用 / 停用");
        }
        Carrier old = get(code);
        if ("停用".equals(enabled) && old.busy()) {
            throw BizException.of(ErrCode.CARRIER_BUSY,
                    "载具 " + code + " 当前为「" + old.getUseStatus() + "」，不允许停用");
        }
        carrierMapper.update(null, new LambdaUpdateWrapper<Carrier>()
                .eq(Carrier::getCode, code)
                .set(Carrier::getEnabled, enabled)
                .set(Carrier::getOperator, operator));
        Carrier now = get(code);
        return toVO(now, null, zoneName(now.getZoneCode()));
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(String code) {
        Carrier c = get(code);
        if (c.busy()) {
            throw BizException.of(ErrCode.CARRIER_BUSY,
                    "载具 " + code + " 当前为「" + c.getUseStatus() + "」，禁止删除");
        }
        Long stock = stockMapper.selectCount(new LambdaQueryWrapper<Stock>().eq(Stock::getCarrierCode, code));
        if (stock != null && stock > 0) {
            throw BizException.of(ErrCode.CARRIER_HAS_STOCK,
                    "载具 " + code + " 仍有 " + stock + " 条库存记录，禁止删除");
        }
        carrierMapper.deleteById(code);
    }

    // ---------------- 内部 ----------------

    private String requireTypeCode(String code) {
        if (!StringUtils.hasText(code)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "类型编码不能为空");
        }
        return code.trim();
    }

    private CarrierType getType(String code) {
        if (!StringUtils.hasText(code)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "请选择载具类型");
        }
        CarrierType t = typeMapper.selectById(code.trim());
        if (t == null) {
            throw BizException.of(ErrCode.CARRIER_TYPE_NOT_FOUND, "载具类型 " + code + " 不存在");
        }
        return t;
    }

    private Carrier get(String code) {
        Carrier c = carrierMapper.selectById(code);
        if (c == null) {
            throw BizException.of(ErrCode.CARRIER_NOT_FOUND, "载具 " + code + " 不存在");
        }
        return c;
    }

    /** 生成 CR-0001 形式的编号 */
    private String nextCode() {
        Long total = carrierMapper.selectCount(null);
        int seq = (int) ((total == null ? 0 : total) + 1);
        while (true) {
            String code = String.format("CR-%04d", seq);
            if (carrierMapper.selectById(code) == null) {
                return code;
            }
            seq++;
        }
    }

    private String zoneName(String zoneCode) {
        if (!StringUtils.hasText(zoneCode)) {
            return null;
        }
        Zone z = zoneMapper.selectById(zoneCode);
        return z == null ? null : z.getName();
    }

    private CarrierVO toVO(Carrier c, String typeName, String zoneName) {
        CarrierVO vo = new CarrierVO();
        vo.setCode(c.getCode());
        vo.setName(c.getName());
        vo.setTypeCode(c.getTypeCode());
        vo.setTypeName(typeName);
        vo.setSizeMm(c.getSizeMm());
        vo.setRatedLoadKg(c.getRatedLoadKg());
        vo.setZoneCode(c.getZoneCode());
        vo.setZoneName(zoneName);
        vo.setLocationCode(c.getLocationCode());
        vo.setUseStatus(c.getUseStatus());
        vo.setEnabled(c.getEnabled());
        vo.setBoxSpec(c.getBoxSpec());
        vo.setRemark(c.getRemark());
        vo.setOperator(c.getOperator());
        vo.setUpdatedAt(c.getUpdatedAt() == null ? LocalDateTime.now() : c.getUpdatedAt());
        return vo;
    }

    private <T> Map<String, String> names(List<String> codes,
                                          Function<List<String>, List<T>> loader,
                                          Function<T, String> keyFn,
                                          Function<T, String> nameFn) {
        if (codes.isEmpty()) {
            return Collections.emptyMap();
        }
        return loader.apply(codes).stream().collect(Collectors.toMap(keyFn, nameFn, (a, b) -> a));
    }
}
