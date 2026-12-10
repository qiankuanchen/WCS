-- =============================================================
-- 调度策略：调度策略设置（P10）参数存储 + 智能充电配置（P13）规则表
-- 可在已建 wcs 库上直接执行，重复执行安全
-- =============================================================

CREATE TABLE IF NOT EXISTS t_dispatch_policy (
  id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '自增主键',
  wh_code     VARCHAR(16)  NOT NULL DEFAULT 'WH-01' COMMENT '仓库编码',
  item_key    VARCHAR(64)  NOT NULL COMMENT '参数键，与前端字段定义一一对应',
  item_value  VARCHAR(512)          COMMENT '参数值，统一按字符串存储',
  updated_by  VARCHAR(32)           COMMENT '最近修改人',
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最近修改时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_policy_item (wh_code, item_key)
) COMMENT='调度策略参数（未落库的参数取系统基线值）';

CREATE TABLE IF NOT EXISTS t_charge_rule (
  id                   BIGINT       NOT NULL AUTO_INCREMENT COMMENT '自增主键',
  wh_code              VARCHAR(16)  NOT NULL DEFAULT 'WH-01' COMMENT '仓库编码',
  rule_code            VARCHAR(32)  NOT NULL COMMENT '规则编码，可自定义；留空自动生成 CHG-RUL-001',
  rule_name            VARCHAR(64)  NOT NULL COMMENT '规则名称',
  model_code           VARCHAR(32)  NOT NULL DEFAULT '全部机型' COMMENT '适用机型',
  robot_codes          VARCHAR(512)          COMMENT '适用机器人编号，逗号分隔；空 = 适用机型下全部机器人',
  trigger_soc          INT                   COMMENT '触发充电电量 %',
  target_soc           INT                   COMMENT '目标充电电量 %',
  min_order_soc        INT                   COMMENT '最低接单电量 %',
  idle_charge_enabled  VARCHAR(8)            COMMENT '闲时充电 开启/关闭',
  idle_charge_soc      INT                   COMMENT '闲时充电触发电量 %；0 = 关闭',
  idle_min_idle_min    INT                   COMMENT '连续空闲达到该时长(min) 才走闲时充电',
  force_charge_soc     INT                   COMMENT '低电量强制回充电量 %，0 = 不强制',
  swap_low_soc         INT                   COMMENT '紧急交换充电：当前机器人电量低于 %',
  swap_gap_soc         INT                   COMMENT '紧急交换充电：被交换机器人电量高出幅度 %',
  unload_before_charge VARCHAR(8)            COMMENT '充电前是否放下带载物 开启/关闭',
  max_charge_min       INT                   COMMENT '充电时长上限 min',
  retry_times          INT                   COMMENT '回充失败重试次数',
  retry_interval_sec   INT          DEFAULT 30 COMMENT '回充重试间隔 s',
  allow_order_charging VARCHAR(8)            COMMENT '充电中是否接单 是/否',
  preempt_rule         VARCHAR(16)           COMMENT '抢占规则',
  after_full_action    VARCHAR(64)           COMMENT '满电后动作',
  active_period        VARCHAR(32)           COMMENT '生效时段',
  status               VARCHAR(8)   NOT NULL DEFAULT '启用' COMMENT '启用/停用',
  remark               VARCHAR(255)          COMMENT '备注',
  operator             VARCHAR(32)           COMMENT '最近操作人',
  created_at           DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at           DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_rule (wh_code, rule_code),
  KEY idx_rule_model (model_code),
  KEY idx_rule_status (status)
) COMMENT='智能充电策略规则（按机型 / 机器人维护）';

-- 种子：现场默认口径 3 条（触发 40% / 目标 95% / 最低接单 30% / 时长上限 200 min / 闲时触发 60% / 重试 3 次）
INSERT INTO t_charge_rule
  (wh_code, rule_code, rule_name, model_code, robot_codes, trigger_soc, target_soc, min_order_soc,
   idle_charge_enabled, idle_charge_soc, idle_min_idle_min, force_charge_soc, swap_low_soc, swap_gap_soc,
   unload_before_charge, max_charge_min, retry_times, retry_interval_sec, allow_order_charging, preempt_rule,
   after_full_action, active_period, status, remark)
VALUES
  ('WH-01','CHG-RUL-001','QC-A 标准充电策略','QC-A',NULL,40,95,30,'开启',60,30,20,10,10,'开启',200,3,30,'否','不抢占','释放充电桩并归巢待命','全天','启用','标准回充；充满释放桩位'),
  ('WH-01','CHG-RUL-002','QC-B 快充优先策略','QC-B',NULL,40,95,30,'开启',60,30,25,10,10,'开启',200,3,30,'是','任务可抢占','释放充电桩并归巢待命','全天','启用','快充机型，充电中可接单'),
  ('WH-01','CHG-RUL-007','低电量强制回充','全部机型',NULL,40,95,30,'关闭',60,30,20,10,10,'关闭',200,3,30,'否','强制抢占','保留桩位等待任务','全天','启用','兜底规则：低电量强制回充，可抢占任务')
ON DUPLICATE KEY UPDATE rule_name = VALUES(rule_name);

