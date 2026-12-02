package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** 地图区域（原型 P14 中控地图）：拖框新建，编码由类型缩写 + 三位数字生成 */
@Data
@TableName("t_map_zone")
public class MapZone {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long mapVersionId;
    private String code;
    private String name;
    /** 作业区 / 交接区 / 充电区 / 缓存区 / 归巢区 */
    private String zoneType;
    private Integer x;
    private Integer y;
    private Integer w;
    private Integer h;
    /** 归巢区 / 停放区：可显隐但不可删除 */
    private Boolean fixedZone;
}
