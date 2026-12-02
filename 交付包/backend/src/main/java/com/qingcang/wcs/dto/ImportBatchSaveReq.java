package com.qingcang.wcs.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class ImportBatchSaveReq {

    @NotBlank(message = "请选择建单方式")
    @Pattern(regexp = "订单生成|Excel 导入", message = "建单方式只能是 订单生成 / Excel 导入")
    private String mode;

    @NotBlank(message = "请填写源文件或订单范围")
    private String rangeText;

    @Min(value = 1, message = "提交行数至少 1")
    private Integer rowCount;

    @Min(value = 0, message = "通过行数不能为负")
    private Integer okCount;

    @Min(value = 0, message = "失败行数不能为负")
    private Integer failCount;

    @Min(value = 0, message = "重复拦截行数不能为负")
    private Integer dupCount;

    private String remark;
}
