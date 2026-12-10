-- =====================================================================
-- V35：充电策略默认值刷新为现场口径，规则精简到 3 条
--
-- 统一口径：
--   触发充电电量 40% · 目标充电电量 95% · 最低接单电量 30%
--   充电时长上限 200 min · 闲时充电触发电量 60% · 回充重试 3 次
--   其余参数（闲时等待、强制回充、交换充电、卸货开关、抢占、满电动作等）保持原值不动
--
-- 保留：CHG-RUL-001（QC-A 标准）/ CHG-RUL-002（QC-B 快充）/ CHG-RUL-007（全部机型兜底）
-- 删除：其余 6 条演示规则，避免默认数据过多干扰现场配置
-- 幂等：UPDATE 按编码定位，重复执行结果一致；DELETE 已删除的不会报错。
-- =====================================================================

UPDATE t_charge_rule
   SET trigger_soc = 40,
       target_soc = 95,
       min_order_soc = 30,
       max_charge_min = 200,
       idle_charge_soc = 60,
       retry_times = 3
 WHERE rule_code IN ('CHG-RUL-001', 'CHG-RUL-002', 'CHG-RUL-007');

-- 强制回充电量需低于新的触发线（40%），兜底规则同步收敛到 20%
UPDATE t_charge_rule SET force_charge_soc = 20 WHERE rule_code = 'CHG-RUL-007';

DELETE FROM t_charge_rule
 WHERE rule_code NOT IN ('CHG-RUL-001', 'CHG-RUL-002', 'CHG-RUL-007');
