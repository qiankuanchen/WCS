package com.qingcang.wcs.service;

import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.dto.TaskImportRow;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 手动建单的表格导入：解析 xlsx / xls / csv，并生成标准导入模板。
 * 只做格式层的事（表头映射、单元格取值），业务校验与落库在 {@link TaskService#importTasks}。
 */
@Slf4j
@Service
public class TaskExcelService {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 模板列定义：表头、列宽、是否必填、填写说明 */
    private record Column(String key, String header, int width, boolean required, String note) {
    }

    private static final List<Column> COLUMNS = List.of(
            new Column("taskNo", "WCS 订单号", 22, false, "留空由系统按「WCS+类型+8位日期+5位流水」生成，如 WCSPK2026120800001；填写则需符合该格式且未使用"),
            new Column("taskType", "任务类型", 14, true,
                    "整箱出库 / 整箱入库 / 整托出库 / 整托入库 / 单品拆码垛 / 混合拆码垛 / 整箱移库 / 整托移库 / 定向供包投线"),
            new Column("locationCode", "作业库位", 20, true, "取货点。必须是库位管理中已存在的库位编码，如 LOC-A01-01-01"),
            new Column("targetLocationCode", "目标库位", 20, true, "放货点。必须是已存在的库位编码，且不能与作业库位相同"),
            new Column("cargoType", "承载单位", 10, false, "整箱 / 整托，留空按整箱。整托任务只能派给支持整托的机型"),
            new Column("unitWeightKg", "单件重量(kg)", 13, false, "选填，整箱或整托的单件重量；用于派车时按机型载重校核"),
            new Column("spec", "规格", 20, false, "选填，箱规或托盘尺寸，如 600×400×300 / 1200×1000×1200"),
            new Column("boxCount", "件数", 8, false, "1 ~ 999 的整数，留空按 1；单位随承载单位（箱或托）"),
            new Column("priority", "优先级", 8, false, "紧急 / 普通，留空按「普通」"),
            new Column("deadlineTime", "截止时间", 20, false, "选填，格式 yyyy-MM-dd HH:mm:ss，留空表示上游未指定"),
            new Column("externalNo", "外部单号", 22, false, "选填，上游单据号，便于对账"),
            new Column("remark", "备注", 26, false, "选填")
    );

    /** 表头别名：容忍现场改过的表头，别因为多两个字整批导不进来 */
    private static final Map<String, String> HEADER_ALIAS = Map.ofEntries(
            Map.entry("wcs订单号", "taskNo"),
            Map.entry("wcs单号", "taskNo"),
            Map.entry("订单号", "taskNo"),
            Map.entry("任务号", "taskNo"),
            Map.entry("任务类型", "taskType"),
            Map.entry("类型", "taskType"),
            Map.entry("作业库位", "locationCode"),
            Map.entry("作业点位", "locationCode"),
            Map.entry("库位编码", "locationCode"),
            Map.entry("库位", "locationCode"),
            Map.entry("目标库位", "targetLocationCode"),
            Map.entry("放货库位", "targetLocationCode"),
            Map.entry("目的库位", "targetLocationCode"),
            Map.entry("承载单位", "cargoType"),
            Map.entry("整箱整托", "cargoType"),
            Map.entry("箱托", "cargoType"),
            Map.entry("单件重量(kg)", "unitWeightKg"),
            Map.entry("单件重量", "unitWeightKg"),
            Map.entry("整箱整托重量", "unitWeightKg"),
            Map.entry("重量", "unitWeightKg"),
            Map.entry("重量kg", "unitWeightKg"),
            Map.entry("规格", "spec"),
            Map.entry("载具编号", "carrierCode"),
            Map.entry("载具", "carrierCode"),
            Map.entry("箱规", "spec"),
            Map.entry("尺寸", "spec"),
            Map.entry("箱数", "boxCount"),
            Map.entry("件数", "boxCount"),
            Map.entry("优先级", "priority"),
            Map.entry("截止时间", "deadlineTime"),
            Map.entry("截止时间deadline", "deadlineTime"),
            Map.entry("deadline", "deadlineTime"),
            Map.entry("要求完成时间", "deadlineTime"),
            Map.entry("外部单号", "externalNo"),
            Map.entry("外部订单号", "externalNo"),
            Map.entry("备注", "remark")
    );

    /** 生成导入模板：第一张表带表头与示例行，第二张表是字段说明 */
    public byte[] template() {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("任务导入");
            CellStyle head = wb.createCellStyle();
            Font bold = wb.createFont();
            bold.setBold(true);
            head.setFont(bold);

            Row header = sheet.createRow(0);
            for (int i = 0; i < COLUMNS.size(); i++) {
                Column c = COLUMNS.get(i);
                Cell cell = header.createCell(i);
                cell.setCellValue(c.required() ? c.header() + "*" : c.header());
                cell.setCellStyle(head);
                sheet.setColumnWidth(i, c.width() * 256);
            }

            // 示例行：按 COLUMNS 顺序逐列填，下标必须与列定义严格对应
            Row sample = sheet.createRow(1);
            sample.createCell(0).setCellValue("");                       // WCS 订单号（留空自动生成）
            sample.createCell(1).setCellValue("整箱出库");                // 任务类型
            sample.createCell(2).setCellValue("LOC-A01-01-01");          // 作业库位（取货点）
            sample.createCell(3).setCellValue("LOC-A01-01-02");          // 目标库位（放货点）
            sample.createCell(4).setCellValue("整箱");                    // 承载单位
            sample.createCell(5).setCellValue(12.5);                     // 单件重量(kg)
            sample.createCell(6).setCellValue("600×400×300");            // 规格
            sample.createCell(7).setCellValue(1);                        // 件数
            sample.createCell(8).setCellValue("普通");                    // 优先级
            sample.createCell(9).setCellValue("2026-12-05 18:00:00");     // 截止时间
            sample.createCell(10).setCellValue("WO-20261205-0001");       // 外部单号
            sample.createCell(11).setCellValue("示例行，导入前请删除");     // 备注

            Sheet notes = wb.createSheet("填写说明");
            Row n0 = notes.createRow(0);
            n0.createCell(0).setCellValue("字段");
            n0.createCell(1).setCellValue("必填");
            n0.createCell(2).setCellValue("说明");
            n0.getCell(0).setCellStyle(head);
            n0.getCell(1).setCellStyle(head);
            n0.getCell(2).setCellStyle(head);
            notes.setColumnWidth(0, 18 * 256);
            notes.setColumnWidth(1, 8 * 256);
            notes.setColumnWidth(2, 80 * 256);
            for (int i = 0; i < COLUMNS.size(); i++) {
                Column c = COLUMNS.get(i);
                Row r = notes.createRow(i + 1);
                r.createCell(0).setCellValue(c.header());
                r.createCell(1).setCellValue(c.required() ? "是" : "否");
                r.createCell(2).setCellValue(c.note());
            }
            Row tail = notes.createRow(COLUMNS.size() + 2);
            tail.createCell(0).setCellValue("其它");
            tail.createCell(2).setCellValue("单批最多 500 行；表头顺序可以调整，但字段名需保持可识别；空行自动跳过。");

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw BizException.of(ErrCode.PARAM_INVALID, "模板生成失败：" + e.getMessage());
        }
    }

    /** 解析上传文件，返回原始行（已跳空行、已按表头映射列） */
    public List<TaskImportRow> read(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw BizException.of(ErrCode.PARAM_INVALID, "请选择要导入的表格文件");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        String lower = name.toLowerCase(Locale.ROOT);
        try {
            if (lower.endsWith(".csv") || lower.endsWith(".txt")) {
                return readCsv(new String(file.getBytes(), StandardCharsets.UTF_8));
            }
            if (lower.endsWith(".xlsx") || lower.endsWith(".xls")) {
                return readWorkbook(file);
            }
            throw BizException.of(ErrCode.PARAM_INVALID, "只支持 .xlsx / .xls / .csv 文件，当前为 " + name);
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.warn("表格解析失败：{}", name, e);
            throw BizException.of(ErrCode.PARAM_INVALID, "表格解析失败，请确认文件未损坏或加密：" + e.getMessage());
        }
    }

    private List<TaskImportRow> readWorkbook(MultipartFile file) throws IOException {
        try (Workbook wb = WorkbookFactory.create(file.getInputStream())) {
            Sheet sheet = wb.getSheetAt(0);
            Row headerRow = sheet.getRow(sheet.getFirstRowNum());
            if (headerRow == null) {
                throw BizException.of(ErrCode.PARAM_INVALID, "表格为空，缺少表头");
            }
            Map<Integer, String> colMap = new HashMap<>();
            for (int i = headerRow.getFirstCellNum(); i < headerRow.getLastCellNum(); i++) {
                String key = normalizeHeader(cellText(headerRow.getCell(i)));
                if (key != null) {
                    colMap.put(i, key);
                }
            }
            if (!colMap.containsValue("taskType") || !colMap.containsValue("locationCode")) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "表头缺少「任务类型」或「作业库位」，请下载模板后按模板填写");
            }

            List<TaskImportRow> rows = new ArrayList<>();
            for (int r = headerRow.getRowNum() + 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null || isBlank(row)) {
                    continue;
                }
                TaskImportRow item = new TaskImportRow();
                item.setRowNo(r + 1);
                for (Map.Entry<Integer, String> e : colMap.entrySet()) {
                    set(item, e.getValue(), cellText(row.getCell(e.getKey())));
                }
                rows.add(item);
            }
            return rows;
        }
    }

    private List<TaskImportRow> readCsv(String text) {
        List<String[]> table = new ArrayList<>();
        List<String> cur = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        String content = text.startsWith("\uFEFF") ? text.substring(1) : text;
        for (int i = 0; i < content.length(); i++) {
            char ch = content.charAt(i);
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < content.length() && content.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    cell.append(ch);
                }
            } else if (ch == '"') {
                quoted = true;
            } else if (ch == ',') {
                cur.add(cell.toString());
                cell.setLength(0);
            } else if (ch == '\n') {
                cur.add(cell.toString());
                cell.setLength(0);
                table.add(cur.toArray(new String[0]));
                cur = new ArrayList<>();
            } else if (ch != '\r') {
                cell.append(ch);
            }
        }
        if (cell.length() > 0 || !cur.isEmpty()) {
            cur.add(cell.toString());
            table.add(cur.toArray(new String[0]));
        }
        if (table.isEmpty()) {
            throw BizException.of(ErrCode.PARAM_INVALID, "表格为空，缺少表头");
        }

        String[] head = table.get(0);
        Map<Integer, String> colMap = new HashMap<>();
        for (int i = 0; i < head.length; i++) {
            String key = normalizeHeader(head[i]);
            if (key != null) {
                colMap.put(i, key);
            }
        }
        if (!colMap.containsValue("taskType") || !colMap.containsValue("locationCode")) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "表头缺少「任务类型」或「作业库位」，请下载模板后按模板填写");
        }

        List<TaskImportRow> rows = new ArrayList<>();
        for (int r = 1; r < table.size(); r++) {
            String[] line = table.get(r);
            boolean blank = true;
            for (String s : line) {
                if (s != null && !s.isBlank()) {
                    blank = false;
                    break;
                }
            }
            if (blank) {
                continue;
            }
            TaskImportRow item = new TaskImportRow();
            item.setRowNo(r + 1);
            for (Map.Entry<Integer, String> e : colMap.entrySet()) {
                int idx = e.getKey();
                set(item, e.getValue(), idx < line.length ? line[idx] : null);
            }
            rows.add(item);
        }
        return rows;
    }

    private static void set(TaskImportRow item, String key, String value) {
        String v = value == null ? "" : value.trim();
        if (v.isEmpty() || "—".equals(v)) {
            return;
        }
        switch (key) {
            case "taskNo" -> item.setTaskNo(v);
            case "taskType" -> item.setTaskType(v);
            case "locationCode" -> item.setLocationCode(v);
            case "targetLocationCode" -> item.setTargetLocationCode(v);
            case "cargoType" -> item.setCargoType(v);
            case "unitWeightKg" -> item.setUnitWeightKg(v);
            case "spec" -> item.setSpec(v);
            case "carrierCode" -> item.setCarrierCode(v);
            case "boxCount" -> item.setBoxCount(v);
            case "priority" -> item.setPriority(v);
            case "deadlineTime" -> item.setDeadlineTime(v);
            case "externalNo" -> item.setExternalNo(v);
            case "remark" -> item.setRemark(v);
            default -> { /* 未知列忽略 */ }
        }
    }

    /** 表头归一：去空白、去 * 与括号说明，转小写后查别名 */
    private static String normalizeHeader(String raw) {
        if (raw == null) {
            return null;
        }
        String h = raw.replace("*", "").replace("（必填）", "").replace("(必填)", "")
                .replace(" ", "").replace("\u00A0", "").trim().toLowerCase(Locale.ROOT);
        if (h.isEmpty()) {
            return null;
        }
        String key = HEADER_ALIAS.get(h);
        if (key != null) {
            return key;
        }
        // 允许「截止时间（选填）」这类带后缀的写法
        for (Map.Entry<String, String> e : HEADER_ALIAS.entrySet()) {
            if (h.startsWith(e.getKey())) {
                return e.getValue();
            }
        }
        return null;
    }

    private static boolean isBlank(Row row) {
        for (int i = row.getFirstCellNum(); i < row.getLastCellNum(); i++) {
            String v = cellText(row.getCell(i));
            if (v != null && !v.isBlank()) {
                return false;
            }
        }
        return true;
    }

    /** 单元格取值：日期按 yyyy-MM-dd HH:mm:ss 输出，数字去掉多余的 .0 */
    private static String cellText(Cell cell) {
        if (cell == null) {
            return null;
        }
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            LocalDateTime dt = cell.getLocalDateTimeCellValue();
            return dt == null ? null : dt.format(DATE_TIME);
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            double d = cell.getNumericCellValue();
            if (d == Math.floor(d) && !Double.isInfinite(d)) {
                return String.valueOf((long) d);
            }
            return String.valueOf(d);
        }
        if (cell.getCellType() == CellType.FORMULA) {
            try {
                double d = cell.getNumericCellValue();
                if (d == Math.floor(d) && !Double.isInfinite(d)) {
                    return String.valueOf((long) d);
                }
                return String.valueOf(d);
            } catch (Exception e) {
                return cell.getStringCellValue();
            }
        }
        if (cell.getCellType() == CellType.BOOLEAN) {
            return String.valueOf(cell.getBooleanCellValue());
        }
        String v = cell.getStringCellValue();
        return v == null ? null : v.trim();
    }
}
