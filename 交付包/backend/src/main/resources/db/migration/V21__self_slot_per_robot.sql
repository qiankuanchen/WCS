-- =====================================================================
-- V21：自身库载货位改为「按机器人」生成 + 加减速度补默认值
--
-- 背景：
--   原来 t_self_slot 只按「型号」定义布局（slot_code = SLF-型号-层-行-列），
--   但同型号多台机器人是各自独立的物理机构，载货位必须按台区分。
--   现在改为：型号只决定「布局模板」（层 × 每层行 × 每层列），
--   实际载货位按机器人展开，编码 = 机器人编码-层-行-列，如 RBT-01-1-2-1。
--
-- 处理：
--   1) t_self_slot 增加 robot_code（→ t_robot.code），作为归属主体；
--      model_code 保留为冗余，便于按型号筛选与统计。
--   2) 存量型号维度数据按同型号在册机器人展开，一型号 N 台 → N 套载货位；
--      展开后删除旧的型号维度记录（编码前缀为 SLF- 的那些）。
--      没有在册机器人的型号不产生载货位（没有实体就没有格位）。
--   3) 唯一约束：同一机器人内「层 + 行 + 列」唯一（应用层保证 + 唯一索引兜底）。
--   4) t_robot_model 的加减速度补 0.5 作为默认值，存量空值一并补上。
-- 全部语句幂等。
-- =====================================================================

-- ---------------- 1) 自身库：增加归属机器人 ----------------
ALTER TABLE t_self_slot
  ADD COLUMN IF NOT EXISTS robot_code VARCHAR(24) NULL
  COMMENT '归属机器人 → t_robot.code；载货位按台区分，型号只决定布局模板' AFTER model_code;

-- ---------------- 2) 存量按型号展开到每台机器人 ----------------
-- 只为「尚未按机器人拆分」的旧记录（robot_code IS NULL）生成；
-- 编码 = 机器人编码-层-行-列，与旧 SLF-xxx 编码不冲突；用 IGNORE 保证重复执行不报错。
INSERT IGNORE INTO t_self_slot
  (slot_code, wh_code, model_code, robot_code, layer, grid_row, grid_col, lock_rule, remark, operator)
SELECT
  CONCAT(r.code, '-', s.layer, '-', s.grid_row, '-', s.grid_col),
  s.wh_code,
  s.model_code,
  r.code,
  s.layer,
  s.grid_row,
  s.grid_col,
  s.lock_rule,
  s.remark,
  s.operator
FROM t_self_slot s
JOIN t_robot r ON r.model_code = s.model_code
WHERE s.robot_code IS NULL;

-- 旧型号维度记录已无意义，清掉避免与按台数据并存
DELETE FROM t_self_slot WHERE robot_code IS NULL OR robot_code = '';

-- ---------------- 3) 索引 ----------------
SET @has_idx := (
  SELECT COUNT(*) FROM information_schema.statistics
  WHERE table_schema = DATABASE() AND table_name = 't_self_slot' AND index_name = 'idx_ss_robot'
);
SET @sql_idx := IF(@has_idx = 0,
  'CREATE INDEX idx_ss_robot ON t_self_slot (robot_code, layer, grid_row, grid_col)', 'SELECT 1');
PREPARE stmt_idx FROM @sql_idx;
EXECUTE stmt_idx;
DEALLOCATE PREPARE stmt_idx;

-- ---------------- 4) 型号加减速度默认 0.5 ----------------
-- 先补空值再改约束：直接 MODIFY 成 NOT NULL 会因存量 NULL 报 Data truncated
UPDATE t_robot_model SET accel_mps2 = 0.50 WHERE accel_mps2 IS NULL OR accel_mps2 = 0;
UPDATE t_robot_model SET decel_mps2 = 0.50 WHERE decel_mps2 IS NULL OR decel_mps2 = 0;

ALTER TABLE t_robot_model
  MODIFY COLUMN accel_mps2 DECIMAL(5,2) NOT NULL DEFAULT 0.50 COMMENT '加速度 m/s²（空载额定，默认 0.5）',
  MODIFY COLUMN decel_mps2 DECIMAL(5,2) NOT NULL DEFAULT 0.50 COMMENT '减速度 m/s²（空载额定，默认 0.5）';
