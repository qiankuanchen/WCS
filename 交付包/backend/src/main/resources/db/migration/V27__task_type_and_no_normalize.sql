-- =====================================================================
-- V27：存量任务类型归一到新枚举 + WCS 单号按新规则重排
--
-- 背景：
--   1) 任务类型已改为 9 个作业枚举（整箱/整托 出入库、单品/混合拆码垛、
--      整箱/整托移库、定向供包投线），但存量 16 条任务仍是旧类型
--      （拣货出库 / 补货入库 / 空箱回收 / 移库 / 盘点），
--      导致任务池筛选下拉选不到这些值，看起来「前后不同步」。
--   2) 单号规则已改为 WCS + 类型缩写 + 8 位日期 + 5 位流水，
--      存量单号仍是 WCS-0028 形式，列表里新旧混杂。
--
-- 处理：
--   A. 旧类型按语义映射到新枚举；
--   B. 单号按 access_time 的日期 + 类型重新编号，流水在「同类型同日期」内递增；
--      同时更新引用处（机器人任务、机器人子任务、作业日志），保持一致。
-- =====================================================================

-- ---------------- A. 任务类型归一 ----------------
UPDATE t_task SET task_type = CASE task_type
  WHEN '拣货出库' THEN '整箱出库'
  WHEN '补货入库' THEN '整箱入库'
  WHEN '空箱回收' THEN '整箱出库'
  WHEN '移库'     THEN '整箱移库'
  WHEN '盘点'     THEN '单品拆码垛'
  ELSE task_type
END
WHERE task_type IN ('拣货出库', '补货入库', '空箱回收', '移库', '盘点');

-- 机器人任务表同样归一，避免任务池与机器人任务口径不一致
UPDATE t_robot_task SET task_type = CASE task_type
  WHEN '拣货出库' THEN '整箱出库'
  WHEN '补货入库' THEN '整箱入库'
  WHEN '空箱回收' THEN '整箱出库'
  WHEN '移库'     THEN '整箱移库'
  WHEN '盘点'     THEN '单品拆码垛'
  ELSE task_type
END
WHERE task_type IN ('拣货出库', '补货入库', '空箱回收', '移库', '盘点');

-- ---------------- B. 单号按新规则重排 ----------------
-- 映射表：旧号 → 新号（类型缩写 + 接入日期 + 同类型同日期内 5 位流水）
DROP TABLE IF EXISTS tmp_task_no_mig;
CREATE TABLE tmp_task_no_mig (
  old_no VARCHAR(32) NOT NULL,
  new_no VARCHAR(32) NOT NULL,
  PRIMARY KEY (old_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO tmp_task_no_mig (old_no, new_no)
SELECT task_no,
       CONCAT(
         'WCS',
         CASE task_type
           WHEN '整箱出库' THEN 'CK'
           WHEN '整箱入库' THEN 'RK'
           WHEN '整托出库' THEN 'CP'
           WHEN '整托入库' THEN 'RP'
           WHEN '单品拆码垛' THEN 'DM'
           WHEN '混合拆码垛' THEN 'HM'
           WHEN '整箱移库' THEN 'BX'
           WHEN '整托移库' THEN 'PX'
           WHEN '定向供包投线' THEN 'TB'
           ELSE 'OT'
         END,
         DATE_FORMAT(IFNULL(access_time, created_at), '%Y%m%d'),
         LPAD(ROW_NUMBER() OVER (
           PARTITION BY task_type, DATE(IFNULL(access_time, created_at))
           ORDER BY IFNULL(access_time, created_at), task_no
         ), 5, '0')
       )
FROM t_task
WHERE task_no NOT REGEXP '^WCS[A-Z]{2}[0-9]{13}$';

-- 更新任务池
UPDATE t_task t
JOIN tmp_task_no_mig m ON m.old_no = t.task_no
SET t.task_no = m.new_no;

-- 更新机器人任务的关联订单号
UPDATE t_robot_task rt
JOIN tmp_task_no_mig m ON m.old_no = rt.wcs_no
SET rt.wcs_no = m.new_no;

-- 更新机器人子任务的关联订单号
UPDATE t_robot_subtask s
JOIN tmp_task_no_mig m ON m.old_no = s.wcs_no
SET s.wcs_no = m.new_no;

-- 更新作业日志的关联订单号
UPDATE t_job_log l
JOIN tmp_task_no_mig m ON m.old_no = l.task_no
SET l.task_no = m.new_no;

DROP TABLE IF EXISTS tmp_task_no_mig;
