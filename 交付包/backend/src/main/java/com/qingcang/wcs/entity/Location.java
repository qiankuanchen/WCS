package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_location")
public class Location {
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 系统生成，不可修改 */
    private String code;
    /** 货架库位 / 地堆库位 */
    private String locType;
    private String shelfCode;
    private Integer layer;
    private Integer col;
    /** 所属仓库：冗余字段，随 zoneCode 推导（仓库 → 库区 → 库位），便于按仓筛选 */
    private String warehouseCode;
    private String zoneCode;
    private Integer heightMm;
    /** 作业点（可空）；一个库位只保留一个，可被多个库位共用 */
    private String pointCode;
    /** 作业面：左 / 右（按巷道模板生成绑定时写入），取放货时据此判定机器人站哪一侧 */
    private String workSide;
    /** 所属巷道（绑定生成时写入，用于唯一性判定与按巷道检索） */
    private String aisleCode;
    private LocalDateTime pointBindAt;
    private String pointBindBy;
    /** 换地图版本后绑定失效标记 */
    private Boolean bindInvalid;
    private String status;
    private String remark;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    @Version
    private Integer version;

    public boolean bound() {
        return pointCode != null && !pointCode.isBlank();
    }
}
