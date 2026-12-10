package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class RobotTaskActionReq {

    @NotBlank(message = "请选择目标状态")
    @Pattern(regexp = "执行中|已挂起|已完成|人工完成|人工取消|异常",
            message = "状态只能是 执行中 / 已挂起 / 已完成 / 人工完成 / 人工取消 / 异常")
    private String status;

    /** 重派时指定新机器人 */
    private String robotCode;

    private String remark;
}
