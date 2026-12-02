package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qingcang.wcs.dto.DashboardUsageVO;
import com.qingcang.wcs.entity.Location;
import com.qingcang.wcs.entity.MapPoint;
import com.qingcang.wcs.entity.MapVersion;
import com.qingcang.wcs.entity.Robot;
import com.qingcang.wcs.entity.RobotModel;
import com.qingcang.wcs.entity.RobotStateStat;
import com.qingcang.wcs.entity.Zone;
import com.qingcang.wcs.mapper.LocationMapper;
import com.qingcang.wcs.mapper.MapPointMapper;
import com.qingcang.wcs.mapper.MapVersionMapper;
import com.qingcang.wcs.mapper.RobotMapper;
import com.qingcang.wcs.mapper.RobotModelMapper;
import com.qingcang.wcs.mapper.RobotStateStatMapper;
import com.qingcang.wcs.mapper.ZoneMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 运营仪表盘：「闲忙 / 使用率」按状态持续时长累计（P26）。
 * 与机器人管理页的实时运行态（快照）区分：这里统计区间内每台机器人各状态的占用时长合计。
 * 仓库口径：机器人经「当前点位 → 地图版本」归属仓库；库位经「库区 → 仓库」归属。
 */
@Service
@RequiredArgsConstructor
public class DashboardService {

    private final RobotStateStatMapper statMapper;
    private final RobotMapper robotMapper;
    private final RobotModelMapper modelMapper;
    private final MapPointMapper mapPointMapper;
    private final MapVersionMapper mapVersionMapper;
    private final ZoneMapper zoneMapper;
    private final LocationMapper locationMapper;

    /** 与机器人运行态枚举一致 */
    private static final List<String> STATES = List.of("空闲", "调度中", "作业中", "充电", "离线", "异常");
    /** 忙 = 作业中 + 调度中 + 充电 */
    private static final List<String> BUSY = List.of("作业中", "调度中", "充电");

    public DashboardUsageVO usage(String dateFrom, String dateTo, String warehouseCode) {
        LocalDate to = StringUtils.hasText(dateTo) ? LocalDate.parse(dateTo) : LocalDate.now();
        LocalDate from = StringUtils.hasText(dateFrom) ? LocalDate.parse(dateFrom) : to.minusDays(6);

        // 仓库范围：为空表示不限（全部仓库）
        Map<String, String> pointWarehouse = pointWarehouseMap();
        Set<String> robotScope = warehouseCode == null || warehouseCode.isBlank()
                ? null
                : robotMapper.selectList(null).stream()
                        .filter(r -> warehouseCode.equals(pointWarehouse.get(r.getCurrentPoint())))
                        .map(Robot::getCode).collect(Collectors.toCollection(HashSet::new));
        Set<String> locScope = warehouseCode == null || warehouseCode.isBlank()
                ? null
                : locationCodesOf(warehouseCode);

        List<RobotStateStat> stats = statMapper.selectList(new LambdaQueryWrapper<RobotStateStat>()
                .ge(RobotStateStat::getStatDate, from)
                .le(RobotStateStat::getStatDate, to));

        Map<String, Robot> robots = robotMapper.selectList(null).stream()
                .filter(r -> robotScope == null || robotScope.contains(r.getCode()))
                .collect(Collectors.toMap(Robot::getCode, r -> r, (a, b) -> a));
        Map<String, RobotModel> models = modelMapper.selectList(null).stream()
                .collect(Collectors.toMap(RobotModel::getCode, m -> m, (a, b) -> a));

        // 每台机器人 × 每状态累计秒数
        Map<String, Map<String, Long>> perRobot = new LinkedHashMap<>();
        for (RobotStateStat s : stats) {
            Robot r = robots.get(s.getRobotCode());
            if (r == null) continue;
            perRobot.computeIfAbsent(s.getRobotCode(), k -> new LinkedHashMap<>())
                    .merge(s.getRunState(), (long) s.getDurationSec(), Long::sum);
        }

        DashboardUsageVO vo = new DashboardUsageVO();
        vo.setDateFrom(from.toString());
        vo.setDateTo(to.toString());
        vo.setDays((int) ChronoUnit.DAYS.between(from, to) + 1);

        DashboardUsageVO.RobotUsage totalRow = new DashboardUsageVO.RobotUsage();
        Map<String, Long> totalState = new LinkedHashMap<>();
        STATES.forEach(s -> totalState.put(s, 0L));

        List<DashboardUsageVO.RobotUsage> byRobot = new ArrayList<>();
        for (Map.Entry<String, Map<String, Long>> e : perRobot.entrySet()) {
            Robot r = robots.get(e.getKey());
            RobotModel m = r.getModelCode() == null ? null : models.get(r.getModelCode());
            DashboardUsageVO.RobotUsage u = new DashboardUsageVO.RobotUsage();
            u.setRobotCode(r.getCode());
            u.setRobotName(r.getName());
            u.setModelCode(r.getModelCode());
            u.setModelName(m == null ? null : m.getName());
            u.setFloorArea(r.getFloorArea());

            Map<String, Long> sec = new LinkedHashMap<>();
            STATES.forEach(s -> sec.put(s, e.getValue().getOrDefault(s, 0L)));
            u.setStateSec(sec);
            fill(u, sec);
            byRobot.add(u);

            sec.forEach((k, v) -> totalState.merge(k, v, Long::sum));
        }
        byRobot.sort((a, b) -> Long.compare(b.getBusySec(), a.getBusySec()));

        // 总览：只统计有数据的机器人，保证分母与分子同源
        fill(totalRow, totalState);
        vo.setBusySec(totalRow.getBusySec());
        vo.setIdleSec(totalRow.getIdleSec());
        vo.setOfflineSec(totalRow.getOfflineSec());
        vo.setFaultSec(totalRow.getFaultSec());
        vo.setUsageRate(totalRow.getUsageRate());

        long busy = vo.getBusySec();
        long idle = vo.getIdleSec();
        long fault = vo.getFaultSec();
        long off = vo.getOfflineSec();
        long all = busy + idle + fault + off;
        List<DashboardUsageVO.StateDuration> states = new ArrayList<>();
        for (String s : STATES) {
            DashboardUsageVO.StateDuration d = new DashboardUsageVO.StateDuration();
            long sec = totalState.getOrDefault(s, 0L);
            d.setState(s);
            d.setSec(sec);
            d.setHours(Math.round(sec / 360.0) / 10.0);
            d.setRatio(all == 0 ? 0 : Math.round(sec * 1000.0 / all) / 10.0);
            states.add(d);
        }
        vo.setStates(states);

        // 按机型汇总
        Map<String, DashboardUsageVO.ModelUsage> modelMap = new LinkedHashMap<>();
        for (DashboardUsageVO.RobotUsage u : byRobot) {
            String key = u.getModelCode() == null ? "未配置机型" : u.getModelCode();
            DashboardUsageVO.ModelUsage mu = modelMap.computeIfAbsent(key, k -> {
                DashboardUsageVO.ModelUsage x = new DashboardUsageVO.ModelUsage();
                x.setModelCode(k);
                x.setModelName(u.getModelName() == null ? k : u.getModelName());
                return x;
            });
            mu.setRobotCount(mu.getRobotCount() + 1);
            mu.setBusySec(mu.getBusySec() + u.getBusySec());
            mu.setIdleSec(mu.getIdleSec() + u.getIdleSec());
            mu.setOfflineSec(mu.getOfflineSec() + u.getOfflineSec());
            mu.setFaultSec(mu.getFaultSec() + u.getFaultSec());
        }
        modelMap.values().forEach(mu -> {
            long base = mu.getBusySec() + mu.getIdleSec();
            mu.setUsageRate(base == 0 ? 0 : Math.round(mu.getBusySec() * 1000.0 / base) / 10.0);
        });
        vo.setByModel(new ArrayList<>(modelMap.values()));
        vo.setByRobot(byRobot);
        vo.setRobotCodes(new ArrayList<>(robots.keySet()));
        vo.setLocationCodes(locScope == null
                ? locationMapper.selectList(null).stream().map(Location::getCode).toList()
                : new ArrayList<>(locScope));
        return vo;
    }

    /** 点位编码 → 所属仓库：同一编码可能在多个版本中重复，取值一致即可 */
    private Map<String, String> pointWarehouseMap() {
        Map<Long, String> versionWh = mapVersionMapper.selectList(null).stream()
                .filter(v -> v.getWarehouseCode() != null)
                .collect(Collectors.toMap(MapVersion::getId, MapVersion::getWarehouseCode, (a, b) -> a));
        Map<String, String> result = new HashMap<>();
        for (MapPoint p : mapPointMapper.selectList(null)) {
            String wh = versionWh.get(p.getMapVersionId());
            if (wh != null) {
                result.putIfAbsent(p.getCode(), wh);
            }
        }
        return result;
    }

    /** 仓库下的库位：库区 → 仓库 */
    private Set<String> locationCodesOf(String warehouseCode) {
        Set<String> zoneCodes = zoneMapper.selectList(new LambdaQueryWrapper<Zone>()
                        .eq(Zone::getWarehouseCode, warehouseCode))
                .stream().map(Zone::getCode).collect(Collectors.toSet());
        if (zoneCodes.isEmpty()) {
            return new HashSet<>();
        }
        return locationMapper.selectList(new LambdaQueryWrapper<Location>()
                        .in(Location::getZoneCode, zoneCodes))
                .stream().map(Location::getCode).collect(Collectors.toCollection(HashSet::new));
    }

    /** 使用率分母只含「忙 + 闲」；离线与异常不参与，避免长时间离线把使用率拉低 */
    private void fill(DashboardUsageVO.RobotUsage u, Map<String, Long> sec) {
        long busy = BUSY.stream().mapToLong(s -> sec.getOrDefault(s, 0L)).sum();
        long idle = sec.getOrDefault("空闲", 0L);
        long fault = sec.getOrDefault("异常", 0L);
        long off = sec.getOrDefault("离线", 0L);
        u.setBusySec(busy);
        u.setIdleSec(idle);
        u.setFaultSec(fault);
        u.setOfflineSec(off);
        long base = busy + idle;
        u.setUsageRate(base == 0 ? 0 : Math.round(busy * 1000.0 / base) / 10.0);
    }
}
