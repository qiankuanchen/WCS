package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.StockVO;
import com.qingcang.wcs.entity.CarrierType;
import com.qingcang.wcs.entity.Stock;
import com.qingcang.wcs.entity.Zone;
import com.qingcang.wcs.mapper.CarrierTypeMapper;
import com.qingcang.wcs.mapper.StockMapper;
import com.qingcang.wcs.mapper.ZoneMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 库存查询与快照导出（只读域：库位 × 载具 × 物料） */
@Service
@RequiredArgsConstructor
public class StockService {

    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final StockMapper stockMapper;
    private final CarrierTypeMapper carrierTypeMapper;
    private final ZoneMapper zoneMapper;

    public PageResult<StockVO> page(String keyword, String stockStatus, String carrierType,
                                    String zoneCode, long page, long size) {
        long current = Math.max(page, 1);
        long pageSize = Math.min(Math.max(size, 1), 500);

        LambdaQueryWrapper<Stock> w = buildWrapper(keyword, stockStatus, carrierType, zoneCode);
        // 库存无 created_at，按入库时间（创建语义）倒序，最新入库排在最前
        Page<Stock> p = stockMapper.selectPage(new Page<>(current, pageSize),
                w.orderByDesc(Stock::getInTime).orderByDesc(Stock::getId));

        Map<String, String> typeNames = typeNameMap(p.getRecords().stream().map(Stock::getCarrierType).distinct().toList());
        Map<String, String> zoneNames = zoneNameMap(p.getRecords().stream().map(Stock::getZoneCode).distinct().toList());

        List<StockVO> vos = p.getRecords().stream().map(s -> {
            StockVO vo = new StockVO();
            vo.setId(s.getId());
            vo.setLocationCode(s.getLocationCode());
            vo.setWarehouseCode(s.getWarehouseCode());
            vo.setZoneCode(s.getZoneCode());
            vo.setZoneName(zoneNames.get(s.getZoneCode()));
            vo.setCarrierCode(s.getCarrierCode());
            vo.setCarrierType(s.getCarrierType());
            vo.setCarrierTypeName(typeNames.get(s.getCarrierType()));
            vo.setMaterialCode(s.getMaterialCode());
            vo.setBoxCount(s.getBoxCount());
            vo.setInTime(s.getInTime());
            vo.setStockStatus(s.getStockStatus());
            vo.setSource(s.getSource());
            vo.setLastChange(s.getLastChange());
            return vo;
        }).toList();

        PageResult<StockVO> r = new PageResult<>();
        r.setTotal(p.getTotal());
        r.setPage(p.getCurrent());
        r.setSize(p.getSize());
        r.setRecords(vos);
        return r;
    }

    /** 导出当前筛选条件下的库存快照（CSV，带 BOM 便于 Excel 直接打开） */
    public String exportCsv(String keyword, String stockStatus, String carrierType, String zoneCode) {
        List<Stock> rows = stockMapper.selectList(buildWrapper(keyword, stockStatus, carrierType, zoneCode)
                .orderByAsc(Stock::getLocationCode));
        if (rows.isEmpty()) {
            throw BizException.of(ErrCode.STOCK_NOT_FOUND, "当前筛选条件下没有库存记录");
        }
        Map<String, String> typeNames = typeNameMap(rows.stream().map(Stock::getCarrierType).distinct().toList());
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append("库位编码,仓库,库区,载具编号,载具类型,物料编码,箱数,入库时间,库存状态,入库来源,最后变动\n");
        for (Stock s : rows) {
            sb.append(csv(s.getLocationCode())).append(',')
                    .append(csv(s.getWarehouseCode())).append(',')
                    .append(csv(s.getZoneCode())).append(',')
                    .append(csv(s.getCarrierCode())).append(',')
                    .append(csv(typeNames.getOrDefault(s.getCarrierType(), s.getCarrierType()))).append(',')
                    .append(csv(s.getMaterialCode())).append(',')
                    .append(s.getBoxCount() == null ? 0 : s.getBoxCount()).append(',')
                    .append(s.getInTime() == null ? "" : DTF.format(s.getInTime())).append(',')
                    .append(csv(s.getStockStatus())).append(',')
                    .append(csv(s.getSource())).append(',')
                    .append(s.getLastChange() == null ? "" : DTF.format(s.getLastChange()))
                    .append('\n');
        }
        return sb.toString();
    }

    private LambdaQueryWrapper<Stock> buildWrapper(String keyword, String stockStatus, String carrierType, String zoneCode) {
        LambdaQueryWrapper<Stock> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            w.and(q -> q.like(Stock::getLocationCode, kw)
                    .or().like(Stock::getCarrierCode, kw)
                    .or().like(Stock::getMaterialCode, kw));
        }
        if (StringUtils.hasText(stockStatus)) {
            w.eq(Stock::getStockStatus, stockStatus);
        }
        if (StringUtils.hasText(carrierType)) {
            w.eq(Stock::getCarrierType, carrierType);
        }
        if (StringUtils.hasText(zoneCode)) {
            w.eq(Stock::getZoneCode, zoneCode);
        }
        return w;
    }

    private Map<String, String> typeNameMap(List<String> codes) {
        List<String> valid = codes.stream().filter(StringUtils::hasText).toList();
        if (valid.isEmpty()) {
            return Collections.emptyMap();
        }
        return carrierTypeMapper.selectList(new LambdaQueryWrapper<CarrierType>().in(CarrierType::getCode, valid))
                .stream().collect(Collectors.toMap(CarrierType::getCode, CarrierType::getName, (a, b) -> a));
    }

    private Map<String, String> zoneNameMap(List<String> codes) {
        List<String> valid = codes.stream().filter(StringUtils::hasText).toList();
        if (valid.isEmpty()) {
            return Collections.emptyMap();
        }
        return zoneMapper.selectList(new LambdaQueryWrapper<Zone>().in(Zone::getCode, valid))
                .stream().collect(Collectors.toMap(Zone::getCode, Zone::getName, (a, b) -> a));
    }

    private String csv(String v) {
        if (v == null) {
            return "";
        }
        String s = v.replace("\"", "\"\"");
        return s.contains(",") || s.contains("\"") ? "\"" + s + "\"" : s;
    }
}
