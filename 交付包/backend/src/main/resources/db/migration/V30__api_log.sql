-- =====================================================================
-- V30：接口交互记录
--
-- 背景：
--   任务池原来有个「回报」按钮，但任务的回报状态本该由系统自动上报维护，
--   按钮语义含混（实际是模拟改字段），且允许把「回报失败」手改成「已回报」，
--   会抹掉真实的对账失败。改为：任务池不再提供回报入口，
--   统一在「日志管理 → 接口交互记录」里查看每次接口交互，失败的可人工重试。
--
-- t_api_log 记录 WCS 与上游（WMS / RCS）之间的每次接口交互：
--   下发 / 上报、接口类型、业务单号、请求与响应摘要、成功失败、重试次数。
-- =====================================================================

CREATE TABLE IF NOT EXISTS t_api_log (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  api_time      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '交互时间',
  direction     VARCHAR(8)   NOT NULL COMMENT '下发（WCS→上游）/ 上报（上游→WCS）',
  api_type      VARCHAR(24)  NOT NULL COMMENT '接口类型：任务回报 / 任务下发 / 状态上报',
  biz_no        VARCHAR(64)           COMMENT '业务单号：WCS 订单号或机器人任务号',
  endpoint      VARCHAR(255)          COMMENT '接口地址 / 通道',
  request_body  VARCHAR(1024)         COMMENT '请求报文摘要',
  response_body VARCHAR(1024)         COMMENT '响应报文摘要',
  status        VARCHAR(8)   NOT NULL DEFAULT '失败' COMMENT '成功 / 失败',
  fail_reason   VARCHAR(255)          COMMENT '失败原因',
  retry_count   INT          NOT NULL DEFAULT 0 COMMENT '已人工重试次数',
  last_retry_at DATETIME              COMMENT '最后一次重试时间',
  operator      VARCHAR(32)           COMMENT '最后一次操作人（人工重试时记录）',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_api_time (api_time),
  KEY idx_api_status (status),
  KEY idx_api_biz (biz_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='接口交互记录：与上游的每次请求/响应留痕，失败可重试';

-- 存量「回报失败」的任务补一条失败记录，便于在页面上直接看到并重试
INSERT INTO t_api_log (api_time, direction, api_type, biz_no, endpoint, request_body, response_body,
                       status, fail_reason, operator)
SELECT CONCAT(IFNULL(t.updated_at, t.created_at)), '上报', '任务回报', t.task_no,
       'POST {WMS}/api/task/status',
       CONCAT('{"taskNo":"', t.task_no, '","status":"', IFNULL(t.task_status, ''), '"}'),
       '{"code":500,"message":"上游服务无响应"}',
       '失败', '上游接口超时（演示数据）', 'system'
FROM t_task t
WHERE t.report_status = '回报失败'
  AND NOT EXISTS (SELECT 1 FROM (SELECT biz_no, api_type FROM t_api_log) x
                  WHERE x.biz_no = t.task_no AND x.api_type = '任务回报');
