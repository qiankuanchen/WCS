package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_map_version")
public class MapVersion {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String warehouseCode;
    private String fileName;
    private String versionNo;
    private String floor;
    private String scanDevice;
    private Integer pointCount;
    private Integer lineCount;
    private String fileSize;
    private LocalDateTime scannedAt;
    /** 生效 / 失效 */
    private String status;
    /** 地图比例：1 米对应多少画布像素，用于把线边像素距离换算成实际米数 */
    private java.math.BigDecimal pxPerMeter;
    /** 画布宽（地图坐标 px）：点位坐标超过它就会跑到画布外 */
    private Integer canvasW;
    /** 画布高（地图坐标 px） */
    private Integer canvasH;
}
