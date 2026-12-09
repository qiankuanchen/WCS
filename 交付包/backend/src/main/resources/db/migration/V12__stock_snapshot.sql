-- =====================================================================
-- V12：库存快照记录
-- 背景：库存管理支持每天定时生成一次库存快照，保留 xlsx 文件；
--       记录归到「日志管理」下，作为【库存快照记录】独立菜单。
-- =====================================================================

CREATE TABLE IF NOT EXISTS t_stock_snapshot (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  snapshot_date VARCHAR(16)  NOT NULL COMMENT '快照日期 yyyy-MM-dd',
  generated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '生成时间',
  row_count     INT          NOT NULL DEFAULT 0 COMMENT '记录条数',
  file_name     VARCHAR(128) NOT NULL COMMENT '文件名',
  file_size     BIGINT       NOT NULL DEFAULT 0 COMMENT '文件大小（字节）',
  file_content  LONGBLOB              COMMENT 'xlsx 文件内容',
  trigger_type  VARCHAR(16)  NOT NULL DEFAULT '定时' COMMENT '定时 / 手动',
  operator      VARCHAR(32),
  PRIMARY KEY (id),
  UNIQUE KEY uk_snapshot_date (snapshot_date),
  KEY idx_snapshot_at (generated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='库存快照记录：每天一份 xlsx';

-- 快照定时配置挂在系统参数表（沿用 key-value，无需另建表）
INSERT IGNORE INTO t_dispatch_policy (wh_code, item_key, item_value, updated_by) VALUES
('WH-01', 'stock_snapshot_enabled', 'false', 'system'),
('WH-01', 'stock_snapshot_time', '02:00', 'system'),
('WH-01', 'stock_snapshot_keep_days', '30', 'system');
