package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class BatchBindReq {
    @NotEmpty(message = "请选择库位")
    @Size(max = 500, message = "单次最多 500 个库位，超出请分片调用")
    private List<String> locCodes;

    @NotBlank(message = "作业点编码不能为空")
    private String pointCode;

    /** 库位所属仓库，用于定位生效地图；为空时逐个库位反查 */
    private String warehouseCode;
}
