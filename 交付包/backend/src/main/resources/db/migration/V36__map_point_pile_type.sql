-- =====================================================================
-- V36：地图点位补充「充电桩类型」
--
-- 背景：
--   t_map_point 只有 point_type（路径点 / 充电桩 / 库位点 …），
--   同为「充电桩」的点位无法区分是标准接触桩、大功率桩还是换电站，
--   充电选桩与统计都缺一个维度。
-- 处理：
--   新增 pile_type，取值来自基础数据的充电桩类型（→ t_pile_type.code）。
--   仅当 point_type = '充电桩' 时有效；默认 NULL 表示未设置，不做任何推断，
--   避免把历史点位擅自归到某个类型上。
-- 幂等：ADD COLUMN IF NOT EXISTS，重复执行不报错。
-- =====================================================================

ALTER TABLE t_map_point
  ADD COLUMN IF NOT EXISTS pile_type VARCHAR(32) DEFAULT NULL
    COMMENT '仅充电桩：充电桩类型编码 → t_pile_type.code，空 = 未设置';
