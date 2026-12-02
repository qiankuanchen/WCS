package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_shelf_model")
public class ShelfModel {
    @TableId(value = "code", type = IdType.INPUT)
    private String code;
    private String name;
    private String modelStyle;
    private Integer layers;
    @TableField("columns_")
    private Integer columns;
    /** 第一层距地高度(mm)：第 N 层高度 = 首层 + (N-1) × 每层实际高度 */
    private Integer firstLayerHeightMm;
    /** 每层实际高度(mm) */
    private Integer layerHeightMm;
    /** 每层可用高度(mm)，0 表示未独立配置 */
    private Integer layerUsableHeightMm;
    private Integer loadKg;
    private String status;
    /** 最后操作人 */
    private String operator;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
