package com.qingcang.wcs.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.Map;

/** 调度策略参数：items 为「参数键 → 参数值」，前端字段元数据固定，未返回的键取基线值 */
@Data
public class DispatchPolicyVO {

    private String whCode;

    private Map<String, String> items;

    private String updatedBy;

    private LocalDateTime updatedAt;
}
