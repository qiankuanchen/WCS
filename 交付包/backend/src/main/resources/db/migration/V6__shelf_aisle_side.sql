-- =====================================================================
-- V6：货架增加「巷道 + 侧别」，支撑按巷道模板生成作业点绑定
-- 背景：
--   V3/V4/V5 已把作业面口径收敛到 t_location.work_side + aisle_code，
--   但货架台账没有巷道与侧别，无法把同一条巷道的左右货架成对识别。
-- 处理：
--   t_shelf 增加 aisle（巷道）与 side（左/右），用户在货架管理里维护；
--   按巷道生成绑定时据此自动带出左侧货架 / 右侧货架。
-- =====================================================================

ALTER TABLE t_shelf
  ADD COLUMN aisle VARCHAR(16) NULL COMMENT '所属巷道：同巷道左右货架成对' AFTER zone_code,
  ADD COLUMN side  VARCHAR(4)  NULL COMMENT '侧别：左/右（相对巷道作业面）' AFTER aisle;

CREATE INDEX idx_shelf_aisle ON t_shelf (aisle, side);

-- 存量货架按编码补巷道与侧别，便于按巷道模板直接试用
UPDATE t_shelf SET aisle = 'A 巷', side = '左' WHERE code = 'SH-A01' AND aisle IS NULL;
UPDATE t_shelf SET aisle = 'A 巷', side = '右' WHERE code = 'SH-A02' AND aisle IS NULL;
UPDATE t_shelf SET aisle = 'B 巷', side = '左' WHERE code = 'SH-B01' AND aisle IS NULL;
UPDATE t_shelf SET aisle = 'B 巷', side = '右' WHERE code = 'SH-B02' AND aisle IS NULL;
UPDATE t_shelf SET aisle = 'D 巷', side = '左' WHERE code = 'MH-D01' AND aisle IS NULL;
UPDATE t_shelf SET aisle = 'C 巷', side = '左' WHERE code = 'MH-C01' AND aisle IS NULL;
