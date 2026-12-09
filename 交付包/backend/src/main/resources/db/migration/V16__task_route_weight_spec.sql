-- =====================================================================
-- V16：任务池补全起点 / 终点库位 + 单件重量 + 规格
-- 背景：
--   1) 任务池原来只显示「作业库位」，看不到放货点，等于只取货不放货。
--      数据结构本身有 target_location_code，但存量 16 条任务全部为空，
--      本次按「同库区缓存位」补齐，保证每条任务都有明确起点与终点。
--   2) 机型区分整箱 / 整托后，需要按重量做派车校核，任务要带单件重量与规格。
--   全部语句幂等，重复执行不会报错。
-- =====================================================================

ALTER TABLE t_task
  ADD COLUMN IF NOT EXISTS unit_weight_kg DECIMAL(10,2) NULL
  COMMENT '整箱 / 整托单件重量 kg（单位随 cargo_type）' AFTER cargo_type;

ALTER TABLE t_task
  ADD COLUMN IF NOT EXISTS spec VARCHAR(64) NULL
  COMMENT '规格：箱规 / 托盘尺寸，如 600×400×300 或 1200×1000×1200' AFTER unit_weight_kg;

-- ---------------------------------------------------------------------
-- 补齐终点库位：存量任务的作业库位都在 ZONE-A01 的货架区（LOC-A01-01/02），
-- 放货点取同库区缓存位 LOC-A01-05-01 ~ 12，按任务号顺序循环分配。
-- 只补 target 为空且作业库位存在的行，已有值不动。
-- ---------------------------------------------------------------------
UPDATE t_task t
JOIN (
  SELECT task_no,
         ROW_NUMBER() OVER (ORDER BY task_no) AS rn
  FROM t_task
  WHERE (target_location_code IS NULL OR target_location_code = '')
    AND location_code IS NOT NULL
) x ON x.task_no = t.task_no
JOIN (
  SELECT code,
         ROW_NUMBER() OVER (ORDER BY code) AS idx
  FROM t_location
  WHERE zone_code = 'ZONE-A01' AND code LIKE 'LOC-A01-05-%'
) l ON l.idx = ((x.rn - 1) % 12) + 1
SET t.target_location_code = l.code
WHERE t.target_location_code IS NULL OR t.target_location_code = '';

-- ---------------------------------------------------------------------
-- 补齐单件重量与规格：按承载单位给演示基线，后续可由上游 / 建单覆盖。
-- 整箱：单箱约 12 kg，箱规 600×400×300
-- 整托：单托约 450 kg，托盘 1200×1000×1200
-- 按任务号尾号轻微区分，避免整列完全同值。
-- ---------------------------------------------------------------------
UPDATE t_task
SET unit_weight_kg = CASE
      WHEN cargo_type = '整托' THEN 400 + (CAST(RIGHT(task_no, 2) AS UNSIGNED) % 10) * 12
      ELSE 8 + (CAST(RIGHT(task_no, 2) AS UNSIGNED) % 10) * 1.5
    END,
    spec = CASE
      WHEN cargo_type = '整托' THEN '1200×1000×1200'
      ELSE '600×400×300'
    END
WHERE unit_weight_kg IS NULL;

-- 终点库位索引：CREATE INDEX 不支持 IF NOT EXISTS，改为在 ALTER 阶段随列一起加
-- （列已在上面创建；索引单独用 information_schema 判断，避免重复执行报错）
SET @has_idx := (
  SELECT COUNT(*) FROM information_schema.statistics
  WHERE table_schema = DATABASE() AND table_name = 't_task' AND index_name = 'idx_task_target_loc'
);
SET @sql_idx := IF(@has_idx = 0,
  'CREATE INDEX idx_task_target_loc ON t_task (target_location_code)', 'SELECT 1');
PREPARE stmt_idx FROM @sql_idx;
EXECUTE stmt_idx;
DEALLOCATE PREPARE stmt_idx;
