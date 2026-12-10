-- =====================================================================
-- V34：智能充电策略补齐四类触发口径，去掉与机型重复的桩配置
--
-- 变更点：
--   1) 闲时充电：「没有任务就补电」，不必等电量掉到触发线。三参数——
--      开关 / 闲时触发电量（默认 60，填 0 也视为关闭）/ 闲时等待时长（默认 30 min）。
--      满足条件时按当前电量从低到高派桩。
--   2) 适用机器人：规则可只作用于某几台机器人；留空 = 该机型下全部机器人。
--   3) 低电量强制回充：去掉开关，改为「强制回充电量」单一参数，默认 20%。
--   4) 紧急交换充电：当前机器人电量低于阈值，且被交换机器人比它高出指定幅度时换车充电。
--      两参数默认都是 10。
--   5) 充电前是否放下带载物：开关，默认打开（先把手上的活干完再充）。
--   6) 删除 pile_model_scope / pile_select：桩型号由机器人型号的「匹配充电桩型号」决定，
--      选桩口径不再单独配置；删除 force_charge 开关，由 force_charge_soc 取代。
--
-- 幂等：ADD COLUMN IF NOT EXISTS / DROP COLUMN IF EXISTS，重复执行不报错。
-- =====================================================================

ALTER TABLE t_charge_rule
  ADD COLUMN IF NOT EXISTS robot_codes VARCHAR(512) DEFAULT NULL
    COMMENT '适用机器人编号，逗号分隔；空 = 适用机型下全部机器人',
  ADD COLUMN IF NOT EXISTS idle_charge_enabled VARCHAR(8) DEFAULT '关闭'
    COMMENT '闲时充电 开启/关闭',
  ADD COLUMN IF NOT EXISTS idle_charge_soc INT DEFAULT 60
    COMMENT '闲时充电触发电量 %；0 = 关闭闲时充电',
  ADD COLUMN IF NOT EXISTS idle_min_idle_min INT DEFAULT 30
    COMMENT '机器人连续空闲达到该时长(min)才走闲时充电',
  ADD COLUMN IF NOT EXISTS force_charge_soc INT DEFAULT 20
    COMMENT '低电量强制回充电量 %',
  ADD COLUMN IF NOT EXISTS swap_low_soc INT DEFAULT 10
    COMMENT '紧急交换充电：当前机器人电量低于该值 %',
  ADD COLUMN IF NOT EXISTS swap_gap_soc INT DEFAULT 10
    COMMENT '紧急交换充电：被交换机器人电量需高出该幅度 %',
  ADD COLUMN IF NOT EXISTS unload_before_charge VARCHAR(8) DEFAULT '开启'
    COMMENT '充电前是否放下带载物 开启/关闭';

-- 存量：原「低电量强制回充」开关转为电量阈值（开启的按触发线取值，关闭的置 0 表示不强制）
UPDATE t_charge_rule
   SET force_charge_soc = CASE WHEN force_charge = '开启' THEN IFNULL(trigger_soc, 20) ELSE 0 END
 WHERE force_charge_soc IS NULL OR force_charge_soc = 20;

-- 存量：原来只在某一机型内生效的规则，机器人范围留空即该机型全部机器人
UPDATE t_charge_rule SET robot_codes = NULL WHERE robot_codes = '';

ALTER TABLE t_charge_rule
  DROP COLUMN IF EXISTS pile_model_scope,
  DROP COLUMN IF EXISTS pile_select,
  DROP COLUMN IF EXISTS force_charge;
