package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.dto.MapVersionSaveReq;
import com.qingcang.wcs.entity.Location;
import com.qingcang.wcs.entity.MapLine;
import com.qingcang.wcs.entity.MapPoint;
import com.qingcang.wcs.entity.MapVersion;
import com.qingcang.wcs.entity.MapZone;
import com.qingcang.wcs.entity.Warehouse;
import com.qingcang.wcs.mapper.LocationMapper;
import com.qingcang.wcs.mapper.MapLineMapper;
import com.qingcang.wcs.mapper.MapPointMapper;
import com.qingcang.wcs.mapper.MapVersionMapper;
import com.qingcang.wcs.mapper.MapZoneMapper;
import com.qingcang.wcs.mapper.WarehouseMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class MapVersionService {

    /** 单文件上限 50 MB，与导入弹窗提示一致 */
    private static final long MAX_FILE_SIZE = 50L * 1024 * 1024;

    private final MapVersionMapper mapVersionMapper;
    private final MapPointMapper mapPointMapper;
    private final MapLineMapper mapLineMapper;
    private final MapZoneMapper mapZoneMapper;
    private final LocationMapper locationMapper;
    private final WarehouseMapper warehouseMapper;
    private final ObjectMapper objectMapper;
    private final WarehouseResolver warehouseResolver;

    @Value("${wcs.map.upload-dir:uploads/map}")
    private String uploadDir;

    public List<MapVersion> list(String warehouseCode, String status) {
        LambdaQueryWrapper<MapVersion> w = new LambdaQueryWrapper<>();
        if (warehouseCode != null && !warehouseCode.isBlank()) {
            w.eq(MapVersion::getWarehouseCode, warehouseCode);
        }
        if (status != null && !status.isBlank()) {
            w.eq(MapVersion::getStatus, status);
        }
        return mapVersionMapper.selectList(w.orderByDesc(MapVersion::getId));
    }

    @Transactional
    public MapVersion create(MapVersionSaveReq req) {
        // 单仓部署：不传仓库则落到当前仓库
        String whCode = warehouseResolver.codeOrDefault(req.getWarehouseCode());
        Warehouse wh = warehouseMapper.selectById(whCode);
        if (wh == null) {
            throw BizException.of(ErrCode.WH_NOT_FOUND, "仓库 " + whCode + " 不存在");
        }
        Long dup = mapVersionMapper.selectCount(new LambdaQueryWrapper<MapVersion>()
                .eq(MapVersion::getWarehouseCode, whCode)
                .eq(MapVersion::getVersionNo, req.getVersionNo()));
        if (dup != null && dup > 0) {
            throw BizException.of(ErrCode.MAP_VERSION_EXISTS,
                    "仓库 " + whCode + " 已存在版本 " + req.getVersionNo());
        }
        MapVersion v = new MapVersion();
        v.setWarehouseCode(whCode);
        v.setVersionNo(req.getVersionNo());
        v.setFileName(req.getFileName());
        v.setFloor(req.getFloor());
        v.setScanDevice(req.getScanDevice());
        v.setPointCount(req.getPointCount() == null ? 0 : req.getPointCount());
        v.setLineCount(req.getLineCount() == null ? 0 : req.getLineCount());
        v.setFileSize(req.getFileSize());
        v.setScannedAt(LocalDateTime.now());
        v.setStatus("失效");
        // 新版本给默认画布，后续可在中控地图「更多 → 地图尺寸」里改
        v.setCanvasW(1100);
        v.setCanvasH(780);
        mapVersionMapper.insert(v);
        return v;
    }

    /**
     * 启用为有效：全系统同一时刻仅允许 1 个有效版本（原型 P09「单一有效约束」）。
     * 若已存在有效版本则阻断，提示先把它置为失效——不做自动顶替，避免"状态与操作对不上"。
     */
    @Transactional
    public MapVersion activate(Long id) {
        MapVersion v = mapVersionMapper.selectById(id);
        if (v == null) {
            throw BizException.of(ErrCode.MAP_VERSION_NOT_FOUND, "地图版本 " + id + " 不存在");
        }
        if ("生效".equals(v.getStatus())) {
            return v;
        }
        MapVersion active = mapVersionMapper.selectOne(new LambdaQueryWrapper<MapVersion>()
                .eq(MapVersion::getStatus, "生效")
                .ne(MapVersion::getId, id)
                .last("LIMIT 1"));
        if (active != null) {
            throw BizException.of(ErrCode.MAP_VERSION_MULTI_ACTIVE,
                    "已存在有效地图版本 " + active.getVersionNo() + "（" + active.getFileName()
                            + "），同一时刻仅允许 1 个有效版本，请先将其置为失效");
        }
        mapVersionMapper.update(null, new LambdaUpdateWrapper<MapVersion>()
                .eq(MapVersion::getId, id)
                .set(MapVersion::getStatus, "生效"));
        return mapVersionMapper.selectById(id);
    }

    /** 下一个版本号：按现有最大 MAP-V{n} 全局 +1（导入弹窗只读展示） */
    public String nextVersionNo() {
        int max = 0;
        List<MapVersion> all = mapVersionMapper.selectList(
                new LambdaQueryWrapper<MapVersion>().select(MapVersion::getVersionNo));
        for (MapVersion v : all) {
            String no = v.getVersionNo();
            if (no == null || !no.startsWith("MAP-V")) {
                continue;
            }
            try {
                max = Math.max(max, Integer.parseInt(no.substring(5)));
            } catch (NumberFormatException ignore) {
                // 非数字后缀，忽略
            }
        }
        return "MAP-V" + (max + 1);
    }

    /**
     * 导入地图文件（原型 P09「导入地图文件」）：拖拽或选择本地文件 → 落盘 → 以「失效」入档。
     * 版本号由系统自增，不接受手改；.json 若带 points/lines 数组，回填点位数与路径数。
     */
    @Transactional
    public MapVersion upload(MultipartFile file, String warehouseCode, String scanDevice,
                             String floor, Integer pointCount, Integer lineCount) {
        if (file == null || file.isEmpty()) {
            throw BizException.of(ErrCode.PARAM_INVALID, "请选择要导入的地图文件");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw BizException.of(ErrCode.PARAM_INVALID, "单个地图文件不能超过 50 MB");
        }
        String original = StringUtils.cleanPath(
                Objects.requireNonNull(file.getOriginalFilename(), "地图文件"));
        String lower = original.toLowerCase();
        if (!lower.endsWith(".map") && !lower.endsWith(".json")) {
            throw BizException.of(ErrCode.PARAM_INVALID, "仅支持 .map / .json 格式的地图文件");
        }
        // 单仓部署：不传仓库则落到当前仓库
        String whCode = warehouseResolver.codeOrDefault(warehouseCode);
        Warehouse wh = warehouseMapper.selectById(whCode);
        if (wh == null) {
            throw BizException.of(ErrCode.WH_NOT_FOUND, "仓库 " + whCode + " 不存在");
        }
        warehouseCode = whCode;

        String versionNo = nextVersionNo();

        // .json 地图可自带点位 / 路径数组，用于回填计数（用户手填优先）
        // 必须在 transferTo 之前读流：落盘后临时文件已被移走，原输入流不可复用
        if (lower.endsWith(".json")) {
            try (InputStream in = file.getInputStream()) {
                JsonNode root = objectMapper.readTree(in);
                if (root != null) {
                    if ((pointCount == null || pointCount <= 0) && root.has("points") && root.get("points").isArray()) {
                        pointCount = root.get("points").size();
                    }
                    JsonNode lines = root.has("lines") ? root.get("lines") : root.get("paths");
                    if ((lineCount == null || lineCount <= 0) && lines != null && lines.isArray()) {
                        lineCount = lines.size();
                    }
                }
            } catch (Exception ignore) {
                // 非标准地图 JSON，仅保存文件
            }
        }

        // 落盘：uploads/map/{版本号}_{原文件名}
        try {
            Path dir = Paths.get(uploadDir).toAbsolutePath().normalize();
            Files.createDirectories(dir);
            Path target = dir.resolve(versionNo + "_" + original).normalize();
            if (!target.startsWith(dir)) {
                throw BizException.of(ErrCode.PARAM_INVALID, "非法的地图文件名");
            }
            file.transferTo(target.toFile());
        } catch (IOException e) {
            throw BizException.of(ErrCode.SYSTEM_ERROR, "地图文件保存失败：" + e.getMessage());
        }

        MapVersion v = new MapVersion();
        v.setWarehouseCode(warehouseCode);
        v.setVersionNo(versionNo);
        v.setFileName(original);
        // floor / scan_device 在库表为非空列，缺省给兜底值，避免导入因缺参 500
        v.setFloor(floor == null || floor.isBlank() ? "1F" : floor);
        v.setScanDevice(scanDevice == null || scanDevice.isBlank() ? "本地上传" : scanDevice);
        v.setPointCount(pointCount == null ? 0 : pointCount);
        v.setLineCount(lineCount == null ? 0 : lineCount);
        v.setFileSize(formatSize(file.getSize()));
        v.setScannedAt(LocalDateTime.now());
        v.setStatus("失效");
        // 导入的地图同样给默认画布，按实际图元撑开由后续编辑保存处理
        v.setCanvasW(1100);
        v.setCanvasH(780);
        try {
            mapVersionMapper.insert(v);
        } catch (RuntimeException e) {
            // 入库失败则不留下孤立文件
            deleteStoredFile(v);
            throw BizException.of(ErrCode.SYSTEM_ERROR, "地图版本入库失败：" + e.getMessage());
        }
        return v;
    }

    /** 1.5 MB / 18.9 MB 这类展示口径 */
    private String formatSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        double kb = bytes / 1024.0;
        if (kb < 1024) {
            return String.format("%.1f KB", kb);
        }
        return String.format("%.1f MB", kb / 1024.0);
    }

    /** 失效：把当前生效版本置为失效（该仓库短时无生效版本，作业点绑定会提示先启用） */
    @Transactional
    public MapVersion deactivate(Long id) {
        MapVersion v = mapVersionMapper.selectById(id);
        if (v == null) {
            throw BizException.of(ErrCode.MAP_VERSION_NOT_FOUND, "地图版本 " + id + " 不存在");
        }
        if (!"生效".equals(v.getStatus())) {
            return v;
        }
        mapVersionMapper.update(null, new LambdaUpdateWrapper<MapVersion>()
                .eq(MapVersion::getId, id)
                .set(MapVersion::getStatus, "失效"));
        return mapVersionMapper.selectById(id);
    }

    /**
     * 删除地图版本：只有「失效」版本可删；生效版本须先置失效。
     * 失效版本连同其点位 / 线边 / 区域一并清理，但点位仍被库位绑定时拒绝（先解绑，避免留下悬空绑定）。
     */
    @Transactional
    public void delete(Long id) {
        MapVersion v = mapVersionMapper.selectById(id);
        if (v == null) {
            throw BizException.of(ErrCode.MAP_VERSION_NOT_FOUND, "地图版本 " + id + " 不存在");
        }
        if ("生效".equals(v.getStatus())) {
            throw BizException.of(ErrCode.MAP_VERSION_DELETE_ACTIVE,
                    "版本 " + v.getVersionNo() + " 正在生效，请先「失效」后再删除");
        }
        List<MapPoint> points = mapPointMapper.selectList(
                new LambdaQueryWrapper<MapPoint>().eq(MapPoint::getMapVersionId, id));
        if (!points.isEmpty()) {
            List<String> codes = points.stream().map(MapPoint::getCode).toList();
            Long bound = locationMapper.selectCount(
                    new LambdaQueryWrapper<Location>().in(Location::getPointCode, codes));
            if (bound != null && bound > 0) {
                throw BizException.of(ErrCode.MAP_VERSION_HAS_POINT,
                        "版本 " + v.getVersionNo() + " 下仍有 " + bound + " 个库位绑定着点位，请先在「作业点绑定」解绑");
            }
            mapLineMapper.delete(new LambdaQueryWrapper<MapLine>().eq(MapLine::getMapVersionId, id));
            mapZoneMapper.delete(new LambdaQueryWrapper<MapZone>().eq(MapZone::getMapVersionId, id));
            mapPointMapper.delete(new LambdaQueryWrapper<MapPoint>().eq(MapPoint::getMapVersionId, id));
        } else {
            mapLineMapper.delete(new LambdaQueryWrapper<MapLine>().eq(MapLine::getMapVersionId, id));
            mapZoneMapper.delete(new LambdaQueryWrapper<MapZone>().eq(MapZone::getMapVersionId, id));
        }
        mapVersionMapper.deleteById(id);
        deleteStoredFile(v);
    }

    /** 删除版本时顺带清理磁盘上的地图文件（best-effort，失败不影响业务） */
    private void deleteStoredFile(MapVersion v) {
        if (v.getFileName() == null || v.getVersionNo() == null) {
            return;
        }
        try {
            Path dir = Paths.get(uploadDir).toAbsolutePath().normalize();
            Path file = dir.resolve(v.getVersionNo() + "_" + v.getFileName()).normalize();
            if (file.startsWith(dir)) {
                Files.deleteIfExists(file);
            }
        } catch (Exception ignore) {
            // 文件不存在或无权限：忽略
        }
    }
}
