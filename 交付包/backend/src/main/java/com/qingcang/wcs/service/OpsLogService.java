package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.entity.JobLog;
import com.qingcang.wcs.mapper.JobLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;

/**
 * 作业日志（P03）：设备、任务、日志类型、等级、来源、时间段多条件检索。
 * 机器人状态上报流水见 {@link RobotStatusLogService}（P29）。
 */
@Service
@RequiredArgsConstructor
public class OpsLogService {

    private final JobLogMapper logMapper;

    public PageResult<JobLog> pageLogs(String keyword, String deviceCode, String taskNo, String logType,
                                       String level, String source, String dateFrom, String dateTo,
                                       long page, long size) {
        long current = Math.max(page, 1);
        long pageSize = Math.min(Math.max(size, 1), 500);

        LambdaQueryWrapper<JobLog> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            w.and(q -> q.like(JobLog::getContent, kw).or().like(JobLog::getTaskNo, kw)
                    .or().like(JobLog::getRobotTaskNo, kw)
                    .or().like(JobLog::getDeviceCode, kw));
        }
        if (StringUtils.hasText(deviceCode)) {
            w.eq(JobLog::getDeviceCode, deviceCode);
        }
        // 检索框同时接受 WCS 订单号与机器人任务号（WCS-0043 / RTK-0099）
        if (StringUtils.hasText(taskNo)) {
            String no = taskNo.trim();
            w.and(q -> q.like(JobLog::getTaskNo, no).or().like(JobLog::getRobotTaskNo, no));
        }
        if (StringUtils.hasText(logType)) {
            w.eq(JobLog::getLogType, logType);
        }
        if (StringUtils.hasText(level)) {
            w.eq(JobLog::getLevel, level);
        }
        if (StringUtils.hasText(source)) {
            w.eq(JobLog::getSource, source);
        }
        if (StringUtils.hasText(dateFrom)) {
            w.ge(JobLog::getLogTime, LocalDate.parse(dateFrom).atStartOfDay());
        }
        if (StringUtils.hasText(dateTo)) {
            w.lt(JobLog::getLogTime, LocalDate.parse(dateTo).plusDays(1).atStartOfDay());
        }
        w.orderByDesc(JobLog::getLogTime).orderByDesc(JobLog::getId);
        return PageResult.of(logMapper.selectPage(new Page<>(current, pageSize), w));
    }
}
