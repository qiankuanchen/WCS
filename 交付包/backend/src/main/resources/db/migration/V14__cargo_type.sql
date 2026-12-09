-- =====================================================================
-- V14：承载单位（整箱 / 整托）
-- 背景：机型扩展后 K200 只能做箱任务，K1000 可整托搬运，
--       因此任务本身要带「搬整箱还是整托」，派车时按机型能力过滤。
-- 1) t_task 增加 cargo_type：任务池把原来的「箱数」展示改为「整箱 / 整托」。
--    box_count 保留为明细数量（一件 = 1 箱或 1 托），不删列，避免丢历史数据。
-- 2) t_robot_model 增加 cargo_scope：机型可承接的承载单位，逗号分隔，
--    默认「整箱,整托」保证老机型不因未配置而分配不到任务。
-- 全部语句幂等：手工预执行过也不会让 Flyway 重跑失败。
-- =====================================================================

ALTER TABLE t_task
  ADD COLUMN IF NOT EXISTS cargo_type VARCHAR(8) NOT NULL DEFAULT '整箱'
  COMMENT '承载单位：整箱 / 整托，决定可派机型' AFTER target_location_code;

-- 存量任务全部按「整箱」处理：改造前的机队只有箱任务
UPDATE t_task SET cargo_type = '整箱' WHERE cargo_type IS NULL OR cargo_type = '';

ALTER TABLE t_robot_model
  ADD COLUMN IF NOT EXISTS cargo_scope VARCHAR(16) NOT NULL DEFAULT '整箱,整托'
  COMMENT '可承接承载单位：整箱 / 整托 / 整箱,整托' AFTER rated_load_kg;

-- K200 为既有箱任务机型：只允许整箱
UPDATE t_robot_model SET cargo_scope = '整箱' WHERE code = 'K200';
