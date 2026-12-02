package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.ZoneSaveReq;
import com.qingcang.wcs.dto.ZoneVO;
import com.qingcang.wcs.entity.Location;
import com.qingcang.wcs.entity.Shelf;
import com.qingcang.wcs.entity.Warehouse;
import com.qingcang.wcs.entity.Zone;
import com.qingcang.wcs.mapper.LocationMapper;
import com.qingcang.wcs.mapper.ShelfMapper;
import com.qingcang.wcs.mapper.WarehouseMapper;
import com.qingcang.wcs.mapper.ZoneMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ZoneService {

    private final ZoneMapper zoneMapper;
    private final WarehouseMapper warehouseMapper;
    private final ShelfMapper shelfMapper;
    private final LocationMapper locationMapper;
    private final WarehouseResolver warehouseResolver;

    public PageResult<ZoneVO> page(String keyword, String warehouseCode, String zoneType, String status,
                                   long page, long size) {
        long current = Math.max(1, page);
        long pageSize = Math.min(Math.max(1, size), 200);
        LambdaQueryWrapper<Zone> w = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.trim();
            w.and(q -> q.like(Zone::getCode, k).or().like(Zone::getName, k));
        }
        if (warehouseCode != null && !warehouseCode.isBlank()) {
            w.eq(Zone::getWarehouseCode, warehouseCode);
        }
        if (zoneType != null && !zoneType.isBlank()) {
            w.eq(Zone::getZoneType, zoneType);
        }
        if (status != null && !status.isBlank()) {
            w.eq(Zone::getStatus, status);
        }
        // 列表统一按创建时间倒序，新维护的库区排在最前
        w.orderByDesc(Zone::getCreatedAt).orderByDesc(Zone::getCode);

        Page<Zone> p = zoneMapper.selectPage(new Page<>(current, pageSize), w);
        List<Zone> rows = p.getRecords();
        if (rows.isEmpty()) {
            PageResult<ZoneVO> empty = new PageResult<>();
            empty.setTotal(p.getTotal());
            empty.setPage(current);
            empty.setSize(pageSize);
            empty.setRecords(Collections.emptyList());
            return empty;
        }

        List<String> codes = rows.stream().map(Zone::getCode).toList();
        List<String> whCodes = rows.stream().map(Zone::getWarehouseCode).distinct().toList();

        Map<String, Long> shelfMap = shelfMapper.selectList(new LambdaQueryWrapper<Shelf>()
                        .in(Shelf::getZoneCode, codes)).stream()
                .collect(Collectors.groupingBy(Shelf::getZoneCode, Collectors.counting()));
        Map<String, Long> locMap = locationMapper.selectList(new LambdaQueryWrapper<Location>()
                        .in(Location::getZoneCode, codes)).stream()
                .collect(Collectors.groupingBy(Location::getZoneCode, Collectors.counting()));
        Map<String, String> whNameMap = warehouseMapper.selectBatchIds(whCodes).stream()
                .collect(Collectors.toMap(Warehouse::getCode, Warehouse::getName, (a, b) -> a));

        List<ZoneVO> vos = rows.stream().map(z -> {
            ZoneVO vo = toVO(z);
            vo.setWarehouseName(whNameMap.get(z.getWarehouseCode()));
            vo.setShelfCount(shelfMap.getOrDefault(z.getCode(), 0L));
            vo.setLocationCount(locMap.getOrDefault(z.getCode(), 0L));
            return vo;
        }).collect(Collectors.toList());

        PageResult<ZoneVO> r = new PageResult<>();
        r.setTotal(p.getTotal());
        r.setPage(current);
        r.setSize(pageSize);
        r.setRecords(vos);
        return r;
    }

    /** 下拉用：仅返回启用库区 */
    public List<Zone> listByWarehouse(String warehouseCode) {
        LambdaQueryWrapper<Zone> w = new LambdaQueryWrapper<>();
        if (warehouseCode != null && !warehouseCode.isBlank()) {
            w.eq(Zone::getWarehouseCode, warehouseCode);
        }
        w.eq(Zone::getStatus, "启用").orderByAsc(Zone::getCode);
        return zoneMapper.selectList(w);
    }

    public ZoneVO detail(String code) {
        Zone z = mustGet(code);
        ZoneVO vo = toVO(z);
        Warehouse wh = warehouseMapper.selectById(z.getWarehouseCode());
        vo.setWarehouseName(wh == null ? null : wh.getName());
        vo.setShelfCount(shelfMapper.selectCount(new LambdaQueryWrapper<Shelf>().eq(Shelf::getZoneCode, code)));
        vo.setLocationCount(locationMapper.selectCount(new LambdaQueryWrapper<Location>().eq(Location::getZoneCode, code)));
        return vo;
    }

    @Transactional
    public ZoneVO create(ZoneSaveReq req, String operator) {
        // 单仓部署：不传仓库则落到当前仓库
        String warehouseCode = warehouseResolver.codeOrDefault(req.getWarehouseCode());
        Warehouse wh = warehouseMapper.selectById(warehouseCode);
        if (wh == null) {
            throw BizException.of(ErrCode.WH_NOT_FOUND, "仓库 " + warehouseCode + " 不存在");
        }
        String code = req.getCode() == null || req.getCode().isBlank()
                ? nextCode(warehouseCode)
                : req.getCode().trim();
        if (zoneMapper.selectById(code) != null) {
            throw BizException.of(ErrCode.ZONE_CODE_EXISTS, "库区编码 " + code + " 已存在");
        }
        Zone z = new Zone();
        z.setCode(code);
        z.setName(req.getName().trim());
        z.setWarehouseCode(warehouseCode);
        z.setZoneType(req.getZoneType());
        z.setStatus(req.getStatus() == null ? "启用" : req.getStatus());
        z.setRemark(req.getRemark());
        z.setOperator(operator);
        zoneMapper.insert(z);
        return detail(code);
    }

    @Transactional
    public ZoneVO update(String code, ZoneSaveReq req, String operator) {
        Zone z = mustGet(code);
        if (!z.getWarehouseCode().equals(req.getWarehouseCode())) {
            throw BizException.of(ErrCode.PARAM_INVALID, "库区归属仓库不可修改，请新建库区后迁移货架");
        }
        // 显式 set：remark 置空也要落库
        zoneMapper.update(null, new LambdaUpdateWrapper<Zone>()
                .eq(Zone::getCode, code)
                .set(Zone::getName, req.getName().trim())
                .set(Zone::getZoneType, req.getZoneType())
                .set(Zone::getRemark, req.getRemark())
                .set(Zone::getOperator, operator)
                .set(req.getStatus() != null, Zone::getStatus, req.getStatus()));
        return detail(code);
    }

    @Transactional
    public ZoneVO changeStatus(String code, String status, String operator) {
        Zone z = mustGet(code);
        if (!"启用".equals(status) && !"停用".equals(status)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "状态只能是 启用 / 停用");
        }
        if (status.equals(z.getStatus())) {
            return detail(code);
        }
        if ("停用".equals(status)) {
            Warehouse wh = warehouseMapper.selectById(z.getWarehouseCode());
            if (wh != null && "停用".equals(wh.getStatus())) {
                throw BizException.of(ErrCode.PARAM_INVALID, "所属仓库已停用，无需单独停用库区");
            }
        }
        zoneMapper.update(null, new LambdaUpdateWrapper<Zone>()
                .eq(Zone::getCode, code)
                .set(Zone::getStatus, status)
                .set(Zone::getOperator, operator));
        return detail(code);
    }

    @Transactional
    public void delete(String code) {
        mustGet(code);
        Long shelves = shelfMapper.selectCount(new LambdaQueryWrapper<Shelf>().eq(Shelf::getZoneCode, code));
        if (shelves != null && shelves > 0) {
            throw BizException.of(ErrCode.ZONE_HAS_SHELF, "库区 " + code + " 下仍有 " + shelves + " 个货架，禁止删除");
        }
        Long locs = locationMapper.selectCount(new LambdaQueryWrapper<Location>().eq(Location::getZoneCode, code));
        if (locs != null && locs > 0) {
            throw BizException.of(ErrCode.ZONE_HAS_LOCATION, "库区 " + code + " 下仍有 " + locs + " 个库位，禁止删除");
        }
        zoneMapper.deleteById(code);
    }

    private Zone mustGet(String code) {
        Zone z = zoneMapper.selectById(code);
        if (z == null) {
            throw BizException.of(ErrCode.ZONE_NOT_FOUND, "库区 " + code + " 不存在");
        }
        return z;
    }

    /** 编码规则：ZONE-{仓库序号}{两位流水}，冲突则顺延 */
    private String nextCode(String warehouseCode) {
        String suffix = warehouseCode.replaceAll("[^0-9A-Za-z]", "");
        if (suffix.length() > 4) {
            suffix = suffix.substring(suffix.length() - 4);
        }
        for (int i = 1; i < 100; i++) {
            String candidate = "ZONE-" + suffix + String.format("%02d", i);
            if (zoneMapper.selectById(candidate) == null) {
                return candidate;
            }
        }
        throw BizException.of(ErrCode.SYSTEM_ERROR, "库区编码生成失败，请手工指定");
    }

    private ZoneVO toVO(Zone z) {
        ZoneVO vo = new ZoneVO();
        vo.setCode(z.getCode());
        vo.setName(z.getName());
        vo.setWarehouseCode(z.getWarehouseCode());
        vo.setZoneType(z.getZoneType());
        vo.setStatus(z.getStatus());
        vo.setRemark(z.getRemark());
        vo.setOperator(z.getOperator());
        vo.setUpdatedAt(z.getUpdatedAt());
        return vo;
    }
}
