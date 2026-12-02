package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.PileSaveReq;
import com.qingcang.wcs.dto.PileVO;
import com.qingcang.wcs.entity.MapPoint;
import com.qingcang.wcs.entity.Pile;
import com.qingcang.wcs.entity.PileType;
import com.qingcang.wcs.mapper.MapPointMapper;
import com.qingcang.wcs.mapper.PileMapper;
import com.qingcang.wcs.mapper.PileTypeMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 充电桩状态：多数桩无网络通讯，系统不自检故障；
 * 「故障」与「停用（下线）」均为现场人工标记，二者都从选桩候选剔除。
 */
@Service
@RequiredArgsConstructor
public class PileService {

    private final PileMapper pileMapper;
    private final PileTypeMapper pileTypeMapper;
    private final MapPointMapper mapPointMapper;

    /** 合法目标态：空闲（上线）/ 停用（下线）/ 故障（人工标记） */
    private static final Set<String> TARGETS = Set.of("空闲", "停用", "故障");

    public PageResult<PileVO> page(String keyword, String typeCode, String status, String pointCode,
                                   long page, long size) {
        long current = Math.max(1, page);
        long pageSize = Math.min(Math.max(1, size), 200);
        LambdaQueryWrapper<Pile> w = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.trim();
            w.and(q -> q.like(Pile::getCode, k).or().like(Pile::getName, k));
        }
        if (typeCode != null && !typeCode.isBlank()) {
            w.eq(Pile::getTypeCode, typeCode);
        }
        if (status != null && !status.isBlank()) {
            w.eq(Pile::getStatus, status);
        }
        if (pointCode != null && !pointCode.isBlank()) {
            w.eq(Pile::getPointCode, pointCode);
        }
        // 列表统一按创建时间倒序，新维护的充电桩排在最前
        w.orderByDesc(Pile::getCreatedAt).orderByDesc(Pile::getCode);

        Page<Pile> p = pileMapper.selectPage(new Page<>(current, pageSize), w);
        List<Pile> rows = p.getRecords();
        PageResult<PileVO> r = new PageResult<>();
        r.setTotal(p.getTotal());
        r.setPage(current);
        r.setSize(pageSize);
        if (rows.isEmpty()) {
            r.setRecords(new ArrayList<>());
            return r;
        }

        List<String> typeCodes = rows.stream().map(Pile::getTypeCode).distinct().collect(Collectors.toList());
        Map<String, String> typeNameMap = pileTypeMapper.selectBatchIds(typeCodes).stream()
                .collect(Collectors.toMap(PileType::getCode, PileType::getName, (a, b) -> a));
        List<String> pointCodes = rows.stream().map(Pile::getPointCode)
                .filter(c -> c != null && !c.isBlank()).distinct().collect(Collectors.toList());
        Map<String, String> pointNameMap = pointCodes.isEmpty() ? Map.of()
                : mapPointMapper.selectList(new LambdaQueryWrapper<MapPoint>()
                        .in(MapPoint::getCode, pointCodes)).stream()
                .collect(Collectors.toMap(MapPoint::getCode, x -> x.getName() == null ? x.getCode() : x.getName(), (a, b) -> a));

        List<PileVO> vos = new ArrayList<>(rows.size());
        for (Pile pile : rows) {
            PileVO vo = toVO(pile);
            vo.setTypeName(typeNameMap.get(pile.getTypeCode()));
            vo.setPointName(pointNameMap.get(pile.getPointCode()));
            vos.add(vo);
        }
        r.setRecords(vos);
        return r;
    }

    @Transactional(rollbackFor = Exception.class)
    public Pile changeState(String code, String targetState, String remark) {
        if (!TARGETS.contains(targetState)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "目标状态只能是 空闲 / 停用 / 故障");
        }
        Pile pile = pileMapper.selectById(code);
        if (pile == null) {
            throw BizException.of(ErrCode.PILE_NOT_FOUND, "充电桩 " + code + " 不存在");
        }
        if ("充电中".equals(pile.getStatus()) && !"空闲".equals(targetState)) {
            throw BizException.of(ErrCode.PILE_STATE_ILLEGAL,
                    "充电桩 " + code + " 正在充电，请先停止充电再" + ("停用".equals(targetState) ? "下线" : "标记故障"));
        }
        pileMapper.update(null, new LambdaUpdateWrapper<Pile>()
                .eq(Pile::getCode, code)
                .set(Pile::getStatus, targetState)
                .set(remark != null, Pile::getRemark, remark));
        return pileMapper.selectById(code);
    }

    /** 选桩候选：排除停用（下线）、故障、充电中与已被占用 */
    public boolean available(Pile p) {
        return "空闲".equals(p.getStatus()) && p.getChargingRobot() == null;
    }

    public Pile get(String code) {
        Pile p = pileMapper.selectById(code);
        if (p == null) {
            throw BizException.of(ErrCode.PILE_NOT_FOUND, "充电桩 " + code + " 不存在");
        }
        return p;
    }

    public long countByStatus(String status) {
        return pileMapper.selectCount(new LambdaQueryWrapper<Pile>().eq(Pile::getStatus, status));
    }

    @Transactional(rollbackFor = Exception.class)
    public PileVO create(PileSaveReq req, String operator) {
        if (req.getCode() == null || req.getCode().isBlank()) {
            throw BizException.of(ErrCode.PARAM_INVALID, "充电桩编码不能为空");
        }
        String code = req.getCode().trim();
        if (pileMapper.selectById(code) != null) {
            throw BizException.of(ErrCode.PILE_CODE_EXISTS, "充电桩编码 " + code + " 已存在");
        }
        if (pileTypeMapper.selectById(req.getTypeCode()) == null) {
            throw BizException.of(ErrCode.MODEL_NOT_FOUND, "充电桩型号 " + req.getTypeCode() + " 不存在");
        }
        checkPoint(req.getPointCode(), null);
        Pile pile = new Pile();
        pile.setCode(code);
        pile.setName(req.getName().trim());
        pile.setTypeCode(req.getTypeCode());
        pile.setPointCode(req.getPointCode());
        pile.setStatus(req.getStatus() == null ? "空闲" : req.getStatus());
        pile.setVoltage(req.getVoltage());
        pile.setCurrentA(req.getCurrentA());
        pile.setPowerKw(req.getPowerKw());
        pile.setRemark(req.getRemark());
        pile.setOperator(operator);
        pileMapper.insert(pile);
        return detail(code);
    }

    @Transactional(rollbackFor = Exception.class)
    public PileVO update(String code, PileSaveReq req, String operator) {
        Pile pile = get(code);
        if (pileTypeMapper.selectById(req.getTypeCode()) == null) {
            throw BizException.of(ErrCode.MODEL_NOT_FOUND, "充电桩型号 " + req.getTypeCode() + " 不存在");
        }
        checkPoint(req.getPointCode(), code);
        if (req.getStatus() != null && !req.getStatus().equals(pile.getStatus())
                && "充电中".equals(pile.getStatus())) {
            throw BizException.of(ErrCode.PILE_CHARGING, "充电桩 " + code + " 正在充电，不能直接改状态");
        }
        pileMapper.update(null, new LambdaUpdateWrapper<Pile>()
                .eq(Pile::getCode, code)
                .set(Pile::getName, req.getName().trim())
                .set(Pile::getTypeCode, req.getTypeCode())
                .set(Pile::getPointCode, req.getPointCode())
                .set(Pile::getVoltage, req.getVoltage())
                .set(Pile::getCurrentA, req.getCurrentA())
                .set(Pile::getPowerKw, req.getPowerKw())
                .set(Pile::getRemark, req.getRemark())
                .set(Pile::getOperator, operator)
                .set(req.getStatus() != null, Pile::getStatus, req.getStatus()));
        return detail(code);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(String code) {
        Pile pile = get(code);
        if ("充电中".equals(pile.getStatus())) {
            throw BizException.of(ErrCode.PILE_CHARGING, "充电桩 " + code + " 正在充电，禁止删除");
        }
        if (pile.getChargingRobot() != null) {
            throw BizException.of(ErrCode.PILE_CHARGING, "充电桩 " + code + " 仍占用机器人 " + pile.getChargingRobot());
        }
        pileMapper.deleteById(code);
    }

    public PileVO detail(String code) {
        Pile pile = get(code);
        PileVO vo = toVO(pile);
        PileType t = pileTypeMapper.selectById(pile.getTypeCode());
        vo.setTypeName(t == null ? null : t.getName());
        if (pile.getPointCode() != null) {
            MapPoint mp = mapPointMapper.selectOne(new LambdaQueryWrapper<MapPoint>()
                    .eq(MapPoint::getCode, pile.getPointCode()).last("limit 1"));
            vo.setPointName(mp == null ? null : (mp.getName() == null ? mp.getCode() : mp.getName()));
        }
        return vo;
    }

    /** 一个点位只能停靠一台桩 */
    private void checkPoint(String pointCode, String selfCode) {
        if (pointCode == null || pointCode.isBlank()) {
            return;
        }
        MapPoint mp = mapPointMapper.selectOne(new LambdaQueryWrapper<MapPoint>()
                .eq(MapPoint::getCode, pointCode).last("limit 1"));
        if (mp == null) {
            throw BizException.of(ErrCode.POINT_NOT_FOUND, "点位 " + pointCode + " 不存在");
        }
        LambdaQueryWrapper<Pile> w = new LambdaQueryWrapper<Pile>().eq(Pile::getPointCode, pointCode);
        if (selfCode != null) {
            w.ne(Pile::getCode, selfCode);
        }
        Long used = pileMapper.selectCount(w);
        if (used != null && used > 0) {
            throw BizException.of(ErrCode.PARAM_INVALID, "点位 " + pointCode + " 已被其他充电桩占用");
        }
    }

    private PileVO toVO(Pile p) {
        PileVO vo = new PileVO();
        vo.setCode(p.getCode());
        vo.setName(p.getName());
        vo.setTypeCode(p.getTypeCode());
        vo.setPointCode(p.getPointCode());
        vo.setStatus(p.getStatus());
        vo.setVoltage(p.getVoltage());
        vo.setCurrentA(p.getCurrentA());
        vo.setPowerKw(p.getPowerKw());
        vo.setChargingRobot(p.getChargingRobot());
        vo.setRobotBattery(p.getRobotBattery());
        vo.setRemark(p.getRemark());
        vo.setOperator(p.getOperator());
        vo.setUpdatedAt(p.getUpdatedAt());
        return vo;
    }
}
