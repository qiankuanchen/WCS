package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class BatchUnbindReq {
    @NotEmpty(message = "请选择库位")
    @Size(max = 500, message = "单次最多 500 个库位")
    private List<String> locCodes;
}
