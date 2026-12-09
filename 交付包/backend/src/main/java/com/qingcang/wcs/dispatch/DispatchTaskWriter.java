package com.qingcang.wcs.dispatch;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.qingcang.wcs.common.Uid;
import com.qingcang.wcs.entity.Robot;
import com.qingcang.wcs.entity.RobotTask;
import com.qingcang.wcs.entity.Task;
import com.qingcang.wcs.mapper.RobotMapper;
import com.qingcang.wcs.mapper.RobotTaskMapper;
import com.qingcang.wcs.mapper.TaskMapper;
import com.qingcang.wcs.realtime.RealtimePublisher;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 单条派车落库：独立 Bean 承载事务。
 * <p>
 * 为什么单独拆出来：DispatchEngine 内部自调用 @Transactional 方法不会走代理，事务不生效；
 * 拆成独立 Bean 由 Spring 注入调用，才能保证"一条机器人任务 + 任务池回写"原子完成。
 */
@Component
@RequiredArgsConstructor
public class DispatchTaskWriter {

    private final TaskMapper taskMapper;
    private final RobotMapper robotMapper;
    private final RobotTaskMapper robotTaskMapper;
    private final RobotSubtaskWriter robotSubtaskWriter;
    private final RealtimePublisher realtimePublisher;

    @Transactional(rollbackFor = Exception.class)
    public RobotTask write(Robot robot, Task t, String tripNo, int seq, String operator) {
        RobotTask rt = new RobotTask();
        // 机器人任务号用 UID：全局唯一、不暴露批次信息；tripNo 只作为趟次参考写进备注
        String taskNo = Uid.next();
        rt.setTaskNo(taskNo);
        rt.setSeq(seq);
        rt.setWcsNo(t.getTaskNo());
        rt.setRobotCode(robot.getCode());
        rt.setTaskType(t.getTaskType());
        rt.setFromPoint(robot.getCurrentPoint());
        rt.setToPoint(t.getLocationCode());
        rt.setStatus("已分派");
        rt.setDispatchAt(LocalDateTime.now());
        rt.setRemark("自动派车：趟次 " + tripNo);
        rt.setOperator(operator);
        robotTaskMapper.insert(rt);

        // 拆分执行明细：界面只显示主任务，子任务落库用于追溯（移动 / 取货 / 移动 / 放货）
        robotSubtaskWriter.write(rt, t, operator, false);

        int count = (t.getRobotTaskCount() == null ? 0 : t.getRobotTaskCount()) + 1;
        // 任务池：转为执行中并累加已拆分数量
        taskMapper.update(null, new LambdaUpdateWrapper<Task>()
                .eq(Task::getTaskNo, t.getTaskNo())
                .set(Task::getTaskStatus, "执行中")
                .set(Task::getRobotTaskCount, count)
                .set(Task::getOperator, operator));
        t.setTaskStatus("执行中");
        t.setRobotTaskCount(count);

        // 车转调度中，避免下一轮重复选中
        robotMapper.update(null, new LambdaUpdateWrapper<Robot>()
                .eq(Robot::getCode, robot.getCode())
                .set(Robot::getRunState, "调度中")
                .set(Robot::getCurrentTask, t.getTaskNo()));
        robot.setRunState("调度中");

        realtimePublisher.taskChanged("dispatched", t.getTaskNo(), null);
        realtimePublisher.robotTaskChanged("created", taskNo, rt);
        realtimePublisher.robotChanged("status-changed", robot.getCode(), robot);
        return rt;
    }
}
