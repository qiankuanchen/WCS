package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.MapPointSaveReq;
import com.qingcang.wcs.dto.MapPointVO;
import com.qingcang.wcs.entity.Location;
import com.qingcang.wcs.entity.MapPoint;
import com.qingcang.wcs.entity.MapVersion;
import com.qingcang.wcs.entity.PileType;
import com.qingcang.wcs.mapper.LocationMapper;
import com.qingcang.wcs.mapper.MapPointMapper;
import com.qingcang.wcs.mapper.MapVersionMapper;
import com.qingcang.wcs.mapper.PileTypeMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MapPointService {

    private final MapPointMapper mapPointMapper;
    private final MapVersionMapper mapVersionMapper;
    private final LocationMapper locationMapper;
    private final PileTypeMapper pileTypeMapper;

    public PageResult<MapPointVO> page(String warehouseCode, Long versionId, String pointType, String state,
                                       String keyword, long page, long size) {
        long current = Math.max(1, page);
        long pageSize = Math.min(Math.max(1, size), 500);

        List<Long> versionIds = null;
        if (warehouseCode != null && !warehouseCode.isBlank()) {
            versionIds = mapVersionMapper.selectList(new LambdaQueryWrapper<MapVersion>()
                            .eq(MapVersion::getWarehouseCode, warehouseCode)).stream()
                    .map(MapVersion::getId).collect(Collectors.toList());
            if (versionIds.isEmpty()) {
                PageResult<MapPointVO> empty = new PageResult<>();
                empty.setTotal(0L);
                empty.setPage(current);
                empty.setSize(pageSize);
                empty.setRecords(new ArrayList<>());
                return empty;
            }
        }

        LambdaQueryWrapper<MapPoint> w = new LambdaQueryWrapper<>();
        if (versionId != null) {
            w.eq(MapPoint::getMapVersionId, versionId);
        } else if (versionIds != null) {
            w.in(MapPoint::getMapVersionId, versionIds);
        }
        if (pointType != null && !pointType.isBlank()) {
            w.eq(MapPoint::getPointType, pointType);
        }
        if (state != null && !state.isBlank()) {
            w.eq(MapPoint::getState, state);
        }
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.trim();
            w.and(q -> q.like(MapPoint::getCode, k).or().like(MapPoint::getName, k));
        }
        // 点位表无 created_at，按自增 id 倒序等价于「后导入的点位在前」
        w.orderByDesc(MapPoint::getId);

        Page<MapPoint> p = mapPointMapper.selectPage(new Page<>(current, pageSize), w);
        List<MapPoint> rows = p.getRecords();

        PageResult<MapPointVO> r = new PageResult<>();
        r.setTotal(p.getTotal());
        r.setPage(current);
        r.setSize(pageSize);
        if (rows.isEmpty()) {
            r.setRecords(new ArrayList<>());
            return r;
        }

        List<Long> vIds = rows.stream().map(MapPoint::getMapVersionId).distinct().collect(Collectors.toList());
        Map<Long, MapVersion> versionMap = mapVersionMapper.selectBatchIds(vIds).stream()
                .collect(Collectors.toMap(MapVersion::getId, v -> v, (a, b) -> a));

        List<String> pointCodes = rows.stream().map(MapPoint::getCode).collect(Collectors.toList());
        Map<String, List<Location>> bindMap = new HashMap<>();
        if (!pointCodes.isEmpty()) {
            bindMap = locationMapper.selectList(new LambdaQueryWrapper<Location>()
                            .in(Location::getPointCode, pointCodes)).stream()
                    .collect(Collectors.groupingBy(Location::getPointCode));
        }

        List<MapPointVO> vos = new ArrayList<>(rows.size());
        for (MapPoint mp : rows) {
            MapPointVO vo = new MapPointVO();
            vo.setId(mp.getId());
            vo.setMapVersionId(mp.getMapVersionId());
            vo.setCode(mp.getCode());
            vo.setName(mp.getName());
            vo.setPointType(mp.getPointType());
            vo.setX(mp.getX());
            vo.setY(mp.getY());
            vo.setZone(mp.getZone());
            vo.setState(mp.getState());
            vo.setDisabled(mp.getDisabled());
            vo.setOffline(mp.getOffline());
            vo.setFault(mp.getFault());
            vo.setPileType(mp.getPileType());
            MapVersion v = versionMap.get(mp.getMapVersionId());
            if (v != null) {
                vo.setWarehouseCode(v.getWarehouseCode());
                vo.setVersionNo(v.getVersionNo());
            }
            List<Location> bound = bindMap.getOrDefault(mp.getCode(), new ArrayList<>());
            vo.setBoundLocCount(bound.size());
            vo.setBoundLocCode(bound.isEmpty() ? null : bound.get(0).getCode());
            vos.add(vo);
        }
        r.setRecords(vos);
        return r;
    }

    @Transactional
    public MapPointVO create(MapPointSaveReq req) {
        MapVersion v = mapVersionMapper.selectById(req.getMapVersionId());
        if (v == null) {
            throw BizException.of(ErrCode.MAP_VERSION_NOT_FOUND, "地图版本 " + req.getMapVersionId() + " 不存在");
        }
        // 点位编码由系统生成：调用方带了就用（兼容导入），没带就自动生成，不对用户暴露填写
        String code = StringUtils.hasText(req.getCode()) ? req.getCode().trim()
                : generatePointCode(req.getMapVersionId());
        Long dup = mapPointMapper.selectCount(new LambdaQueryWrapper<MapPoint>()
                .eq(MapPoint::getMapVersionId, req.getMapVersionId())
                .eq(MapPoint::getCode, code));
        if (dup != null && dup > 0) {
            throw BizException.of(ErrCode.POINT_CODE_EXISTS,
                    "版本 " + v.getVersionNo() + " 下点位 " + code + " 已存在");
        }
        MapPoint mp = new MapPoint();
        mp.setMapVersionId(req.getMapVersionId());
        mp.setCode(code);
        mp.setName(req.getName());
        mp.setPointType(req.getPointType());
        mp.setX(req.getX());
        mp.setY(req.getY());
        mp.setZone(req.getZone());
        mp.setState(req.getState() == null ? "启用" : req.getState());
        mp.setDisabled(!"启用".equals(mp.getState()));
        mp.setOffline(req.getOffline() == null ? Boolean.FALSE : req.getOffline());
        mp.setFault(req.getFault() == null ? Boolean.FALSE : req.getFault());
        mp.setPileType(checkPileType(req.getPointType(), req.getPileType()));
        mapPointMapper.insert(mp);
        return detail(mp.getId());
    }

    /**
     * 点位编码自动生成：6 位字母数字随机码，与中控地图放点口径一致。
     * 同版本内保证不重复，最多重试 500 次，兜底用时间戳。
     */
    private String generatePointCode(Long versionId) {
        Set<String> used = mapPointMapper.selectList(new LambdaQueryWrapper<MapPoint>()
                        .eq(MapPoint::getMapVersionId, versionId)
                        .select(MapPoint::getCode))
                .stream().map(MapPoint::getCode).collect(Collectors.toSet());
        String alphabet = "abcdefghijklmnopqrstuvwxyz0123456789";
        java.util.Random rnd = new java.util.Random();
        for (int i = 0; i < 500; i++) {
            StringBuilder sb = new StringBuilder("p");
            for (int j = 0; j < 5; j++) {
                sb.append(alphabet.charAt(rnd.nextInt(alphabet.length())));
            }
            String code = sb.toString();
            if (!used.contains(code)) {
                return code;
            }
        }
        return "p" + Long.toString(System.currentTimeMillis(), 36);
    }

    /**
     * 充电桩类型校验：只有「充电桩」点位才允许填，且必须填。
     * 其余点位类型一律置空，避免脏数据；类型编码必须存在于基础数据的充电桩类型里。
     */
    private String checkPileType(String pointType, String pileType) {
        if (!"充电桩".equals(pointType)) {
            return null;
        }
        if (!StringUtils.hasText(pileType)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "充电桩点位必须选择充电桩类型");
        }
        String code = pileType.trim();
        PileType pt = pileTypeMapper.selectById(code);
        if (pt == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "充电桩类型 " + code + " 不存在，请到基础数据维护");
        }
        return code;
    }

    @Transactional
    public MapPointVO update(Long id, MapPointSaveReq req) {
        MapPoint mp = mustGet(id);
        if (mapVersionMapper.selectById(req.getMapVersionId()) == null) {
            throw BizException.of(ErrCode.MAP_VERSION_NOT_FOUND, "地图版本 " + req.getMapVersionId() + " 不存在");
        }
        // 编码由系统维护：请求没带就沿用原值，避免编辑时被清空
        String code = StringUtils.hasText(req.getCode()) ? req.getCode().trim() : mp.getCode();
        Long dup = mapPointMapper.selectCount(new LambdaQueryWrapper<MapPoint>()
                .eq(MapPoint::getMapVersionId, req.getMapVersionId())
                .eq(MapPoint::getCode, code)
                .ne(MapPoint::getId, id));
        if (dup != null && dup > 0) {
            throw BizException.of(ErrCode.POINT_CODE_EXISTS, "同版本下点位编码 " + code + " 已存在");
        }
        boolean wasBound = locationMapper.selectCount(new LambdaQueryWrapper<Location>()
                .eq(Location::getPointCode, mp.getCode())) > 0;
        if (wasBound && !mp.getCode().equals(code)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "点位已绑定库位，编码不可修改");
        }

        mapPointMapper.update(null, new LambdaUpdateWrapper<MapPoint>()
                .eq(MapPoint::getId, id)
                .set(MapPoint::getMapVersionId, req.getMapVersionId())
                .set(MapPoint::getCode, code)
                .set(MapPoint::getName, req.getName())
                .set(MapPoint::getPointType, req.getPointType())
                .set(MapPoint::getX, req.getX())
                .set(MapPoint::getY, req.getY())
                .set(MapPoint::getZone, req.getZone())
                .set(MapPoint::getPileType, checkPileType(req.getPointType(), req.getPileType()))
                // offline / fault 是非空列：请求没带就保持原值，不能直接写 null
                .set(req.getOffline() != null, MapPoint::getOffline, req.getOffline())
                .set(req.getFault() != null, MapPoint::getFault, req.getFault())
                .set(req.getState() != null, MapPoint::getState, req.getState())
                .set(req.getState() != null, MapPoint::getDisabled, !"启用".equals(req.getState())));
        return detail(id);
    }

    @Transactional
    public MapPointVO changeState(Long id, String state) {
        mustGet(id);
        if (!"启用".equals(state) && !"停用".equals(state)) {
            throw BizException.of(ErrCode.POINT_STATE_ILLEGAL, "点位状态只能是 启用 / 停用");
        }
        mapPointMapper.update(null, new LambdaUpdateWrapper<MapPoint>()
                .eq(MapPoint::getId, id)
                .set(MapPoint::getState, state)
                .set(MapPoint::getDisabled, !"启用".equals(state)));
        return detail(id);
    }

    @Transactional
    public void delete(Long id) {
        MapPoint mp = mustGet(id);
        Long bound = locationMapper.selectCount(new LambdaQueryWrapper<Location>()
                .eq(Location::getPointCode, mp.getCode()));
        if (bound != null && bound > 0) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "点位 " + mp.getCode() + " 已被 " + bound + " 个库位绑定，请先解绑");
        }
        mapPointMapper.deleteById(id);
    }

    public MapPointVO detail(Long id) {
        MapPoint mp = mustGet(id);
        MapPointVO vo = new MapPointVO();
        vo.setId(mp.getId());
        vo.setMapVersionId(mp.getMapVersionId());
        vo.setCode(mp.getCode());
        vo.setName(mp.getName());
        vo.setPointType(mp.getPointType());
        vo.setX(mp.getX());
        vo.setY(mp.getY());
        vo.setZone(mp.getZone());
        vo.setState(mp.getState());
        vo.setDisabled(mp.getDisabled());
        vo.setOffline(mp.getOffline());
        vo.setFault(mp.getFault());
        vo.setPileType(mp.getPileType());
        MapVersion v = mapVersionMapper.selectById(mp.getMapVersionId());
        if (v != null) {
            vo.setWarehouseCode(v.getWarehouseCode());
            vo.setVersionNo(v.getVersionNo());
        }
        List<Location> bound = locationMapper.selectList(new LambdaQueryWrapper<Location>()
                .eq(Location::getPointCode, mp.getCode()));
        vo.setBoundLocCount(bound.size());
        vo.setBoundLocCode(bound.isEmpty() ? null : bound.get(0).getCode());
        return vo;
    }

    private MapPoint mustGet(Long id) {
        MapPoint mp = mapPointMapper.selectById(id);
        if (mp == null) {
            throw BizException.of(ErrCode.POINT_NOT_FOUND, "点位 " + id + " 不存在");
        }
        return mp;
    }
}
