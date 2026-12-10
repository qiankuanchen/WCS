package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("t_map_point")
public class MapPoint {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long mapVersionId;
    private String code;
    private String name;
    private String pointType;
    private Integer x;
    private Integer y;
    private String zone;
    private String state;
    /** 检修禁用：不可派单、不可绑定 */
    private Boolean disabled;
    /** 仅充电桩：人工下线 */
    private Boolean offline;
    /** 仅充电桩：人工标记故障 */
    private Boolean fault;
    /** 仅充电桩：充电桩类型编码 → t_pile_type.code，空 = 未设置 */
    private String pileType;
    private String attrsJson;

    /** 展示坐标（原点左下，Y 向上）；非表字段，避免 MyBatis-Plus 当列映射 */
    @TableField(exist = false)
    private Integer displayY;

    public Integer getDisplayY() {
        return y == null ? null : 700 - y;
    }

    public void setDisplayY(Integer displayY) {
        this.displayY = displayY;
    }
}
