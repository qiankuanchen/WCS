package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.SelfSlotSaveReq;
import com.qingcang.wcs.dto.SelfSlotVO;
import com.qingcang.wcs.entity.JobLog;
import com.qingcang.wcs.entity.Robot;
import com.qingcang.wcs.entity.RobotModel;
import com.qingcang.wcs.entity.SelfSlot;
import com.qingcang.wcs.mapper.JobLogMapper;
import com.qingcang.wcs.mapper.RobotMapper;
import com.qingcang.wcs.mapper.RobotModelMapper;
import com.qingcang.wcs.mapper.SelfSlotMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 自身库配置（P05）：按「机器人」维护本体载货位。
 * <p>
 * 为什么按台而不是按型号：同型号多台机器人是各自独立的物理机构，
 * 只有按台区分才能定位到「某台车的某一层某一格」；型号只决定布局模板（层 × 每层行 × 每层列）。
 * 编码规则：{@code 机器人编码-层-行-列}，如 {@code RBT-01-2-1-3}；
 * 同一机器人内「层 + 行 + 列」唯一。
 */
@Service
@RequiredArgsConstructor
public class SelfSlotService {

    private final SelfSlotMapper slotMapper;
    private final RobotMapper robotMapper;
    private final RobotModelMapper robotModelMapper;
    private final JobLogMapper jobLogMapper;

    private static final String DEFAULT_WH = "WH-01";
    /** 单台机器人最多载货位数，防止误填出几十万条 */
    private static final int MAX_SLOTS_PER_ROBOT = 600;

    public PageResult<SelfSlotVO> page(String whCode, String robotCode, String modelCode,
                                       String keyword, long page, long size) {
        long current = Math.max(page, 1);
        long pageSize = Math.min(Math.max(size, 1), 500);
        LambdaQueryWrapper<SelfSlot> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(whCode)) {
            w.eq(SelfSlot::getWhCode, whCode);
        }
        if (StringUtils.hasText(robotCode)) {
            w.eq(SelfSlot::getRobotCode, robotCode);
        }
        if (StringUtils.hasText(modelCode)) {
            w.eq(SelfSlot::getModelCode, modelCode);
        }
        if (StringUtils.hasText(keyword)) {
            String k = keyword.trim();
            w.and(q -> q.like(SelfSlot::getSlotCode, k)
                    .or().like(SelfSlot::getRobotCode, k)
                    .or().like(SelfSlot::getModelCode, k));
        }
        // 按机器人 + 层 + 行 + 列自然序，便于逐台核对布局
        w.orderByAsc(SelfSlot::getRobotCode)
                .orderByAsc(SelfSlot::getLayer)
                .orderByAsc(SelfSlot::getGridRow)
                .orderByAsc(SelfSlot::getGridCol);

        Page<SelfSlot> p = slotMapper.selectPage(new Page<>(current, pageSize), w);

        Map<String, Robot> robots = robotMapper.selectList(null).stream()
                .collect(Collectors.toMap(Robot::getCode, Function.identity(), (a, b) -> a));
        Map<String, String> modelNames = robotModelMapper.selectList(null).stream()
                .collect(Collectors.toMap(RobotModel::getCode, RobotModel::getName, (a, b) -> a));

        PageResult<SelfSlotVO> r = new PageResult<>();
        r.setTotal(p.getTotal());
        r.setPage(p.getCurrent());
        r.setSize(p.getSize());
        r.setRecords(p.getRecords().stream().map(s -> {
            SelfSlotVO vo = new SelfSlotVO();
            vo.setSlotCode(s.getSlotCode());
            vo.setRobotCode(s.getRobotCode());
            Robot robot = s.getRobotCode() == null ? null : robots.get(s.getRobotCode());
            vo.setRobotName(robot == null ? null : robot.getName());
            vo.setModelCode(s.getModelCode());
            vo.setModelName(s.getModelCode() == null ? null : modelNames.get(s.getModelCode()));
            vo.setLayer(s.getLayer());
            vo.setGridRow(s.getGridRow());
            vo.setGridCol(s.getGridCol());
            vo.setLockRule(s.getLockRule());
            vo.setRemark(s.getRemark());
            vo.setOperator(s.getOperator());
            vo.setUpdatedAt(s.getUpdatedAt());
            return vo;
        }).toList());
        return r;
    }

    /** 新增 / 编辑单条载货位：编码由机器人 + 层 + 行 + 列生成 */
    @Transactional(rollbackFor = Exception.class)
    public SelfSlotVO save(String slotCode, SelfSlotSaveReq req, String operator) {
        Robot robot = requireRobot(req.getRobotCode());
        if (req.getLayer() == null || req.getGridRow() == null || req.getGridCol() == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "请填写层、层内行、层内列");
        }
        String code = StringUtils.hasText(slotCode)
                ? slotCode
                : buildCode(robot.getCode(), req.getLayer(), req.getGridRow(), req.getGridCol());
        SelfSlot exist = slotMapper.selectById(code);
        if (exist == null && StringUtils.hasText(slotCode)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "自身库位 " + slotCode + " 不存在");
        }
        SelfSlot dup = slotMapper.selectOne(new LambdaQueryWrapper<SelfSlot>()
                .eq(SelfSlot::getRobotCode, robot.getCode())
                .eq(SelfSlot::getLayer, req.getLayer())
                .eq(SelfSlot::getGridRow, req.getGridRow())
                .eq(SelfSlot::getGridCol, req.getGridCol())
                .ne(exist != null, SelfSlot::getSlotCode, code)
                .last("limit 1"));
        if (dup != null) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "机器人 " + robot.getCode() + " 的 第" + req.getLayer() + "层 第" + req.getGridRow() + "行 第"
                            + req.getGridCol() + "列 已存在载货位 " + dup.getSlotCode());
        }

        SelfSlot slot = exist == null ? new SelfSlot() : exist;
        slot.setSlotCode(code);
        slot.setWhCode(StringUtils.hasText(req.getWhCode()) ? req.getWhCode() : DEFAULT_WH);
        slot.setRobotCode(robot.getCode());
        slot.setModelCode(robot.getModelCode());
        slot.setLayer(req.getLayer());
        slot.setGridRow(req.getGridRow());
        slot.setGridCol(req.getGridCol());
        slot.setLockRule(StringUtils.hasText(req.getLockRule()) ? req.getLockRule() : "取放箱时锁定");
        slot.setRemark(req.getRemark());
        slot.setOperator(operator);
        if (exist == null) {
            slotMapper.insert(slot);
        } else {
            slotMapper.updateById(slot);
        }
        writeLog(operator, exist == null ? "新增自身库位" : "编辑自身库位", code,
                "机器人 " + robot.getCode() + " 第" + req.getLayer() + "层 第" + req.getGridRow() + "行 第"
                        + req.getGridCol() + "列，锁定规则 " + slot.getLockRule());
        return page(slot.getWhCode(), null, null, code, 1, 1).getRecords().stream()
                .filter(v -> v.getSlotCode().equals(code)).findFirst().orElse(null);
    }

    /**
     * 批量铺满：对所选机器人按「层数 × 每层行 × 每层列」生成。
     * 例如勾 3 台机器人、5 层、每层 2×2 → 3 × 5 × 2 × 2 = 60 个载货位。
     * 已存在的同机器人同位置会跳过，返回明细。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> generate(SelfSlotSaveReq req, String operator) {
        List<String> codes = req.getRobotCodes() == null ? List.of() : req.getRobotCodes();
        List<Robot> robots;
        // ALL = 全部机器人（可按型号收窄），便于一次给整个机队铺格位
        if (codes.stream().anyMatch("ALL"::equalsIgnoreCase)) {
            LambdaQueryWrapper<Robot> rw = new LambdaQueryWrapper<>();
            if (StringUtils.hasText(req.getFilterModelCode())) {
                rw.eq(Robot::getModelCode, req.getFilterModelCode());
            }
            rw.orderByAsc(Robot::getCode);
            robots = robotMapper.selectList(rw);
        } else {
            robots = codes.stream().filter(StringUtils::hasText).distinct()
                    .map(this::requireRobot).toList();
        }
        if (robots.isEmpty()) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    StringUtils.hasText(req.getFilterModelCode())
                            ? "型号 " + req.getFilterModelCode() + " 下没有机器人"
                            : "请至少选择一台机器人");
        }

        int layers = req.getLayers() == null ? 0 : req.getLayers();
        int rows = req.getRowsPerLayer() == null ? 0 : req.getRowsPerLayer();
        int cols = req.getColsPerLayer() == null ? 0 : req.getColsPerLayer();
        if (layers < 1 || rows < 1 || cols < 1) {
            throw BizException.of(ErrCode.PARAM_INVALID, "请填写层数、每层行数、每层列数");
        }
        long perRobot = (long) layers * rows * cols;
        if (perRobot > MAX_SLOTS_PER_ROBOT) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "单台将生成 " + perRobot + " 个载货位，超过上限 " + MAX_SLOTS_PER_ROBOT + "，请调小层数或分格");
        }
        String lockRule = StringUtils.hasText(req.getLockRule()) ? req.getLockRule() : "取放箱时锁定";
        String whCode = StringUtils.hasText(req.getWhCode()) ? req.getWhCode() : DEFAULT_WH;

        List<String> robotCodes = robots.stream().map(Robot::getCode).toList();
        // 一次性取这些机器人已有的编码，避免逐条查库
        Map<String, SelfSlot> oldMap = slotMapper.selectList(new LambdaQueryWrapper<SelfSlot>()
                        .in(SelfSlot::getRobotCode, robotCodes))
                .stream().collect(Collectors.toMap(SelfSlot::getSlotCode, Function.identity(), (a, b) -> a));

        List<SelfSlot> toInsert = new ArrayList<>();
        List<Map<String, Object>> detail = new ArrayList<>();
        int skipped = 0;
        for (Robot robot : robots) {
            int createdThis = 0;
            int skippedThis = 0;
            for (int l = 1; l <= layers; l++) {
                for (int r = 1; r <= rows; r++) {
                    for (int c = 1; c <= cols; c++) {
                        String code = buildCode(robot.getCode(), l, r, c);
                        if (oldMap.containsKey(code)) {
                            skipped++;
                            skippedThis++;
                            continue;
                        }
                        SelfSlot s = new SelfSlot();
                        s.setSlotCode(code);
                        s.setWhCode(whCode);
                        s.setRobotCode(robot.getCode());
                        s.setModelCode(robot.getModelCode());
                        s.setLayer(l);
                        s.setGridRow(r);
                        s.setGridCol(c);
                        s.setLockRule(lockRule);
                        s.setRemark(req.getRemark());
                        s.setOperator(operator);
                        toInsert.add(s);
                        createdThis++;
                    }
                }
            }
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("robotCode", robot.getCode());
            d.put("robotName", robot.getName());
            d.put("created", createdThis);
            d.put("skipped", skippedThis);
            detail.add(d);
        }
        for (SelfSlot s : toInsert) {
            slotMapper.insert(s);
        }
        writeLog(operator, "批量生成载货位", String.join(",", robotCodes),
                "机器人 " + String.join("/", robotCodes) + " 按 " + layers + " 层 × 每层 " + rows + "行 " + cols
                        + "列 生成，新增 " + toInsert.size() + " 个，跳过已存在 " + skipped + " 个");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("robots", robotCodes);
        result.put("layers", layers);
        result.put("rowsPerLayer", rows);
        result.put("colsPerLayer", cols);
        result.put("perLayer", rows * cols);
        result.put("perRobot", perRobot);
        result.put("planned", perRobot * robots.size());
        result.put("created", toInsert.size());
        result.put("skipped", skipped);
        result.put("detail", detail);
        return result;
    }

    /** 清空某台机器人的全部载货位（重新规划布局时先清再铺） */
    @Transactional(rollbackFor = Exception.class)
    public int deleteByRobot(String robotCode, String operator) {
        Robot robot = requireRobot(robotCode);
        int n = slotMapper.delete(new LambdaQueryWrapper<SelfSlot>().eq(SelfSlot::getRobotCode, robot.getCode()));
        writeLog(operator, "清空机器人载货位", robot.getCode(),
                "机器人 " + robot.getCode() + " 删除 " + n + " 个载货位");
        return n;
    }

    /** 清空某型号下全部机器人的载货位 */
    @Transactional(rollbackFor = Exception.class)
    public int deleteByModel(String modelCode, String operator) {
        if (!StringUtils.hasText(modelCode)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "请选择机器人型号");
        }
        RobotModel model = robotModelMapper.selectById(modelCode);
        if (model == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "机器人型号 " + modelCode + " 不存在");
        }
        int n = slotMapper.delete(new LambdaQueryWrapper<SelfSlot>().eq(SelfSlot::getModelCode, modelCode));
        writeLog(operator, "清空型号载货位", modelCode,
                "型号 " + modelCode + " 下全部机器人载货位删除 " + n + " 个");
        return n;
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(String slotCode, String operator) {
        SelfSlot slot = mustGet(slotCode);
        slotMapper.deleteById(slotCode);
        writeLog(operator, "删除自身库位", slotCode, "机器人 " + slot.getRobotCode()
                + " 第" + slot.getLayer() + "层 第" + slot.getGridRow() + "行 第" + slot.getGridCol() + "列");
    }

    /** 校验机器人存在，返回实体（型号从机器人带出，避免人工填错型号） */
    private Robot requireRobot(String robotCode) {
        if (!StringUtils.hasText(robotCode)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "请选择机器人");
        }
        Robot robot = robotMapper.selectById(robotCode.trim());
        if (robot == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "机器人 " + robotCode + " 不存在");
        }
        return robot;
    }

    private SelfSlot mustGet(String slotCode) {
        SelfSlot slot = slotMapper.selectById(slotCode);
        if (slot == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "自身库位 " + slotCode + " 不存在");
        }
        return slot;
    }

    /** 编码规则：{机器人编码}-{层}-{行}-{列}，如 RBT-01-2-1-3 */
    private String buildCode(String robotCode, int layer, int row, int col) {
        return robotCode + "-" + layer + "-" + row + "-" + col;
    }

    private void writeLog(String operator, String action, String deviceCode, String content) {
        JobLog log = new JobLog();
        log.setLogType("操作");
        log.setLevel("INFO");
        log.setDeviceCode(deviceCode);
        log.setContent(action + "：" + content);
        log.setOperator(operator);
        log.setSource("PC");
        jobLogMapper.insert(log);
    }
}
