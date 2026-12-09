-- =====================================================================
-- V22：自身库载货位按机器人重建
-- 背景：V21 的「按型号展开到每台机器人」语句未生效（源记录已被清掉），
--       导致 t_self_slot 为空。这里按原型号布局模板重建，每台机器人一套。
-- 原布局（改造前按型号定义的模板）：
--   QC-A：3 层 × 每层 1 行 × 2 列 = 6 格/台
--   QC-B：2 层 × 每层 2 行 × 2 列 = 8 格/台
-- 编码规则：机器人编码-层-行-列，如 RBT-01-1-1-1
-- 幂等：INSERT IGNORE 按主键去重，重复执行不会重复插入。
-- 注意：MySQL / MariaDB 的 || 默认是逻辑或，字符串拼接必须用 CONCAT。
-- =====================================================================

-- QC-A：3 层 × 1 行 × 2 列
INSERT IGNORE INTO t_self_slot
  (slot_code, wh_code, model_code, robot_code, layer, grid_row, grid_col, lock_rule, remark, operator)
SELECT CONCAT(r.code, '-', l.n, '-', rr.n, '-', c.n),
       'WH-01', r.model_code, r.code, l.n, rr.n, c.n, '取放箱时锁定',
       CONCAT('按型号布局展开：', r.model_code), 'system'
FROM t_robot r
JOIN (SELECT 1 AS n UNION ALL SELECT 2 UNION ALL SELECT 3) l ON l.n <= 3
JOIN (SELECT 1 AS n) rr ON rr.n = 1
JOIN (SELECT 1 AS n UNION ALL SELECT 2) c ON c.n <= 2
WHERE r.model_code = 'QC-A';

-- QC-B：2 层 × 2 行 × 2 列
INSERT IGNORE INTO t_self_slot
  (slot_code, wh_code, model_code, robot_code, layer, grid_row, grid_col, lock_rule, remark, operator)
SELECT CONCAT(r.code, '-', l.n, '-', rr.n, '-', c.n),
       'WH-01', r.model_code, r.code, l.n, rr.n, c.n, '取放箱时锁定',
       CONCAT('按型号布局展开：', r.model_code), 'system'
FROM t_robot r
JOIN (SELECT 1 AS n UNION ALL SELECT 2) l ON l.n <= 2
JOIN (SELECT 1 AS n UNION ALL SELECT 2) rr ON rr.n <= 2
JOIN (SELECT 1 AS n UNION ALL SELECT 2) c ON c.n <= 2
WHERE r.model_code = 'QC-B';
