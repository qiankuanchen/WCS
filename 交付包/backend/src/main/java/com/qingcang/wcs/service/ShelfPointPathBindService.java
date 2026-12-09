package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.dto.AisleBindGenReq;
import com.qingcang.wcs.entity.LocPointBindLog;
import com.qingcang.wcs.entity.Location;
import com.qingcang.wcs.entity.MapLine;
import com.qingcang.wcs.entity.MapPoint;
import com.qingcang.wcs.entity.MapVersion;
import com.qingcang.wcs.entity.Shelf;
import com.qingcang.wcs.mapper.LocPointBindLogMapper;
import com.qingcang.wcs.mapper.LocationMapper;
import com.qingcang.wcs.mapper.MapLineMapper;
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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 作业点绑定：多层货架按「巷道 + 起点点位 → 终点点位」的路径自动推列。
 *
 * <p>模板口径（多层货架）：
 * <b>巷道编码（非必填）、起始点位ID、终点点位ID、左侧货架编码、右侧货架编码</b>。
 * 一行代表「一条巷道的一对左右货架」，不再逐列填写列号。
 *
 * <p>推导逻辑：
 * <ol>
 *   <li>取该仓生效地图的点位与线边</li>
 *   <li>填了巷道编码时，只保留该巷道（t_map_point.zone）内的点位参与连通</li>
 *   <li>按线边连通关系从起始点位走到终点点位，得到一条有序点位链</li>
 *   <li>该链的点位数必须等于货架列数，逐个对应第 1~N 列</li>
 *   <li>每列把左右两侧全部层都绑到这个点位，写入 work_side 区分左右</li>
 * </ol>
 *
 * <p>两点之间没有连通的线边即视为「走不通」，直接报错，不做猜测。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ShelfPointPathBindService {

    private static final String SIDE_LEFT = "左";
    private static final String SIDE_RIGHT = "右";

    private final ShelfMapper shelfMapper;
    private final LocationMapper locationMapper;
    private final MapPointMapper mapPointMapper;
    private final MapLineMapper mapLineMapper;
    private final MapVersionMapper mapVersionMapper;
    private final LocPointBindLogMapper bindLogMapper;

    @Transactional(rollbackFor = Exception.class)
    public AisleBindGenReq.Result generateImport(AisleBindGenReq req, String operator) {
        List<AisleBindGenReq.Row> rows = req.getRows();
        if (rows == null || rows.isEmpty()) {
            throw BizException.of(ErrCode.PARAM_INVALID, "请至少配置一行绑定");
        }

        AisleBindGenReq.Result result = new AisleBindGenReq.Result();
        LocalDateTime now = LocalDateTime.now();

        // 一次导入只允许同一仓库：不同仓库的生效地图不同，混在一起会错绑
        String warehouse = null;
        for (AisleBindGenReq.Row r : rows) {
            String wh = warehouseOfRow(r);
            if (warehouse == null) {
                warehouse = wh;
            } else if (!warehouse.equals(wh)) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "模板中的货架分属不同仓库（" + warehouse + " / " + wh + "），请按仓库分表导入");
            }
        }
        MapVersion ver = activeVersion(warehouse);

        // 地图点位与线边一次性载入，逐行复用
        Map<String, MapPoint> allPoints = new LinkedHashMap<>();
        mapPointMapper.selectList(new LambdaQueryWrapper<MapPoint>()
                        .eq(MapPoint::getMapVersionId, ver.getId()))
                .forEach(p -> allPoints.put(p.getCode(), p));
        List<MapLine> allLines = mapLineMapper.selectList(new LambdaQueryWrapper<MapLine>()
                .eq(MapLine::getMapVersionId, ver.getId()));

        Set<String> usedPoints = new HashSet<>();

        for (int i = 0; i < rows.size(); i++) {
            AisleBindGenReq.Row r = rows.get(i);
            int rowNo = i + 1;

            String leftShelf = trim(r.getLeftShelfCode());
            String rightShelf = trim(r.getRightShelfCode());
            if (!StringUtils.hasText(leftShelf) && !StringUtils.hasText(rightShelf)) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "第 " + rowNo + " 行左右货架都为空，至少指定一侧");
            }
            if (!StringUtils.hasText(r.getStartPointCode()) || !StringUtils.hasText(r.getEndPointCode())) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "第 " + rowNo + " 行起始点位ID与终点点位ID都必须填写");
            }

            Shelf ls = StringUtils.hasText(leftShelf) ? requireShelf(leftShelf, warehouse) : null;
            Shelf rs = StringUtils.hasText(rightShelf) ? requireShelf(rightShelf, warehouse) : null;
            if (ls != null && rs != null && !java.util.Objects.equals(ls.getColumns(), rs.getColumns())) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "第 " + rowNo + " 行左右货架列数不一致（左 " + ls.getColumns()
                                + " 列 / 右 " + rs.getColumns() + " 列），无法按列匹配");
            }
            Integer columns = ls != null ? ls.getColumns() : rs.getColumns();
            if (columns == null || columns <= 0) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "第 " + rowNo + " 行货架列数未维护，无法按列匹配");
            }

            // 按线边连通推点位链
            String aisle = trim(r.getAisleCode());
            List<String> chain = pointChain(ver, allPoints, allLines,
                    trim(r.getStartPointCode()), trim(r.getEndPointCode()), aisle, rowNo);

            if (chain.size() != columns) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "第 " + rowNo + " 行：起点到终点共 " + chain.size() + " 个点位（" + String.join(" → ", chain)
                                + "），与货架列数 " + columns + " 不一致，不生成绑定");
            }

            for (int c = 1; c <= columns; c++) {
                String pointCode = chain.get(c - 1);
                MapPoint pt = allPoints.get(pointCode);
                if (pt == null || !PointBindRule.BINDABLE_TYPES.contains(pt.getPointType())
                        || Boolean.TRUE.equals(pt.getDisabled())) {
                    throw BizException.of(ErrCode.POINT_TYPE_NOT_BINDABLE,
                            "第 " + rowNo + " 行第 " + c + " 列点位 " + pointCode + " 不可作为作业点（类型 "
                                    + (pt == null ? "不存在" : pt.getPointType()) + "）");
                }
                if (!usedPoints.add(pointCode)) {
                    throw BizException.of(ErrCode.PARAM_INVALID,
                            "作业点 " + pointCode + " 在模板中被重复使用，一个点位只能对应一列");
                }
                if (ls != null) {
                    bindColumn(result, ls.getCode(), c, SIDE_LEFT, pointCode, aisle, now, operator);
                }
                if (rs != null) {
                    bindColumn(result, rs.getCode(), c, SIDE_RIGHT, pointCode, aisle, now, operator);
                }
            }
        }

        if (result.getTotalLocCount() == 0) {
            throw BizException.of(ErrCode.PARAM_INVALID, "模板没有匹配到任何库位，请检查货架编码与点位区间");
        }
        log.info("shelf import bind: rows={}, locs={}, created={}, updated={}, skipped={}, operator={}",
                rows.size(), result.getTotalLocCount(), result.getCreated(),
                result.getUpdated(), result.getSkipped(), operator);
        return result;
    }

    /** 绑定某一列的左右两侧全部层 */
    private void bindColumn(AisleBindGenReq.Result result, String shelfCode, int col, String side,
                            String pointCode, String aisle, LocalDateTime now, String operator) {
        List<Location> locs = locationMapper.selectList(new LambdaQueryWrapper<Location>()
                .eq(Location::getShelfCode, shelfCode)
                .eq(Location::getCol, col)
                .orderByAsc(Location::getLayer));
        if (locs.isEmpty()) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "货架 " + shelfCode + " 第 " + col + " 列没有库位，请先在库位台账生成");
        }
        for (Location loc : locs) {
            result.setTotalLocCount(result.getTotalLocCount() + 1);
            boolean samePoint = java.util.Objects.equals(loc.getPointCode(), pointCode);
            boolean sameSide = java.util.Objects.equals(loc.getWorkSide(), side);
            if (samePoint && sameSide && loc.bound()) {
                result.setSkipped(result.getSkipped() + 1);
                continue;
            }
            Location patch = new Location();
            patch.setId(loc.getId());
            patch.setVersion(loc.getVersion());
            patch.setPointCode(pointCode);
            patch.setWorkSide(side);
            patch.setAisleCode(aisle);
            patch.setPointBindAt(now);
            patch.setPointBindBy(operator);
            patch.setBindInvalid(false);
            patch.setUpdatedAt(now);
            if (locationMapper.updateById(patch) == 0) {
                throw BizException.of(ErrCode.CONCURRENT_MODIFIED,
                        "库位 " + loc.getCode() + " 已被他人修改，请刷新后重试");
            }
            writeLog(loc.getCode(), loc.getPointCode(), pointCode, "巷道生成", operator);
            if (loc.bound()) {
                result.setUpdated(result.getUpdated() + 1);
            } else {
                result.setCreated(result.getCreated() + 1);
            }
        }
    }

    /**
     * 求起点到终点的点位链：只走地图上真实存在的线边，且遵循 forward/backward 方向。
     * 填了巷道编码时，链上每个点位都必须属于该巷道。
     */
    private List<String> pointChain(MapVersion ver, Map<String, MapPoint> points, List<MapLine> lines,
                                    String start, String end, String aisle, int rowNo) {
        if (!points.containsKey(start)) {
            throw BizException.of(ErrCode.POINT_NOT_FOUND,
                    "第 " + rowNo + " 行起始点位 " + start + " 不在生效地图 " + ver.getVersionNo() + " 中");
        }
        if (!points.containsKey(end)) {
            throw BizException.of(ErrCode.POINT_NOT_FOUND,
                    "第 " + rowNo + " 行终点点位 " + end + " 不在生效地图 " + ver.getVersionNo() + " 中");
        }
        if (start.equals(end)) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "第 " + rowNo + " 行起始点位与终点点位不能相同");
        }
        if (StringUtils.hasText(aisle)) {
            MapPoint sp = points.get(start);
            if (sp == null || !aisle.equals(sp.getZone())) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "第 " + rowNo + " 行起始点位 " + start + " 不属于巷道「" + aisle + "」");
            }
            MapPoint ep = points.get(end);
            if (ep == null || !aisle.equals(ep.getZone())) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "第 " + rowNo + " 行终点点位 " + end + " 不属于巷道「" + aisle + "」");
            }
        }

        // 邻接表：forward_on 表示 from→to 可走，backward_on 表示 to→from 可走
        Map<String, List<String>> adj = new HashMap<>();
        for (MapLine ln : lines) {
            if (!StringUtils.hasText(ln.getFromPoint()) || !StringUtils.hasText(ln.getToPoint())) {
                continue;
            }
            if (Boolean.TRUE.equals(ln.getForwardOn())) {
                adj.computeIfAbsent(ln.getFromPoint(), k -> new ArrayList<>()).add(ln.getToPoint());
            }
            if (Boolean.TRUE.equals(ln.getBackwardOn())) {
                adj.computeIfAbsent(ln.getToPoint(), k -> new ArrayList<>()).add(ln.getFromPoint());
            }
        }

        // BFS 求最短路径（线边不带权重，跳数最少即最短）
        Map<String, String> prev = new HashMap<>();
        Deque<String> queue = new ArrayDeque<>();
        Set<String> visited = new LinkedHashSet<>();
        queue.add(start);
        visited.add(start);
        boolean found = false;
        while (!queue.isEmpty()) {
            String cur = queue.poll();
            if (cur.equals(end)) {
                found = true;
                break;
            }
            for (String next : adj.getOrDefault(cur, List.of())) {
                if (visited.contains(next)) {
                    continue;
                }
                // 指定巷道时，不允许路径穿出该巷道
                if (StringUtils.hasText(aisle)) {
                    MapPoint np = points.get(next);
                    if (np == null || !aisle.equals(np.getZone())) {
                        continue;
                    }
                }
                visited.add(next);
                prev.put(next, cur);
                queue.add(next);
            }
        }
        if (!found) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "第 " + rowNo + " 行：起始点位 " + start + " 到终点点位 " + end
                            + " 之间没有连通的线边（走不通），请检查地图线边方向与巷道范围");
        }

        // 回溯成链
        List<String> chain = new ArrayList<>();
        String cur = end;
        while (cur != null) {
            chain.add(0, cur);
            if (cur.equals(start)) {
                break;
            }
            cur = prev.get(cur);
        }
        return chain;
    }

    // ---------------- 内部 ----------------

    private String warehouseOfRow(AisleBindGenReq.Row r) {
        String code = StringUtils.hasText(r.getLeftShelfCode()) ? r.getLeftShelfCode().trim()
                : (StringUtils.hasText(r.getRightShelfCode()) ? r.getRightShelfCode().trim() : null);
        if (!StringUtils.hasText(code)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "每行至少填写一个货架编码");
        }
        Shelf s = shelfMapper.selectById(code);
        if (s == null) {
            throw BizException.of(ErrCode.SHELF_NOT_FOUND, "货架 " + code + " 不存在");
        }
        if (!StringUtils.hasText(s.getWarehouseCode())) {
            throw BizException.of(ErrCode.PARAM_INVALID, "货架 " + code + " 未维护所属仓库");
        }
        return s.getWarehouseCode();
    }

    private Shelf requireShelf(String code, String warehouse) {
        Shelf s = shelfMapper.selectById(code);
        if (s == null) {
            throw BizException.of(ErrCode.SHELF_NOT_FOUND, "货架 " + code + " 不存在");
        }
        if (!warehouse.equals(s.getWarehouseCode())) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "货架 " + code + " 属于仓库 " + s.getWarehouseCode() + "，与本次导入的仓库 " + warehouse + " 不一致");
        }
        return s;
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

    private String trim(String s) {
        return s == null ? null : s.trim();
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
