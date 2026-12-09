package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.dto.BatchBindReq;
import com.qingcang.wcs.dto.BatchBindResp;
import com.qingcang.wcs.dto.ImportBindReq;
import com.qingcang.wcs.entity.LocPointBindLog;
import com.qingcang.wcs.entity.Location;
import com.qingcang.wcs.entity.MapPoint;
import com.qingcang.wcs.entity.MapVersion;
import com.qingcang.wcs.mapper.LocPointBindLogMapper;
import com.qingcang.wcs.mapper.LocationMapper;
import com.qingcang.wcs.mapper.MapPointMapper;
import com.qingcang.wcs.mapper.MapVersionMapper;
import com.qingcang.wcs.rules.PointBindRule;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 作业点绑定：一个库位只保留一个作业点；一个作业点可被多个库位共用。
 * 批量绑定为「全成功或全回滚」，失败返回明细（不做静默跳过）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PointBindService {

    private final LocationMapper locationMapper;
    private final MapPointMapper mapPointMapper;
    private final MapVersionMapper mapVersionMapper;
    private final LocPointBindLogMapper bindLogMapper;

    /** 单个绑定 / 换绑：直接覆盖，无需先解绑 */
    @Transactional(rollbackFor = Exception.class)
    public Location bindOne(String locCode, String pointCode, String operator) {
        Location loc = requireLoc(locCode);
        MapPoint pt = requireBindablePoint(pointCode, loc);
        String old = loc.getPointCode();
        if (pointCode.equals(old)) {
            return loc; // 幂等
        }
        Location patch = new Location();
        patch.setId(loc.getId());
        patch.setVersion(loc.getVersion());
        patch.setPointCode(pointCode);
        patch.setPointBindAt(LocalDateTime.now());
        patch.setPointBindBy(operator);
        patch.setBindInvalid(false);
        patch.setUpdatedAt(LocalDateTime.now());
        if (locationMapper.updateById(patch) == 0) {
            throw BizException.of(ErrCode.CONCURRENT_MODIFIED, "库位已被他人修改，请刷新后重试");
        }
        writeLog(locCode, old, pointCode, "单个", operator);
        return requireLoc(locCode);
    }

    /** 批量绑定：勾选 N 个库位 + 选 1 个作业点 */
    @Transactional(rollbackFor = Exception.class)
    public BatchBindResp batchBind(BatchBindReq req, String operator) {
        BatchBindResp resp = new BatchBindResp();
        List<String> codes = req.getLocCodes().stream().distinct().toList();

        // 1) 先全量取库位，缺一个即整体失败（返回明细）
        List<Location> locs = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (String c : codes) {
            Location l = locationMapper.selectOne(new LambdaQueryWrapper<Location>()
                    .eq(Location::getCode, c));
            if (l == null) {
                missing.add(c);
            } else {
                locs.add(l);
            }
        }
        if (!missing.isEmpty()) {
            missing.forEach(c -> resp.addFail(c, "库位不存在"));
            throw BizException.of(ErrCode.LOC_NOT_FOUND, "存在无效库位：" + String.join("、", missing));
        }

        // 2) 点位校验（按第一个库位所属仓库的生效地图）
        MapPoint pt = requireBindablePoint(req.getPointCode(), locs.get(0));

        // 2.1) 批量只能在同一仓库内进行：作业点取自该仓生效地图，跨仓库绑定会错绑到别仓点位
        String wh = warehouseOf(locs.get(0));
        List<String> crossWh = locs.stream().filter(l -> !wh.equals(warehouseOf(l)))
                .map(Location::getCode).toList();
        if (!crossWh.isEmpty()) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "勾选的库位分属不同仓库，作业点不能跨仓库共用，请按仓库分批绑定：" + String.join("、", crossWh));
        }

        // 3) 逐行更新 + 留痕；任一行乐观锁失败即整体回滚
        LocalDateTime now = LocalDateTime.now();
        for (Location l : locs) {
            Location patch = new Location();
            patch.setId(l.getId());
            patch.setVersion(l.getVersion());
            patch.setPointCode(pt.getCode());
            patch.setPointBindAt(now);
            patch.setPointBindBy(operator);
            patch.setBindInvalid(false);
            patch.setUpdatedAt(now);
            if (locationMapper.updateById(patch) == 0) {
                throw BizException.of(ErrCode.CONCURRENT_MODIFIED,
                        "库位 " + l.getCode() + " 已被他人修改，请刷新后重试");
            }
            writeLog(l.getCode(), l.getPointCode(), pt.getCode(), "批量", operator);
        }
        resp.setSuccessCount(locs.size());
        log.info("batch bind: {} locations -> point {}, operator={}", locs.size(), pt.getCode(), operator);
        return resp;
    }

    /**
     * 表格导入绑定：按「库位编码 + 点位ID」逐行绑定。
     * 只校验两者是否存在（库位在台账、点位在库位所属仓库的生效地图内），
     * 不做点位唯一性校验——一个点位允许被多个库位共用。
     * 逐行独立处理：单行失败不影响其它行，失败原因回显到行。
     */
    @Transactional(rollbackFor = Exception.class)
    public ImportBindReq.Result importBinds(ImportBindReq req, String operator) {
        ImportBindReq.Result result = new ImportBindReq.Result();
        List<ImportBindReq.Row> rows = req.getRows() == null ? List.of() : req.getRows();
        result.setTotal(rows.size());

        Map<String, MapVersion> versionCache = new java.util.HashMap<>();
        int ok = 0;
        for (int i = 0; i < rows.size(); i++) {
            ImportBindReq.Row row = rows.get(i);
            int rowNo = row.getRowNo() == null ? i + 2 : row.getRowNo();
            String locCode = row.getLocCode() == null ? "" : row.getLocCode().trim();
            String pointCode = row.getPointCode() == null ? "" : row.getPointCode().trim();

            if (locCode.isEmpty() || pointCode.isEmpty()) {
                result.addFailure(fail(rowNo, locCode, pointCode, "库位编码与点位ID缺一不可"));
                continue;
            }
            Location loc = locationMapper.selectOne(new LambdaQueryWrapper<Location>()
                    .eq(Location::getCode, locCode).last("limit 1"));
            if (loc == null) {
                result.addFailure(fail(rowNo, locCode, pointCode, "库位编码不存在"));
                continue;
            }
            String wh = org.springframework.util.StringUtils.hasText(req.getWarehouseCode())
                    ? req.getWarehouseCode() : warehouseOf(loc);
            MapVersion ver = versionCache.computeIfAbsent(wh, k -> {
                try {
                    return activeVersion(k);
                } catch (BizException ex) {
                    return null;
                }
            });
            if (ver == null) {
                result.addFailure(fail(rowNo, locCode, pointCode, "仓库 " + wh + " 无生效地图"));
                continue;
            }
            MapPoint pt = mapPointMapper.selectOne(new LambdaQueryWrapper<MapPoint>()
                    .eq(MapPoint::getMapVersionId, ver.getId())
                    .eq(MapPoint::getCode, pointCode).last("limit 1"));
            if (pt == null) {
                result.addFailure(fail(rowNo, locCode, pointCode, "点位ID在生效地图中不存在"));
                continue;
            }
            if (!PointBindRule.BINDABLE_TYPES.contains(pt.getPointType())) {
                result.addFailure(fail(rowNo, locCode, pointCode,
                        "点位类型「" + pt.getPointType() + "」不可作为作业点"));
                continue;
            }
            if (Boolean.TRUE.equals(pt.getDisabled())) {
                result.addFailure(fail(rowNo, locCode, pointCode, "点位已禁用"));
                continue;
            }
            if (pointCode.equals(loc.getPointCode())) {
                ok++; // 已绑定同一点位，视为成功且不重复留痕
                continue;
            }
            Location patch = new Location();
            patch.setId(loc.getId());
            patch.setVersion(loc.getVersion());
            patch.setPointCode(pointCode);
            patch.setPointBindAt(LocalDateTime.now());
            patch.setPointBindBy(operator);
            patch.setBindInvalid(false);
            patch.setUpdatedAt(LocalDateTime.now());
            if (locationMapper.updateById(patch) == 0) {
                result.addFailure(fail(rowNo, locCode, pointCode, "库位已被他人修改，请刷新后重试"));
                continue;
            }
            writeLog(locCode, loc.getPointCode(), pointCode, "导入", operator);
            ok++;
        }
        result.setSuccessCount(ok);
        result.setFailCount(result.getFailures().size());
        log.info("import bind: total={}, ok={}, fail={}, operator={}",
                result.getTotal(), ok, result.getFailCount(), operator);
        return result;
    }

    private ImportBindReq.Fail fail(int rowNo, String loc, String pt, String reason) {
        ImportBindReq.Fail f = new ImportBindReq.Fail();
        f.setRowNo(rowNo);
        f.setLocCode(loc);
        f.setPointCode(pt);
        f.setReason(reason);
        return f;
    }

    @Transactional(rollbackFor = Exception.class)
    public int batchUnbind(List<String> locCodes, String operator) {
        int n = 0;
        for (String code : locCodes.stream().distinct().toList()) {
            Location l = requireLoc(code);
            if (!l.bound()) {
                continue;
            }
            // 解绑即清除整条绑定关系：作业点、作业面、巷道一并置空，
            // 列表只查有作业点的库位，这条记录随即从绑定列表消失。
            // 用 UpdateWrapper 显式置 null，updateById 会忽略 null 字段。
            int rows = locationMapper.update(null, new LambdaUpdateWrapper<Location>()
                    .eq(Location::getId, l.getId())
                    .eq(Location::getVersion, l.getVersion())
                    .set(Location::getPointCode, null)
                    .set(Location::getWorkSide, null)
                    .set(Location::getAisleCode, null)
                    .set(Location::getPointBindAt, null)
                    .set(Location::getPointBindBy, null)
                    .set(Location::getBindInvalid, false)
                    .set(Location::getUpdatedAt, LocalDateTime.now())
                    .set(Location::getVersion, l.getVersion() + 1));
            if (rows == 0) {
                throw BizException.of(ErrCode.CONCURRENT_MODIFIED,
                        "库位 " + code + " 已被他人修改，请刷新后重试");
            }
            writeLog(code, l.getPointCode(), null, "解绑", operator);
            n++;
        }
        return n;
    }

    /**
     * 全部可绑定点位编码（跨所有生效地图）：
     * 供模板导入做「起点/终点是否存在」的前端预校验，不依赖仓库选择。
     */
    public java.util.Set<String> allBindableCodes() {
        List<MapVersion> versions = mapVersionMapper.selectList(new LambdaQueryWrapper<MapVersion>()
                .eq(MapVersion::getStatus, "生效"));
        if (versions.isEmpty()) {
            return java.util.Set.of();
        }
        List<Long> verIds = versions.stream().map(MapVersion::getId).toList();
        return mapPointMapper.selectList(new LambdaQueryWrapper<MapPoint>()
                        .in(MapPoint::getMapVersionId, verIds)
                        .in(MapPoint::getPointType, PointBindRule.BINDABLE_TYPES)
                        .eq(MapPoint::getDisabled, false))
                .stream().map(MapPoint::getCode).collect(java.util.stream.Collectors.toSet());
    }

    /** 可搜索点位枚举：取当前仓库生效地图，排除禁行点与充电桩、已禁用点位 */
    public List<MapPoint> searchBindable(String warehouseCode, String keyword) {
        MapVersion ver = activeVersion(warehouseCode);
        LambdaQueryWrapper<MapPoint> w = new LambdaQueryWrapper<MapPoint>()
                .eq(MapPoint::getMapVersionId, ver.getId())
                .in(MapPoint::getPointType, PointBindRule.BINDABLE_TYPES)
                .eq(MapPoint::getDisabled, false);
        if (keyword != null && !keyword.isBlank()) {
            w.and(q -> q.like(MapPoint::getCode, keyword)
                    .or().like(MapPoint::getName, keyword)
                    .or().like(MapPoint::getPointType, keyword));
        }
        w.orderByAsc(MapPoint::getPointType).orderByAsc(MapPoint::getName);
        return mapPointMapper.selectList(w);
    }

    // ---------------- 内部 ----------------
    private Location requireLoc(String code) {
        Location l = locationMapper.selectOne(new LambdaQueryWrapper<Location>()
                .eq(Location::getCode, code));
        if (l == null) {
            throw BizException.of(ErrCode.LOC_NOT_FOUND, "库位 " + code + " 不存在");
        }
        return l;
    }

    private MapPoint requireBindablePoint(String pointCode, Location anyLoc) {
        MapVersion ver = activeVersion(warehouseOf(anyLoc));
        MapPoint pt = mapPointMapper.selectOne(new LambdaQueryWrapper<MapPoint>()
                .eq(MapPoint::getMapVersionId, ver.getId())
                .eq(MapPoint::getCode, pointCode));
        PointBindRule.checkBindable(pt);
        return pt;
    }

    private MapVersion activeVersion(String warehouseCode) {
        if (warehouseCode == null || warehouseCode.isBlank()) {
            throw BizException.of(ErrCode.NO_ACTIVE_MAP, "未指定仓库，无法定位生效地图");
        }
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

    /** 库位 → 仓库：第一轮用库区前缀推断，第二轮改为 zone 表关联 */
    private String warehouseOf(Location l) {
        String zone = l.getZoneCode() == null ? "" : l.getZoneCode();
        if (zone.startsWith("ZONE-C") && !zone.startsWith("ZONE-CG")) {
            return "WH-03";
        }
        if (zone.startsWith("ZONE-D") || zone.startsWith("ZONE-2F")) {
            return "WH-02";
        }
        return "WH-01";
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
