-- =====================================================================
-- V13：机器人子任务
-- 背景：界面上一台机器人只有一条「机器人任务」（RTK-xxxx，只显示 WCS 订单 + 起点终点）；
--       实际执行是拆成多条子任务（移动 / 取货 / 放货 / 盘点 / 充电），子任务不对用户展示，
--       但必须落库，用于轨迹追溯、分步对账与异常定位。
-- 关系：t_robot_task (1) ──< t_robot_subtask (n)
--       从属用 robot_task_id 主键关联，不用 task_no：
--       重派会给机器人任务换新号（RTK-xxxx 变为新号），主键不变，子任务不会因此失联。
-- 子任务号：RST-<主任务id补零5位>-<序号2位>，如 RST-00009-02，由字段生成规则保证唯一。
-- =====================================================================

CREATE TABLE IF NOT EXISTS t_robot_subtask (
  id             BIGINT       NOT NULL AUTO_INCREMENT,
  subtask_no     VARCHAR(32)  NOT NULL COMMENT '子任务号 RST-00009-02（主任务id + 序号）',
  robot_task_id  BIGINT       NOT NULL COMMENT '→ t_robot_task.id（主任务主键，重派换号不受影响）',
  wcs_no         VARCHAR(24)           COMMENT '→ t_task.task_no，冗余便于按订单追溯',
  robot_code     VARCHAR(24)  NOT NULL COMMENT '→ t_robot.code',
  seq            INT          NOT NULL DEFAULT 1 COMMENT '主任务内的执行顺序，从 1 开始',
  subtask_type   VARCHAR(16)  NOT NULL COMMENT '子任务类型：移动 / 取货 / 放货 / 盘点 / 充电 / 等待',
  from_point     VARCHAR(64)           COMMENT '本段起点（移动类必填）',
  to_point       VARCHAR(64)           COMMENT '本段终点 / 作业点位（取货放货为作业点）',
  payload        VARCHAR(255)          COMMENT '动作参数：库位、货架、箱数、目标电量等',
  status         VARCHAR(16)  NOT NULL DEFAULT '待执行' COMMENT '待执行 / 执行中 / 已完成 / 已跳过 / 已取消 / 异常',
  start_at       DATETIME              COMMENT '实际开始时间',
  end_at         DATETIME              COMMENT '实际结束时间',
  cost_ms        INT                   COMMENT '耗时（毫秒），由起止时间回填',
  path_nodes     VARCHAR(255)          COMMENT '路径节点数 / 摘要（移动类）',
  fail_reason    VARCHAR(255)          COMMENT '失败 / 跳过原因',
  remark         VARCHAR(255),
  operator       VARCHAR(32),
  created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_subtask_no (subtask_no),
  UNIQUE KEY uk_subtask_seq (robot_task_id, seq),
  KEY idx_sub_wcs (wcs_no),
  KEY idx_sub_robot (robot_code),
  KEY idx_sub_type (subtask_type),
  KEY idx_sub_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='机器人子任务：主任务下的分步执行明细，界面不展示';

-- ---------------------------------------------------------------------
-- 存量回填：现有 9 条机器人任务各拆两条子任务
--   补货入库 / 移库 → 移动 + 放货（机器人带货到目标库位，无取货动作）
--   盘点           → 移动 + 盘点
--   其余（拣货出库 / 空箱回收 / 移动）→ 移动 + 取货
--   订单带目标库位且能解析到点位时，再补「移动 + 放货」两段
-- 状态按主任务状态推导：已完成的全部完成；执行中 / 已挂起的第 1 段已完成；
-- 已取消 / 异常的全部为对应终态。
-- ---------------------------------------------------------------------

INSERT INTO t_robot_subtask
  (subtask_no, robot_task_id, wcs_no, robot_code, seq, subtask_type, from_point, to_point,
   payload, status, start_at, end_at, cost_ms, remark, operator, created_at)
SELECT
  CONCAT('RST-', LPAD(rt.id, 5, '0'), '-01'),
  rt.id, rt.wcs_no, rt.robot_code, 1, '移动', rt.from_point, rt.to_point,
  CONCAT('主任务 ', rt.task_no),
  CASE rt.status
    WHEN '已完成'   THEN '已完成'
    WHEN '人工完成' THEN '已完成'
    WHEN '已取消'   THEN '已取消'
    WHEN '异常'     THEN '异常'
    ELSE '已完成'
  END,
  rt.dispatch_at,
  CASE WHEN rt.status IN ('已完成', '人工完成', '已取消') THEN rt.finish_at ELSE NULL END,
  CASE WHEN rt.finish_at IS NOT NULL AND rt.dispatch_at IS NOT NULL
       THEN TIMESTAMPDIFF(SECOND, rt.dispatch_at, rt.finish_at) * 1000 ELSE NULL END,
  '存量回填：移动到作业点（或首个作业段）', rt.operator, rt.created_at
FROM t_robot_task rt
WHERE NOT EXISTS (SELECT 1 FROM t_robot_subtask s WHERE s.robot_task_id = rt.id AND s.seq = 1);

INSERT INTO t_robot_subtask
  (subtask_no, robot_task_id, wcs_no, robot_code, seq, subtask_type, from_point, to_point,
   payload, status, start_at, end_at, cost_ms, remark, operator, created_at)
SELECT
  CONCAT('RST-', LPAD(rt.id, 5, '0'), '-02'),
  rt.id, rt.wcs_no, rt.robot_code, 2,
  CASE rt.task_type
    WHEN '补货入库' THEN '放货'
    WHEN '移库'     THEN '放货'
    WHEN '盘点'     THEN '盘点'
    ELSE '取货'
  END,
  rt.to_point, rt.to_point,
  CONCAT('点位 ', rt.to_point),
  CASE rt.status
    WHEN '已完成'   THEN '已完成'
    WHEN '人工完成' THEN '已完成'
    WHEN '已取消'   THEN '已取消'
    WHEN '异常'     THEN '异常'
    ELSE '执行中'
  END,
  rt.dispatch_at,
  CASE WHEN rt.status IN ('已完成', '人工完成', '已取消') THEN rt.finish_at ELSE NULL END,
  CASE WHEN rt.finish_at IS NOT NULL AND rt.dispatch_at IS NOT NULL
       THEN TIMESTAMPDIFF(SECOND, rt.dispatch_at, rt.finish_at) * 1000 ELSE NULL END,
  '存量回填：作业动作', rt.operator, rt.created_at
FROM t_robot_task rt
WHERE NOT EXISTS (SELECT 1 FROM t_robot_subtask s WHERE s.robot_task_id = rt.id AND s.seq = 2);

-- 目标库位存在且已绑定点位时，追加「移动到放货点 + 放货」两段
INSERT INTO t_robot_subtask
  (subtask_no, robot_task_id, wcs_no, robot_code, seq, subtask_type, from_point, to_point,
   payload, status, remark, operator, created_at)
SELECT
  CONCAT('RST-', LPAD(rt.id, 5, '0'), '-03'),
  rt.id, rt.wcs_no, rt.robot_code, 3, '移动', rt.to_point, l.point_code,
  CONCAT('目标库位 ', t.target_location_code),
  '待执行', '存量回填：移动到放货点', rt.operator, rt.created_at
FROM t_robot_task rt
JOIN t_task t ON t.task_no = rt.wcs_no
JOIN t_location l ON l.code = t.target_location_code
WHERE t.target_location_code IS NOT NULL
  AND l.point_code IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM t_robot_subtask s WHERE s.robot_task_id = rt.id AND s.seq = 3);

INSERT INTO t_robot_subtask
  (subtask_no, robot_task_id, wcs_no, robot_code, seq, subtask_type, from_point, to_point,
   payload, status, remark, operator, created_at)
SELECT
  CONCAT('RST-', LPAD(rt.id, 5, '0'), '-04'),
  rt.id, rt.wcs_no, rt.robot_code, 4, '放货', l.point_code, l.point_code,
  CONCAT('目标库位 ', t.target_location_code),
  '待执行', '存量回填：放货', rt.operator, rt.created_at
FROM t_robot_task rt
JOIN t_task t ON t.task_no = rt.wcs_no
JOIN t_location l ON l.code = t.target_location_code
WHERE t.target_location_code IS NOT NULL
  AND l.point_code IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM t_robot_subtask s WHERE s.robot_task_id = rt.id AND s.seq = 4);
