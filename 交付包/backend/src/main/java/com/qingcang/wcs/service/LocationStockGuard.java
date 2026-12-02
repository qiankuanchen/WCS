package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qingcang.wcs.entity.Stock;
import com.qingcang.wcs.entity.Task;
import com.qingcang.wcs.mapper.StockMapper;
import com.qingcang.wcs.mapper.TaskMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 库位删除守卫：删除库位前校验该库位是否被库存或在途任务占用。
 * <p>
 * LocationService 只声明 {@link LocationService.StockQueryPort} 端口，这里给出实现，
 * 避免库存 / 任务模块与库位模块互相依赖。
 * <p>
 * 判定口径：
 * <ul>
 *   <li>库存：t_stock 中该库位存在箱数 &gt; 0 的记录，或状态为「占用 / 锁定」</li>
 *   <li>任务：t_task 中该作业库位存在未结束任务（待执行 / 执行中 / 待分派 / 已分派 / 已挂起）</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class LocationStockGuard implements LocationService.StockQueryPort {

    /** 未结束的任务状态：这些状态下的库位不允许删除 */
    private static final List<String> OPEN_TASK_STATUS =
            List.of("待执行", "执行中", "待分派", "已分派", "已挂起");

    private final StockMapper stockMapper;
    private final TaskMapper taskMapper;

    @Override
    public boolean hasStockOrTask(String locCode) {
        // 1) 库存：有箱数或处于占用 / 锁定
        List<Stock> stocks = stockMapper.selectList(new LambdaQueryWrapper<Stock>()
                .eq(Stock::getLocationCode, locCode));
        boolean hasStock = stocks.stream().anyMatch(s ->
                (s.getBoxCount() != null && s.getBoxCount() > 0)
                        || "占用".equals(s.getStockStatus())
                        || "锁定".equals(s.getStockStatus()));
        if (hasStock) {
            return true;
        }
        // 2) 在途任务：该库位还有未结束任务
        Long open = taskMapper.selectCount(new LambdaQueryWrapper<Task>()
                .eq(Task::getLocationCode, locCode)
                .in(Task::getTaskStatus, OPEN_TASK_STATUS));
        return open != null && open > 0;
    }
}
