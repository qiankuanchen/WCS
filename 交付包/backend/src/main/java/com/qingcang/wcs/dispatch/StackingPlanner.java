package com.qingcang.wcs.dispatch;

import com.qingcang.wcs.entity.Task;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 码垛装载顺序：重不压轻。
 * <p>
 * 口径：
 * <ul>
 *   <li>重量由上游下发，非必填。全部任务都有重量时按「重的先装（落在下层）、轻的后装（叠在上层）」排序；</li>
 *   <li>只要有一条缺重量，本趟不做重不压轻约束，保持原有优先级 / 截止时间顺序，
 *       并在派车明细里回显 {@code heavyLightSkipped=true} 与缺失条数，便于现场判断是否需要补重量。</li>
 * </ul>
 * 说明：一期只排装载顺序，不做三维装箱与承重上限校核（那属上位机 / RCS 职责）。
 */
@Component
public class StackingPlanner {

    /** 一趟的装载计划 */
    public record Plan(List<Task> ordered, boolean heavyLightApplied, int missingWeightCount) {
    }

    public Plan plan(List<Task> batch) {
        if (batch == null || batch.isEmpty()) {
            return new Plan(List.of(), false, 0);
        }
        int missing = 0;
        for (Task t : batch) {
            if (t.getUnitWeightKg() == null) {
                missing++;
            }
        }
        if (missing > 0) {
            // 缺重量：不执行重不压轻，保持原顺序（优先级 / 截止时间已经在取任务时排好）
            return new Plan(new ArrayList<>(batch), false, missing);
        }
        // 重量齐全：重件在前（先装，压在最下层），轻件在后（后装，叠在上层）
        List<Task> ordered = new ArrayList<>(batch);
        ordered.sort(Comparator.comparing(Task::getUnitWeightKg, Comparator.nullsLast(Comparator.reverseOrder())));
        return new Plan(ordered, true, 0);
    }
}
