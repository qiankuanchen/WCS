package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.dto.AisleBindGenReq;
import com.qingcang.wcs.entity.LocPointBindLog;
import com.qingcang.wcs.entity.Location;
import com.qingcang.wcs.entity.MapPoint;
import com.qingcang.wcs.entity.MapVersion;
import com.qingcang.wcs.entity.Shelf;
import com.qingcang.wcs.mapper.LocPointBindLogMapper;
import com.qingcang.wcs.mapper.LocationMapper;
import com.qingcang.wcs.mapper.MapPointMapper;
import com.qingcang.wcs.mapper.MapVersionMapper;
import com.qingcang.wcs.mapper.ShelfMapper;
import com.qingcang.wcs.rules.PointBindRule;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 作业点绑定生成。
 *
 * <p>模板字段固定为四列：<b>列号、作业点ID、左侧货架/库位编码、右侧货架/库位编码</b>。
 * 左右作业面由人工指定，货架/库位在地图上的位置不来自基础数据。
 *
 * <p>绑定结果写在 {@code t_location.point_code + work_side + aisle_code}，
 * <b>一个库位一行</b>——同一列的左侧与右侧库位天然是两条记录。
 *
 * <p>两种模式：
 * <ul>
 *   <li>货架模式：编码能匹配到货架 → 填列号，该列左右两侧全部层都绑到这个点位</li>
 *   <li>地堆模式：编码能匹配到地堆库位 → 一个点位绑一对库位</li>
 * </ul>
 *
 * <p>导入时不需要指定库位类型与仓库，由每行的编码自动判定；同一张表可混填。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AisleBindGenService {

    private static final String SIDE_LEFT = "左";
    private static final String SIDE_RIGHT = "右";

    private final ShelfMapper shelfMapper;
    private final LocationMapper locationMapper;
    private final MapPointMapper mapPointMapper;
    private final MapVersionMapper mapVersionMapper;
    private final LocPointBindLogMapper bindLogMapper;

    /** 按模板生成（显式指定类型与仓库，供手动配置使用） */
    @Transactional(rollbackFor = Exception.class)
    public AisleBindGenReq.Result generate(AisleBindGenReq req, String operator) {
        return doGenerate(req.getLocType(), req.getWarehouseCode(), req.getRows(), operator);
    }

    /**
     * 模板导入：地堆库位。一行 = 一个点位 + 左右库位编码，列号按行序自动生成。
     * 仓库由库位自身归属推导。
     *
     * <p>多层货架的模板导入走 {@link ShelfPointPathBindService}（按线边路径推列）。
     */
    @Transactional(rollbackFor = Exception.class)
    public AisleBindGenReq.Result generateImport(AisleBindGenReq req, String operator) {
        List<AisleBindGenReq.Row> rows = req.getRows();
        if (rows == null || rows.isEmpty()) {
            throw BizException.of(ErrCode.PARAM_INVALID, "请至少配置一行绑定");
        }
        boolean pileMode = "地堆库位".equals(req.getLocType());
        String locType = pileMode ? "地堆库位" : "货架库位";

        Set<String> warehouses = new LinkedHashSet<>();
        for (int i = 0; i < rows.size(); i++) {
            AisleBindGenReq.Row r = rows.get(i);
            if (r.getCol() == null) {
                r.setCol(i + 1);
            }
            if (!StringUtils.hasText(r.getPointCode())) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "第 " + (i + 1) + " 行缺少作业点ID");
            }
            String left = pileMode ? r.getLeftLocCode() : r.getLeftShelfCode();
            String right = pileMode ? r.getRightLocCode() : r.getRightShelfCode();
            if (!StringUtils.hasText(left) && !StringUtils.hasText(right)) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "第 " + (i + 1) + " 行左侧与右侧至少填一个" + (pileMode ? "库位编码" : "货架编码"));
            }
            for (String code : new String[]{left, right}) {
                if (!StringUtils.hasText(code)) continue;
                String c = code.trim();
                if (pileMode) {
                    Location l = locationMapper.selectOne(new LambdaQueryWrapper<Location>()
                            .eq(Location::getCode, c).last("limit 1"));
                    if (l == null) {
                        throw BizException.of(ErrCode.LOC_NOT_FOUND,
                                "第 " + (i + 1) + " 行的库位 " + c + " 不存在");
                    }
                    if (!"地堆库位".equals(l.getLocType())) {
                        throw BizException.of(ErrCode.PARAM_INVALID,
                                "第 " + (i + 1) + " 行的库位 " + c + " 是「" + l.getLocType()
                                        + "」，地堆模板只能填地堆库位");
                    }
                    if (StringUtils.hasText(l.getWarehouseCode())) {
                        warehouses.add(l.getWarehouseCode());
                    }
                } else {
                    Shelf s = shelfMapper.selectById(c);
                    if (s == null) {
                        throw BizException.of(ErrCode.SHELF_NOT_FOUND,
                                "第 " + (i + 1) + " 行的编码 " + c + " 不是货架，货架模板只能填货架编码");
                    }
                    warehouses.add(s.getWarehouseCode());
                }
            }
        }
        if (warehouses.size() > 1) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "模板中的数据分属多个仓库（" + String.join("、", warehouses) + "），请按仓库分表导入");
        }
        return doGenerate(locType, warehouses.stream().findFirst().orElse(null), rows, operator);
    }

    /** 核心生成：给定类型与仓库，展开成「库位 × 侧」明细并落库 */
    private AisleBindGenReq.Result doGenerate(String locType, String warehouseCode,
                                              List<AisleBindGenReq.Row> rows, String operator) {
        boolean shelfMode = "货架库位".equals(locType);
        if (!shelfMode && !"地堆库位".equals(locType)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "库位类型只能是「货架库位」或「地堆库位」");
        }
        List<AisleBindGenReq.Row> normalized = normalizeRows(rows);
        String wh = resolveWarehouse(warehouseCode, normalized, shelfMode);
        MapVersion ver = activeVersion(wh);
        Map<String, MapPoint> pointMap = loadBindablePoints(ver.getId());

        // 点位校验：必须存在、可绑、不重复
        Set<String> usedPoints = new HashSet<>();
        for (AisleBindGenReq.Row r : normalized) {
            String pc = r.getPointCode().trim();
            if (!pointMap.containsKey(pc)) {
                throw BizException.of(ErrCode.POINT_NOT_FOUND,
                        "作业点 " + pc + " 不在仓库 " + wh + " 的生效地图中，或类型不可绑定");
            }
            if (!usedPoints.add(pc)) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "作业点 " + pc + " 在模板中出现多次，一个点位只能对应一列");
            }
        }

        List<BindRow> binds = new ArrayList<>();
        Set<String> locSeen = new HashSet<>();
        Set<String> comboSeen = new HashSet<>();

        for (AisleBindGenReq.Row r : normalized) {
            int col = r.getCol();
            String pointCode = r.getPointCode().trim();
            if (shelfMode) {
                boolean hasLeft = StringUtils.hasText(r.getLeftShelfCode());
                boolean hasRight = StringUtils.hasText(r.getRightShelfCode());
                if (!hasLeft && !hasRight) {
                    throw BizException.of(ErrCode.PARAM_INVALID,
                            "第 " + col + " 列左右货架都为空，至少指定一侧");
                }
                if (hasLeft && hasRight) {
                    Shelf ls = requireShelf(r.getLeftShelfCode().trim(), wh);
                    Shelf rs = requireShelf(r.getRightShelfCode().trim(), wh);
                    checkColumnInRange(ls, col, "左");
                    checkColumnInRange(rs, col, "右");
                    if (ls.getColumns() != null && rs.getColumns() != null
                            && !ls.getColumns().equals(rs.getColumns())) {
                        throw BizException.of(ErrCode.PARAM_INVALID,
                                "第 " + col + " 列左右货架列数不一致（左 " + ls.getColumns() + " 列 / 右 "
                                        + rs.getColumns() + " 列），无法按列统一匹配");
                    }
                    expandShelfColumn(binds, ls.getCode(), col, SIDE_LEFT, pointCode, locSeen, comboSeen);
                    expandShelfColumn(binds, rs.getCode(), col, SIDE_RIGHT, pointCode, locSeen, comboSeen);
                } else if (hasLeft) {
                    Shelf ls = requireShelf(r.getLeftShelfCode().trim(), wh);
                    checkColumnInRange(ls, col, "左");
                    expandShelfColumn(binds, ls.getCode(), col, SIDE_LEFT, pointCode, locSeen, comboSeen);
                } else {
                    Shelf rs = requireShelf(r.getRightShelfCode().trim(), wh);
                    checkColumnInRange(rs, col, "右");
                    expandShelfColumn(binds, rs.getCode(), col, SIDE_RIGHT, pointCode, locSeen, comboSeen);
                }
            } else {
                if (!StringUtils.hasText(r.getLeftLocCode()) && !StringUtils.hasText(r.getRightLocCode())) {
                    throw BizException.of(ErrCode.PARAM_INVALID,
                            "第 " + col + " 行缺少库位编码，地堆绑定至少指定一侧库位");
                }
                addPile(binds, r.getLeftLocCode(), SIDE_LEFT, col, pointCode, wh, locSeen, comboSeen);
                addPile(binds, r.getRightLocCode(), SIDE_RIGHT, col, pointCode, wh, locSeen, comboSeen);
            }
        }

        if (binds.isEmpty()) {
            throw BizException.of(ErrCode.PARAM_INVALID, "模板没有匹配到任何库位，请检查货架编码与列号");
        }

        // 货架模式：点位数量必须等于库位列数
        if (shelfMode) {
            Set<Integer> cols = new HashSet<>();
            normalized.forEach(r -> cols.add(r.getCol()));
            int maxCol = cols.stream().mapToInt(Integer::intValue).max().orElse(0);
            if (cols.size() != maxCol) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "列号必须从 1 连续到 " + maxCol + "，当前缺少第 "
                                + java.util.stream.IntStream.rangeClosed(1, maxCol)
                                .filter(i -> !cols.contains(i)).boxed().findFirst().orElse(0) + " 列");
            }
            AisleBindGenReq.Row first = normalized.get(0);
            String anyShelfCode = StringUtils.hasText(first.getLeftShelfCode())
                    ? first.getLeftShelfCode().trim() : first.getRightShelfCode().trim();
            Shelf anyShelf = shelfMapper.selectById(anyShelfCode);
            if (anyShelf != null && anyShelf.getColumns() != null
                    && !anyShelf.getColumns().equals(normalized.size())) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "点位数量（" + normalized.size() + "）与货架列数（" + anyShelf.getColumns()
                                + "）不匹配，请按列一一对应配置点位");
            }
        }

        AisleBindGenReq.Result result = new AisleBindGenReq.Result();
        result.setTotalLocCount(binds.size());
        LocalDateTime now = LocalDateTime.now();

        for (BindRow b : binds) {
            Location loc = b.loc;
            boolean samePoint = Objects.equals(loc.getPointCode(), b.pointCode);
            boolean sameSide = Objects.equals(loc.getWorkSide(), b.side);
            if (samePoint && sameSide && loc.bound()) {
                result.setSkipped(result.getSkipped() + 1);
                continue;
            }
            Location patch = new Location();
            patch.setId(loc.getId());
            patch.setVersion(loc.getVersion());
            patch.setPointCode(b.pointCode);
            patch.setWorkSide(b.side);
            patch.setAisleCode(b.aisleCode);
            patch.setPointBindAt(now);
            patch.setPointBindBy(operator);
            patch.setBindInvalid(false);
            patch.setUpdatedAt(now);
            if (locationMapper.updateById(patch) == 0) {
                throw BizException.of(ErrCode.CONCURRENT_MODIFIED,
                        "库位 " + loc.getCode() + " 已被他人修改，请刷新后重试");
            }
            writeLog(loc.getCode(), loc.getPointCode(), b.pointCode,
                    shelfMode ? "巷道生成" : "地堆绑定", operator);
            if (loc.bound()) {
                result.setUpdated(result.getUpdated() + 1);
            } else {
                result.setCreated(result.getCreated() + 1);
            }
        }

        log.info("bind generate: type={}, rows={}, locs={}, created={}, updated={}, skipped={}, operator={}",
                locType, normalized.size(), binds.size(),
                result.getCreated(), result.getUpdated(), result.getSkipped(), operator);
        return result;
    }

    private record BindRow(Location loc, String side, Integer col, Integer layer,
                           String pointCode, String aisleCode) {}

    private void expandShelfColumn(List<BindRow> out, String shelfCode, int col, String side,
                                   String pointCode, Set<String> locSeen, Set<String> comboSeen) {
        List<Location> locs = locationMapper.selectList(new LambdaQueryWrapper<Location>()
                .eq(Location::getShelfCode, shelfCode)
                .eq(Location::getCol, col)
                .orderByAsc(Location::getLayer));
        if (locs.isEmpty()) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "货架 " + shelfCode + " 第 " + col + " 列没有库位，请先在库位台账生成");
        }
        for (Location l : locs) {
            addBind(out, l, side, col, l.getLayer() == null ? 0 : l.getLayer(), pointCode,
                    null, locSeen, comboSeen);
        }
    }

    private void addPile(List<BindRow> out, String locCode, String side, int col, String pointCode,
                         String warehouseCode, Set<String> locSeen, Set<String> comboSeen) {
        if (!StringUtils.hasText(locCode)) {
            return;
        }
        Location l = locationMapper.selectOne(new LambdaQueryWrapper<Location>()
                .eq(Location::getCode, locCode.trim()).last("limit 1"));
        if (l == null) {
            throw BizException.of(ErrCode.LOC_NOT_FOUND, "库位 " + locCode + " 不存在");
        }
        if (!"地堆库位".equals(l.getLocType())) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "库位 " + l.getCode() + " 是「" + l.getLocType() + "」，地堆绑定只能选地堆库位");
        }
        if (StringUtils.hasText(l.getWarehouseCode()) && !warehouseCode.equals(l.getWarehouseCode())) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "库位 " + l.getCode() + " 属于仓库 " + l.getWarehouseCode() + "，与当前仓库不一致");
        }
        addBind(out, l, side, col, 0, pointCode, null, locSeen, comboSeen);
    }

    private void addBind(List<BindRow> out, Location l, String side, int col, int layer,
                         String pointCode, String aisleCode,
                         Set<String> locSeen, Set<String> comboSeen) {
        if (!locSeen.add(l.getCode())) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "库位 " + l.getCode() + " 在模板中出现多次，无法确定唯一作业点");
        }
        String combo = pointCode + "|" + side + "|" + col + "|" + layer;
        if (!comboSeen.add(combo)) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "作业点 " + pointCode + " 在" + side + "侧第 " + col + " 列第 " + layer
                            + " 层重复绑定，点位 + 侧 + 列 不可重复");
        }
        out.add(new BindRow(l, side, col, layer, pointCode, aisleCode));
    }

    // ---------------- 内部工具 ----------------

    private List<AisleBindGenReq.Row> normalizeRows(List<AisleBindGenReq.Row> rows) {
        if (rows == null || rows.isEmpty()) {
            throw BizException.of(ErrCode.PARAM_INVALID, "请至少配置一行绑定");
        }
        Set<Integer> seen = new HashSet<>();
        List<AisleBindGenReq.Row> sorted = new ArrayList<>(rows);
        sorted.sort((a, b) -> Integer.compare(
                a.getCol() == null ? 0 : a.getCol(), b.getCol() == null ? 0 : b.getCol()));
        for (AisleBindGenReq.Row r : sorted) {
            if (r.getCol() == null || r.getCol() < 1) {
                throw BizException.of(ErrCode.PARAM_INVALID, "列号从 1 开始，不能为空或小于 1");
            }
            if (!seen.add(r.getCol())) {
                throw BizException.of(ErrCode.PARAM_INVALID, "列号 " + r.getCol() + " 重复");
            }
            if (!StringUtils.hasText(r.getPointCode())) {
                throw BizException.of(ErrCode.PARAM_INVALID, "第 " + r.getCol() + " 列未选择作业点");
            }
        }
        return sorted;
    }

    private void checkColumnInRange(Shelf s, int col, String sideLabel) {
        if (s.getColumns() != null && col > s.getColumns()) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    sideLabel + "侧货架 " + s.getCode() + " 只有 " + s.getColumns()
                            + " 列，第 " + col + " 列不存在");
        }
    }

    private String resolveWarehouse(String warehouseCode, List<AisleBindGenReq.Row> rows, boolean shelfMode) {
        if (StringUtils.hasText(warehouseCode)) {
            return warehouseCode.trim();
        }
        if (shelfMode) {
            for (AisleBindGenReq.Row r : rows) {
                String code = StringUtils.hasText(r.getLeftShelfCode())
                        ? r.getLeftShelfCode().trim()
                        : (StringUtils.hasText(r.getRightShelfCode()) ? r.getRightShelfCode().trim() : null);
                if (code != null) {
                    Shelf s = shelfMapper.selectById(code);
                    if (s != null && StringUtils.hasText(s.getWarehouseCode())) {
                        return s.getWarehouseCode();
                    }
                }
            }
        } else {
            for (AisleBindGenReq.Row r : rows) {
                String code = StringUtils.hasText(r.getLeftLocCode())
                        ? r.getLeftLocCode().trim()
                        : (StringUtils.hasText(r.getRightLocCode()) ? r.getRightLocCode().trim() : null);
                if (code != null) {
                    Location l = locationMapper.selectOne(new LambdaQueryWrapper<Location>()
                            .eq(Location::getCode, code).last("limit 1"));
                    if (l != null && StringUtils.hasText(l.getWarehouseCode())) {
                        return l.getWarehouseCode();
                    }
                }
            }
        }
        throw BizException.of(ErrCode.PARAM_INVALID, "无法从模板数据推断仓库，请检查货架 / 库位编码");
    }

    private Shelf requireShelf(String code, String warehouseCode) {
        Shelf s = shelfMapper.selectById(code);
        if (s == null) {
            throw BizException.of(ErrCode.SHELF_NOT_FOUND, "货架 " + code + " 不存在");
        }
        if (!warehouseCode.equals(s.getWarehouseCode())) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "货架 " + code + " 属于仓库 " + s.getWarehouseCode() + "，与当前仓库 " + warehouseCode + " 不一致");
        }
        return s;
    }

    private Map<String, MapPoint> loadBindablePoints(Long versionId) {
        List<MapPoint> list = mapPointMapper.selectList(new LambdaQueryWrapper<MapPoint>()
                .eq(MapPoint::getMapVersionId, versionId)
                .in(MapPoint::getPointType, PointBindRule.BINDABLE_TYPES)
                .eq(MapPoint::getDisabled, false));
        Map<String, MapPoint> m = new LinkedHashMap<>();
        list.forEach(p -> m.put(p.getCode(), p));
        return m;
    }

    private MapVersion activeVersion(String warehouseCode) {
        MapVersion ver = mapVersionMapper.selectOne(new LambdaQueryWrapper<MapVersion>()
                .eq(MapVersion::getWarehouseCode, warehouseCode)
                .eq(MapVersion::getStatus, "生效")
                .last("limit 1"));
        if (ver == null) {
            throw BizException.of(ErrCode.NO_ACTIVE_MAP,
                    "仓库 " + warehouseCode + " 当前无生效地图，请先在「地图版本管理」中生效一个版本");
        }
        return ver;
    }

    private void writeLog(String locCode, String oldPt, String newPt, String source, String operator) {
        LocPointBindLog lg = new LocPointBindLog();
        lg.setLocCode(locCode);
        lg.setOldPointCode(oldPt);
        lg.setNewPointCode(newPt);
        lg.setSource(source);
        lg.setOperator(operator);
        lg.setOperatedAt(LocalDateTime.now());
        bindLogMapper.insert(lg);
    }
}
