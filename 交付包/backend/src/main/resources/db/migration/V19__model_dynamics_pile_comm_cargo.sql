-- =====================================================================
-- V19：机型动力学参数 + 充电桩类型口径调整 + 承载单位下移到目标对象配置
-- 背景与口径：
--   1) 机器人型号去掉「电池容量」「可承接承载单位」；增加「加速度 / 减速度」。
--      可承接承载单位不再挂在型号上——它由「机器人目标对象配置」决定：
--      型号 × 载具类型（启用）⇒ 该型号能搬这类载具，而载具类型自身带承载单位（整箱/整托）。
--   2) 充电桩类型增加「是否需要通讯」（默认否）；额定功率 / 输出电压 / 输出电流 / 适配机型删除。
--      电压 / 电流 / 功率属上位机实测上报值，保留在 t_pile 实例上且只读。
--   3) 载具类型增加承载单位 cargo_type，作为「整箱 / 整托」的唯一来源。
-- 全部语句幂等。
-- =====================================================================

-- ---------------- 1) 机器人型号 ----------------
ALTER TABLE t_robot_model
  DROP COLUMN IF EXISTS battery_ah,
  DROP COLUMN IF EXISTS cargo_scope;

ALTER TABLE t_robot_model
  ADD COLUMN IF NOT EXISTS accel_mps2 DECIMAL(5,2) NULL COMMENT '加速度 m/s²（空载额定）' AFTER speed_mps,
  ADD COLUMN IF NOT EXISTS decel_mps2 DECIMAL(5,2) NULL COMMENT '减速度 m/s²（空载额定，取正值）' AFTER accel_mps2;

-- ---------------- 2) 充电桩类型 ----------------
ALTER TABLE t_pile_type
  DROP COLUMN IF EXISTS rated_power_kw,
  DROP COLUMN IF EXISTS output_voltage_v,
  DROP COLUMN IF EXISTS output_current_a,
  DROP COLUMN IF EXISTS fit_models;

ALTER TABLE t_pile_type
  ADD COLUMN IF NOT EXISTS need_comm TINYINT(1) NOT NULL DEFAULT 0
  COMMENT '是否需要通讯：1=是（走协议对接，能上报在线/离线与电压电流），0=否（无通讯，只做物理充电）' AFTER charge_mode;

-- ---------------- 3) 载具类型：承载单位 ----------------
ALTER TABLE t_carrier_type
  ADD COLUMN IF NOT EXISTS cargo_type VARCHAR(8) NOT NULL DEFAULT '整箱'
  COMMENT '承载单位：整箱 / 整托，决定可派机型' AFTER name;

-- 托盘类载具 = 整托，其余默认整箱
UPDATE t_carrier_type SET cargo_type = '整托'
  WHERE code = 'CT-PALLET' OR name LIKE '%托盘%';
UPDATE t_carrier_type SET cargo_type = '整箱'
  WHERE cargo_type IS NULL OR cargo_type = '';

-- ---------------- 4) 补齐 K200 / K1000 的目标对象配置 ----------------
-- 承载能力以「目标对象配置」为唯一来源，没有配置的型号派不到任何任务，
-- 因此新增机型必须至少配一条。K200 只做箱，K1000 只做托。
INSERT INTO t_robot_target (model_code, carrier_type_code, status, remark, operator)
SELECT 'K200', 'CT-CARTON', '启用', 'K200 只做整箱：纸箱', 'system'
WHERE EXISTS (SELECT 1 FROM t_robot_model WHERE code = 'K200')
  AND NOT EXISTS (SELECT 1 FROM t_robot_target WHERE model_code = 'K200' AND carrier_type_code = 'CT-CARTON');

INSERT INTO t_robot_target (model_code, carrier_type_code, status, remark, operator)
SELECT 'K200', 'CT-TURN', '启用', 'K200 只做整箱：周转箱', 'system'
WHERE EXISTS (SELECT 1 FROM t_robot_model WHERE code = 'K200')
  AND NOT EXISTS (SELECT 1 FROM t_robot_target WHERE model_code = 'K200' AND carrier_type_code = 'CT-TURN');

INSERT INTO t_robot_target (model_code, carrier_type_code, status, remark, operator)
SELECT 'K1000', 'CT-PALLET', '启用', 'K1000 整托搬运：托盘', 'system'
WHERE EXISTS (SELECT 1 FROM t_robot_model WHERE code = 'K1000')
  AND NOT EXISTS (SELECT 1 FROM t_robot_target WHERE model_code = 'K1000' AND carrier_type_code = 'CT-PALLET');

-- ---------------- 5) 索引：按型号查配置是派车热路径 ----------------
SET @has_idx := (
  SELECT COUNT(*) FROM information_schema.statistics
  WHERE table_schema = DATABASE() AND table_name = 't_robot_target' AND index_name = 'idx_rt_model_status'
);
SET @sql_idx := IF(@has_idx = 0,
  'CREATE INDEX idx_rt_model_status ON t_robot_target (model_code, status)', 'SELECT 1');
PREPARE stmt_idx FROM @sql_idx;
EXECUTE stmt_idx;
DEALLOCATE PREPARE stmt_idx;
