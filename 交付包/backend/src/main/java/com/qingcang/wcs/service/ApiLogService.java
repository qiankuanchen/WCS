package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.entity.ApiLog;
import com.qingcang.wcs.entity.JobLog;
import com.qingcang.wcs.entity.Task;
import com.qingcang.wcs.mapper.ApiLogMapper;
import com.qingcang.wcs.mapper.JobLogMapper;
import com.qingcang.wcs.mapper.TaskMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;

/**
 * 接口交互记录：与上游的每次接口交互留痕，失败可人工重试。
 * <p>
 * 口径：
 * <ul>
 *   <li>上报 = WCS 发给上游（如任务回报）；下发 = 上游发给 WCS（如任务下发指令）；</li>
 *   <li>只有「失败」的记录允许重试，成功的记录不再重复上报，避免上游收到重复消息；</li>
 *   <li>重试成功时同步把对应 WCS 订单的回报状态改为「已回报」，并写一条作业日志；</li>
 *   <li>重试后不论成败都会累加 retry_count 并记录最后重试时间与操作人，保留重试历史。</li>
 * </ul>
 * 最小版本：真实上游接口尚未接入，回报按「模拟成功」处理，接入后替换 {@link #callUpstream} 即可。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ApiLogService {

    private final ApiLogMapper apiLogMapper;
    private final TaskMapper taskMapper;
    private final JobLogMapper jobLogMapper;

    public PageResult<ApiLog> page(String keyword, String apiType, String status, long page, long size) {
        long current = Math.max(page, 1);
        long pageSize = Math.min(Math.max(size, 1), 200);
        LambdaQueryWrapper<ApiLog> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            w.and(q -> q.like(ApiLog::getBizNo, kw).or().like(ApiLog::getApiType, kw)
                    .or().like(ApiLog::getEndpoint, kw));
        }
        if (StringUtils.hasText(apiType)) {
            w.eq(ApiLog::getApiType, apiType);
        }
        if (StringUtils.hasText(status)) {
            w.eq(ApiLog::getStatus, status);
        }
        w.orderByDesc(ApiLog::getApiTime).orderByDesc(ApiLog::getId);
        return PageResult.of(apiLogMapper.selectPage(new Page<>(current, pageSize), w));
    }

    /** 人工重试：仅失败记录可重试 */
    @Transactional(rollbackFor = Exception.class)
    public ApiLog retry(Long id, String operator) {
        ApiLog log = apiLogMapper.selectById(id);
        if (log == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "接口记录 " + id + " 不存在");
        }
        if ("成功".equals(log.getStatus())) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "该次交互已成功，无需重试：" + log.getApiType() + " " + (log.getBizNo() == null ? "" : log.getBizNo()));
        }

        boolean ok = callUpstream(log);
        LocalDateTime now = LocalDateTime.now();
        int retried = (log.getRetryCount() == null ? 0 : log.getRetryCount()) + 1;

        apiLogMapper.update(null, new LambdaUpdateWrapper<ApiLog>()
                .eq(ApiLog::getId, id)
                .set(ApiLog::getStatus, ok ? "成功" : "失败")
                .set(ApiLog::getFailReason, ok ? null : "上游接口仍无响应，请稍后重试")
                .set(ApiLog::getResponseBody, ok
                        ? "{\"code\":0,\"message\":\"OK\"}"
                        : "{\"code\":500,\"message\":\"上游服务无响应\"}")
                .set(ApiLog::getRetryCount, retried)
                .set(ApiLog::getLastRetryAt, now)
                .set(ApiLog::getOperator, operator));

        // 重试成功且是任务回报：回写订单回报状态，保证任务池与接口记录一致
        if (ok && "任务回报".equals(log.getApiType()) && StringUtils.hasText(log.getBizNo())) {
            Task t = taskMapper.selectById(log.getBizNo());
            if (t != null && !"已回报".equals(t.getReportStatus())) {
                taskMapper.update(null, new LambdaUpdateWrapper<Task>()
                        .eq(Task::getTaskNo, log.getBizNo())
                        .set(Task::getReportStatus, "已回报")
                        .set(Task::getOperator, operator));
                writeJobLog(log.getBizNo(), "INFO",
                        "接口交互记录重试成功，WCS 订单 " + log.getBizNo() + " 已重新回报上游（第 " + retried + " 次）",
                        operator);
            }
        }
        return apiLogMapper.selectById(id);
    }

    /**
     * 订单状态变化后上报上游：只写一条「任务回报」交互记录并返回结果，<b>不改订单表</b>。
     * <p>
     * 独立事务（REQUIRES_NEW）：回报失败不能连带回滚订单取消等业务动作，
     * 记录本身留在接口交互记录里供人工重试。
     * <p>
     * 刻意不在本方法里回写 t_task.report_status：调用方通常已持有该订单的行锁，
     * 新事务再去更新同一行会互相等待导致锁超时。回报状态由调用方在同一事务内回写。
     *
     * @param taskNo     WCS 订单号
     * @param taskStatus 上报给上游的订单状态（如「已取消」）
     * @param operator   触发本次上报的操作人
     * @return 新增的接口交互记录（status 为成功 / 失败）
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public ApiLog reportTaskStatus(String taskNo, String taskStatus, String operator) {
        ApiLog l = new ApiLog();
        l.setApiTime(LocalDateTime.now());
        l.setDirection("上报");
        l.setApiType("任务回报");
        l.setBizNo(taskNo);
        l.setEndpoint("POST {WMS}/api/task/status");
        l.setRequestBody("{\"taskNo\":\"" + taskNo + "\",\"status\":\"" + taskStatus + "\"}");

        boolean ok;
        try {
            ok = callUpstream(l);
        } catch (RuntimeException e) {
            log.warn("report upstream failed: taskNo={}, status={}", taskNo, taskStatus, e);
            ok = false;
        }
        l.setStatus(ok ? "成功" : "失败");
        l.setFailReason(ok ? null : "上游接口无响应，可在本页重试");
        l.setResponseBody(ok
                ? "{\"code\":0,\"message\":\"OK\"}"
                : "{\"code\":500,\"message\":\"上游服务无响应\"}");
        l.setRetryCount(0);
        l.setOperator(operator);
        apiLogMapper.insert(l);
        return l;
    }

    /**
     * 调用上游接口。最小版本无真实上游，按模拟成功处理。
     * 接入 WMS 后在此处发起 HTTP 调用，按响应码返回成功 / 失败。
     */
    private boolean callUpstream(ApiLog log) {
        return true;
    }

    private void writeJobLog(String taskNo, String level, String content, String operator) {
        JobLog l = new JobLog();
        l.setLogTime(LocalDateTime.now());
        l.setTaskNo(taskNo);
        l.setLogType("操作");
        l.setLevel(level);
        l.setContent(content);
        l.setSource("WCS");
        l.setOperator(operator);
        jobLogMapper.insert(l);
    }
}
