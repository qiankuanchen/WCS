package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 库存快照记录：每天一份 xlsx，文件内容存库，支持回下载 */
@Data
@TableName("t_stock_snapshot")
public class StockSnapshot {
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 快照日期 yyyy-MM-dd */
    private String snapshotDate;
    private LocalDateTime generatedAt;
    private Integer rowCount;
    private String fileName;
    private Long fileSize;
    /** xlsx 二进制内容 */
    private byte[] fileContent;
    /** 定时 / 手动 */
    private String triggerType;
    private String operator;
}
