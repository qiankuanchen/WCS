package com.qingcang.wcs.dto;

import lombok.Data;

@Data
public class MapPointBrief {
    private String code;
    private String name;
    private String type;
    private String zone;
    private Integer x;
    private Integer y;
    /** 展示坐标 Y = 700 - y（原点左下） */
    private Integer displayY;
}
