package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.common.PageResult;
import com.qingcang.wcs.dto.SelfSlotSaveReq;
import com.qingcang.wcs.dto.SelfSlotVO;
import com.qingcang.wcs.entity.Carrier;
import com.qingcang.wcs.entity.CarrierType;
import com.qingcang.wcs.entity.JobLog;
import com.qingcang.wcs.entity.Robot;
import com.qingcang.wcs.entity.RobotModel;
import com.qingcang.wcs.entity.SelfSlot;
import com.qingcang.wcs.mapper.CarrierMapper;
import com.qingcang.wcs.mapper.CarrierTypeMapper;
import com.qingcang.wcs.mapper.JobLogMapper;
import com.qingcang.wcs.mapper.RobotMapper;
import com.qingcang.wcs.mapper.RobotModelMapper;
import com.qingcang.wcs.mapper.SelfSlotMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 自身库配置（P05）：机器人本体载货位的台账维护。
 * 编码规则 SLF-{机器人编码去连字符}-{层}-{列}，同一机器人的「层 + 列」唯一；
 * 清空只清载具并把状态置回空闲，不删库位本身。
 */
@Service
@RequiredArgsConstructor
public class SelfSlotService {

    private final SelfSlotMapper slotMapper;
    private final RobotMapper robotMapper;
    private final RobotModelMapper robotModelMapper;
    private final CarrierMapper carrierMapper;
    private final CarrierTypeMapper carrierTypeMapper;
    private final JobLogMapper jobLogMapper;

    private static final String DEFAULT_WH = "WH-01";

    public PageResult<SelfSlotVO> page(String whCode, String robotCode, String slotStatus, String keyword,
                                       long page, long size) {
        long current = Math.max(page, 1);
        long pageSize = Math.min(Math.max(size, 1), 500);
        LambdaQueryWrapper<SelfSlot> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(whCode)) {
            w.eq(SelfSlot::getWhCode, whCode);
        }
        if (StringUtils.hasText(robotCode)) {
            w.eq(SelfSlot::getRobotCode, robotCode);
        }
        if (StringUtils.hasText(slotStatus)) {
            w.eq(SelfSlot::getSlotStatus, slotStatus);
        }
        if (StringUtils.hasText(keyword)) {
            String k = keyword.trim();
            w.and(q -> q.like(SelfSlot::getSlotCode, k)
                    .or().like(SelfSlot::getRobotCode, k)
                    .or().like(SelfSlot::getCarrierCode, k));
        }
        // 列表统一按创建时间倒序，新维护的自身库位排在最前
        w.orderByDesc(SelfSlot::getCreatedAt).orderByAsc(SelfSlot::getSlotCode);

        Page<SelfSlot> p = slotMapper.selectPage(new Page<>(current, pageSize), w);
        List<SelfSlot> rows = p.getRecords();

        Map<String, Robot> robots = robotMapper.selectList(new LambdaQueryWrapper<Robot>()
                        .in(!rows.isEmpty(), Robot::getCode, rows.stream().map(SelfSlot::getRobotCode).distinct().toList()))
                .stream().collect(Collectors.toMap(Robot::getCode, Function.identity(), (a, b) -> a));
        Map<String, RobotModel> models = robotModelMapper.selectList(null).stream()
                .collect(Collectors.toMap(RobotModel::getCode, Function.identity(), (a, b) -> a));
        Map<String, Carrier> carriers = rows.stream().map(SelfSlot::getCarrierCode)
                .filter(Objects::nonNull).distinct().toList().isEmpty()
                ? Map.of()
                : carrierMapper.selectList(new LambdaQueryWrapper<Carrier>()
                        .in(Carrier::getCode, rows.stream().map(SelfSlot::getCarrierCode)
                                .filter(Objects::nonNull).distinct().toList()))
                .stream().collect(Collectors.toMap(Carrier::getCode, Function.identity(), (a, b) -> a));
        Map<String, CarrierType> types = carrierTypeMapper.selectList(null).stream()
                .collect(Collectors.toMap(CarrierType::getCode, Function.identity(), (a, b) -> a));

        PageResult<SelfSlotVO> r = new PageResult<>();
        r.setTotal(p.getTotal());
        r.setPage(p.getCurrent());
        r.setSize(p.getSize());
        r.setRecords(rows.stream().map(s -> {
            SelfSlotVO vo = new SelfSlotVO();
            vo.setSlotCode(s.getSlotCode());
            vo.setRobotCode(s.getRobotCode());
            Robot robot = robots.get(s.getRobotCode());
            vo.setRobotName(robot == null ? null : robot.getName());
            vo.setModelCode(s.getModelCode());
            RobotModel model = s.getModelCode() == null ? null : models.get(s.getModelCode());
            vo.setModelName(model == null ? null : model.getName());
            vo.setLayer(s.getLayer());
            vo.setCol(s.getCol());
            vo.setCarrierCode(s.getCarrierCode());
            Carrier carrier = s.getCarrierCode() == null ? null : carriers.get(s.getCarrierCode());
            CarrierType type = carrier == null ? null : types.get(carrier.getTypeCode());
            vo.setCarrierTypeName(type == null ? null : type.getName());
            vo.setSlotStatus(s.getSlotStatus());
            vo.setLockRule(s.getLockRule());
            vo.setRemark(s.getRemark());
            vo.setOperator(s.getOperator());
            vo.setUpdatedAt(s.getUpdatedAt());
            return vo;
        }).toList());
        return r;
    }

    /** 新增 / 编辑：编码由机器人 + 层 + 列生成，机器人型号随机器人带出 */
    @Transactional(rollbackFor = Exception.class)
    public SelfSlotVO save(String slotCode, SelfSlotSaveReq req, String operator) {
        Robot robot = robotMapper.selectById(req.getRobotCode());
        if (robot == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "机器人 " + req.getRobotCode() + " 不存在");
        }
        String code = StringUtils.hasText(slotCode)
                ? slotCode
                : buildCode(req.getRobotCode(), req.getLayer(), req.getCol());
        SelfSlot exist = slotMapper.selectById(code);
        if (exist == null && StringUtils.hasText(slotCode)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "自身库位 " + slotCode + " 不存在");
        }
        SelfSlot dup = slotMapper.selectOne(new LambdaQueryWrapper<SelfSlot>()
                .eq(SelfSlot::getRobotCode, req.getRobotCode())
                .eq(SelfSlot::getLayer, req.getLayer())
                .eq(SelfSlot::getCol, req.getCol())
                .ne(exist != null, SelfSlot::getSlotCode, code)
                .last("limit 1"));
        if (dup != null) {
            throw BizException.of(ErrCode.PARAM_INVALID,
                    "机器人 " + req.getRobotCode() + " 的 " + req.getLayer() + " 层 " + req.getCol() + " 列已存在库位 " + dup.getSlotCode());
        }

        SelfSlot slot = exist == null ? new SelfSlot() : exist;
        slot.setSlotCode(code);
        slot.setWhCode(StringUtils.hasText(req.getWhCode()) ? req.getWhCode() : DEFAULT_WH);
        slot.setRobotCode(req.getRobotCode());
        slot.setModelCode(StringUtils.hasText(req.getModelCode()) ? req.getModelCode() : robot.getModelCode());
        slot.setLayer(req.getLayer());
        slot.setCol(req.getCol());
        slot.setCarrierCode(StringUtils.hasText(req.getCarrierCode()) ? req.getCarrierCode() : null);
        slot.setSlotStatus(StringUtils.hasText(req.getSlotStatus()) ? req.getSlotStatus()
                : slot.getSlotStatus() == null ? "空闲" : slot.getSlotStatus());
        slot.setLockRule(StringUtils.hasText(req.getLockRule()) ? req.getLockRule() : "取放箱时锁定");
        slot.setRemark(req.getRemark());
        slot.setOperator(operator);
        if (exist == null) {
            slotMapper.insert(slot);
        } else {
            slotMapper.updateById(slot);
        }
        writeLog(operator, exist == null ? "新增自身库位" : "编辑自身库位", code,
                "机器人 " + req.getRobotCode() + " " + req.getLayer() + "层" + req.getCol() + "列，锁定规则 " + slot.getLockRule());
        return page(slot.getWhCode(), null, null, code, 1, 1).getRecords().stream()
                .filter(v -> v.getSlotCode().equals(code)).findFirst().orElse(null);
    }

    /** 清空：只清当前载具并把状态置回空闲 */
    @Transactional(rollbackFor = Exception.class)
    public void clear(String slotCode, String operator) {
        SelfSlot slot = mustGet(slotCode);
        String carrier = slot.getCarrierCode();
        slotMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<SelfSlot>()
                .eq(SelfSlot::getSlotCode, slotCode)
                .set(SelfSlot::getCarrierCode, null)
                .set(SelfSlot::getSlotStatus, "空闲")
                .set(SelfSlot::getOperator, operator));
        writeLog(operator, "清空自身库位", slotCode,
                carrier == null ? "库位本身无载具，状态置回空闲" : "移出载具 " + carrier);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(String slotCode, String operator) {
        SelfSlot slot = mustGet(slotCode);
        if ("占用".equals(slot.getSlotStatus())) {
            throw BizException.of(ErrCode.PARAM_INVALID, "自身库位 " + slotCode + " 上有载具，请先清空再删除");
        }
        slotMapper.deleteById(slotCode);
        writeLog(operator, "删除自身库位", slotCode, "机器人 " + slot.getRobotCode()
                + " " + slot.getLayer() + "层" + slot.getCol() + "列");
    }

    private SelfSlot mustGet(String slotCode) {
        SelfSlot slot = slotMapper.selectById(slotCode);
        if (slot == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "自身库位 " + slotCode + " 不存在");
        }
        return slot;
    }

    /** 编码规则与原型一致：SLF-{机器人编码去连字符}-{层}-{列}，如 RBT-001 → SLF-RBT001-1-1 */
    private String buildCode(String robotCode, Integer layer, Integer col) {
        return "SLF-" + robotCode.replace("-", "") + "-" + layer + "-" + col;
    }

    private void writeLog(String operator, String action, String slotCode, String content) {
        JobLog log = new JobLog();
        log.setLogType("操作");
        log.setLevel("INFO");
        log.setDeviceCode(slotCode);
        log.setContent(action + "：" + content);
        log.setOperator(operator);
        log.setSource("PC");
        jobLogMapper.insert(log);
    }
}
