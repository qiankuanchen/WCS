package com.qingcang.wcs.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class LocationSaveReq {
    @NotBlank(message = "库位类型不能为空")
    @Pattern(regexp = "货架库位|地堆库位", message = "库位类型只能是 货架库位 / 地堆库位")
    private String locType;

    private String shelfCode;
    private Integer layer;
    private Integer col;
    private String face;
    private String aisle;

    @NotBlank(message = "所属库区不能为空")
    private String zoneCode;

    @Min(value = 0, message = "作业高度不能为负")
    private Integer heightMm;

    private String status;
    private String remark;
}
