package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_shelf")
public class Shelf {
    @TableId(value = "code", type = IdType.INPUT)
    private String code;
    private String name;
    /** 关联 t_shelf_model.code */
    private String modelCode;
    private String warehouseCode;
    /** 关联 t_zone.code，仓库由库区推导 */
    private String zoneCode;
    private Integer layers;
    /** 列数；表字段为 columns_，避开数据库保留字 columns */
    @TableField("columns_")
    private Integer columns;
    /** 第一层距地高度(mm)：来自货架型号，第 N 层 = 首层 + (N-1) × 每层高度 */
    private Integer firstLayerHeightMm;
    /** 每层作业高度：货架库位 height = 首层高度 + (layer-1) × layerHeightMm */
    private Integer layerHeightMm;
    /** 库位编码层号位数（1~3） */
    private Integer locLayerDigits;
    /** 库位编码列号位数（1~3） */
    private Integer locColDigits;
    /** 库位编码中的货架序号位数（1~3），控制 LOC-{货架尾号}-层-列 的货架段补零 */
    private Integer locShelfNoDigits;
    private String status;
    private String remark;
    private String operator;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public int layerDigits() {
        return locLayerDigits == null ? 2 : locLayerDigits;
    }

    public int colDigits() {
        return locColDigits == null ? 2 : locColDigits;
    }

    /** 货架序号位数：LOC-{货架尾号}-层-列 里货架段的补零位数 */
    public int shelfNoDigits() {
        return locShelfNoDigits == null ? 2 : locShelfNoDigits;
    }

    /** 该层应有的作业高度：第一层为距地高度，往上按每层高度累加 */
    public int heightOfLayer(int layer) {
        int first = firstLayerHeightMm == null ? 0 : firstLayerHeightMm;
        int step = layerHeightMm == null ? 0 : layerHeightMm;
        return first + step * Math.max(0, layer - 1);
    }
}
