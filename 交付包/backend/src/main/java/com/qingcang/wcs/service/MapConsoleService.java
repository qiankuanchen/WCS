package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.dto.MapConsoleDispatchReq;
import com.qingcang.wcs.dto.MapConsoleVO;
import com.qingcang.wcs.dto.MapLayoutSaveReq;
import com.qingcang.wcs.entity.JobLog;
import com.qingcang.wcs.entity.Location;
import com.qingcang.wcs.entity.MapLine;
import com.qingcang.wcs.entity.MapPoint;
import com.qingcang.wcs.entity.MapVersion;
import com.qingcang.wcs.entity.MapZone;
import com.qingcang.wcs.entity.Robot;
import com.qingcang.wcs.entity.RobotTask;
import com.qingcang.wcs.entity.Pile;
import com.qingcang.wcs.entity.PileType;
import com.qingcang.wcs.entity.Stock;
import com.qingcang.wcs.entity.Task;
import com.qingcang.wcs.mapper.JobLogMapper;
import com.qingcang.wcs.mapper.LocationMapper;
import com.qingcang.wcs.mapper.MapLineMapper;
import com.qingcang.wcs.mapper.MapPointMapper;
import com.qingcang.wcs.mapper.MapVersionMapper;
import com.qingcang.wcs.mapper.MapZoneMapper;
import com.qingcang.wcs.mapper.PileTypeMapper;
import com.qingcang.wcs.mapper.RobotMapper;
import com.qingcang.wcs.mapper.RobotTaskMapper;
import com.qingcang.wcs.mapper.StockMapper;
import com.qingcang.wcs.mapper.TaskMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 中控地图（原型 P14）：一屏读全「区域 + 点位 + 线边 + 机器人实时位姿 + 告警」，
 * 编辑态整版保存（点位 / 线边 / 区域），保存前做唯一性、端点存在性、已绑定库位保护校验。
 */
@Service
@RequiredArgsConstructor
public class MapConsoleService {

    private static final Set<String> POINT_TYPES = Set.of(
            "路径点", "库位点", "充电桩", "等待点", "交接点", "工作站", "电梯口", "禁行点");
    private static final Set<String> ZONE_TYPES = Set.of(
            "作业区", "交接区", "充电区", "缓存区", "归巢区", "巷道");
    private static final Map<String, String> ZONE_ABBR = Map.of(
            "作业区", "WK", "交接区", "HO", "充电区", "CG", "缓存区", "BF", "归巢区", "HOMER", "巷道", "AISLE");
    /** 车头朝向：自动 = 沿线路方向；上下左右 = 该线边上机器人本体的固定朝向 */
    private static final Set<String> LINE_HEADINGS = Set.of("自动", "上", "下", "左", "右");

    private final MapVersionMapper mapVersionMapper;
    private final MapPointMapper mapPointMapper;
    private final MapZoneMapper mapZoneMapper;
    private final MapLineMapper mapLineMapper;
    private final RobotMapper robotMapper;
    private final RobotTaskMapper robotTaskMapper;
    private final LocationMapper locationMapper;
    private final StockMapper stockMapper;
    private final TaskMapper taskMapper;
    private final JobLogMapper jobLogMapper;
    private final com.qingcang.wcs.mapper.PileMapper pileMapper;
    private final PileTypeMapper pileTypeMapper;
    private final com.qingcang.wcs.dispatch.RobotSubtaskWriter robotSubtaskWriter;
    private final ObjectMapper json;

    // ---------------- 总览 ----------------

    public MapConsoleVO overview(Long versionId, String warehouseCode) {
        MapVersion version = resolveVersion(versionId, warehouseCode);

        List<MapPoint> points = mapPointMapper.selectList(new LambdaQueryWrapper<MapPoint>()
                .eq(MapPoint::getMapVersionId, version.getId())
                .orderByAsc(MapPoint::getCode));
        List<MapZone> zones = mapZoneMapper.selectList(new LambdaQueryWrapper<MapZone>()
                .eq(MapZone::getMapVersionId, version.getId())
                .orderByAsc(MapZone::getCode));
        List<MapLine> lines = mapLineMapper.selectList(new LambdaQueryWrapper<MapLine>()
                .eq(MapLine::getMapVersionId, version.getId())
                .orderByAsc(MapLine::getLineCode));

        // 充电桩类型名称：详情抽屉直接展示中文名，避免前端再查一次基础数据
        Map<String, String> pileTypeNames = pileTypeMapper.selectList(null).stream()
                .filter(t -> StringUtils.hasText(t.getCode()))
                .collect(Collectors.toMap(PileType::getCode, PileType::getName, (a, b) -> a));

        Map<String, MapPoint> pointByCode = points.stream()
                .collect(Collectors.toMap(MapPoint::getCode, Function.identity(), (a, b) -> a));
        Map<String, Integer> coordX = new HashMap<>();
        Map<String, Integer> coordY = new HashMap<>();
        points.forEach(p -> {
            coordX.put(p.getCode(), p.getX());
            coordY.put(p.getCode(), p.getY());
        });

        // 点位占用推导：库位有在库库存 → 占用；执行中任务落在此点位 → 占用
        List<Location> locs = locationMapper.selectList(new LambdaQueryWrapper<Location>()
                .isNotNull(Location::getPointCode));
        Map<String, List<Location>> locByPoint = locs.stream()
                .collect(Collectors.groupingBy(Location::getPointCode));
        Set<String> occupiedLocs = new HashSet<>();
        if (!locs.isEmpty()) {
            List<String> locCodes = locs.stream().map(Location::getCode).toList();
            stockMapper.selectList(new LambdaQueryWrapper<Stock>()
                            .in(Stock::getLocationCode, locCodes)
                            .eq(Stock::getStockStatus, "占用"))
                    .forEach(s -> occupiedLocs.add(s.getLocationCode()));
        }
        Map<String, String> taskByPoint = new HashMap<>();
        taskMapper.selectList(new LambdaQueryWrapper<Task>()
                        .eq(Task::getTaskStatus, "执行中")
                        .isNotNull(Task::getLocationCode))
                .forEach(t -> locByPoint.values().stream()
                        .flatMap(List::stream)
                        .filter(l -> l.getCode().equals(t.getLocationCode()))
                        .findFirst()
                        .ifPresent(l -> taskByPoint.putIfAbsent(l.getPointCode(), t.getTaskNo())));

        List<MapConsoleVO.Point> pointVOs = new ArrayList<>(points.size());
        int disabledCount = 0;
        for (MapPoint p : points) {
            MapConsoleVO.Point vo = new MapConsoleVO.Point();
            vo.setId(p.getId());
            vo.setCode(p.getCode());
            vo.setName(p.getName());
            vo.setPointType(p.getPointType());
            vo.setX(p.getX());
            vo.setY(p.getY());
            vo.setZone(p.getZone());
            vo.setDisabled(Boolean.TRUE.equals(p.getDisabled()));
            vo.setOffline(Boolean.TRUE.equals(p.getOffline()));
            vo.setFault(Boolean.TRUE.equals(p.getFault()));
            vo.setPileType(p.getPileType());
            if (StringUtils.hasText(p.getPileType())) {
                vo.setPileTypeName(pileTypeNames.get(p.getPileType()));
            }
            if (vo.getDisabled()) {
                disabledCount++;
            }
            List<Location> bound = locByPoint.getOrDefault(p.getCode(), Collections.emptyList());
            vo.setBoundLocCount(bound.size());
            vo.setBoundLocCode(bound.isEmpty() ? null : bound.get(0).getCode());
            boolean occupied = bound.stream().anyMatch(l -> occupiedLocs.contains(l.getCode()));
            String taskNo = taskByPoint.get(p.getCode());
            vo.setState(taskNo != null || occupied ? "占用" : StringUtils.hasText(p.getState()) ? p.getState() : "空闲");
            vo.setTaskNo(taskNo);
            if (StringUtils.hasText(p.getAttrsJson())) {
                try {
                    JsonNode node = json.readTree(p.getAttrsJson());
                    vo.setAttrs(node);
                } catch (Exception ignored) {
                    vo.setAttrs(null);
                }
            }
            pointVOs.add(vo);
        }

        List<MapConsoleVO.Zone> zoneVOs = zones.stream().map(z -> {
            MapConsoleVO.Zone vo = new MapConsoleVO.Zone();
            vo.setId(z.getId());
            vo.setCode(z.getCode());
            vo.setName(z.getName());
            vo.setZoneType(z.getZoneType());
            vo.setX(z.getX());
            vo.setY(z.getY());
            vo.setW(z.getW());
            vo.setH(z.getH());
            vo.setFixed(Boolean.TRUE.equals(z.getFixedZone()));
            return vo;
        }).toList();

        List<MapConsoleVO.Line> lineVOs = lines.stream()
                .filter(l -> pointByCode.containsKey(l.getFromPoint()) && pointByCode.containsKey(l.getToPoint()))
                .map(l -> {
                    MapConsoleVO.Line vo = new MapConsoleVO.Line();
                    vo.setId(l.getId());
                    vo.setLineCode(l.getLineCode());
                    vo.setFromPoint(l.getFromPoint());
                    vo.setToPoint(l.getToPoint());
                    vo.setX1(coordX.get(l.getFromPoint()));
                    vo.setY1(coordY.get(l.getFromPoint()));
                    vo.setX2(coordX.get(l.getToPoint()));
                    vo.setY2(coordY.get(l.getToPoint()));
                    vo.setForwardOn(Boolean.TRUE.equals(l.getForwardOn()));
                    vo.setBackwardOn(Boolean.TRUE.equals(l.getBackwardOn()));
                    vo.setAllowModels(l.getAllowModels());
                    vo.setHeading(StringUtils.hasText(l.getHeading()) ? l.getHeading() : "自动");
                    vo.setHeadingBack(StringUtils.hasText(l.getHeadingBack()) ? l.getHeadingBack() : "自动");
                    vo.setAllowModelsBack(l.getAllowModelsBack());
                    return vo;
                }).toList();

        // 只画当前地图所属仓库的机器人：机器人挂在仓库下，跨仓机器人不在这张图上
        List<Robot> robots = robotMapper.selectList(new LambdaQueryWrapper<Robot>()
                .eq(Robot::getWarehouseCode, version.getWarehouseCode())
                .orderByAsc(Robot::getCode));
        Map<String, String> paused = robotTaskMapper.selectList(new LambdaQueryWrapper<RobotTask>()
                        .eq(RobotTask::getStatus, "已挂起"))
                .stream().collect(Collectors.toMap(RobotTask::getRobotCode, RobotTask::getTaskNo, (a, b) -> a));
        // 抽屉「任务」页：该机未结束的机器人任务，按任务号聚合
        Map<String, List<RobotTask>> openTasks = robotTaskMapper.selectList(new LambdaQueryWrapper<RobotTask>()
                        .in(RobotTask::getStatus, "执行中", "已分派", "待分派", "已挂起")
                        .orderByAsc(RobotTask::getTaskNo, RobotTask::getSeq))
                .stream().collect(Collectors.groupingBy(RobotTask::getRobotCode));
        // 抽屉「基础数据」页：今日完成单量
        Map<String, Long> todayDone = robotTaskMapper.selectList(new LambdaQueryWrapper<RobotTask>()
                        .in(RobotTask::getStatus, "已完成", "人工完成")
                        .ge(RobotTask::getDispatchAt, LocalDate.now().atStartOfDay()))
                .stream().filter(t -> StringUtils.hasText(t.getRobotCode()))
                .collect(Collectors.groupingBy(RobotTask::getRobotCode, Collectors.counting()));

        List<MapConsoleVO.Robot> robotVOs = robots.stream().map(r -> {
            MapConsoleVO.Robot vo = new MapConsoleVO.Robot();
            vo.setCode(r.getCode());
            vo.setName(r.getName());
            vo.setModelCode(r.getModelCode());
            vo.setRunState(r.getRunState());
            vo.setJobState(r.getJobState());
            vo.setTaskNo(r.getCurrentTask());
            vo.setBattery(r.getBattery());
            vo.setOnline(Boolean.TRUE.equals(r.getOnline()));
            vo.setX(r.getMapX());
            vo.setY(r.getMapY());
            vo.setHeading(r.getHeading() == null ? 0 : r.getHeading());
            vo.setPointCode(r.getCurrentPoint());
            vo.setParkingPoint(r.getParkingPoint());
            MapPoint p = r.getCurrentPoint() == null ? null : pointByCode.get(r.getCurrentPoint());
            vo.setPointName(p == null ? null : p.getName());
            vo.setPausedTaskNo(paused.get(r.getCode()));
            vo.setSlots(r.getSlots());
            vo.setTodayDone(todayDone.getOrDefault(r.getCode(), 0L).intValue());
            vo.setTasks(openTasks.getOrDefault(r.getCode(), Collections.emptyList()).stream().map(t -> {
                MapConsoleVO.TaskBrief b = new MapConsoleVO.TaskBrief();
                b.setTaskNo(t.getTaskNo());
                b.setTaskType(t.getTaskType());
                b.setStatus(t.getStatus());
                b.setFromPoint(t.getFromPoint());
                b.setToPoint(t.getToPoint());
                b.setDispatchAt(t.getDispatchAt());
                b.setRemark(t.getRemark());
                return b;
            }).toList());
            return vo;
        }).toList();

        List<MapConsoleVO.Alert> alerts = jobLogMapper.selectList(new LambdaQueryWrapper<JobLog>()
                        .in(JobLog::getLevel, "ERROR", "WARN")
                        .orderByDesc(JobLog::getLogTime).orderByDesc(JobLog::getId)
                        .last("limit 8"))
                .stream().map(l -> {
                    MapConsoleVO.Alert a = new MapConsoleVO.Alert();
                    a.setId(l.getId());
                    a.setLevel(l.getLevel());
                    a.setCategory(alertCategory(l));
                    String content = l.getContent() == null ? "" : l.getContent();
                    a.setTitle(content.length() > 34 ? content.substring(0, 34) + "…" : content);
                    a.setDetail(content);
                    a.setTime(l.getLogTime());
                    a.setDeviceCode(l.getDeviceCode());
                    a.setTaskNo(l.getTaskNo());
                    a.setSource(l.getSource());
                    return a;
                }).toList();

        MapConsoleVO.Stats stats = new MapConsoleVO.Stats();
        stats.setPoints(points.size());
        stats.setDisabledPoints(disabledCount);
        stats.setLines(lines.size());
        stats.setZones(zones.size());
        stats.setRobots(robots.size());
        stats.setOnlineRobots((int) robots.stream().filter(r -> Boolean.TRUE.equals(r.getOnline())).count());
        stats.setRunningRobots((int) robots.stream()
                .filter(r -> "作业中".equals(r.getRunState()) || "调度中".equals(r.getRunState())).count());
        stats.setChargingRobots((int) robots.stream().filter(r -> "充电".equals(r.getRunState())).count());
        stats.setLowBatteryRobots((int) robots.stream()
                .filter(r -> r.getBattery() != null && r.getBattery() <= 20).count());

        MapConsoleVO vo = new MapConsoleVO();
        vo.setVersionId(version.getId());
        vo.setWarehouseCode(version.getWarehouseCode());
        vo.setVersionNo(version.getVersionNo());
        vo.setFileName(version.getFileName());
        vo.setFloor(version.getFloor());
        vo.setScanDevice(version.getScanDevice());
        vo.setScannedAt(version.getScannedAt());
        // 比例为空时按 20 px/m 兜底，避免前端拿到 null 后所有长度显示为 0
        vo.setPxPerMeter(version.getPxPerMeter() == null
                ? new java.math.BigDecimal("20") : version.getPxPerMeter());
        // 画布尺寸按版本存；为空按 1100×780 兜底，前端据此裁剪可视范围
        vo.setCanvasW(version.getCanvasW() == null ? 1100 : version.getCanvasW());
        vo.setCanvasH(version.getCanvasH() == null ? 780 : version.getCanvasH());
        vo.setStats(stats);
        vo.setZones(zoneVOs);
        vo.setPoints(pointVOs);
        vo.setLines(lineVOs);
        vo.setRobots(robotVOs);
        vo.setAlerts(alerts);
        return vo;
    }

    // ---------------- 编辑态保存 ----------------

    @Transactional(rollbackFor = Exception.class)
    public MapConsoleVO saveLayout(MapLayoutSaveReq req, String operator) {
        MapVersion version = mapVersionMapper.selectById(req.getVersionId());
        if (version == null) {
            throw BizException.of(ErrCode.MAP_VERSION_NOT_FOUND, "地图版本 " + req.getVersionId() + " 不存在");
        }

        List<MapLayoutSaveReq.PointItem> inPoints = req.getPoints() == null ? List.of() : req.getPoints();
        List<MapLayoutSaveReq.LineItem> inLines = req.getLines() == null ? List.of() : req.getLines();
        List<MapLayoutSaveReq.ZoneItem> inZones = req.getZones() == null ? List.of() : req.getZones();

        // 1) 点位校验
        Set<String> codes = new HashSet<>();
        for (MapLayoutSaveReq.PointItem p : inPoints) {
            if (!codes.add(p.getCode())) {
                throw BizException.of(ErrCode.MAP_LAYOUT_ILLEGAL, "点位编码 " + p.getCode() + " 重复");
            }
            if (!POINT_TYPES.contains(p.getPointType())) {
                throw BizException.of(ErrCode.MAP_LAYOUT_ILLEGAL,
                        "点位 " + p.getCode() + " 类型不合法：" + p.getPointType());
            }
            if (p.getX() == null || p.getY() == null || p.getX() < 0 || p.getX() > 1100
                    || p.getY() < 0 || p.getY() > 780) {
                throw BizException.of(ErrCode.MAP_LAYOUT_ILLEGAL,
                        "点位 " + p.getCode() + " 坐标超出画布（1100×780）");
            }
        }
        // 2) 线边校验：端点必须在本次点位集合内；有向唯一（A→B 与 B→A 视为两条独立线边）
        Set<String> pairs = new HashSet<>();
        Set<String> lineCodes = new HashSet<>();
        for (MapLayoutSaveReq.LineItem l : inLines) {
            if (!lineCodes.add(l.getLineCode())) {
                throw BizException.of(ErrCode.MAP_LINE_EXISTS, "线边编码 " + l.getLineCode() + " 重复");
            }
            if (!codes.contains(l.getFromPoint()) || !codes.contains(l.getToPoint())) {
                throw BizException.of(ErrCode.MAP_LAYOUT_ILLEGAL,
                        "线边 " + l.getLineCode() + " 的端点不在当前点位集合内");
            }
            if (l.getFromPoint().equals(l.getToPoint())) {
                throw BizException.of(ErrCode.MAP_LAYOUT_ILLEGAL, "线边 " + l.getLineCode() + " 不能自连");
            }
            if (StringUtils.hasText(l.getHeading()) && !LINE_HEADINGS.contains(l.getHeading())) {
                throw BizException.of(ErrCode.MAP_LAYOUT_ILLEGAL,
                        "线边 " + l.getLineCode() + " 正向车头朝向不合法：" + l.getHeading());
            }
            if (StringUtils.hasText(l.getHeadingBack()) && !LINE_HEADINGS.contains(l.getHeadingBack())) {
                throw BizException.of(ErrCode.MAP_LAYOUT_ILLEGAL,
                        "线边 " + l.getLineCode() + " 反向车头朝向不合法：" + l.getHeadingBack());
            }
            String key = l.getFromPoint() + "|" + l.getToPoint();
            if (!pairs.add(key)) {
                throw BizException.of(ErrCode.MAP_LINE_EXISTS,
                        "线边 " + l.getFromPoint() + " → " + l.getToPoint() + " 已存在（同一方向只允许一条）");
            }
        }
        // 3) 区域校验
        Set<String> zoneCodes = new HashSet<>();
        for (MapLayoutSaveReq.ZoneItem z : inZones) {
            if (!zoneCodes.add(z.getCode())) {
                throw BizException.of(ErrCode.MAP_LAYOUT_ILLEGAL, "区域编码 " + z.getCode() + " 重复");
            }
            if (!ZONE_TYPES.contains(z.getZoneType())) {
                throw BizException.of(ErrCode.MAP_LAYOUT_ILLEGAL, "区域 " + z.getCode() + " 类型不合法");
            }
        }

        List<MapPoint> oldPoints = mapPointMapper.selectList(new LambdaQueryWrapper<MapPoint>()
                .eq(MapPoint::getMapVersionId, version.getId()));
        List<MapZone> oldZones = mapZoneMapper.selectList(new LambdaQueryWrapper<MapZone>()
                .eq(MapZone::getMapVersionId, version.getId()));
        List<MapLine> oldLines = mapLineMapper.selectList(new LambdaQueryWrapper<MapLine>()
                .eq(MapLine::getMapVersionId, version.getId()));

        // 4) 已绑定库位的点位禁止删除
        List<String> removedPointCodes = oldPoints.stream().map(MapPoint::getCode)
                .filter(c -> !codes.contains(c)).toList();
        if (!removedPointCodes.isEmpty()) {
            Long bound = locationMapper.selectCount(new LambdaQueryWrapper<Location>()
                    .in(Location::getPointCode, removedPointCodes));
            if (bound != null && bound > 0) {
                throw BizException.of(ErrCode.MAP_LAYOUT_ILLEGAL,
                        "有 " + bound + " 个库位仍绑定在被删除的点位上，请先在「作业点绑定」解绑");
            }
        }
        // 5) 固定区域（归巢区 / 停放区）禁止删除
        List<String> removedFixed = oldZones.stream()
                .filter(z -> Boolean.TRUE.equals(z.getFixedZone()) && !zoneCodes.contains(z.getCode()))
                .map(MapZone::getCode).toList();
        if (!removedFixed.isEmpty()) {
            throw BizException.of(ErrCode.MAP_ZONE_FIXED,
                    "固定区域 " + String.join("、", removedFixed) + " 不可删除（可显隐）");
        }

        // 6) 落库：先删后 upsert
        mapLineMapper.delete(new LambdaQueryWrapper<MapLine>().eq(MapLine::getMapVersionId, version.getId()));
        mapZoneMapper.delete(new LambdaQueryWrapper<MapZone>().eq(MapZone::getMapVersionId, version.getId()));
        mapPointMapper.delete(new LambdaQueryWrapper<MapPoint>().eq(MapPoint::getMapVersionId, version.getId()));

        for (MapLayoutSaveReq.PointItem p : inPoints) {
            MapPoint mp = new MapPoint();
            mp.setMapVersionId(version.getId());
            mp.setCode(p.getCode());
            // 名称留空时与点位编码一致（编码由系统生成，名称可自定义）
            mp.setName(StringUtils.hasText(p.getName()) ? p.getName().trim() : p.getCode());
            mp.setPointType(p.getPointType());
            mp.setX(p.getX());
            mp.setY(p.getY());
            mp.setZone(p.getZone());
            mp.setState(StringUtils.hasText(p.getState()) ? p.getState() : "空闲");
            mp.setDisabled(Boolean.TRUE.equals(p.getDisabled()));
            mp.setOffline(Boolean.FALSE);
            mp.setFault(Boolean.FALSE);
            mp.setPileType(StringUtils.hasText(p.getPileType()) ? p.getPileType().trim() : null);
            mp.setAttrsJson(StringUtils.hasText(p.getAttrsJson()) ? p.getAttrsJson() : null);
            mapPointMapper.insert(mp);
        }
        for (MapLayoutSaveReq.ZoneItem z : inZones) {
            MapZone mz = new MapZone();
            mz.setMapVersionId(version.getId());
            mz.setCode(z.getCode());
            mz.setName(z.getName());
            mz.setZoneType(z.getZoneType());
            mz.setX(z.getX());
            mz.setY(z.getY());
            mz.setW(z.getW());
            mz.setH(z.getH());
            mz.setFixedZone(Boolean.TRUE.equals(z.getFixed()));
            mapZoneMapper.insert(mz);
        }
        for (MapLayoutSaveReq.LineItem l : inLines) {
            MapLine ml = new MapLine();
            ml.setMapVersionId(version.getId());
            ml.setLineCode(l.getLineCode());
            ml.setFromPoint(l.getFromPoint());
            ml.setToPoint(l.getToPoint());
            ml.setForwardOn(l.getForwardOn() == null ? Boolean.TRUE : l.getForwardOn());
            ml.setBackwardOn(l.getBackwardOn() == null ? Boolean.TRUE : l.getBackwardOn());
            ml.setAllowModels(l.getAllowModels());
            ml.setHeading(StringUtils.hasText(l.getHeading()) ? l.getHeading() : "自动");
            ml.setHeadingBack(StringUtils.hasText(l.getHeadingBack()) ? l.getHeadingBack() : "自动");
            ml.setAllowModelsBack(l.getAllowModelsBack());
            mapLineMapper.insert(ml);
        }

        // 画布尺寸：没传就沿用原值；传了就校验范围，避免存出 0 宽或离谱尺寸
        int canvasW = version.getCanvasW() == null ? 1100 : version.getCanvasW();
        int canvasH = version.getCanvasH() == null ? 780 : version.getCanvasH();
        if (req.getCanvasW() != null) {
            if (req.getCanvasW() < 200 || req.getCanvasW() > 20000) {
                throw BizException.of(ErrCode.PARAM_INVALID, "画布宽度需在 200 ~ 20000 之间");
            }
            canvasW = req.getCanvasW();
        }
        if (req.getCanvasH() != null) {
            if (req.getCanvasH() < 200 || req.getCanvasH() > 20000) {
                throw BizException.of(ErrCode.PARAM_INVALID, "画布高度需在 200 ~ 20000 之间");
            }
            canvasH = req.getCanvasH();
        }

        mapVersionMapper.update(null, new LambdaUpdateWrapper<MapVersion>()
                .eq(MapVersion::getId, version.getId())
                .set(MapVersion::getPointCount, inPoints.size())
                .set(MapVersion::getLineCount, inLines.size())
                .set(MapVersion::getCanvasW, canvasW)
                .set(MapVersion::getCanvasH, canvasH));

        JobLog log = new JobLog();
        log.setLogTime(java.time.LocalDateTime.now());
        log.setLogType("操作");
        log.setLevel("INFO");
        log.setContent("保存中控地图 " + version.getVersionNo() + " 布局：点位 " + inPoints.size()
                + " / 线边 " + inLines.size() + " / 区域 " + inZones.size()
                + "，画布 " + canvasW + "×" + canvasH);
        log.setSource("WCS");
        log.setOperator(operator);
        jobLogMapper.insert(log);

        return overview(version.getId(), null);
    }

    /**
     * 机器人抽屉「手动调度」：点位下发 / 充电下发，生成一条机器人任务。
     * 充电下发不指定桩位，由系统按「就近空闲桩优先」自动选。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> dispatch(String robotCode, MapConsoleDispatchReq req, Long versionId, String operator) {
        Robot robot = robotMapper.selectById(robotCode);
        if (robot == null) {
            throw BizException.of(ErrCode.ROBOT_NOT_FOUND, "机器人 " + robotCode + " 不存在");
        }
        if (!Boolean.TRUE.equals(robot.getOnline())) {
            throw BizException.of(ErrCode.PARAM_INVALID, "机器人 " + robotCode + " 当前离线，无法下发任务");
        }
        MapVersion version = resolveVersion(versionId, null);

        String mode = StringUtils.hasText(req.getMode()) ? req.getMode() : "move";
        boolean charge = "charge".equals(mode);
        String jobType = StringUtils.hasText(req.getJobType()) ? req.getJobType() : "空驶";

        MapPoint target;
        if (charge) {
            target = nearestIdlePile(version.getId(), robot);
            if (target == null) {
                throw BizException.of(ErrCode.PILE_NOT_AVAILABLE, "当前地图没有可用充电桩（已禁用 / 下线 / 故障 / 占用），无法下发充电任务");
            }
            jobType = "空驶";
        } else {
            if (!StringUtils.hasText(req.getPointCode())) {
                throw BizException.of(ErrCode.PARAM_INVALID, "请先选择目标点位");
            }
            target = mapPointMapper.selectOne(new LambdaQueryWrapper<MapPoint>()
                    .eq(MapPoint::getMapVersionId, version.getId())
                    .eq(MapPoint::getCode, req.getPointCode())
                    .last("limit 1"));
            if (target == null) {
                throw BizException.of(ErrCode.POINT_NOT_FOUND, "点位 " + req.getPointCode() + " 不存在");
            }
            if (Boolean.TRUE.equals(target.getDisabled())) {
                throw BizException.of(ErrCode.POINT_DISABLED, "点位 " + target.getCode() + " 已禁用，不能作为下发目标");
            }
            if (!Set.of("路径点", "等待点", "充电桩", "库位点", "交接点").contains(target.getPointType())) {
                throw BizException.of(ErrCode.PARAM_INVALID,
                        "点位 " + target.getCode() + " 类型为「" + target.getPointType() + "」，不支持停靠");
            }
        }

        boolean after = "after".equals(req.getWay());
        String status = after ? "待分派" : "已分派";
        String taskType = switch (jobType) {
            case "取箱" -> "整箱出库";
            case "放箱" -> "整箱入库";
            default -> "移动";
        };
        String taskNo = nextRobotTaskNo();

        RobotTask rt = new RobotTask();
        rt.setTaskNo(taskNo);
        rt.setSeq(1);
        rt.setRobotCode(robotCode);
        rt.setTaskType(taskType);
        rt.setFromPoint(robot.getCurrentPoint());
        rt.setToPoint(target.getCode());
        rt.setStatus(status);
        rt.setDispatchAt(after ? null : LocalDateTime.now());
        rt.setRemark(charge
                ? "手动充电下发 · 目标电量 " + (req.getTargetSoc() == null ? 90 : req.getTargetSoc()) + "%"
                : "手动调度 · " + jobType + (after ? " · 当前任务完成后下发" : ""));
        rt.setOperator(operator);
        robotTaskMapper.insert(rt);

        // 拆分执行明细：手动调度同样落库子任务，界面不展示
        robotSubtaskWriter.writeManual(rt, jobType, charge, operator, !after);

        JobLog log = new JobLog();
        log.setLogTime(LocalDateTime.now());
        log.setDeviceCode(robotCode);
        log.setRobotTaskNo(taskNo);
        log.setLogType("操作");
        log.setLevel("INFO");
        log.setContent("手动调度 " + robotCode + " → " + target.getCode() + "（" + jobType + " · " + taskNo + "）");
        log.setSource("WCS");
        log.setOperator(operator);
        jobLogMapper.insert(log);

        Map<String, Object> r = new HashMap<>();
        r.put("taskNo", taskNo);
        r.put("robotCode", robotCode);
        r.put("toPoint", target.getCode());
        r.put("toPointName", target.getName());
        r.put("taskType", taskType);
        r.put("status", status);
        return r;
    }

    /** 充电下发选桩：未禁用 / 未下线 / 未故障 / 非占用的充电桩里取离机器人最近的一个 */
    private MapPoint nearestIdlePile(Long versionId, Robot robot) {
        return mapPointMapper.selectList(new LambdaQueryWrapper<MapPoint>()
                        .eq(MapPoint::getMapVersionId, versionId)
                        .eq(MapPoint::getPointType, "充电桩"))
                .stream()
                .filter(p -> !Boolean.TRUE.equals(p.getDisabled()))
                .filter(p -> !Boolean.TRUE.equals(p.getOffline()) && !Boolean.TRUE.equals(p.getFault()))
                .filter(p -> !"占用".equals(p.getState()))
                .min(Comparator.comparingDouble(p -> {
                    double dx = (p.getX() == null ? 0 : p.getX()) - (robot.getMapX() == null ? 0 : robot.getMapX());
                    double dy = (p.getY() == null ? 0 : p.getY()) - (robot.getMapY() == null ? 0 : robot.getMapY());
                    return dx * dx + dy * dy;
                })).orElse(null);
    }

    /** 机器人任务号：使用 32 位 UID，全局唯一且不暴露批次信息 */
    private String nextRobotTaskNo() {
        return com.qingcang.wcs.common.Uid.next();
    }

    /**
     * 充电桩点位在线 / 离线切换：与充电桩基础数据（t_pile.status）联动。
     * <p>
     * 口径：
     * <ul>
     *   <li>下线 → 点位 offline=true，状态置「离线」，立即退出充电选桩；</li>
     *   <li>上线 → 点位 offline=false，状态回到「空闲」（故障仍需人工处理，不自动清除）；</li>
     *   <li>充电中不允许下线，需先在任务侧结束充电；</li>
     * </ul>
     * 写一条作业日志，便于追溯是谁在什么时候改了桩的在线状态。
     */
    @Transactional(rollbackFor = Exception.class)
    public MapConsoleVO.Point setPileOnline(String code, boolean online, Long versionId, String operator) {
        MapPoint p = mapPointMapper.selectOne(new LambdaQueryWrapper<MapPoint>()
                .eq(MapPoint::getCode, code)
                .eq(versionId != null, MapPoint::getMapVersionId, versionId)
                .last("limit 1"));
        if (p == null) {
            throw BizException.of(ErrCode.POINT_NOT_FOUND, "点位 " + code + " 不存在");
        }
        if (!"充电桩".equals(p.getPointType())) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "点位 " + code + " 类型为「" + p.getPointType() + "」，只有充电桩点位可切换在线 / 离线");
        }

        Pile pile = pileMapper.selectOne(new LambdaQueryWrapper<Pile>()
                .eq(Pile::getPointCode, code).last("limit 1"));
        if (!online && pile != null && "充电中".equals(pile.getStatus())) {
            throw BizException.of(ErrCode.PILE_CHARGING,
                    "充电桩 " + pile.getCode() + " 正在充电（" + pile.getChargingRobot() + "），请先结束充电再下线");
        }

        mapPointMapper.update(null, new LambdaUpdateWrapper<MapPoint>()
                .eq(MapPoint::getId, p.getId())
                .set(MapPoint::getOffline, !online)
                // 上线只回到空闲；下线统一置离线
                .set(MapPoint::getState, online ? "空闲" : "离线"));
        if (online) {
            // 上线时清掉人工下线标记对应的桩状态；故障保持不动，避免掩盖真实故障
            mapPointMapper.update(null, new LambdaUpdateWrapper<MapPoint>()
                    .eq(MapPoint::getId, p.getId())
                    .set(MapPoint::getFault, false));
        }

        String pileCode = pile == null ? null : pile.getCode();
        if (pile != null && !"故障".equals(pile.getStatus())) {
            pileMapper.update(null, new LambdaUpdateWrapper<Pile>()
                    .eq(Pile::getCode, pile.getCode())
                    .set(Pile::getStatus, online ? "空闲" : "离线")
                    .set(Pile::getOperator, operator));
        }

        JobLog log = new JobLog();
        log.setLogTime(LocalDateTime.now());
        log.setDeviceCode(pileCode);
        log.setLogType("操作");
        log.setLevel(online ? "INFO" : "WARN");
        log.setContent("充电桩点位 " + code + (pileCode == null ? "" : "（" + pileCode + "）")
                + (online ? " 置为在线，恢复参与充电选桩" : " 置为离线，退出充电选桩"));
        log.setSource("WCS");
        log.setOperator(operator);
        jobLogMapper.insert(log);

        MapConsoleVO.Point vo = new MapConsoleVO.Point();
        vo.setId(p.getId());
        vo.setCode(p.getCode());
        vo.setName(p.getName());
        vo.setPointType(p.getPointType());
        vo.setState(online ? "空闲" : "离线");
        vo.setDisabled(p.getDisabled());
        vo.setOffline(!online);
        return vo;
    }

    /** 单点启用 / 停用（地图上「禁用点位标记」开关） */
    @Transactional(rollbackFor = Exception.class)
    public MapConsoleVO.Point togglePoint(String code, boolean disabled, Long versionId) {
        MapPoint p = mapPointMapper.selectOne(new LambdaQueryWrapper<MapPoint>()
                .eq(MapPoint::getCode, code)
                .eq(versionId != null, MapPoint::getMapVersionId, versionId)
                .last("limit 1"));
        if (p == null) {
            throw BizException.of(ErrCode.POINT_NOT_FOUND, "点位 " + code + " 不存在");
        }
        mapPointMapper.update(null, new LambdaUpdateWrapper<MapPoint>()
                .eq(MapPoint::getId, p.getId())
                .set(MapPoint::getDisabled, disabled)
                .set(MapPoint::getState, disabled ? "锁定" : "空闲"));
        MapConsoleVO.Point vo = new MapConsoleVO.Point();
        vo.setId(p.getId());
        vo.setCode(p.getCode());
        vo.setDisabled(disabled);
        vo.setState(disabled ? "锁定" : "空闲");
        return vo;
    }

    /**
     * 更新地图比例（1 米 = 多少画布像素）。
     * 线边长度依赖该比例换算成实际米数，未设置时前端按 20 px/m 兜底。
     */
    @Transactional(rollbackFor = Exception.class)
    public java.math.BigDecimal updateScale(Long versionId, java.math.BigDecimal pxPerMeter) {
        if (pxPerMeter == null || pxPerMeter.signum() <= 0) {
            throw BizException.of(ErrCode.PARAM_INVALID, "地图比例必须大于 0");
        }
        if (pxPerMeter.compareTo(new java.math.BigDecimal("1000")) > 0) {
            throw BizException.of(ErrCode.PARAM_INVALID, "地图比例过大（上限 1000 px/m）");
        }
        MapVersion version = resolveVersion(versionId, null);
        mapVersionMapper.update(null, new LambdaUpdateWrapper<MapVersion>()
                .eq(MapVersion::getId, version.getId())
                .set(MapVersion::getPxPerMeter, pxPerMeter));
        return pxPerMeter;
    }

    /** 生成区域编码：类型缩写 + 三位数字 */
    public String nextZoneCode(String zoneType) {
        String abbr = ZONE_ABBR.getOrDefault(zoneType, "ZN");
        return String.format("%s-%03d", abbr, (int) (System.currentTimeMillis() % 900) + 100);
    }

    /**
     * 路径规划（最短路）：按线边的有向通行能力在点位上做 Dijkstra。
     * <p>
     * 一条线边按两个开关拆成最多两条「有向一步」：forwardOn → A→B，backwardOn → B→A；
     * 禁行（两个都关）不参与，单向只有一侧可走，因此「反向要不要单独建线边」直接体现为可达性。
     * 每段返回该线边的车头朝向：显式配置「上/下/左/右」按配置下发，配置「自动」按实际行进方向推算，
     * RCS 据此在段上调整本体朝向后再行走。
     */
    public Map<String, Object> route(String fromCode, String toCode, Long versionId) {
        if (!StringUtils.hasText(fromCode) || !StringUtils.hasText(toCode)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "请指定起点与终点");
        }
        MapVersion version = resolveVersion(versionId, null);
        List<MapPoint> points = mapPointMapper.selectList(new LambdaQueryWrapper<MapPoint>()
                .eq(MapPoint::getMapVersionId, version.getId()));
        Map<String, MapPoint> byCode = points.stream()
                .collect(Collectors.toMap(MapPoint::getCode, Function.identity(), (a, b) -> a));
        if (!byCode.containsKey(fromCode) || !byCode.containsKey(toCode)) {
            throw BizException.of(ErrCode.POINT_NOT_FOUND, "起点或终点不在地图 " + version.getVersionNo() + " 内");
        }
        List<MapLine> lines = mapLineMapper.selectList(new LambdaQueryWrapper<MapLine>()
                .eq(MapLine::getMapVersionId, version.getId()));
        // 长度换算比例：未设置时按 20 px/m 兜底，与前端展示口径一致
        double pxPerMeter = version.getPxPerMeter() == null ? 20.0 : version.getPxPerMeter().doubleValue();
        if (pxPerMeter <= 0) pxPerMeter = 20.0;

        // 邻接表：按通行开关展开成有向一步（同一条线边可提供正反两个方向）
        Map<String, List<Object[]>> adj = new HashMap<>();
        for (MapLine l : lines) {
            if (!byCode.containsKey(l.getFromPoint()) || !byCode.containsKey(l.getToPoint())) continue;
            if (Boolean.TRUE.equals(l.getForwardOn())) {
                adj.computeIfAbsent(l.getFromPoint(), k -> new ArrayList<>()).add(new Object[]{l, Boolean.FALSE});
            }
            if (Boolean.TRUE.equals(l.getBackwardOn())) {
                adj.computeIfAbsent(l.getToPoint(), k -> new ArrayList<>()).add(new Object[]{l, Boolean.TRUE});
            }
        }

        Map<String, Double> dist = new HashMap<>();
        Map<String, Object[]> prev = new HashMap<>();
        PriorityQueue<String> pq = new PriorityQueue<>(Comparator.comparingDouble(c -> dist.getOrDefault(c, Double.MAX_VALUE)));
        dist.put(fromCode, 0.0);
        pq.add(fromCode);
        Set<String> done = new HashSet<>();
        while (!pq.isEmpty()) {
            String cur = pq.poll();
            if (!done.add(cur)) continue;
            if (cur.equals(toCode)) break;
            for (Object[] step : adj.getOrDefault(cur, List.of())) {
                MapLine l = (MapLine) step[0];
                boolean reversed = (Boolean) step[1];
                String next = reversed ? l.getFromPoint() : l.getToPoint();
                MapPoint a = byCode.get(cur);
                MapPoint b = byCode.get(next);
                double nd = dist.getOrDefault(cur, Double.MAX_VALUE)
                        + Math.hypot(b.getX() - a.getX(), b.getY() - a.getY());
                if (nd < dist.getOrDefault(next, Double.MAX_VALUE) - 1e-6) {
                    dist.put(next, nd);
                    prev.put(next, step);
                    pq.add(next);
                }
            }
        }

        Map<String, Object> out = new HashMap<>();
        out.put("from", fromCode);
        out.put("to", toCode);
        boolean reachable = dist.containsKey(toCode);
        out.put("reachable", reachable);
        if (!reachable) {
            out.put("path", List.of());
            out.put("edges", List.of());
            out.put("totalLength", null);
            out.put("reason", "按当前线边通行方向不可达（单向边需存在反向线边才能回程）");
            return out;
        }

        // 回溯路径
        Deque<Object[]> stack = new ArrayDeque<>();
        String cur = toCode;
        while (!cur.equals(fromCode)) {
            Object[] step = prev.get(cur);
            if (step == null) break;
            stack.push(step);
            MapLine l = (MapLine) step[0];
            boolean reversed = (Boolean) step[1];
            cur = reversed ? l.getToPoint() : l.getFromPoint();
        }

        List<String> path = new ArrayList<>();
        path.add(fromCode);
        List<Map<String, Object>> edges = new ArrayList<>();
        String walk = fromCode;
        for (Object[] step : stack) {
            MapLine l = (MapLine) step[0];
            boolean reversed = (Boolean) step[1];
            String next = reversed ? l.getFromPoint() : l.getToPoint();
            MapPoint a = byCode.get(walk);
            MapPoint b = byCode.get(next);
            // 双向线边的正/反向可各自配置车头朝向与允许机型，这里按实际行走方向取值
            String cfgHeading = reversed
                    ? (StringUtils.hasText(l.getHeadingBack()) ? l.getHeadingBack() : "自动")
                    : (StringUtils.hasText(l.getHeading()) ? l.getHeading() : "自动");
            String cfgModels = reversed ? l.getAllowModelsBack() : l.getAllowModels();
            Map<String, Object> e = new HashMap<>();
            e.put("lineCode", l.getLineCode());
            e.put("from", walk);
            e.put("to", next);
            e.put("reversed", reversed);
            e.put("heading", cfgHeading);
            e.put("headingText", headingByGeometry(cfgHeading, a, b));
            e.put("allowModels", StringUtils.hasText(cfgModels) ? cfgModels : null);
            // 长度按地图比例换算成实际米数（1 位小数），像素值另给一份便于核对
            double px = Math.hypot(b.getX() - a.getX(), b.getY() - a.getY());
            e.put("lengthPx", Math.round(px));
            e.put("length", round1(px / pxPerMeter));
            edges.add(e);
            path.add(next);
            walk = next;
        }
        out.put("path", path);
        out.put("edges", edges);
        out.put("totalLength", round1(dist.get(toCode) / pxPerMeter));
        out.put("pxPerMeter", pxPerMeter);
        return out;
    }

    /** 保留 1 位小数 */
    private double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    /** 车头朝向落到具体方位：配置了上下左右就用配置，自动则按行进方向推算（画布 y 向下，上 = y 减小） */
    private String headingByGeometry(String heading, MapPoint a, MapPoint b) {
        if (StringUtils.hasText(heading) && !"自动".equals(heading)) return heading;
        int dx = b.getX() - a.getX();
        int dy = b.getY() - a.getY();
        if (Math.abs(dx) >= Math.abs(dy)) return dx >= 0 ? "右" : "左";
        return dy <= 0 ? "上" : "下";
    }

    /**
     * 消息分类：作业日志的 log_type 历史上有中英文混用（TASK / 任务 等），这里统一归一到 6 类，
     * 前端按分类做分组与未读计数，不再各自解析字符串。
     */
    private String alertCategory(JobLog log) {
        String type = log.getLogType() == null ? "" : log.getLogType().trim().toUpperCase();
        String content = log.getContent() == null ? "" : log.getContent();
        switch (type) {
            case "BATTERY":
                return "电量告警";
            case "DEVICE":
                return "设备故障";
            case "ROUTE":
                return "路径交通";
            case "TASK":
                return "任务异常";
            case "操作":
                return "人工操作";
            case "任务":
                return "任务异常";
            case "异常":
                return "设备故障";
            default:
                if (content.contains("电量") || content.contains("充电")) return "电量告警";
                if (content.contains("通信") || content.contains("急停") || content.contains("故障")) return "设备故障";
                if (content.contains("路径") || content.contains("绕行") || content.contains("交通")) return "路径交通";
                return "其他";
        }
    }

    private MapVersion resolveVersion(Long versionId, String warehouseCode) {
        if (versionId != null) {
            MapVersion v = mapVersionMapper.selectById(versionId);
            if (v == null) {
                throw BizException.of(ErrCode.MAP_VERSION_NOT_FOUND, "地图版本 " + versionId + " 不存在");
            }
            return v;
        }
        // 未指定仓库时优先主仓 WH-01，避免多仓各自的生效版本互相抢占默认视图
        String wh = StringUtils.hasText(warehouseCode) ? warehouseCode : "WH-01";
        LambdaQueryWrapper<MapVersion> w = new LambdaQueryWrapper<MapVersion>()
                .eq(MapVersion::getStatus, "生效")
                .eq(MapVersion::getWarehouseCode, wh)
                .orderByDesc(MapVersion::getId);
        List<MapVersion> list = mapVersionMapper.selectList(w.last("limit 1"));
        if (list.isEmpty()) {
            throw BizException.of(ErrCode.NO_ACTIVE_MAP,
                    "仓库 " + (warehouseCode == null ? "" : warehouseCode) + " 没有生效的地图版本");
        }
        return list.get(0);
    }
}
