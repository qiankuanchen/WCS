-- =====================================================================
-- V7：撤回 V6 在货架台账上新增的「巷道 / 侧别」
-- 背景：左右作业面由人工在「作业点绑定」中逐点位指定（左侧货架/库位、右侧货架/库位），
--       货架在地图上的位置与归属不由基础数据维护。
-- 处理：删除 t_shelf.aisle / t_shelf.side 及其索引，绑定关系仅保留在库位上。
-- =====================================================================

DROP INDEX IF EXISTS idx_shelf_aisle ON t_shelf;

ALTER TABLE t_shelf
  DROP COLUMN IF EXISTS side,
  DROP COLUMN IF EXISTS aisle;
