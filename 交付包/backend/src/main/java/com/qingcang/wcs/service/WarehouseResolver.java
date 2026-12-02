package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.entity.Warehouse;
import com.qingcang.wcs.mapper.WarehouseMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 单仓部署模式下的「当前仓库」。
 * <p>
 * 每个仓库单独部署一套服务，系统内只维护一个仓库（最多多库区），
 * 因此表单不再选择仓库：传给后端的 warehouseCode 为空时，统一落到这里的默认仓库。
 * 若将来确实出现同库多仓，只需调整 {@link #current()} 的取数规则即可。
 */
@Service
@RequiredArgsConstructor
public class WarehouseResolver {

    private final WarehouseMapper warehouseMapper;

    /** 当前部署对应的仓库：优先取启用状态的第一条（按编码升序） */
    public Warehouse current() {
        List<Warehouse> all = warehouseMapper.selectList(new LambdaQueryWrapper<Warehouse>()
                .orderByAsc(Warehouse::getCode));
        if (all.isEmpty()) {
            throw BizException.of(ErrCode.PARAM_INVALID, "尚未维护仓库，请先在「仓库管理」新增");
        }
        return all.stream().filter(w -> "启用".equals(w.getStatus())).findFirst().orElse(all.get(0));
    }

    public String currentCode() {
        return current().getCode();
    }

    /** 入参仓库为空时返回默认仓库编码 */
    public String codeOrDefault(String warehouseCode) {
        return StringUtils.hasText(warehouseCode) ? warehouseCode.trim() : currentCode();
    }
}
