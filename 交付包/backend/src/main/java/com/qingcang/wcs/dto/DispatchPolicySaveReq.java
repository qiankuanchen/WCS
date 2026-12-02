package com.qingcang.wcs.dto;

import lombok.Data;

import java.util.Map;

/** 调度策略保存：items 全量提交，pushOnly=true 时只下发上位机策略不落库 */
@Data
public class DispatchPolicySaveReq {

    private String whCode;

    private Map<String, String> items;

    private Boolean pushOnly;
}
