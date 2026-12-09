-- =====================================================================
-- V23：自身库唯一约束改为「按机器人」
-- 背景：改造前唯一索引是 uk_self_slot (model_code, layer, grid_row, grid_col)，
--       含义是「同一型号内层行列唯一」——这在按台维护后是错误的：
--       同型号多台机器人（如 RBT-01 / RBT-09 都是 QC-A）各自都需要 1层1行1列，
--       旧约束会把这些记录判为重复（Duplicate entry 'QC-A-1-1-1'）。
-- 处理：删除旧唯一索引，改为 uk_self_slot_robot (robot_code, layer, grid_row, grid_col)，
--       即「同一机器人内层行列唯一」，这是正确的业务约束。
-- 幂等：先判 existence 再删/建。
-- =====================================================================

-- 删除旧的型号维度唯一索引
SET @has_old := (
  SELECT COUNT(*) FROM information_schema.statistics
  WHERE table_schema = DATABASE() AND table_name = 't_self_slot' AND index_name = 'uk_self_slot'
);
SET @sql_old := IF(@has_old > 0, 'ALTER TABLE t_self_slot DROP INDEX uk_self_slot', 'SELECT 1');
PREPARE stmt_old FROM @sql_old;
EXECUTE stmt_old;
DEALLOCATE PREPARE stmt_old;

-- 新的机器人维度唯一索引
SET @has_new := (
  SELECT COUNT(*) FROM information_schema.statistics
  WHERE table_schema = DATABASE() AND table_name = 't_self_slot' AND index_name = 'uk_self_slot_robot'
);
SET @sql_new := IF(@has_new = 0,
  'ALTER TABLE t_self_slot ADD UNIQUE KEY uk_self_slot_robot (robot_code, layer, grid_row, grid_col)', 'SELECT 1');
PREPARE stmt_new FROM @sql_new;
EXECUTE stmt_new;
DEALLOCATE PREPARE stmt_new;

-- idx_ss_robot 与新的唯一索引前缀重复，去掉减少写开销
SET @has_idx := (
  SELECT COUNT(*) FROM information_schema.statistics
  WHERE table_schema = DATABASE() AND table_name = 't_self_slot' AND index_name = 'idx_ss_robot'
);
SET @sql_idx := IF(@has_idx > 0, 'ALTER TABLE t_self_slot DROP INDEX idx_ss_robot', 'SELECT 1');
PREPARE stmt_idx FROM @sql_idx;
EXECUTE stmt_idx;
DEALLOCATE PREPARE stmt_idx;
