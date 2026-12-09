package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.StockAdjustReq;
import com.qingcang.wcs.dto.StockVO;
import com.qingcang.wcs.entity.CarrierType;
import com.qingcang.wcs.entity.JobLog;
import com.qingcang.wcs.entity.Stock;
import com.qingcang.wcs.entity.Zone;
import com.qingcang.wcs.mapper.CarrierTypeMapper;
import com.qingcang.wcs.mapper.JobLogMapper;
import com.qingcang.wcs.mapper.StockMapper;
import com.qingcang.wcs.mapper.ZoneMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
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
    private final JobLogMapper jobLogMapper;

    /**
     * 库存人工调整：盘盈增加箱数，盘亏减少箱数。
     * <ul>
     *   <li>盘亏数量不能大于当前箱数</li>
     *   <li>调整后箱数为 0 时，库存转为「空闲」并清空载具与物料（该库位实际已空）</li>
     *   <li>每次调整写一条作业日志，记录调整前后箱数</li>
     * </ul>
     */
    @Transactional(rollbackFor = Exception.class)
    public StockVO adjust(StockAdjustReq req, String operator) {
        String locCode = req.getLocationCode().trim();
        Stock s = stockMapper.selectOne(new LambdaQueryWrapper<Stock>().eq(Stock::getLocationCode, locCode));
        if (s == null) {
            throw BizException.of(ErrCode.STOCK_NOT_FOUND, "库位 " + locCode + " 没有库存记录，请先在库位中建立库存");
        }
        boolean gain = "盘盈".equals(req.getAdjustType());
        int before = s.getBoxCount() == null ? 0 : s.getBoxCount();
        int delta = req.getBoxCount();
        int after = gain ? before + delta : before - delta;
        if (after < 0) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "盘亏 " + delta + " 箱超过当前库存 " + before + " 箱，请重新填写");
        }
        if (delta == 0) {
            throw BizException.of(ErrCode.PARAM_INVALID, "调整箱数必须大于 0");
        }

        Stock patch = new Stock();
        patch.setId(s.getId());
        patch.setBoxCount(after);
        patch.setLastChange(LocalDateTime.now());
        if (after == 0) {
            // 库存清零：库位回到空闲，载具与物料随之清空，避免留下无箱数的占用行
            patch.setStockStatus("空闲");
            patch.setCarrierCode(null);
            patch.setCarrierType(null);
            patch.setMaterialCode(null);
            patch.setInTime(null);
        }
        // updateById 会忽略 null，清零场景需显式置空
        if (after == 0) {
            stockMapper.update(null, new LambdaUpdateWrapper<Stock>()
                    .eq(Stock::getId, s.getId())
                    .set(Stock::getBoxCount, 0)
                    .set(Stock::getStockStatus, "空闲")
                    .set(Stock::getCarrierCode, null)
                    .set(Stock::getCarrierType, null)
                    .set(Stock::getMaterialCode, null)
                    .set(Stock::getInTime, null)
                    .set(Stock::getLastChange, LocalDateTime.now()));
        } else {
            stockMapper.updateById(patch);
        }

        appendAdjustLog(locCode, gain, before, after, delta, req.getRemark(), operator);

        Map<String, String> typeNames = typeNameMap(
                java.util.Collections.singletonList(s.getCarrierType()));
        Map<String, String> zoneNames = typeNameMapZone(s.getZoneCode());
        Stock fresh = stockMapper.selectById(s.getId());
        StockVO vo = new StockVO();
        vo.setId(fresh.getId());
        vo.setLocationCode(fresh.getLocationCode());
        vo.setWarehouseCode(fresh.getWarehouseCode());
        vo.setZoneCode(fresh.getZoneCode());
        vo.setZoneName(zoneNames.get(fresh.getZoneCode()));
        vo.setCarrierCode(fresh.getCarrierCode());
        vo.setCarrierType(fresh.getCarrierType());
        vo.setCarrierTypeName(typeNames.get(fresh.getCarrierType()));
        vo.setMaterialCode(fresh.getMaterialCode());
        vo.setBoxCount(fresh.getBoxCount());
        vo.setInTime(fresh.getInTime());
        vo.setStockStatus(fresh.getStockStatus());
        vo.setSource(fresh.getSource());
        vo.setLastChange(fresh.getLastChange());
        return vo;
    }

    private Map<String, String> typeNameMapZone(String zoneCode) {
        return zoneNameMap(zoneCode == null ? List.of() : List.of(zoneCode));
    }

    /** 调整留痕：写入作业日志，便于库存对账时追溯是谁、什么时候、改了多少 */
    private void appendAdjustLog(String locCode, boolean gain, int before, int after,
                                 int delta, String remark, String operator) {
        JobLog lg = new JobLog();
        lg.setLogTime(LocalDateTime.now());
        lg.setLogType("操作");
        lg.setLevel("INFO");
        lg.setContent(String.format("库存人工调整（%s）库位 %s：%d 箱 → %d 箱（%s %d 箱）%s",
                gain ? "盘盈" : "盘亏", locCode, before, after,
                gain ? "+" : "-", delta,
                StringUtils.hasText(remark) ? "；备注：" + remark.trim() : ""));
        lg.setSource("WCS");
        lg.setDetail("locationCode=" + locCode + ";type=" + (gain ? "盘盈" : "盘亏")
                + ";before=" + before + ";after=" + after + ";delta=" + delta);
        lg.setOperator(operator);
        jobLogMapper.insert(lg);
    }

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
