-- =============================================================
-- 仓库管理本轮所需的建表与种子数据（可在已有 wcs 库上直接执行）
-- 若已跑过 06_DDL-V1.0-WorkBuddy.sql，本文件只需执行最后的种子部分
-- =============================================================
CREATE TABLE IF NOT EXISTS t_warehouse (
  code            VARCHAR(16)  NOT NULL COMMENT '仓库编码 WH-01',
  name            VARCHAR(64)  NOT NULL COMMENT '仓库名称',
  org             VARCHAR(32)  NOT NULL COMMENT '所属组织',
  city            VARCHAR(64)           COMMENT '所在城市',
  address         VARCHAR(128)          COMMENT '详细地址',
  warehouse_type  VARCHAR(32)  NOT NULL COMMENT '立体库+拣选区/多层货架库/缓存区+备件区',
  remark          VARCHAR(255)          COMMENT '备注',
  status          VARCHAR(8)   NOT NULL DEFAULT '启用' COMMENT '启用/停用',
  operator        VARCHAR(32)           COMMENT '最后操作人',
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (code),
  KEY idx_wh_name (name),
  KEY idx_wh_status (status),
  KEY idx_wh_type (warehouse_type)
) COMMENT='仓库';

CREATE TABLE IF NOT EXISTS t_zone (
  code            VARCHAR(16)  NOT NULL,
  name            VARCHAR(64)  NOT NULL,
  warehouse_code  VARCHAR(16)  NOT NULL,
  zone_type       VARCHAR(16)  NOT NULL,
  status          VARCHAR(8)   NOT NULL DEFAULT '启用',
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (code),
  KEY idx_zone_wh (warehouse_code)
) COMMENT='库区（仓库管理页停用前置校验依赖）';

INSERT IGNORE INTO t_warehouse (code, name, org, city, address, warehouse_type, status, operator) VALUES
('WH-01', '平顶山主仓', '仓储部', '河南 · 平顶山', '示范区沙河一路 16 号', '立体库 + 拣选区', '启用', '陈钱宽'),
('WH-02', '二号成品仓', '生产部', '河南 · 平顶山', '示范区沙河一路 16 号 2F', '多层货架库', '启用', '孙鹏'),
('WH-03', '备件缓存仓', '计划部', '河南 · 平顶山', '示范区兴业路 8 号', '缓存区 + 备件区', '启用', '李敏');

INSERT IGNORE INTO t_zone (code, name, warehouse_code, zone_type, status) VALUES
('ZONE-A01', 'A 区 · 拣选作业区', 'WH-01', '拣选区', '启用'),
('ZONE-B01', 'B 区 · 补货作业区', 'WH-01', '补货区', '启用'),
('ZONE-CG01', '充电与缓存区', 'WH-01', '充电区', '启用'),
('ZONE-C01', 'C 区 · 高位货架区', 'WH-03', '存储区', '启用'),
('ZONE-D01', '2F 高位货架区', 'WH-02', '存储区', '启用'),
('ZONE-2F01', '2F 成品暂存区', 'WH-02', '暂存区', '启用'),
('ZONE-BF01', '备件缓存区', 'WH-03', '缓存区', '启用'),
('ZONE-RJ01', '返修待检区', 'WH-03', '待检区', '停用');

-- =============================================================
-- 已有库升级（MySQL 8 不支持 ADD COLUMN IF NOT EXISTS，先确认列是否已存在再执行）
-- ALTER TABLE t_warehouse ADD COLUMN remark VARCHAR(255) NULL COMMENT '备注' AFTER warehouse_type;
-- ALTER TABLE t_warehouse ADD KEY idx_wh_name (name),
--                          ADD KEY idx_wh_status (status),
--                          ADD KEY idx_wh_type (warehouse_type);
-- =============================================================
