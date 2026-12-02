package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** 地图线边：有向边，连接 起点→终点；反向通行需另建反向线边。带通行开关、车头朝向与允许机型 */
@Data
@TableName("t_map_line")
public class MapLine {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long mapVersionId;
    private String lineCode;
    private String fromPoint;
    private String toPoint;
    private Boolean forwardOn;
    private Boolean backwardOn;
    /** 正向（起点→终点）允许行驶机型，逗号分隔，空=全部 */
    private String allowModels;
    /** 正向车头朝向：自动 / 上 / 下 / 左 / 右，路径规划时约束本体朝向 */
    private String heading;
    /** 反向（终点→起点）车头朝向，仅双向时生效 */
    private String headingBack;
    /** 反向（终点→起点）允许行驶机型，空=全部 */
    private String allowModelsBack;
}
