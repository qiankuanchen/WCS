-- =====================================================================
-- V29：地堆库位允许自定义作业高度
--
-- 背景：
--   t_location 上原有 CHECK 约束 ck_loc_type 要求「地堆库位 height_mm = 0」，
--   与业务需求冲突：地堆库位也要有作业高度（如堆叠高度），且每个库位可单独修改。
-- 处理：重建约束，只保留类型与货架/层列的一致性要求，不再强制 height_mm 为 0
--       （仅要求非负，由应用层校验 + 此处兜底）。
-- 注：MariaDB 用 DROP CONSTRAINT，不支持 MySQL 的 DROP CHECK 语法。
-- =====================================================================

ALTER TABLE t_location DROP CONSTRAINT ck_loc_type;

ALTER TABLE t_location
  ADD CONSTRAINT ck_loc_type CHECK (
    (`loc_type` = '货架库位' AND `shelf_code` IS NOT NULL AND `layer` IS NOT NULL AND `col` IS NOT NULL)
    OR
    (`loc_type` = '地堆库位' AND `shelf_code` IS NULL AND `layer` IS NULL AND `col` IS NULL
      AND (`height_mm` IS NULL OR `height_mm` >= 0))
  );
