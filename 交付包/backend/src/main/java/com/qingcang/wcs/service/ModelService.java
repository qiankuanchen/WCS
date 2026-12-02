package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.dto.PileTypeSaveReq;
import com.qingcang.wcs.dto.ShelfModelSaveReq;
import com.qingcang.wcs.entity.Pile;
import com.qingcang.wcs.entity.PileType;
import com.qingcang.wcs.entity.Shelf;
import com.qingcang.wcs.entity.ShelfModel;
import com.qingcang.wcs.mapper.PileMapper;
import com.qingcang.wcs.mapper.PileTypeMapper;
import com.qingcang.wcs.mapper.ShelfMapper;
import com.qingcang.wcs.mapper.ShelfModelMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 型号配置：货架型号与充电桩型号。
 * 二者都是「策略配置项」底座，被 t_shelf.model_code / t_pile.type_code 引用，删除前做引用守卫。
 */
@Service
@RequiredArgsConstructor
public class ModelService {

    private final ShelfModelMapper shelfModelMapper;
    private final PileTypeMapper pileTypeMapper;
    private final ShelfMapper shelfMapper;
    private final PileMapper pileMapper;

    // ---------------- 货架型号 ----------------

    public List<ShelfModel> listShelfModels(String keyword, String status) {
        LambdaQueryWrapper<ShelfModel> w = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.trim();
            w.and(q -> q.like(ShelfModel::getCode, k).or().like(ShelfModel::getName, k));
        }
        if (status != null && !status.isBlank()) {
            w.eq(ShelfModel::getStatus, status);
        }
        return shelfModelMapper.selectList(w.orderByDesc(ShelfModel::getCreatedAt));
    }

    @Transactional
    public ShelfModel createShelfModel(ShelfModelSaveReq req, String operator) {
        String code = requireCode(req.getCode(), "货架型号");
        if (shelfModelMapper.selectById(code) != null) {
            throw BizException.of(ErrCode.MODEL_CODE_EXISTS, "货架型号 " + code + " 已存在");
        }
        ShelfModel m = new ShelfModel();
        m.setCode(code);
        m.setName(req.getName().trim());
        m.setModelStyle(req.getModelStyle());
        m.setLayers(req.getLayers());
        m.setColumns(req.getColumns());
        m.setFirstLayerHeightMm(req.getFirstLayerHeightMm() == null ? 0 : req.getFirstLayerHeightMm());
        m.setLayerHeightMm(req.getLayerHeightMm());
        m.setLayerUsableHeightMm(req.getLayerUsableHeightMm() == null ? 0 : req.getLayerUsableHeightMm());
        m.setLoadKg(req.getLoadKg());
        m.setStatus(req.getStatus() == null ? "启用" : req.getStatus());
        m.setOperator(operator);
        shelfModelMapper.insert(m);
        return shelfModelMapper.selectById(code);
    }

    @Transactional
    public ShelfModel updateShelfModel(String code, ShelfModelSaveReq req, String operator) {
        ShelfModel m = shelfModelMapper.selectById(code);
        if (m == null) {
            throw BizException.of(ErrCode.MODEL_NOT_FOUND, "货架型号 " + code + " 不存在");
        }
        m.setName(req.getName().trim());
        m.setModelStyle(req.getModelStyle());
        m.setLayers(req.getLayers());
        m.setColumns(req.getColumns());
        m.setFirstLayerHeightMm(req.getFirstLayerHeightMm() == null ? 0 : req.getFirstLayerHeightMm());
        m.setLayerHeightMm(req.getLayerHeightMm());
        m.setLayerUsableHeightMm(req.getLayerUsableHeightMm() == null ? 0 : req.getLayerUsableHeightMm());
        m.setLoadKg(req.getLoadKg());
        if (req.getStatus() != null) {
            m.setStatus(req.getStatus());
        }
        m.setOperator(operator);
        shelfModelMapper.updateById(m);
        return shelfModelMapper.selectById(code);
    }

    @Transactional
    public void deleteShelfModel(String code) {
        if (shelfModelMapper.selectById(code) == null) {
            throw BizException.of(ErrCode.MODEL_NOT_FOUND, "货架型号 " + code + " 不存在");
        }
        Long refs = shelfMapper.selectCount(new LambdaQueryWrapper<Shelf>().eq(Shelf::getModelCode, code));
        if (refs != null && refs > 0) {
            throw BizException.of(ErrCode.MODEL_IN_USE, "货架型号 " + code + " 已被 " + refs + " 个货架引用");
        }
        shelfModelMapper.deleteById(code);
    }

    // ---------------- 充电桩型号 ----------------

    public List<PileType> listPileTypes(String keyword, String status) {
        LambdaQueryWrapper<PileType> w = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.trim();
            w.and(q -> q.like(PileType::getCode, k).or().like(PileType::getName, k));
        }
        if (status != null && !status.isBlank()) {
            w.eq(PileType::getStatus, status);
        }
        return pileTypeMapper.selectList(w.orderByDesc(PileType::getCreatedAt));
    }

    @Transactional
    public PileType createPileType(PileTypeSaveReq req, String operator) {
        String code = requireCode(req.getCode(), "充电桩型号");
        if (pileTypeMapper.selectById(code) != null) {
            throw BizException.of(ErrCode.MODEL_CODE_EXISTS, "充电桩型号 " + code + " 已存在");
        }
        PileType t = new PileType();
        t.setCode(code);
        t.setName(req.getName().trim());
        t.setChargeMode(req.getChargeMode());
        t.setRatedPowerKw(req.getRatedPowerKw());
        t.setOutputVoltageV(req.getOutputVoltageV());
        t.setOutputCurrentA(req.getOutputCurrentA());
        t.setSlots(req.getSlots());
        t.setFitModels(req.getFitModels());
        t.setStatus(req.getStatus() == null ? "启用" : req.getStatus());
        t.setOperator(operator);
        pileTypeMapper.insert(t);
        return pileTypeMapper.selectById(code);
    }

    @Transactional
    public PileType updatePileType(String code, PileTypeSaveReq req, String operator) {
        PileType t = pileTypeMapper.selectById(code);
        if (t == null) {
            throw BizException.of(ErrCode.MODEL_NOT_FOUND, "充电桩型号 " + code + " 不存在");
        }
        t.setName(req.getName().trim());
        t.setChargeMode(req.getChargeMode());
        t.setRatedPowerKw(req.getRatedPowerKw());
        t.setOutputVoltageV(req.getOutputVoltageV());
        t.setOutputCurrentA(req.getOutputCurrentA());
        t.setSlots(req.getSlots());
        t.setFitModels(req.getFitModels());
        if (req.getStatus() != null) {
            t.setStatus(req.getStatus());
        }
        t.setOperator(operator);
        pileTypeMapper.updateById(t);
        return pileTypeMapper.selectById(code);
    }

    @Transactional
    public void deletePileType(String code) {
        if (pileTypeMapper.selectById(code) == null) {
            throw BizException.of(ErrCode.MODEL_NOT_FOUND, "充电桩型号 " + code + " 不存在");
        }
        Long refs = pileMapper.selectCount(new LambdaQueryWrapper<Pile>().eq(Pile::getTypeCode, code));
        if (refs != null && refs > 0) {
            throw BizException.of(ErrCode.MODEL_IN_USE, "充电桩型号 " + code + " 已被 " + refs + " 个充电桩引用");
        }
        pileTypeMapper.deleteById(code);
    }

    private String requireCode(String code, String what) {
        if (code == null || code.isBlank()) {
            throw BizException.of(ErrCode.PARAM_INVALID, what + "编码不能为空");
        }
        return code.trim();
    }
}
