-- =====================================================================
-- V38：充电重试间隔改为「秒」
--
-- 背景：
--   原来 retry_interval_min 以「分钟」计，现场实际按秒级重试（默认 30s），
--   分钟粒度太粗（填 1 单位就是 60s）。改为秒，默认 30s。
-- 处理：
--   1) 列改名 retry_interval_sec，默认 30，注释标明单位；
--   2) 存量值不按 1min=60s 换算——旧值语义已变，统一回落到默认 30s，
--      避免把「30 分钟」直接读成 1800 条无效数据。
-- 幂等：仅当旧列存在时执行改名。
-- =====================================================================

SET @has_old := (SELECT COUNT(*) FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 't_charge_rule'
                    AND COLUMN_NAME = 'retry_interval_min');

SET @ddl := IF(@has_old > 0,
  'ALTER TABLE t_charge_rule CHANGE COLUMN retry_interval_min retry_interval_sec INT DEFAULT 30 COMMENT ''回充重试间隔 s''',
  'DO 0');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

UPDATE t_charge_rule SET retry_interval_sec = 30;
