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
  rule_code            VARCHAR(32)  NOT NULL COMMENT '规则编码 CHG-RUL-001',
  rule_name            VARCHAR(64)  NOT NULL COMMENT '规则名称',
  model_code           VARCHAR(32)  NOT NULL DEFAULT '全部机型' COMMENT '适用机型',
  trigger_soc          INT                   COMMENT '触发充电电量 %',
  target_soc           INT                   COMMENT '目标充电电量 %',
  min_order_soc        INT                   COMMENT '最低接单电量 %',
  pile_model_scope     VARCHAR(64)           COMMENT '充电桩型号范围',
  pile_select          VARCHAR(32)           COMMENT '充电桩选择口径',
  max_charge_min       INT                   COMMENT '充电时长上限 min',
  retry_times          INT                   COMMENT '回充失败重试次数',
  retry_interval_min   INT                   COMMENT '重试间隔 min',
  allow_order_charging VARCHAR(8)            COMMENT '充电中是否接单 是/否',
  preempt_rule         VARCHAR(16)           COMMENT '抢占规则',
  after_full_action    VARCHAR(64)           COMMENT '满电后动作',
  force_charge         VARCHAR(8)            COMMENT '低电量强制回充 开启/关闭',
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
) COMMENT='智能充电策略规则（按机型维护）';

-- 种子：与原型 P13 一致的 9 条规则
INSERT INTO t_charge_rule
  (wh_code, rule_code, rule_name, model_code, trigger_soc, target_soc, min_order_soc, pile_model_scope,
   pile_select, max_charge_min, retry_times, retry_interval_min, allow_order_charging, preempt_rule,
   after_full_action, force_charge, active_period, status, remark)
VALUES
  ('WH-01','CHG-RUL-001','QC-A 标准充电策略','QC-A',20,90,25,'CHG-MODEL-A1','就近空闲桩',120,3,30,'否','不抢占','释放充电桩并归巢待命','开启','全天','启用','标准回充；充满释放桩位'),
  ('WH-01','CHG-RUL-002','QC-B 快充优先策略','QC-B',25,95,30,'CHG-MODEL-B2','排队最短的桩',60,2,15,'是','任务可抢占','释放充电桩并归巢待命','开启','全天','启用','快充机型，充电中可接单'),
  ('WH-01','CHG-RUL-003','QC-E 轻载保守策略','QC-E',30,85,30,'CHG-MODEL-A1','同库区空闲桩',150,3,30,'否','不抢占','转入空闲停放区','开启','全天','启用','轻载分拣车保守回充'),
  ('WH-01','CHG-RUL-004','QC-C 午休补电策略','QC-C',40,90,35,'CHG-MODEL-B2','就近空闲桩',90,2,15,'是','任务可抢占','保留桩位等待任务','开启','12:00 - 13:30','启用','午休窗口补电'),
  ('WH-01','CHG-RUL-005','夜间低谷集中充电','全部机型',60,100,40,'不限型号','排队最短的桩',240,3,30,'是','不抢占','释放充电桩并归巢待命','关闭','22:00 - 06:00','停用','谷电时段集中补电'),
  ('WH-01','CHG-RUL-006','QC-C 夜间保底充电','QC-C',50,95,45,'CHG-MODEL-B2','同库区空闲桩',180,3,30,'否','不抢占','释放充电桩并归巢待命','开启','22:00 - 06:00','停用','夜间保底 95%，与午休策略互斥'),
  ('WH-01','CHG-RUL-007','低电量强制回充','全部机型',15,80,0,'不限型号','就近空闲桩',120,5,10,'否','强制抢占','保留桩位等待任务','开启','全天','启用','兜底规则：低电量强制回充，可抢占任务'),
  ('WH-01','CHG-RUL-008','QC-D 重载换电策略','QC-D',30,100,20,'CHG-MODEL-C3','换电站位',30,1,5,'否','不抢占','转入空闲停放区','开启','全天','启用','重载车型到站换电'),
  ('WH-01','CHG-RUL-009','空闲补电策略','全部机型',80,100,50,'不限型号','就近空闲桩',60,2,15,'是','不抢占','释放充电桩并归巢待命','关闭','全天','停用','空闲窗口补电，避免占用高峰')
ON DUPLICATE KEY UPDATE rule_name = VALUES(rule_name);
