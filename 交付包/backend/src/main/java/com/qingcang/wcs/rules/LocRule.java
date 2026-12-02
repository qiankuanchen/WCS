package com.qingcang.wcs.rules;

import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.dto.LocationSaveReq;
import com.qingcang.wcs.entity.Location;

/**
 * 库位规则（《04_业务规则》§2）：类型与货架/层列一致性、层列上限、地堆高度为 0
 */
public final class LocRule {

    private LocRule() {}

    public static void checkSave(LocationSaveReq req, Integer shelfLayers, Integer shelfColumns) {
        boolean floor = "地堆库位".equals(req.getLocType());
        if (floor) {
            if (req.getShelfCode() != null || req.getLayer() != null || req.getCol() != null) {
                throw BizException.of(ErrCode.PARAM_INVALID, "地堆库位不关联货架与层列");
            }
            if (req.getHeightMm() != null && req.getHeightMm() != 0) {
                throw BizException.of(ErrCode.PARAM_INVALID, "地堆库位作业高度必须为 0");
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
        String shelf = req.getShelfCode().replace("SH-", "").replace("MH-", "");
        String l = String.format("%0" + clampDigits(layerDigits) + "d", req.getLayer());
        String c = String.format("%0" + clampDigits(colDigits) + "d", req.getCol());
        return String.format("LOC-%s-%s-%s", shelf, l, c);
    }

    /** 位数收敛到 1~3，避免出现 LOC-A01-00000001 这类脏编码 */
    public static int clampDigits(int digits) {
        return Math.min(Math.max(digits, 1), 3);
    }
}
