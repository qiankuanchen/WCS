package com.qingcang.wcs.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 自身库位保存：载货位归属到具体机器人（同型号多台各自一套）。
 * 单个维护时给 robotCode + layer + gridRow + gridCol；
 * 批量铺满时给 robotCodes（可多选）+ layers + rowsPerLayer + colsPerLayer。
 */
@Data
public class SelfSlotSaveReq {

    private String whCode;

    /** 归属机器人 → t_robot.code（单条维护必填；批量生成改用 robotCodes） */
    private String robotCode;

    /** 型号：由机器人带出，用于冗余与校验，可不传 */
    private String modelCode;

    /* ---------- 批量铺满参数（仅生成接口使用） ---------- */

    /** 批量生成时人工勾选的机器人编码列表；含特殊值 ALL 表示全部机器人 */
    private java.util.List<String> robotCodes;

    /** 批量生成时按型号过滤候选机器人（选填，仅前端筛选用，服务端以 robotCodes 为准） */
    private String filterModelCode;

    /** 单条维护：层号 */
    @Min(value = 1, message = "层从 1 开始")
    private Integer layer;

    /** 单条维护：层内行号 */
    @Min(value = 1, message = "层内行从 1 开始")
    private Integer gridRow;

    /** 单条维护：层内列号 */
    @Min(value = 1, message = "层内列从 1 开始")
    private Integer gridCol;

    /** 总层数 */
    @Min(value = 1, message = "层数至少为 1")
    @Max(value = 20, message = "层数不超过 20")
    private Integer layers;

    /** 每层行数（分格行） */
    @Min(value = 1, message = "每层行数至少为 1")
    @Max(value = 10, message = "每层行数不超过 10")
    private Integer rowsPerLayer;

    /** 每层列数（分格列） */
    @Min(value = 1, message = "每层列数至少为 1")
    @Max(value = 20, message = "每层列数不超过 20")
    private Integer colsPerLayer;

    @Pattern(regexp = "不锁定|取放箱时锁定|常驻锁定", message = "锁定规则只能是 不锁定 / 取放箱时锁定 / 常驻锁定")
    private String lockRule;

    @Size(max = 255, message = "备注不超过 255 字")
    private String remark;
}
