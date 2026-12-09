-- =====================================================================
-- V2：定时调度与自动派车引擎
-- 1) t_dispatch_run   每轮调度执行记录（可追溯、可观察）
-- 2) t_dispatch_policy 增加派车相关参数（沿用既有 key-value 结构，无需改表）
-- =====================================================================

CREATE TABLE IF NOT EXISTS t_dispatch_run (
  id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '自增主键',
  started_at      DATETIME     NOT NULL COMMENT '本轮开始时间',
  finished_at     DATETIME              COMMENT '本轮结束时间',
  trigger_type    VARCHAR(16)  NOT NULL DEFAULT 'auto' COMMENT 'auto 定时触发 / manual 手动触发',
  status          VARCHAR(16)  NOT NULL DEFAULT 'running' COMMENT 'running / success / skipped / failed',
  task_picked     INT          NOT NULL DEFAULT 0 COMMENT '本轮取到的待执行任务数',
  robot_picked    INT          NOT NULL DEFAULT 0 COMMENT '本轮选中的机器人台数',
  trips_created   INT          NOT NULL DEFAULT 0 COMMENT '生成的车次数',
  tasks_dispatched INT         NOT NULL DEFAULT 0 COMMENT '下发到机器人任务的任务数',
  skip_reason     VARCHAR(255)          COMMENT '跳过/失败原因',
  operator        VARCHAR(32)           COMMENT '触发人，auto 为 scheduler',
  detail          TEXT                  COMMENT '明细（每趟 robot/trip/tasks）',
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_run_started (started_at),
  KEY idx_run_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='调度引擎执行记录';

-- 派车相关策略参数默认值（与既有 key-value 结构一致，未落库时取代码基线）
INSERT IGNORE INTO t_dispatch_policy (wh_code, item_key, item_value, updated_by) VALUES
('WH-01', 'dispatch_engine_enabled', 'false', 'system'),
('WH-01', 'max_tasks_per_trip', '12', 'system'),
('WH-01', 'slots_per_trip_factor', '1', 'system'),
('WH-01', 'robot_slot_reserve_minutes', '10', 'system');
