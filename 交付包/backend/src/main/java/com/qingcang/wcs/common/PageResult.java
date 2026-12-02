package com.qingcang.wcs.common;

import com.baomidou.mybatisplus.core.metadata.IPage;
import lombok.Data;

import java.util.List;

@Data
public class PageResult<T> {
    private long total;
    private long page;
    private long size;
    private List<T> records;

    public static <T> PageResult<T> of(IPage<T> p) {
        PageResult<T> r = new PageResult<>();
        r.total = p.getTotal();
        r.page = p.getCurrent();
        r.size = p.getSize();
        r.records = p.getRecords();
        return r;
    }

    public static <T> PageResult<T> of(List<T> records) {
        PageResult<T> r = new PageResult<>();
        r.total = records.size();
        r.page = 1;
        r.size = records.size();
        r.records = records;
        return r;
    }
}
