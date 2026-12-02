package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class BindPointReq {
    @NotBlank(message = "作业点编码不能为空")
    private String pointCode;
}
