package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.ShelfBatchResultVO;
import com.qingcang.wcs.dto.ShelfBatchSaveReq;
import com.qingcang.wcs.dto.ShelfSaveReq;
import com.qingcang.wcs.dto.ShelfVO;
import com.qingcang.wcs.entity.Location;
import com.qingcang.wcs.entity.Shelf;
import com.qingcang.wcs.entity.ShelfModel;
import com.qingcang.wcs.entity.Warehouse;
import com.qingcang.wcs.entity.Zone;
import com.qingcang.wcs.mapper.LocationMapper;
import com.qingcang.wcs.mapper.ShelfMapper;
import com.qingcang.wcs.mapper.ShelfModelMapper;
import com.qingcang.wcs.mapper.WarehouseMapper;
import com.qingcang.wcs.mapper.ZoneMapper;
import com.qingcang.wcs.rules.LocRule;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ShelfService {

    private final ShelfMapper shelfMapper;
    private final ZoneMapper zoneMapper;
    private final WarehouseMapper warehouseMapper;
    private final ShelfModelMapper shelfModelMapper;
    private final LocationMapper locationMapper;
    private final LocationService locationService;
    private final WarehouseResolver warehouseResolver;

    public PageResult<ShelfVO> page(String keyword, String warehouseCode, String zoneCode, String modelCode,
                                    String status, long page, long size) {
        long current = Math.max(1, page);
        long pageSize = Math.min(Math.max(1, size), 200);
        LambdaQueryWrapper<Shelf> w = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.trim();
            w.and(q -> q.like(Shelf::getCode, k).or().like(Shelf::getName, k));
        }
        if (warehouseCode != null && !warehouseCode.isBlank()) {
            w.eq(Shelf::getWarehouseCode, warehouseCode);
        }
        if (zoneCode != null && !zoneCode.isBlank()) {
            w.eq(Shelf::getZoneCode, zoneCode);
        }
        if (modelCode != null && !modelCode.isBlank()) {
            w.eq(Shelf::getModelCode, modelCode);
        }
        if (status != null && !status.isBlank()) {
            w.eq(Shelf::getStatus, status);
        }
        // 列表统一按创建时间倒序，新维护的货架排在最前
        w.orderByDesc(Shelf::getCreatedAt).orderByDesc(Shelf::getCode);

        Page<Shelf> p = shelfMapper.selectPage(new Page<>(current, pageSize), w);
        List<Shelf> rows = p.getRecords();
        PageResult<ShelfVO> r = new PageResult<>();
        r.setTotal(p.getTotal());
        r.setPage(current);
        r.setSize(pageSize);
        if (rows.isEmpty()) {
            r.setRecords(Collections.emptyList());
            return r;
        }

        List<String> codes = rows.stream().map(Shelf::getCode).toList();
        // 库区可空：过滤空值再批量查名称，避免 selectBatchIds 收到 null
        List<String> zoneCodes = rows.stream().map(Shelf::getZoneCode)
                .filter(StringUtils::hasText).distinct().toList();
        List<String> whCodes = rows.stream().map(Shelf::getWarehouseCode)
                .filter(StringUtils::hasText).distinct().toList();
        List<String> modelCodes = rows.stream().map(Shelf::getModelCode)
                .filter(StringUtils::hasText).distinct().toList();

        Map<String, Long> locMap = locationMapper.selectList(new LambdaQueryWrapper<Location>()
                        .in(Location::getShelfCode, codes)).stream()
                .collect(Collectors.groupingBy(Location::getShelfCode, Collectors.counting()));
        Map<String, String> zoneNameMap = zoneCodes.isEmpty() ? Map.of()
                : zoneMapper.selectBatchIds(zoneCodes).stream()
                .collect(Collectors.toMap(Zone::getCode, Zone::getName, (a, b) -> a));
        Map<String, String> whNameMap = whCodes.isEmpty() ? Map.of()
                : warehouseMapper.selectBatchIds(whCodes).stream()
                .collect(Collectors.toMap(Warehouse::getCode, Warehouse::getName, (a, b) -> a));
        Map<String, String> modelNameMap = modelCodes.isEmpty() ? Map.of()
                : shelfModelMapper.selectBatchIds(modelCodes).stream()
                .collect(Collectors.toMap(ShelfModel::getCode, ShelfModel::getName, (a, b) -> a));

        r.setRecords(rows.stream().map(s -> {
            ShelfVO vo = toVO(s);
            vo.setZoneName(zoneNameMap.get(s.getZoneCode()));
            vo.setWarehouseName(whNameMap.get(s.getWarehouseCode()));
            vo.setModelName(modelNameMap.get(s.getModelCode()));
            vo.setLocationCount(locMap.getOrDefault(s.getCode(), 0L));
            return vo;
        }).collect(Collectors.toList()));
        return r;
    }

    /** 下拉用：按库区返回启用货架 */
    public List<Shelf> options(String zoneCode) {
        LambdaQueryWrapper<Shelf> w = new LambdaQueryWrapper<>();
        if (zoneCode != null && !zoneCode.isBlank()) {
            w.eq(Shelf::getZoneCode, zoneCode);
        }
        w.eq(Shelf::getStatus, "启用").orderByAsc(Shelf::getCode);
        return shelfMapper.selectList(w);
    }

    public ShelfVO detail(String code) {
        Shelf s = mustGet(code);
        ShelfVO vo = toVO(s);
        Zone z = zoneMapper.selectById(s.getZoneCode());
        vo.setZoneName(z == null ? null : z.getName());
        Warehouse wh = warehouseMapper.selectById(s.getWarehouseCode());
        vo.setWarehouseName(wh == null ? null : wh.getName());
        ShelfModel m = shelfModelMapper.selectById(s.getModelCode());
        vo.setModelName(m == null ? null : m.getName());
        vo.setLocationCount(locationMapper.selectCount(new LambdaQueryWrapper<Location>().eq(Location::getShelfCode, code)));
        return vo;
    }

    @Transactional
    public ShelfVO create(ShelfSaveReq req, String operator) {
        Warehouse wh = requireWarehouse(req.getWarehouseCode());
        String zoneCode = optionalZone(req.getZoneCode(), wh.getCode());
        ShelfModel model = requireModel(req.getModelCode());
        String code = req.getCode() == null || req.getCode().isBlank()
                ? nextCode(model.getCode())
                : req.getCode().trim();
        if (shelfMapper.selectById(code) != null) {
            throw BizException.of(ErrCode.SHELF_CODE_EXISTS, "货架编码 " + code + " 已存在");
        }
        int locationCount = insertShelf(code, req.getName(), model, wh.getCode(), zoneCode,
                req.getLocShelfNoDigits(), req.getLocLayerDigits(), req.getLocColDigits(),
                req.getStatus(), req.getRemark(), operator);
        ShelfVO vo = detail(code);
        vo.setLocationCount((long) locationCount);
        return vo;
    }

    /**
     * 批量建货架：前缀 + 流水 生成编码，层数 / 列数 / 高度全部取货架类型，
     * 每个货架建完立即按「层 × 列」铺库位。已存在的编码跳过并返回原因，不整批回滚。
     */
    @Transactional
    public ShelfBatchResultVO createBatch(ShelfBatchSaveReq req, String operator) {
        Warehouse wh = requireWarehouse(req.getWarehouseCode());
        String zoneCode = optionalZone(req.getZoneCode(), wh.getCode());
        ShelfModel model = requireModel(req.getModelCode());
        int noDigits = LocRule.clampDigits(req.getNoDigits() == null ? 2 : req.getNoDigits());
        // 前缀非必填：为空则货架编码只由序号组成
        String prefix = req.getPrefix() == null ? "" : req.getPrefix().trim().toUpperCase();
        if (!prefix.isEmpty() && !prefix.matches("^[A-Z0-9-]+$")) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "货架编码前缀只能包含字母 / 数字 / 短横线，不能有其它特殊字符");
        }

        ShelfBatchResultVO result = new ShelfBatchResultVO();
        for (int i = 0; i < req.getCount(); i++) {
            String code = prefix + String.format("%0" + noDigits + "d", req.getStartNo() + i);
            if (code.length() > 16) {
                result.getSkipped().add(new ShelfBatchResultVO.Skip(code, "货架编码超过 16 位，请缩短前缀或减少位数"));
                continue;
            }
            if (shelfMapper.selectById(code) != null) {
                result.getSkipped().add(new ShelfBatchResultVO.Skip(code, "编码已存在，已跳过"));
                continue;
            }
            String name = Boolean.FALSE.equals(req.getNameFollowCode()) ? code : code;
            int locs = insertShelf(code, name, model, wh.getCode(), zoneCode,
                    req.getShelfNoDigits(), req.getLayerDigits(), req.getColDigits(),
                    req.getStatus(), req.getRemark(), operator);
            result.getCodes().add(code);
            result.setLocationCount(result.getLocationCount() + locs);
        }
        result.setShelfCount(result.getCodes().size());
        return result;
    }

    /** 落库一个货架并铺库位，返回生成的库位数 */
    private int insertShelf(String code, String name, ShelfModel model, String warehouseCode, String zoneCode,
                            Integer shelfNoDigits, Integer layerDigits, Integer colDigits,
                            String status, String remark, String operator) {
        Shelf s = new Shelf();
        s.setCode(code);
        // 名称留空则与编码一致，创建后可单独修改
        s.setName(name == null || name.isBlank() ? code : name.trim());
        s.setModelCode(model.getCode());
        // 货架只挂仓库；库区可空
        s.setWarehouseCode(warehouseCode);
        s.setZoneCode(zoneCode);
        // 层数列数与高度一律取货架类型，前端不再手填
        s.setLayers(model.getLayers());
        s.setColumns(model.getColumns());
        s.setFirstLayerHeightMm(model.getFirstLayerHeightMm() == null ? 0 : model.getFirstLayerHeightMm());
        s.setLayerHeightMm(model.getLayerHeightMm());
        s.setLocLayerDigits(LocRule.clampDigits(layerDigits == null ? 2 : layerDigits));
        s.setLocColDigits(LocRule.clampDigits(colDigits == null ? 2 : colDigits));
        s.setLocShelfNoDigits(LocRule.clampDigits(shelfNoDigits == null ? 2 : shelfNoDigits));
        s.setStatus(status == null ? "启用" : status);
        s.setRemark(remark);
        s.setOperator(operator);
        shelfMapper.insert(s);
        // 建货架即按「层 × 列」自动铺库位（《04_业务规则》§2）
        return locationService.generateForShelf(code);
    }

    private Warehouse requireWarehouse(String warehouseCode) {
        // 单仓部署：不传仓库则落到当前仓库
        String code = warehouseResolver.codeOrDefault(warehouseCode);
        Warehouse wh = warehouseMapper.selectById(code);
        if (wh == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "仓库 " + code + " 不存在");
        }
        if ("停用".equals(wh.getStatus())) {
            throw BizException.of(ErrCode.PARAM_INVALID, "仓库 " + wh.getCode() + " 已停用，不能新增货架");
        }
        return wh;
    }

    /** 库区必填：必须存在且属于同一仓库 */
    private String optionalZone(String zoneCode, String warehouseCode) {
        if (!StringUtils.hasText(zoneCode)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "请选择所属库区");
        }
        Zone zone = zoneMapper.selectById(zoneCode);
        if (zone == null) {
            throw BizException.of(ErrCode.ZONE_NOT_FOUND, "库区 " + zoneCode + " 不存在");
        }
        if (!warehouseCode.equals(zone.getWarehouseCode())) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "库区 " + zoneCode + " 属于仓库 " + zone.getWarehouseCode() + "，与所选仓库不一致");
        }
        return zone.getCode();
    }

    private ShelfModel requireModel(String modelCode) {
        ShelfModel model = shelfModelMapper.selectById(modelCode);
        if (model == null) {
            throw BizException.of(ErrCode.MODEL_NOT_FOUND, "货架型号 " + modelCode + " 不存在");
        }
        if ("停用".equals(model.getStatus())) {
            throw BizException.of(ErrCode.PARAM_INVALID, "货架型号 " + modelCode + " 已停用，不能新增货架");
        }
        return model;
    }

    /**
     * 编辑货架：可改 名称 / 型号 / 仓库 / 库区 / 编码位数 / 状态 / 备注。
     * 层数列数由型号带出，型号变了且库位已生成时拒绝，避免层列与库位对不上；
     * 换仓库 / 库区时，已生成的库位同步刷新，保证 仓库 → 货架 → 库位 一致。
     */
    @Transactional
    public ShelfVO update(String code, ShelfSaveReq req, String operator) {
        Shelf s = mustGet(code);
        Warehouse wh = requireWarehouse(req.getWarehouseCode());
        String zoneCode = optionalZone(req.getZoneCode(), wh.getCode());
        ShelfModel model = requireModel(req.getModelCode());
        Long locs = locationMapper.selectCount(new LambdaQueryWrapper<Location>().eq(Location::getShelfCode, code));
        boolean dimsChanged = !model.getLayers().equals(s.getLayers())
                || !model.getColumns().equals(s.getColumns());
        if (locs != null && locs > 0 && dimsChanged) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "货架已生成 " + locs + " 个库位，型号的层数 / 列数不可再变（请先删除库位）");
        }
        if (locs != null && locs > 0) {
            // 仓库 / 库区变更时，库位跟随货架一起迁移，避免出现跨仓库的孤库位
            locationMapper.update(null, new LambdaUpdateWrapper<Location>()
                    .eq(Location::getShelfCode, code)
                    .set(Location::getWarehouseCode, wh.getCode())
                    .set(Location::getZoneCode, zoneCode));
        }
        shelfMapper.update(null, new LambdaUpdateWrapper<Shelf>()
                .eq(Shelf::getCode, code)
                .set(Shelf::getName, req.getName() == null || req.getName().isBlank() ? code : req.getName().trim())
                .set(Shelf::getModelCode, model.getCode())
                .set(Shelf::getZoneCode, zoneCode)
                .set(Shelf::getWarehouseCode, wh.getCode())
                .set(Shelf::getLayers, model.getLayers())
                .set(Shelf::getColumns, model.getColumns())
                .set(Shelf::getFirstLayerHeightMm,
                        model.getFirstLayerHeightMm() == null ? 0 : model.getFirstLayerHeightMm())
                .set(Shelf::getLayerHeightMm, model.getLayerHeightMm())
                .set(Shelf::getLocLayerDigits,
                        LocRule.clampDigits(req.getLocLayerDigits() == null ? s.layerDigits() : req.getLocLayerDigits()))
                .set(Shelf::getLocColDigits,
                        LocRule.clampDigits(req.getLocColDigits() == null ? s.colDigits() : req.getLocColDigits()))
                .set(Shelf::getLocShelfNoDigits,
                        LocRule.clampDigits(req.getLocShelfNoDigits() == null ? s.shelfNoDigits() : req.getLocShelfNoDigits()))
                .set(Shelf::getRemark, req.getRemark())
                .set(Shelf::getOperator, operator)
                .set(req.getStatus() != null, Shelf::getStatus, req.getStatus()));
        return detail(code);
    }

    @Transactional
    public ShelfVO changeStatus(String code, String status, String operator) {
        mustGet(code);
        if (!"启用".equals(status) && !"停用".equals(status)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "状态只能是 启用 / 停用");
        }
        shelfMapper.update(null, new LambdaUpdateWrapper<Shelf>()
                .eq(Shelf::getCode, code)
                .set(Shelf::getStatus, status)
                .set(Shelf::getOperator, operator));
        return detail(code);
    }

    /** 补生成库位：货架已存在但库位未铺满时使用（幂等） */
    @Transactional
    public int generateLocations(String code) {
        mustGet(code);
        return locationService.generateForShelf(code);
    }

    @Transactional
    public void delete(String code) {
        mustGet(code);
        Long locs = locationMapper.selectCount(new LambdaQueryWrapper<Location>().eq(Location::getShelfCode, code));
        if (locs != null && locs > 0) {
            throw BizException.of(ErrCode.SHELF_HAS_LOCATION, "货架 " + code + " 下仍有 " + locs + " 个库位，禁止删除");
        }
        shelfMapper.deleteById(code);
    }

    private Shelf mustGet(String code) {
        Shelf s = shelfMapper.selectById(code);
        if (s == null) {
            throw BizException.of(ErrCode.SHELF_NOT_FOUND, "货架 " + code + " 不存在");
        }
        return s;
    }

    /** 编码规则：{型号短码}-{两位流水}，如 SH-A → SH-A01 */
    private String nextCode(String modelCode) {
        String prefix = modelCode.length() > 4 ? modelCode.substring(0, 4) : modelCode;
        for (int i = 1; i < 1000; i++) {
            String candidate = prefix + String.format("%02d", i);
            if (shelfMapper.selectById(candidate) == null) {
                return candidate;
            }
        }
        throw BizException.of(ErrCode.SYSTEM_ERROR, "货架编码生成失败，请手工指定");
    }

    private ShelfVO toVO(Shelf s) {
        ShelfVO vo = new ShelfVO();
        vo.setCode(s.getCode());
        vo.setName(s.getName());
        vo.setModelCode(s.getModelCode());
        vo.setWarehouseCode(s.getWarehouseCode());
        vo.setZoneCode(s.getZoneCode());
        vo.setLayers(s.getLayers());
        vo.setColumns(s.getColumns());
        vo.setFirstLayerHeightMm(s.getFirstLayerHeightMm());
        vo.setLayerHeightMm(s.getLayerHeightMm());
        vo.setLocLayerDigits(s.layerDigits());
        vo.setLocColDigits(s.colDigits());
        vo.setLocShelfNoDigits(s.shelfNoDigits());
        vo.setStatus(s.getStatus());
        vo.setRemark(s.getRemark());
        vo.setOperator(s.getOperator());
        vo.setUpdatedAt(s.getUpdatedAt());
        vo.setCapacity((long) (s.getLayers() == null ? 0 : s.getLayers())
                * (s.getColumns() == null ? 0 : s.getColumns()));
        return vo;
    }
}
