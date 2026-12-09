-- =====================================================================
-- V17：机器人 IP 必填配套
-- 背景：IP 是与上位机（RCS / Robot OS）打通的唯一入口，没有 IP 无法下发与回传，
--       因此机器人台账的 IP 改为必填。存量 13 台机器人的 IP 全部为空，
--       若不补齐，编辑其它字段时会被必填校验拦住，现场无法维护。
-- 处理：按现场网段 192.168.10.0/24 顺序分配 .101 ~ .113，仅补空值，已有值不动。
-- 注：这是占位分配，上线前需按现场实际 IP 逐台核对修正。
-- 序列号同步改为非必填，空值统一置 NULL（避免多条空串触发唯一性判断）。
-- =====================================================================

UPDATE t_robot r
JOIN (
  SELECT code, ROW_NUMBER() OVER (ORDER BY code) AS rn
  FROM t_robot
  WHERE ip_address IS NULL OR ip_address = ''
) x ON x.code = r.code
SET r.ip_address = CONCAT('192.168.10.', 100 + x.rn)
WHERE r.ip_address IS NULL OR r.ip_address = '';

UPDATE t_robot SET serial_no = NULL WHERE serial_no = '';
