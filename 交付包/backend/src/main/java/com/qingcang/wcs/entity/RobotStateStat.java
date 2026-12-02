package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;

/** 机器人运行态时长日汇总：闲忙统计按「每台机器人在区间内各状态的持续时长累计」计算 */
@Data
@TableName("t_robot_state_stat")
public class RobotStateStat {
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private String robotCode;
    private LocalDate statDate;
    /** 空闲 / 调度中 / 作业中 / 充电 / 离线 / 异常 */
    private String runState;
    /** 当日该状态持续秒数 */
    private Integer durationSec;
}
