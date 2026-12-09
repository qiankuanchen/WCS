package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.StockSnapshotConfig;
import com.qingcang.wcs.entity.CarrierType;
import com.qingcang.wcs.entity.Stock;
import com.qingcang.wcs.entity.StockSnapshot;
import com.qingcang.wcs.mapper.CarrierTypeMapper;
import com.qingcang.wcs.mapper.StockMapper;
import com.qingcang.wcs.mapper.StockSnapshotMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 库存快照：每天按配置时间生成一次 xlsx，记录归到「日志管理 → 库存快照记录」。
 * 手动导出走实时数据（前端直接下载当前筛选结果），与定时快照互不影响。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StockSnapshotService {

    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");

    private final StockSnapshotMapper snapshotMapper;
    private final StockMapper stockMapper;
    private final CarrierTypeMapper carrierTypeMapper;
    private final DispatchPolicyService policyService;

    /** 分页查询快照记录 */
    public PageResult<StockSnapshot> page(String start, String end, long page, long size) {
        LambdaQueryWrapper<StockSnapshot> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(start)) {
            w.ge(StockSnapshot::getSnapshotDate, start.trim());
        }
        if (StringUtils.hasText(end)) {
            w.le(StockSnapshot::getSnapshotDate, end.trim());
        }
        // 列表不取文件内容，避免大字段拖慢查询
        w.select(StockSnapshot.class, info -> !"file_content".equals(info.getColumn()));
        w.orderByDesc(StockSnapshot::getSnapshotDate).orderByDesc(StockSnapshot::getId);

        long pageNo = Math.max(1, page);
        long pageSize = Math.min(Math.max(1, size), 200);
        Page<StockSnapshot> p = snapshotMapper.selectPage(new Page<>(pageNo, pageSize), w);
        return PageResult.of(p);
    }

    /** 下载快照文件 */
    public StockSnapshot download(Long id) {
        StockSnapshot s = snapshotMapper.selectById(id);
        if (s == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "快照记录不存在");
        }
        if (s.getFileContent() == null || s.getFileContent().length == 0) {
            throw BizException.of(ErrCode.PARAM_INVALID, "该快照没有可用文件");
        }
        return s;
    }

    /** 删除快照记录 */
    public void delete(Long id) {
        snapshotMapper.deleteById(id);
    }

    /**
     * 立即生成一份快照（手动触发）。
     * 同一天已有记录则覆盖，避免一天堆多份。
     */
    @Transactional(rollbackFor = Exception.class)
    public StockSnapshot generateNow(String operator) {
        return generate(LocalDate.now(), "手动", operator);
    }

    /** 定时任务：每分钟检查一次是否到达配置时间，当天未生成则生成 */
    @Scheduled(cron = "0 * * * * ?")
    public void scheduledSnapshot() {
        try {
            StockSnapshotConfig cfg = getConfig();
            if (!cfg.isEnabled()) {
                return;
            }
            LocalTime target;
            try {
                target = LocalTime.parse(cfg.getGenerateTime(), HHMM);
            } catch (Exception e) {
                log.warn("库存快照时间配置不正确：{}", cfg.getGenerateTime());
                return;
            }
            LocalTime now = LocalTime.now();
            // 到达时间点后触发；同一天只生成一次（generate 内部按日期覆盖）
            if (now.getHour() != target.getHour() || now.getMinute() != target.getMinute()) {
                return;
            }
            LocalDate today = LocalDate.now();
            Long exists = snapshotMapper.selectCount(new LambdaQueryWrapper<StockSnapshot>()
                    .eq(StockSnapshot::getSnapshotDate, today.toString()));
            if (exists != null && exists > 0) {
                return;
            }
            generate(today, "定时", "scheduler");
            cleanup(cfg.getKeepDays());
        } catch (Exception e) {
            log.error("库存快照定时生成失败", e);
        }
    }

    /** 按保留天数清理历史快照 */
    private void cleanup(int keepDays) {
        if (keepDays <= 0) {
            return;
        }
        LocalDate limit = LocalDate.now().minusDays(keepDays);
        snapshotMapper.delete(new LambdaQueryWrapper<StockSnapshot>()
                .lt(StockSnapshot::getSnapshotDate, limit.toString()));
    }

    /**
     * 生成快照：查全量库存 → 写 xlsx → 落库。
     * 同一日期已有记录则先删后写（覆盖）。
     */
    @Transactional(rollbackFor = Exception.class)
    public StockSnapshot generate(LocalDate date, String triggerType, String operator) {
        List<Stock> stocks = stockMapper.selectList(new LambdaQueryWrapper<Stock>()
                .orderByAsc(Stock::getLocationCode));
        Map<String, String> typeNames = stocks.stream()
                .map(Stock::getCarrierType).filter(StringUtils::hasText).distinct()
                .collect(Collectors.toMap(c -> c, c -> {
                    CarrierType t = carrierTypeMapper.selectById(c);
                    return t == null ? c : t.getName();
                }, (a, b) -> a));

        byte[] xlsx = buildXlsx(stocks, typeNames);
        String fileName = "库存快照-" + date + ".xlsx";

        // 同一天只保留一份：先删旧记录
        snapshotMapper.delete(new LambdaQueryWrapper<StockSnapshot>()
                .eq(StockSnapshot::getSnapshotDate, date.toString()));

        StockSnapshot s = new StockSnapshot();
        s.setSnapshotDate(date.toString());
        s.setGeneratedAt(LocalDateTime.now());
        s.setRowCount(stocks.size());
        s.setFileName(fileName);
        s.setFileSize((long) xlsx.length);
        s.setFileContent(xlsx);
        s.setTriggerType(triggerType);
        s.setOperator(operator);
        snapshotMapper.insert(s);
        log.info("库存快照已生成：{}，{} 条，{} bytes，{}", fileName, stocks.size(), xlsx.length, triggerType);
        return s;
    }

    /** 生成 xlsx：表头加粗，列宽自适应，便于直接查看 */
    private byte[] buildXlsx(List<Stock> stocks, Map<String, String> typeNames) {
        String[] headers = {"库位编码", "仓库", "库区", "载具编号", "载具类型", "物料编码", "箱数", "入库时间", "库存状态", "入库来源", "最后变动"};
        int[] widths = {18, 10, 12, 14, 14, 16, 8, 20, 10, 16, 20};

        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("库存快照");

            CellStyle head = wb.createCellStyle();
            Font bold = wb.createFont();
            bold.setBold(true);
            head.setFont(bold);

            Row header = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                Cell c = header.createCell(i);
                c.setCellValue(headers[i]);
                c.setCellStyle(head);
                sheet.setColumnWidth(i, widths[i] * 256);
            }

            int r = 1;
            for (Stock s : stocks) {
                Row row = sheet.createRow(r++);
                row.createCell(0).setCellValue(nvl(s.getLocationCode()));
                row.createCell(1).setCellValue(nvl(s.getWarehouseCode()));
                row.createCell(2).setCellValue(nvl(s.getZoneCode()));
                row.createCell(3).setCellValue(nvl(s.getCarrierCode()));
                row.createCell(4).setCellValue(nvl(typeNames.getOrDefault(s.getCarrierType(), s.getCarrierType())));
                row.createCell(5).setCellValue(nvl(s.getMaterialCode()));
                row.createCell(6).setCellValue(s.getBoxCount() == null ? 0 : s.getBoxCount());
                row.createCell(7).setCellValue(s.getInTime() == null ? "" : DTF.format(s.getInTime()));
                row.createCell(8).setCellValue(nvl(s.getStockStatus()));
                row.createCell(9).setCellValue(nvl(s.getSource()));
                row.createCell(10).setCellValue(s.getLastChange() == null ? "" : DTF.format(s.getLastChange()));
            }

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw BizException.of(ErrCode.PARAM_INVALID, "库存快照生成失败：" + e.getMessage());
        }
    }

    private String nvl(String v) {
        return v == null ? "" : v;
    }

    /** 读取快照配置：启用开关、生成时间、保留天数 */
    public StockSnapshotConfig getConfig() {
        StockSnapshotConfig c = new StockSnapshotConfig();
        c.setEnabled("true".equalsIgnoreCase(policyService.value("stock_snapshot_enabled", "false")));
        String time = policyService.value("stock_snapshot_time", "02:00");
        c.setGenerateTime(StringUtils.hasText(time) ? time : "02:00");
        try {
            c.setKeepDays(Integer.parseInt(policyService.value("stock_snapshot_keep_days", "30")));
        } catch (NumberFormatException e) {
            c.setKeepDays(30);
        }
        return c;
    }

    /** 保存快照配置 */
    public StockSnapshotConfig saveConfig(StockSnapshotConfig cfg, String operator) {
        if (cfg.getGenerateTime() == null || !cfg.getGenerateTime().matches("^([01]\\d|2[0-3]):[0-5]\\d$")) {
            throw BizException.of(ErrCode.PARAM_INVALID, "生成时间格式应为 HH:mm，如 02:00");
        }
        if (cfg.getKeepDays() < 0 || cfg.getKeepDays() > 3650) {
            throw BizException.of(ErrCode.PARAM_INVALID, "保留天数需在 0 ~ 3650 之间（0 表示不清理）");
        }
        policyService.save("stock_snapshot_enabled", String.valueOf(cfg.isEnabled()), operator);
        policyService.save("stock_snapshot_time", cfg.getGenerateTime(), operator);
        policyService.save("stock_snapshot_keep_days", String.valueOf(cfg.getKeepDays()), operator);
        return getConfig();
    }
}
