package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_warehouse")
public class Warehouse {
    /** 业务主键，手工指定且不可修改 */
    @TableId(value = "code", type = IdType.INPUT)
    private String code;
    private String name;
    private String org;
    private String city;
    private String address;
    /** 仓库类型：立体库 + 拣选区 / 多层货架库 / 缓存区 + 备件区 / 地堆；仅作数据记录，可空 */
    private String warehouseType;
    /** 备注，可空 */
    private String remark;
    /** 启用 / 停用 */
    private String status;
    private String operator;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
