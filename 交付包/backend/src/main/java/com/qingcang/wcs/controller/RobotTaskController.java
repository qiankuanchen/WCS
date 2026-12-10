package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.OperatorHeader;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.RobotTaskActionReq;
import com.qingcang.wcs.dto.RobotTaskBatchActionReq;
import com.qingcang.wcs.dto.RobotTaskVO;
import com.qingcang.wcs.service.TaskService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 机器人任务（P15）：调度派给具体机器人的执行单元，一个任务可承载多个 WCS 订单。
 * 状态流转只走人工动作（挂起 / 恢复 / 人工完成 / 人工取消 / 重派），每次动作回写任务池并记作业日志。
 */
@RestController
@RequestMapping("/api/v1/robot-tasks")
@RequiredArgsConstructor
public class RobotTaskController {

    private final TaskService taskService;

    @GetMapping
    public ApiResult<PageResult<RobotTaskVO>> page(@RequestParam(required = false) String keyword,
                                                   @RequestParam(required = false) String robotCode,
                                                   @RequestParam(required = false) String taskType,
                                                   @RequestParam(required = false) String status,
                                                   @RequestParam(required = false) String wcsNo,
                                                   @RequestParam(defaultValue = "1") long page,
                                                   @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(taskService.pageRobotTasks(keyword, robotCode, taskType, status, wcsNo, page, size));
    }

    /** 状态动作：已挂起（挂起）/ 执行中（恢复或重派，带 robotCode 即重派）/ 人工完成 / 人工取消 / 异常 */
    @PatchMapping("/{id}")
    public ApiResult<Void> act(@PathVariable Long id,
                               @RequestBody @Valid RobotTaskActionReq req,
                               @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        taskService.actRobotTask(id, req, OperatorHeader.decode(operator));
        return ApiResult.ok();
    }

    /**
     * 批量动作：挂起 / 恢复 / 人工完成 / 人工取消。
     * 逐条独立处理，单条失败只回显原因，不影响其它条。
     */
    @PostMapping("/batch-action")
    public ApiResult<RobotTaskBatchActionReq.Result> batchAct(@RequestBody @Valid RobotTaskBatchActionReq req,
                                                              @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(taskService.batchActRobotTask(req, OperatorHeader.decode(operator)));
    }
}
