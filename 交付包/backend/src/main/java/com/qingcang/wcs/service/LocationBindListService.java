package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.LocationBindVO;
import com.qingcang.wcs.entity.Location;
import com.qingcang.wcs.entity.MapPoint;
import com.qingcang.wcs.entity.MapVersion;
import com.qingcang.wcs.mapper.LocationMapper;
import com.qingcang.wcs.mapper.MapPointMapper;
import com.qingcang.wcs.mapper.MapVersionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 作业点绑定列表：直接按库位单行铺开。
 * <p>一行 = 一个库位 + 一个作业点 + 一个作业面（左/右），
 * 同一条巷道的左右库位是两行，不合并成一条记录。
 */
@Service
@RequiredArgsConstructor
public class LocationBindListService {

    private final LocationMapper locationMapper;
    private final MapPointMapper mapPointMapper;
    private final MapVersionMapper mapVersionMapper;

    public PageResult<LocationBindVO> page(String keyword, String warehouseCode, String side,
                                           String aisleCode, String pointCode, String locType,
                                           long page, long size) {
        LambdaQueryWrapper<Location> w = new LambdaQueryWrapper<>();
        // 只列已绑定的库位：绑定列表关注的是「绑了谁、在哪一侧」
        w.isNotNull(Location::getPointCode).ne(Location::getPointCode, "");

        if (StringUtils.hasText(warehouseCode)) {
            w.eq(Location::getWarehouseCode, warehouseCode.trim());
        }
        if (StringUtils.hasText(side)) {
            w.eq(Location::getWorkSide, side.trim());
        }
        if (StringUtils.hasText(aisleCode)) {
            w.eq(Location::getAisleCode, aisleCode.trim());
        }
        if (StringUtils.hasText(pointCode)) {
            w.like(Location::getPointCode, pointCode.trim());
        }
        if (StringUtils.hasText(locType)) {
            w.eq(Location::getLocType, locType.trim());
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            w.and(q -> q.like(Location::getCode, kw)
                    .or().like(Location::getPointCode, kw)
                    .or().like(Location::getShelfCode, kw));
        }
        // 按 巷道 → 货架 → 列 → 层 → 作业面 排序，左右相邻便于对照
        w.orderByAsc(Location::getAisleCode)
                .orderByAsc(Location::getShelfCode)
                .orderByAsc(Location::getCol)
                .orderByAsc(Location::getLayer)
                .orderByAsc(Location::getWorkSide)
                .orderByAsc(Location::getCode);

        Page<Location> p = locationMapper.selectPage(new Page<>(page, size), w);
        List<Location> records = p.getRecords();

        // 点位名称：取各仓库生效地图的点位，按 code 匹配
        Map<String, MapPoint> pointIndex = new HashMap<>();
        records.stream().map(Location::getWarehouseCode).distinct()
                .filter(StringUtils::hasText)
                .forEach(wh -> activeVersion(wh).forEach(pt -> pointIndex.putIfAbsent(pt.getCode(), pt)));

        PageResult<LocationBindVO> r = new PageResult<>();
        r.setTotal(p.getTotal());
        r.setPage(p.getCurrent());
        r.setSize(p.getSize());
        r.setRecords(records.stream().map(l -> toVO(l, pointIndex.get(l.getPointCode()))).toList());
        return r;
    }

    private LocationBindVO toVO(Location l, MapPoint pt) {
        LocationBindVO vo = new LocationBindVO();
        vo.setId(l.getId());
        vo.setLocCode(l.getCode());
        vo.setLocType(l.getLocType());
        vo.setWarehouseCode(l.getWarehouseCode());
        vo.setZoneCode(l.getZoneCode());
        vo.setShelfCode(l.getShelfCode());
        vo.setLayer(l.getLayer());
        vo.setCol(l.getCol());
        vo.setWorkSide(l.getWorkSide());
        vo.setAisleCode(l.getAisleCode());
        vo.setPointCode(l.getPointCode());
        vo.setPointBindAt(l.getPointBindAt());
        vo.setPointBindBy(l.getPointBindBy());
        vo.setUpdatedAt(l.getUpdatedAt());
        if (pt != null) {
            vo.setPointName(pt.getName());
            vo.setPointType(pt.getPointType());
        }
        return vo;
    }

    private List<MapPoint> activeVersion(String warehouseCode) {
        MapVersion ver = mapVersionMapper.selectOne(new LambdaQueryWrapper<MapVersion>()
                .eq(MapVersion::getWarehouseCode, warehouseCode)
                .eq(MapVersion::getStatus, "生效")
                .last("limit 1"));
        if (ver == null) {
            return List.of();
        }
        return mapPointMapper.selectList(new LambdaQueryWrapper<MapPoint>()
                .eq(MapPoint::getMapVersionId, ver.getId()));
    }
}
