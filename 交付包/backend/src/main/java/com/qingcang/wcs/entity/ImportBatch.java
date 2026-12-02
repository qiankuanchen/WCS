package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 手动建单 / 导入批次（原型 P02） */
@Data
@TableName("t_import_batch")
public class ImportBatch {
    @TableId(value = "batch_no", type = IdType.INPUT)
    private String batchNo;
    /** 订单生成 / Excel 导入 */
    private String mode;
    private String rangeText;
    private Integer rowCount;
    private Integer okCount;
    private Integer failCount;
    private Integer dupCount;
    private LocalDateTime createdAt;
    private String operator;
    /** 已完成 / 部分失败 / 失败 */
    private String status;
    private String remark;
}
