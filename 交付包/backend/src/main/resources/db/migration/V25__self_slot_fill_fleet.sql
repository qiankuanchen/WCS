-- =====================================================================
-- V25：自身库格位补全（机队全覆盖）
-- 背景：V22 只给当时有布局模板的两台车（RBT-01 / RBT-04）建了格位，
--       其余机器人没有载货位，派车时只能按策略基线兜底，与实际格位不符。
--       另外测试过程中给 RBT-05 留了 1 个格位，也需按型号布局补齐。
-- 布局口径（与 V22 一致）：
--   QC-A：3 层 × 每层 1 行 × 2 列 = 6 格/台
--   QC-B：2 层 × 每层 2 行 × 2 列 = 8 格/台
-- 幂等：INSERT IGNORE，已存在的「机器人 + 层 + 行 + 列」不会重复插入。
-- =====================================================================

-- QC-A 机队补齐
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

-- QC-B 机队补齐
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

-- K200 / K1000 若已投产也按 QC-A / QC-B 同类布局补齐（当前在册为空，留作扩展）
INSERT IGNORE INTO t_self_slot
  (slot_code, wh_code, model_code, robot_code, layer, grid_row, grid_col, lock_rule, remark, operator)
SELECT CONCAT(r.code, '-', l.n, '-', rr.n, '-', c.n),
       'WH-01', r.model_code, r.code, l.n, rr.n, c.n, '取放箱时锁定',
       CONCAT('按型号布局展开：', r.model_code), 'system'
FROM t_robot r
JOIN (SELECT 1 AS n UNION ALL SELECT 2 UNION ALL SELECT 3) l ON l.n <= 3
JOIN (SELECT 1 AS n) rr ON rr.n = 1
JOIN (SELECT 1 AS n UNION ALL SELECT 2) c ON c.n <= 2
WHERE r.model_code IN ('K200', 'QC-C');
