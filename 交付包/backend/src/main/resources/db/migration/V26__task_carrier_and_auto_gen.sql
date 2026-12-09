-- =====================================================================
-- V26：任务绑定载具编号 + 载具系统生成开关
--
-- 背景：
--   上游下发的任务可能带载具编号（托盘 / 周转箱），也可能只给原箱没有编号。
--   由策略开关 carrier_auto_generate 决定两种处理：
--     关闭（默认）：任务下发时校验载具编号必须已存在，不存在则任务接收失败；
--     开启：无载具编号时系统自动建一条载具记录并绑作业库位，出库后删除。
-- 因此任务池需要记录本任务占用的载具，出库时据此回收自动生成的记录。
-- =====================================================================

ALTER TABLE t_task
  ADD COLUMN IF NOT EXISTS carrier_code VARCHAR(32) NULL
  COMMENT '本任务占用的载具编号；系统自动生成的会在出库完成后删除' AFTER cargo_type;

-- 标记载具是否为系统自动生成：只有自动生成的才在出库后删除，人工/上游的不动
ALTER TABLE t_carrier
  ADD COLUMN IF NOT EXISTS auto_generated TINYINT(1) NOT NULL DEFAULT 0
  COMMENT '1=系统按策略自动生成（出库后回收），0=人工或上游维护' AFTER enabled;

-- 策略开关默认关闭：未落库时按关闭处理，显式写入一行保证可查可改
INSERT INTO t_dispatch_policy (wh_code, item_key, item_value, updated_by)
SELECT 'WH-01', 'carrier_auto_generate', '关闭', 'system'
WHERE NOT EXISTS (
  SELECT 1 FROM (SELECT item_key FROM t_dispatch_policy) x
  WHERE x.item_key = 'carrier_auto_generate'
);
