package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.LocationGenReq;
import com.qingcang.wcs.dto.LocationSaveReq;
import com.qingcang.wcs.entity.Location;
import com.qingcang.wcs.entity.Shelf;
import com.qingcang.wcs.entity.Warehouse;
import com.qingcang.wcs.entity.Zone;
import com.qingcang.wcs.mapper.LocationMapper;
import com.qingcang.wcs.mapper.ShelfMapper;
import com.qingcang.wcs.mapper.WarehouseMapper;
import com.qingcang.wcs.mapper.ZoneMapper;
import com.qingcang.wcs.rules.LocRule;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class LocationService {

    private final LocationMapper locationMapper;
    private final ShelfMapper shelfMapper;
    private final ZoneMapper zoneMapper;
    private final WarehouseMapper warehouseMapper;
    private final WarehouseResolver warehouseResolver;

    /**
     * 库存 / 在途任务守卫：由库存与任务模块提供实现，未装配时视为无占用。
     * 这样第一轮（主数据）不被下游模块阻塞，第二轮接入即可生效。
     */
    private final ObjectProvider<StockQueryPort> stockQueryPort;

    public PageResult<Location> page(String keyword, String zoneCode, String shelfCode, String locType,
                                     String bindStatus, String warehouseCode,
                                     long page, long size) {
        LambdaQueryWrapper<Location> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            w.and(q -> q.like(Location::getCode, keyword)
                    .or().like(Location::getShelfCode, keyword)
                    .or().like(Location::getZoneCode, keyword));
        }
        if (StringUtils.hasText(zoneCode)) {
            w.eq(Location::getZoneCode, zoneCode);
        }
        // 仓库 → 库区 → 库位：库位表已冗余 warehouse_code，直接按仓库过滤
        if (StringUtils.hasText(warehouseCode)) {
            w.eq(Location::getWarehouseCode, warehouseCode);
        }
        // 货架 → 库位 的下钻过滤（t_location.shelf_code）
        if (StringUtils.hasText(shelfCode)) {
            w.eq(Location::getShelfCode, shelfCode);
        }
        if (StringUtils.hasText(locType)) {
            w.eq(Location::getLocType, locType);
        }
        if ("已绑定".equals(bindStatus)) {
            w.isNotNull(Location::getPointCode).ne(Location::getPointCode, "");
        } else if ("未绑定".equals(bindStatus)) {
            w.and(q -> q.isNull(Location::getPointCode).or().eq(Location::getPointCode, ""));
        }
        // 列表统一按创建时间倒序，新生成 / 新维护的库位排在最前
        w.orderByDesc(Location::getCreatedAt).orderByDesc(Location::getCode);
        return PageResult.of(locationMapper.selectPage(new Page<>(page, size), w));
    }

    public Location get(String code) {
        Location l = locationMapper.selectOne(new LambdaQueryWrapper<Location>()
                .eq(Location::getCode, code));
        if (l == null) {
            throw BizException.of(ErrCode.LOC_NOT_FOUND, "库位 " + code + " 不存在");
        }
        return l;
    }

    @Transactional(rollbackFor = Exception.class)
    public Location create(LocationSaveReq req) {
        Shelf shelf = null;
        if (req.getShelfCode() != null) {
            shelf = shelfMapper.selectById(req.getShelfCode());
            if (shelf == null) {
                throw BizException.of(ErrCode.PARAM_INVALID, "货架 " + req.getShelfCode() + " 不存在");
            }
        }
        LocRule.checkSave(req,
                shelf == null ? null : shelf.getLayers(),
                shelf == null ? null : shelf.getColumns());
        // 作业高度：货架库位按「每层高度 × 层」推导；传入值与推导值不一致时以规则为准并校验
        int height = req.getHeightMm() == null || req.getHeightMm() == 0
                ? (shelf == null ? 0 : shelf.heightOfLayer(req.getLayer()))
                : req.getHeightMm();
        if (shelf != null && height != shelf.heightOfLayer(req.getLayer())) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "作业高度应为 " + shelf.heightOfLayer(req.getLayer()) + " mm（每层 "
                            + shelf.getLayerHeightMm() + " × 第 " + req.getLayer() + " 层）");
        }
        String code = LocRule.buildCode(req,
                shelf == null ? 2 : shelf.layerDigits(),
                shelf == null ? 2 : shelf.colDigits());
        if (code == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "地堆库位请通过「生成库位」按排位创建");
        }
        if (locationMapper.selectCount(new LambdaQueryWrapper<Location>()
                .eq(Location::getCode, code)) > 0) {
            throw BizException.of(ErrCode.LOC_CODE_EXISTS, "库位编码 " + code + " 已存在");
        }
        Location l = new Location();
        l.setCode(code);
        l.setLocType(req.getLocType());
        l.setShelfCode(req.getShelfCode());
        l.setLayer(req.getLayer());
        l.setCol(req.getCol());
        l.setWarehouseCode(warehouseOf(req.getZoneCode()));
        l.setZoneCode(req.getZoneCode());
        l.setHeightMm(height);
        l.setStatus(req.getStatus() == null ? "启用" : req.getStatus());
        l.setBindInvalid(false);
        l.setVersion(0);
        l.setCreatedAt(LocalDateTime.now());
        l.setUpdatedAt(LocalDateTime.now());
        locationMapper.insert(l);
        return l;
    }

    /**
     * 按货架「层 × 列」生成库位（《04_业务规则》§2）：已存在的编码跳过，返回本次新增数。
     * 编码 = 前缀（可空）+ 货架编码-层-列；作业高度 = 首层距地 + (层-1) × 每层高度。
     */
    @Transactional(rollbackFor = Exception.class)
    public int generateForShelf(String shelfCode) {
        Shelf shelf = shelfMapper.selectById(shelfCode);
        if (shelf == null) {
            throw BizException.of(ErrCode.SHELF_NOT_FOUND, "货架 " + shelfCode + " 不存在");
        }
        int layers = shelf.getLayers() == null ? 0 : shelf.getLayers();
        int columns = shelf.getColumns() == null ? 0 : shelf.getColumns();
        if (layers <= 0 || columns <= 0) {
            throw BizException.of(ErrCode.PARAM_INVALID, "货架层数 / 列数未维护，无法生成库位");
        }
        int layerDigits = shelf.layerDigits();
        int colDigits = shelf.colDigits();
        // 库位直接继承货架的仓库与库区（货架只挂仓库时库区为空）
        String zoneCode = shelf.getZoneCode();
        int created = 0;
        for (int layer = 1; layer <= layers; layer++) {
            for (int col = 1; col <= columns; col++) {
                String code = LocRule.buildShelfCode(shelfCode, layer, col, layerDigits, colDigits);
                if (locationMapper.selectCount(new LambdaQueryWrapper<Location>().eq(Location::getCode, code)) > 0) {
                    continue;
                }
                Location l = new Location();
                l.setCode(code);
                l.setLocType("货架库位");
                l.setShelfCode(shelfCode);
                l.setLayer(layer);
                l.setCol(col);
                l.setWarehouseCode(shelf.getWarehouseCode());
                l.setZoneCode(zoneCode);
                l.setHeightMm(shelf.heightOfLayer(layer));
                l.setStatus("启用");
                l.setBindInvalid(false);
                l.setVersion(0);
                l.setCreatedAt(LocalDateTime.now());
                l.setUpdatedAt(LocalDateTime.now());
                locationMapper.insert(l);
                created++;
            }
        }
        return created;
    }

    /**
     * 手动新增地堆库位（批量展开）：前缀 + 起始编号 + 生成多少个 + 每排位数，位数可配。
     * 编码 = 前缀-{编号:位数}-{位号:位数}，作业高度固定 0；已存在的编码自动跳过。
     * 货架库位不在此生成——建货架时会按「层 × 列」自动铺满。
     */
    @Transactional(rollbackFor = Exception.class)
    public int generateByRule(LocationGenReq req) {
        // 单仓部署：不传仓库则落到当前仓库
        String whCode = warehouseResolver.codeOrDefault(req.getWarehouseCode());
        Warehouse wh = warehouseMapper.selectById(whCode);
        if (wh == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "仓库 " + whCode + " 不存在");
        }
        // 库区必填：必须存在且属于该仓库
        if (!StringUtils.hasText(req.getZoneCode())) {
            throw BizException.of(ErrCode.PARAM_INVALID, "请选择所属库区");
        }
        Zone zone = zoneMapper.selectById(req.getZoneCode());
        if (zone == null) {
            throw BizException.of(ErrCode.ZONE_NOT_FOUND, "库区 " + req.getZoneCode() + " 不存在");
        }
        if (!wh.getCode().equals(zone.getWarehouseCode())) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "库区 " + zone.getCode() + " 属于仓库 " + zone.getWarehouseCode() + "，与所选仓库不一致");
        }
        String zoneCode = zone.getCode();
        int rows = req.getRows() == null ? 0 : req.getRows();
        int positions = req.getPositions() == null ? 0 : req.getPositions();
        if (rows <= 0 || positions <= 0) {
            throw BizException.of(ErrCode.PARAM_INVALID, "生成数量与每排位数必须大于 0");
        }
        if ((long) rows * positions > 2000) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "本次将生成 " + ((long) rows * positions) + " 个库位，超过单次上限 2000，请拆分");
        }

        int rowDigits = LocRule.clampDigits(req.getRowDigits() == null ? 2 : req.getRowDigits());
        int colDigits = LocRule.clampDigits(req.getColDigits() == null ? 2 : req.getColDigits());
        // 三段位数独立：起始序号 / 排号 / 每排数量；未传则与排号位数保持一致
        int startRowDigits = LocRule.clampDigits(
                req.getStartRowDigits() == null ? rowDigits : req.getStartRowDigits());
        // 前缀非必填：为空则编码只由「排号-位号」组成
        String prefix = req.getPrefix() == null ? "" : req.getPrefix().trim().toUpperCase();
        // 起始编号：地堆库位可从指定排号开始，便于分批续建
        int startRow = req.getStartRow() == null ? 1 : req.getStartRow();
        // 地堆作业高度：新增时统一设置（默认 0），生成后可对单个库位单独修改
        int heightMm = req.getHeightMm() == null ? 0 : Math.max(0, req.getHeightMm());

        int created = 0;
        for (int i = 0; i < rows; i++) {
            int row = startRow + i;
            for (int pos = 1; pos <= positions; pos++) {
                String code = LocRule.buildPileCode(prefix, row, pos, startRowDigits, colDigits);
                if (code.length() > 32) {
                    throw BizException.of(ErrCode.PARAM_INVALID,
                            "库位编码 " + code + " 超过 32 位，请缩短前缀或减少位数");
                }
                if (locationMapper.selectCount(new LambdaQueryWrapper<Location>().eq(Location::getCode, code)) > 0) {
                    continue;
                }
                Location l = new Location();
                l.setCode(code);
                l.setLocType("地堆库位");
                l.setWarehouseCode(wh.getCode());
                l.setZoneCode(zoneCode);
                l.setHeightMm(heightMm);
                l.setStatus("启用");
                l.setBindInvalid(false);
                l.setVersion(0);
                l.setCreatedAt(LocalDateTime.now());
                l.setUpdatedAt(LocalDateTime.now());
                locationMapper.insert(l);
                created++;
            }
        }
        return created;
    }

    private Location newLocation(String code, LocationSaveReq req) {
        Location l = new Location();
        l.setCode(code);
        l.setLocType(req.getLocType());
        l.setShelfCode(req.getShelfCode());
        l.setLayer(req.getLayer());
        l.setCol(req.getCol());
        // 库区可空：有库区时按库区推导仓库，否则由调用方显式指定仓库（货架铺库位场景）
        l.setWarehouseCode(StringUtils.hasText(req.getZoneCode()) ? warehouseOf(req.getZoneCode()) : null);
        l.setZoneCode(req.getZoneCode());
        l.setHeightMm(req.getHeightMm() == null ? 0 : req.getHeightMm());
        l.setStatus(req.getStatus() == null ? "启用" : req.getStatus());
        l.setBindInvalid(false);
        l.setVersion(0);
        l.setCreatedAt(LocalDateTime.now());
        l.setUpdatedAt(LocalDateTime.now());
        return l;
    }

    /** 库区 → 所属仓库（t_zone.warehouse_code）；库区不存在时直接报错，避免落库空仓库 */
    private String warehouseOf(String zoneCode) {
        if (!StringUtils.hasText(zoneCode)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "库位必须归属库区，请先选择库区");
        }
        Zone zone = zoneMapper.selectById(zoneCode);
        if (zone == null) {
            throw BizException.of(ErrCode.ZONE_NOT_FOUND, "库区 " + zoneCode + " 不存在");
        }
        return zone.getWarehouseCode();
    }

    /** 巷道名：取库区编码短横线后的首个字母，如 ZONE-A01 → A 巷道 */
    private String laneOf(String zoneCode) {
        if (zoneCode == null) {
            return "未分区";
        }
        int idx = zoneCode.indexOf('-');
        String rest = idx >= 0 ? zoneCode.substring(idx + 1) : zoneCode;
        for (char c : rest.toCharArray()) {
            if (Character.isLetter(c)) {
                return Character.toUpperCase(c) + " 巷道";
            }
        }
        return "未分区";
    }

    @Transactional(rollbackFor = Exception.class)
    public Location update(String code, LocationSaveReq req) {
        Location old = get(code);
        LocRule.checkEditable(old, req);
        // 编辑只允许改 作业面 / 巷道 / 库区 / 作业高度 / 状态；货架、层列与类型由创建时确定
        Shelf shelf = old.getShelfCode() == null ? null : shelfMapper.selectById(old.getShelfCode());
        Integer newHeight = req.getHeightMm();
        if ("地堆库位".equals(old.getLocType())) {
            // 地堆库位作业高度可单独设置（如堆叠高度），0 表示贴地
            if (newHeight != null && newHeight < 0) {
                throw BizException.of(ErrCode.PARAM_INVALID, "地堆库位作业高度不能为负");
            }
        } else if (shelf != null && newHeight != null && old.getLayer() != null
                && newHeight != shelf.heightOfLayer(old.getLayer())) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "作业高度应与货架层高一致：" + shelf.heightOfLayer(old.getLayer()) + " mm");
        }
        Location patch = new Location();
        patch.setId(old.getId());
        patch.setVersion(old.getVersion());
        patch.setZoneCode(req.getZoneCode());
        // 允许换库区：仓库随之重算，保证 仓库 → 库区 → 库位 三级始终一致
        if (req.getZoneCode() != null && !req.getZoneCode().equals(old.getZoneCode())) {
            patch.setWarehouseCode(warehouseOf(req.getZoneCode()));
        }
        patch.setHeightMm(newHeight == null ? old.getHeightMm() : newHeight);
        patch.setStatus(req.getStatus());
        patch.setRemark(req.getRemark());
        patch.setUpdatedAt(LocalDateTime.now());
        int n = locationMapper.updateById(patch);
        if (n == 0) {
            throw BizException.of(ErrCode.CONCURRENT_MODIFIED, "库位已被他人修改，请刷新后重试");
        }
        return get(code);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(String code) {
        Location old = get(code);
        StockQueryPort port = stockQueryPort.getIfAvailable();
        if (port != null && port.hasStockOrTask(code)) {
            throw BizException.of(ErrCode.LOC_HAS_STOCK_OR_TASK,
                    "库位 " + code + " 存在库存或在途任务，禁止删除");
        }
        locationMapper.deleteById(old.getId());
    }

    /** 库存 / 任务占用的查询端口（第二轮由库存与任务模块实现） */
    public interface StockQueryPort {
        boolean hasStockOrTask(String locCode);
    }
}
