-- =====================================================================
-- V15：机型承载能力修正 + 新增 K1000 整托机型
-- 背景：V14 把机型默认设为「整箱,整托」是兜底值，实际按机型能力收窄：
--   料箱机器人（QC-C）与轻载分拣车（QC-E，100kg）只做整箱，不能整托。
--   K1000 为重载整托机型，本次随迁移建档，参数可在「机器人型号」页继续完善。
-- =====================================================================

UPDATE t_robot_model SET cargo_scope = '整箱' WHERE code IN ('QC-C', 'QC-E');

INSERT INTO t_robot_model
  (code, name, wheel_type, rated_load_kg, cargo_scope, charge_mode, charge_position,
   auto_dispatch, status, remark, operator)
VALUES
  ('K1000', 'K1000（整托搬运）', '四轮差速', 1000.00, '整托', '自动对接接触式', '尾充',
   '是', '启用', '重载整托机型：可整托搬运，不做整箱任务', 'system')
ON DUPLICATE KEY UPDATE
  cargo_scope = '整托',
  rated_load_kg = 1000.00;
