package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.RobotStatusLogVO;
import com.qingcang.wcs.entity.Robot;
import com.qingcang.wcs.entity.RobotStatusLog;
import com.qingcang.wcs.mapper.RobotMapper;
import com.qingcang.wcs.mapper.RobotStatusLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 机器人状态上报日志（P29）：按级别 / 上报类型 / 机器人 / 关键字 / 时间段检索。
 * 上报链路由下位机 → Robot OS → WCS，WCS 侧只落库与展示，不参与实时控制。
 */
@Service
@RequiredArgsConstructor
public class RobotStatusLogService {

    private final RobotStatusLogMapper logMapper;
    private final RobotMapper robotMapper;

    public PageResult<RobotStatusLogVO> page(String keyword, String robotCode, String level, String reportType,
                                             String dateFrom, String dateTo, long page, long size) {
        long current = Math.max(page, 1);
        long pageSize = Math.min(Math.max(size, 1), 500);

        LambdaQueryWrapper<RobotStatusLog> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            w.and(q -> q.like(RobotStatusLog::getRobotCode, kw)
                    .or().like(RobotStatusLog::getStatusCode, kw)
                    .or().like(RobotStatusLog::getContent, kw)
                    .or().like(RobotStatusLog::getTaskNo, kw));
        }
        if (StringUtils.hasText(robotCode)) {
            w.eq(RobotStatusLog::getRobotCode, robotCode);
        }
        if (StringUtils.hasText(level)) {
            w.eq(RobotStatusLog::getLevel, level);
        }
        if (StringUtils.hasText(reportType)) {
            w.eq(RobotStatusLog::getReportType, reportType);
        }
        if (StringUtils.hasText(dateFrom)) {
            w.ge(RobotStatusLog::getReportTime, LocalDate.parse(dateFrom).atStartOfDay());
        }
        if (StringUtils.hasText(dateTo)) {
            w.lt(RobotStatusLog::getReportTime, LocalDate.parse(dateTo).plusDays(1).atStartOfDay());
        }
        w.orderByDesc(RobotStatusLog::getReportTime).orderByDesc(RobotStatusLog::getId);

        Page<RobotStatusLog> p = logMapper.selectPage(new Page<>(current, pageSize), w);
        List<String> robotCodes = p.getRecords().stream().map(RobotStatusLog::getRobotCode)
                .filter(StringUtils::hasText).distinct().toList();
        Map<String, Robot> robotMap = robotCodes.isEmpty() ? Collections.emptyMap()
                : robotMapper.selectList(new LambdaQueryWrapper<Robot>().in(Robot::getCode, robotCodes))
                .stream().collect(Collectors.toMap(Robot::getCode, r -> r, (a, b) -> a));

        PageResult<RobotStatusLogVO> result = new PageResult<>();
        result.setTotal(p.getTotal());
        result.setPage(p.getCurrent());
        result.setSize(p.getSize());
        result.setRecords(p.getRecords().stream().map(l -> toVO(l, robotMap.get(l.getRobotCode()))).toList());
        return result;
    }

    public RobotStatusLogVO detail(Long id) {
        RobotStatusLog log = logMapper.selectById(id);
        if (log == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "状态上报日志 " + id + " 不存在");
        }
        return toVO(log, robotMapper.selectById(log.getRobotCode()));
    }

    private RobotStatusLogVO toVO(RobotStatusLog log, Robot robot) {
        RobotStatusLogVO vo = new RobotStatusLogVO();
        vo.setId(log.getId());
        vo.setReportTime(log.getReportTime());
        vo.setLevel(log.getLevel());
        vo.setRobotCode(log.getRobotCode());
        vo.setRobotName(robot == null ? null : robot.getName());
        vo.setModelCode(robot == null ? null : robot.getModelCode());
        vo.setReportType(log.getReportType());
        vo.setStatusCode(log.getStatusCode());
        vo.setContent(log.getContent());
        vo.setTaskNo(log.getTaskNo());
        vo.setSource(log.getSource());
        vo.setDetail(log.getDetail());
        return vo;
    }
}
