package com.qingcang.wcs.rules;

import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.dto.LocationSaveReq;
import com.qingcang.wcs.entity.Location;

/**
 * 库位规则（《04_业务规则》§2）：类型与货架/层列一致性、层列上限；
 * 地堆库位的作业高度可单独设置（不再强制为 0），货架库位按货架层高推算。
 */
public final class LocRule {

    private LocRule() {}

    public static void checkSave(LocationSaveReq req, Integer shelfLayers, Integer shelfColumns) {
        boolean floor = "地堆库位".equals(req.getLocType());
        if (floor) {
            if (req.getShelfCode() != null || req.getLayer() != null || req.getCol() != null) {
                throw BizException.of(ErrCode.PARAM_INVALID, "地堆库位不关联货架与层列");
            }
            if (req.getHeightMm() != null && req.getHeightMm() < 0) {
                throw BizException.of(ErrCode.PARAM_INVALID, "地堆库位作业高度不能为负");
            }
            return;
        }
        if (req.getShelfCode() == null || req.getLayer() == null || req.getCol() == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "货架库位必须指定货架、层、列");
        }
        if (shelfLayers != null && req.getLayer() > shelfLayers) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "层数超出货架上限（" + shelfLayers + " 层）");
        }
        if (shelfColumns != null && req.getCol() > shelfColumns) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "列数超出货架上限（" + shelfColumns + " 列）");
        }
    }

    public static void checkEditable(Location old, LocationSaveReq req) {
        if (!old.getLocType().equals(req.getLocType())) {
            throw BizException.of(ErrCode.PARAM_INVALID, "库位类型不可变更，请新增库位");
        }
    }

    /** 编码生成：货架库位 LOC-{货架}-{层:2}-{列:2}；地堆库位 LOC-FLOOR-{排:2}-{位:2} */
    public static String buildCode(LocationSaveReq req) {
        return buildCode(req, 2, 2);
    }

    /** 编码生成（位数可配）：层号 / 列号按货架设定的位数补零，如 2 位 → 01、3 位 → 001 */
    public static String buildCode(LocationSaveReq req, int layerDigits, int colDigits) {
        if ("地堆库位".equals(req.getLocType())) {
            return null; // 地堆编码由调用方按排位传入
        }
        return buildShelfCode(req.getShelfCode(), req.getLayer(), req.getCol(), layerDigits, colDigits);
    }

    /**
     * 货架库位编码：<b>货架编码 + 层号 + 列号</b>。
     * 货架编码本身已包含前缀与起始货架序号（如 SH-A01），
     * 层号、列号按各自位数补零后接在后面，如 SH-A01-03-08。
     */
    public static String buildShelfCode(String shelfCode, Integer layer, Integer col,
                                        int layerDigits, int colDigits) {
        String l = String.format("%0" + clampDigits(layerDigits) + "d", layer == null ? 0 : layer);
        String c = String.format("%0" + clampDigits(colDigits) + "d", col == null ? 0 : col);
        return shelfCode.trim() + "-" + l + "-" + c;
    }

    /**
     * 地堆库位编码：<b>前缀（可空）+ 排号-位号</b>。
     * 例：前缀 LOC-FLOOR、排 5、位 3 → LOC-FLOOR-05-03；前缀为空 → 05-03
     */
    public static String buildPileCode(String prefix, int row, int pos, int rowDigits, int colDigits) {
        String body = String.format("%0" + clampDigits(rowDigits) + "d-%0" + clampDigits(colDigits) + "d", row, pos);
        String p = prefix == null ? "" : prefix.trim().toUpperCase();
        if (p.isEmpty()) {
            return body;
        }
        String head = p.endsWith("-") ? p.substring(0, p.length() - 1) : p;
        return head + "-" + body;
    }

    /** 位数收敛到 1~3，避免出现 LOC-A01-00000001 这类脏编码 */
    public static int clampDigits(int digits) {
        return Math.min(Math.max(digits, 1), 3);
    }
}
