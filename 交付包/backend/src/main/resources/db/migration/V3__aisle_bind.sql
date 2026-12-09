-- =====================================================================
-- V3：作业点绑定重构（巷道模板化）
-- 1) t_location 增加 work_side（作业面：左/右），由巷道模板绑定生成时写入
-- 2) 移除库位上的巷道 aisle 与作业面 face：
--    巷道归属改由「巷道编码 + 点位」在绑定关系中体现，
--    左右由 work_side 承载，避免两处口径并存
-- =====================================================================

ALTER TABLE t_location
  ADD COLUMN work_side VARCHAR(8) NULL COMMENT '作业面：左/右（由巷道模板绑定生成）' AFTER point_code;

-- 迁移既有「绑定点位」数据：旧 face 字段能区分左右的先沿用，其余置空待重新绑定
UPDATE t_location SET work_side = '左' WHERE point_code IS NOT NULL AND face = '左面';
UPDATE t_location SET work_side = '右' WHERE point_code IS NOT NULL AND face = '右面';

-- 清理不再使用的列（aisle / face）
ALTER TABLE t_location DROP COLUMN aisle;
ALTER TABLE t_location DROP COLUMN face;

-- 便于按「巷道 + 作业面」检索绑定结果
CREATE INDEX idx_loc_work_side ON t_location (work_side);
