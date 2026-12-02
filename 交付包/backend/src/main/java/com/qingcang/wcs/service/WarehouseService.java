package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.WarehouseSaveReq;
import com.qingcang.wcs.dto.WarehouseVO;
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
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class WarehouseService {

    private final WarehouseMapper warehouseMapper;
    private final ZoneMapper zoneMapper;
    private final ShelfMapper shelfMapper;
    private final LocationMapper locationMapper;

    public PageResult<WarehouseVO> page(String keyword, String status, String warehouseType,
                                       long page, long size) {
        // 分页参数收敛：页码不小于 1，页大小限制在 1~200（对齐接口契约），避免恶意大页拖垮数据库
        long current = Math.max(page, 1);
        long pageSize = Math.min(Math.max(size, 1), 200);

        LambdaQueryWrapper<Warehouse> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            w.and(q -> q.like(Warehouse::getCode, kw)
                    .or().like(Warehouse::getName, kw)
                    .or().like(Warehouse::getAddress, kw));
        }
        if (StringUtils.hasText(status)) {
            w.eq(Warehouse::getStatus, status);
        }
        if (StringUtils.hasText(warehouseType)) {
            w.eq(Warehouse::getWarehouseType, warehouseType);
        }
        // 列表统一按创建时间倒序，新维护的仓库排在最前
        w.orderByDesc(Warehouse::getCreatedAt).orderByDesc(Warehouse::getCode);

        Page<Warehouse> p = warehouseMapper.selectPage(new Page<>(current, pageSize), w);

        // 启用库区数一次聚合取回，避免逐行 count 造成 N+1 查询
        List<String> codes = p.getRecords().stream().map(Warehouse::getCode).toList();
        Map<String, Long> activeZoneMap = codes.isEmpty()
                ? Collections.emptyMap()
                : zoneMapper.selectList(new LambdaQueryWrapper<Zone>()
                        .in(Zone::getWarehouseCode, codes)
                        .eq(Zone::getStatus, "启用"))
                .stream()
                .collect(Collectors.groupingBy(Zone::getWarehouseCode, Collectors.counting()));

        // 关联规模：库区 / 货架 / 库位都带 warehouse_code，直接分组统计
        Map<String, Long> zoneMap = codes.isEmpty() ? Collections.emptyMap()
                : zoneMapper.selectList(new LambdaQueryWrapper<Zone>().in(Zone::getWarehouseCode, codes))
                .stream().collect(Collectors.groupingBy(Zone::getWarehouseCode, Collectors.counting()));
        Map<String, Long> shelfMap = codes.isEmpty() ? Collections.emptyMap()
                : shelfMapper.selectList(new LambdaQueryWrapper<Shelf>().in(Shelf::getWarehouseCode, codes))
                .stream().collect(Collectors.groupingBy(Shelf::getWarehouseCode, Collectors.counting()));
        Map<String, Long> locMap = codes.isEmpty() ? Collections.emptyMap()
                : locationMapper.selectList(new LambdaQueryWrapper<Location>().in(Location::getWarehouseCode, codes))
                .stream().collect(Collectors.groupingBy(Location::getWarehouseCode, Collectors.counting()));

        List<WarehouseVO> vos = p.getRecords().stream()
                .map(x -> {
                    WarehouseVO vo = toVO(x, activeZoneMap.getOrDefault(x.getCode(), 0L));
                    vo.setZoneCount(zoneMap.getOrDefault(x.getCode(), 0L));
                    vo.setShelfCount(shelfMap.getOrDefault(x.getCode(), 0L));
                    vo.setLocationCount(locMap.getOrDefault(x.getCode(), 0L));
                    return vo;
                })
                .toList();
        PageResult<WarehouseVO> r = new PageResult<>();
        r.setTotal(p.getTotal());
        r.setPage(p.getCurrent());
        r.setSize(p.getSize());
        r.setRecords(vos);
        return r;
    }

    public WarehouseVO detail(String code) {
        return toVO(get(code));
    }

    @Transactional(rollbackFor = Exception.class)
    public WarehouseVO create(WarehouseSaveReq req, String operator) {
        if (!StringUtils.hasText(req.getCode())) {
            throw BizException.of(ErrCode.PARAM_INVALID, "仓库编码不能为空");
        }
        if (warehouseMapper.selectById(req.getCode()) != null) {
            throw BizException.of(ErrCode.WH_CODE_EXISTS, "仓库编码 " + req.getCode() + " 已存在");
        }
        Warehouse w = new Warehouse();
        w.setCode(req.getCode());
        w.setName(req.getName());
        // 所属组织已停用录入：不传则留空，历史数据不做清理
        w.setOrg(StringUtils.hasText(req.getOrg()) ? req.getOrg() : null);
        w.setCity(req.getCity());
        w.setAddress(req.getAddress());
        // 仓库类型仅作数据记录，允许留空
        w.setWarehouseType(StringUtils.hasText(req.getWarehouseType()) ? req.getWarehouseType() : null);
        w.setRemark(req.getRemark());
        // 新增默认启用：与原型「状态默认启用」一致
        w.setStatus(StringUtils.hasText(req.getStatus()) ? req.getStatus() : "启用");
        w.setOperator(operator);
        w.setCreatedAt(LocalDateTime.now());
        w.setUpdatedAt(LocalDateTime.now());
        warehouseMapper.insert(w);
        return toVO(w);
    }

    @Transactional(rollbackFor = Exception.class)
    public WarehouseVO update(String code, WarehouseSaveReq req, String operator) {
        Warehouse old = get(code);
        // 编码不可改：忽略入参 code，主键以路径参数为准
        // 用显式 set 而非 updateById：后者默认忽略 null，会导致「清空地址 / 备注」不生效
        LambdaUpdateWrapper<Warehouse> u = new LambdaUpdateWrapper<Warehouse>()
                .eq(Warehouse::getCode, code)
                .set(Warehouse::getName, req.getName())
                .set(Warehouse::getCity, req.getCity())
                .set(Warehouse::getAddress, req.getAddress())
                .set(Warehouse::getWarehouseType,
                        StringUtils.hasText(req.getWarehouseType()) ? req.getWarehouseType() : null)
                .set(Warehouse::getRemark, req.getRemark())
                .set(Warehouse::getOperator, operator)
                .set(Warehouse::getUpdatedAt, LocalDateTime.now());
        // 所属组织已停用录入：传了才改，编辑时不覆盖历史值
        if (StringUtils.hasText(req.getOrg())) {
            u.set(Warehouse::getOrg, req.getOrg());
        }

        if (StringUtils.hasText(req.getStatus()) && !req.getStatus().equals(old.getStatus())) {
            if ("停用".equals(req.getStatus())) {
                checkCanDisable(code);
            }
            u.set(Warehouse::getStatus, req.getStatus());
        }
        warehouseMapper.update(null, u);
        return toVO(get(code));
    }

    /** 停用 / 启用：停用前须先停用该仓全部库区 */
    @Transactional(rollbackFor = Exception.class)
    public WarehouseVO changeStatus(String code, String status, String operator) {
        if (!"启用".equals(status) && !"停用".equals(status)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "状态只能是 启用 / 停用");
        }
        Warehouse old = get(code);
        if (status.equals(old.getStatus())) {
            return toVO(old);   // 幂等
        }
        if ("停用".equals(status)) {
            checkCanDisable(code);
        }
        Warehouse patch = new Warehouse();
        patch.setCode(code);
        patch.setStatus(status);
        patch.setOperator(operator);
        patch.setUpdatedAt(LocalDateTime.now());
        warehouseMapper.updateById(patch);
        return toVO(get(code));
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(String code) {
        get(code);
        Long zoneCount = zoneMapper.selectCount(new LambdaQueryWrapper<Zone>()
                .eq(Zone::getWarehouseCode, code));
        if (zoneCount != null && zoneCount > 0) {
            throw BizException.of(ErrCode.WH_HAS_ZONE, "仓库 " + code + " 下仍有 " + zoneCount + " 个库区，禁止删除");
        }
        warehouseMapper.deleteById(code);
    }

    // ---------------- 内部 ----------------
    private Warehouse get(String code) {
        Warehouse w = warehouseMapper.selectById(code);
        if (w == null) {
            throw BizException.of(ErrCode.WH_NOT_FOUND, "仓库 " + code + " 不存在");
        }
        return w;
    }

    private void checkCanDisable(String code) {
        Long active = zoneMapper.selectCount(new LambdaQueryWrapper<Zone>()
                .eq(Zone::getWarehouseCode, code)
                .eq(Zone::getStatus, "启用"));
        if (active != null && active > 0) {
            throw BizException.of(ErrCode.WH_HAS_ACTIVE_ZONE,
                    "仓库 " + code + " 下仍有 " + active + " 个启用中的库区，请先停用全部库区再停用仓库");
        }
    }

    private WarehouseVO toVO(Warehouse w) {
        Long active = zoneMapper.selectCount(new LambdaQueryWrapper<Zone>()
                .eq(Zone::getWarehouseCode, w.getCode())
                .eq(Zone::getStatus, "启用"));
        return toVO(w, active == null ? 0L : active);
    }

    private WarehouseVO toVO(Warehouse w, long activeZoneCount) {
        WarehouseVO vo = new WarehouseVO();
        vo.setCode(w.getCode());
        vo.setName(w.getName());
        vo.setOrg(w.getOrg());
        vo.setCity(w.getCity());
        vo.setAddress(w.getAddress());
        vo.setWarehouseType(w.getWarehouseType());
        vo.setRemark(w.getRemark());
        vo.setStatus(w.getStatus());
        vo.setOperator(w.getOperator());
        vo.setUpdatedAt(w.getUpdatedAt());
        vo.setActiveZoneCount(activeZoneCount);
        return vo;
    }
}
