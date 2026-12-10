package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 机器人任务批量动作：挂起 / 恢复 / 人工完成 / 人工取消 */
@Data
public class RobotTaskBatchActionReq {

    @NotEmpty(message = "请选择要操作的机器人任务")
    @Size(max = 500, message = "单次最多操作 500 条，超出请分片调用")
    private List<Long> ids;

    /** 目标状态：已挂起（挂起）/ 执行中（恢复）/ 人工完成 / 人工取消（两者都必须先挂起） */
    @NotBlank(message = "请选择操作类型")
    @Pattern(regexp = "执行中|已挂起|人工完成|人工取消",
            message = "批量操作只支持 挂起 / 恢复 / 人工完成 / 人工取消")
    private String status;

    @Size(max = 255, message = "备注不超过 255 字")
    private String remark;

    /** 批量结果：逐条独立处理，单条失败不影响其它条 */
    @Data
    public static class Result {
        private int total;
        private int successCount;
        private int failCount;
        private List<Fail> failures = new ArrayList<>();

        public void addFailure(Long id, String taskNo, String reason) {
            Fail f = new Fail();
            f.setId(id);
            f.setTaskNo(taskNo);
            f.setReason(reason);
            this.failures.add(f);
        }
    }

    @Data
    public static class Fail {
        private Long id;
        private String taskNo;
        private String reason;
    }
}
