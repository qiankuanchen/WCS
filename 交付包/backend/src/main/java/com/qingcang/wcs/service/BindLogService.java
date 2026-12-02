package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.entity.LocPointBindLog;
import com.qingcang.wcs.mapper.LocPointBindLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class BindLogService {

    private final LocPointBindLogMapper locPointBindLogMapper;

    public PageResult<LocPointBindLog> page(String locCode, String source, String operator,
                                            LocalDateTime start, LocalDateTime end,
                                            long page, long size) {
        long current = Math.max(1, page);
        long pageSize = Math.min(Math.max(1, size), 200);
        LambdaQueryWrapper<LocPointBindLog> w = new LambdaQueryWrapper<>();
        if (locCode != null && !locCode.isBlank()) {
            w.like(LocPointBindLog::getLocCode, locCode.trim());
        }
        if (source != null && !source.isBlank()) {
            w.eq(LocPointBindLog::getSource, source);
        }
        if (operator != null && !operator.isBlank()) {
            w.like(LocPointBindLog::getOperator, operator.trim());
        }
        if (start != null) {
            w.ge(LocPointBindLog::getOperatedAt, start);
        }
        if (end != null) {
            w.le(LocPointBindLog::getOperatedAt, end);
        }
        w.orderByDesc(LocPointBindLog::getOperatedAt);

        Page<LocPointBindLog> p = locPointBindLogMapper.selectPage(new Page<>(current, pageSize), w);
        PageResult<LocPointBindLog> r = new PageResult<>();
        r.setTotal(p.getTotal());
        r.setPage(current);
        r.setSize(pageSize);
        r.setRecords(p.getRecords());
        return r;
    }
}
