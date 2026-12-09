-- =====================================================================
-- V28：机器人任务号改为 UID
--
-- 背景：
--   机器人任务号原来是 RTK-0099 顺序号，自动派车时还用过「车号+时间戳」趟次号，
--   两种形式并存且重复派车时会重号。改为 32 位 UID（UUID 去连字符、大写）后
--   全局唯一、不暴露批次信息，也不依赖按序号扫描。
--   单号格式示例：3F2504E04F8911D39A0C0305E82C3301
--
-- 处理：
--   1) 加宽列：t_robot_task.task_no、t_job_log.robot_task_no → VARCHAR(64)；
--   2) 存量机器人任务号统一替换为 UID，并同步更新子任务载荷、作业日志正文中的引用。
-- 幂等：只处理仍以 RTK- 开头或「车号-时间戳」形式的历史号，已迁移过的不会二次处理。
-- =====================================================================

ALTER TABLE t_robot_task
  MODIFY COLUMN task_no VARCHAR(64) NOT NULL COMMENT '机器人任务号（UID，32 位大写十六进制）';

ALTER TABLE t_job_log
  MODIFY COLUMN robot_task_no VARCHAR(64) COMMENT '机器人任务号（UID）→ t_robot_task.task_no';

-- 映射表：按机器人任务主键生成，避免同号多行时被压缩
DROP TABLE IF EXISTS tmp_rtk_uid;
CREATE TABLE tmp_rtk_uid (
  id BIGINT NOT NULL,
  old_no VARCHAR(64) NOT NULL,
  new_no VARCHAR(64) NOT NULL,
  PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO tmp_rtk_uid (id, old_no, new_no)
SELECT id, task_no, UPPER(REPLACE(UUID(), '-', ''))
FROM t_robot_task
WHERE task_no LIKE 'RTK-%' OR task_no REGEXP '^RBT[0-9]+-[0-9]{14}$';

-- 任务本体：按主键更新
UPDATE t_robot_task rt
JOIN tmp_rtk_uid m ON m.id = rt.id
SET rt.task_no = m.new_no;

-- 子任务载荷里的「主任务 XXXX」引用
UPDATE t_robot_subtask s
JOIN tmp_rtk_uid m ON s.robot_task_id = m.id
SET s.payload = REPLACE(s.payload, m.old_no, m.new_no)
WHERE s.payload LIKE CONCAT('%', m.old_no, '%');

-- 作业日志正文里的引用（正文含任务号的情况）
UPDATE t_job_log l
JOIN tmp_rtk_uid m ON l.content LIKE CONCAT('%', m.old_no, '%')
SET l.content = REPLACE(l.content, m.old_no, m.new_no);

-- 作业日志的机器人任务号列
UPDATE t_job_log l
JOIN (SELECT DISTINCT old_no, new_no FROM tmp_rtk_uid) m ON m.old_no = l.robot_task_no
SET l.robot_task_no = m.new_no;

DROP TABLE IF EXISTS tmp_rtk_uid;
