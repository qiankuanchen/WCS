package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class MapVersionSaveReq {
    private String warehouseCode;

    @NotBlank(message = "版本号不能为空")
    @Pattern(regexp = "^MAP-V[0-9]{1,4}$", message = "版本号格式为 MAP-V{数字}，如 MAP-V12")
    private String versionNo;

    @NotBlank(message = "文件名不能为空")
    @Size(max = 128, message = "文件名不超过 128 字")
    private String fileName;

    private String floor;

    private String scanDevice;

    private Integer pointCount;

    private Integer lineCount;

    private String fileSize;

    @Pattern(regexp = "生效|失效", message = "状态只能是 生效 / 失效")
    private String status;
}
