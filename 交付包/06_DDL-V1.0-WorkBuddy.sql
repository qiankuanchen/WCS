-- =============================================================
-- WCS 主数据与绑定 · DDL V1.0
-- MySQL 8.0 / InnoDB / utf8mb4
-- 范围：仓库、库区、货架、库位、地图版本、点位、线边、桩类型、充电桩、机器人
-- 约定：code 为业务主键（可读），id 为自增主键；软删用 status，不做物理删除
-- =============================================================

CREATE DATABASE IF NOT EXISTS wcs DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE wcs;

-- ---------------- 仓库 ----------------
CREATE TABLE t_warehouse (
  code            VARCHAR(16)  NOT NULL COMMENT '仓库编码 WH-01',
  name            VARCHAR(64)  NOT NULL COMMENT '仓库名称',
  org             VARCHAR(32)           COMMENT '所属组织（已停用录入，保留历史值）',
  city            VARCHAR(64)           COMMENT '所在城市',
  address         VARCHAR(128)          COMMENT '详细地址',
  warehouse_type  VARCHAR(32)           COMMENT '立体库+拣选区/多层货架库/缓存区+备件区/地堆；仅数据记录，可空',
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

-- ---------------- 库区 ----------------
CREATE TABLE t_zone (
  code            VARCHAR(16)  NOT NULL COMMENT '库区编码 ZONE-A01',
  name            VARCHAR(64)  NOT NULL,
  warehouse_code  VARCHAR(16)  NOT NULL,
  zone_type       VARCHAR(16)  NOT NULL COMMENT '拣选区/补货区/存储区/暂存区/充电区/缓存区/待检区',
  status          VARCHAR(8)   NOT NULL DEFAULT '启用',
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (code),
  KEY idx_zone_wh (warehouse_code),
  CONSTRAINT fk_zone_wh FOREIGN KEY (warehouse_code) REFERENCES t_warehouse (code)
) COMMENT='库区';

-- ---------------- 货架 ----------------
CREATE TABLE t_shelf (
  code            VARCHAR(16)  NOT NULL COMMENT '货架编码 SH-A01 / MH-C01',
  name            VARCHAR(64)  NOT NULL,
  model_code      VARCHAR(16)  NOT NULL COMMENT '货架类型（P23）',
  warehouse_code  VARCHAR(16)  NOT NULL,
  zone_code       VARCHAR(16)           COMMENT '所属库区，可空（货架只挂仓库）',
  layers          INT          NOT NULL,
  columns_        INT          NOT NULL COMMENT '列数（避开保留字 columns）',
  first_layer_height_mm INT    NOT NULL DEFAULT 0 COMMENT '第一层距地高度(mm)，来自货架型号',
  layer_height_mm INT          NOT NULL COMMENT '每层作业高度',
  loc_layer_digits TINYINT     NOT NULL DEFAULT 2 COMMENT '库位编码层号位数（1~3）',
  loc_col_digits   TINYINT     NOT NULL DEFAULT 2 COMMENT '库位编码列号位数（1~3）',
  status          VARCHAR(8)   NOT NULL DEFAULT '启用',
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (code),
  KEY idx_shelf_zone (zone_code),
  CONSTRAINT fk_shelf_zone FOREIGN KEY (zone_code) REFERENCES t_zone (code)
) COMMENT='货架';

-- ---------------- 地图版本 ----------------
CREATE TABLE t_map_version (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  warehouse_code  VARCHAR(16)  NOT NULL,
  file_name       VARCHAR(128) NOT NULL,
  version_no      VARCHAR(32)  NOT NULL COMMENT 'MAP-V12',
  floor           VARCHAR(32)  NOT NULL COMMENT '1F 全场',
  scan_device     VARCHAR(64),
  point_count     INT          NOT NULL DEFAULT 0,
  line_count      INT          NOT NULL DEFAULT 0,
  file_size       VARCHAR(16),
  scanned_at      DATETIME,
  status          VARCHAR(8)   NOT NULL COMMENT '生效/失效',
  px_per_meter    DECIMAL(6,2) NOT NULL DEFAULT 20.00 COMMENT '地图比例：1 米 = 多少画布像素（线边长度换算用）',
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ver (warehouse_code, version_no),
  KEY idx_ver_status (warehouse_code, status)
) COMMENT='地图版本；同仓库同一时刻至多 1 条生效（应用层保证 + 唯一索引兜底）';

-- ---------------- 地图点位 ----------------
CREATE TABLE t_map_point (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  map_version_id  BIGINT       NOT NULL,
  code            VARCHAR(16)  NOT NULL COMMENT '6 位字母数字随机码',
  name            VARCHAR(64)  NOT NULL,
  point_type      VARCHAR(16)  NOT NULL COMMENT '路径点/库位点/充电桩/等待点/交接点/工作站/电梯口/禁行点',
  x               INT          NOT NULL,
  y               INT          NOT NULL COMMENT '内部坐标系 y 向下，展示 Y=700-y',
  zone            VARCHAR(32),
  state           VARCHAR(8)   NOT NULL DEFAULT '空闲' COMMENT '空闲/占用/锁定',
  disabled        BIT(1)       NOT NULL DEFAULT b'0' COMMENT '检修禁用',
  offline         BIT(1)       NOT NULL DEFAULT b'0' COMMENT '仅充电桩：人工下线',
  fault           BIT(1)       NOT NULL DEFAULT b'0' COMMENT '仅充电桩：人工标记故障',
  attrs_json      JSON                  COMMENT '类型属性：路径点{stop,slots,pass} 等',
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_pt (map_version_id, code),
  KEY idx_pt_type (map_version_id, point_type),
  KEY idx_pt_name (map_version_id, name),
  CONSTRAINT fk_pt_ver FOREIGN KEY (map_version_id) REFERENCES t_map_version (id)
) COMMENT='地图点位';

-- ---------------- 线边 ----------------
CREATE TABLE t_map_line (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  map_version_id  BIGINT       NOT NULL,
  line_code       VARCHAR(16)  NOT NULL,
  from_point      VARCHAR(16),
  to_point        VARCHAR(16),
  forward_on      BIT(1)       NOT NULL DEFAULT b'1' COMMENT '顺向通行',
  backward_on     BIT(1)       NOT NULL DEFAULT b'1' COMMENT '反向通行',
  allow_models    VARCHAR(255)          COMMENT '正向（起点→终点）允许行驶机型，逗号分隔，空=全部',
  heading         VARCHAR(8)   NOT NULL DEFAULT '自动' COMMENT '正向车头朝向（自动/上/下/左/右），路径规划按此约束本体朝向',
  heading_back    VARCHAR(8)   NOT NULL DEFAULT '自动' COMMENT '反向车头朝向（仅双向时生效）',
  allow_models_back VARCHAR(255)        COMMENT '反向（终点→起点）允许行驶机型，空=全部',
  PRIMARY KEY (id),
  UNIQUE KEY uk_ln (map_version_id, line_code),
  KEY idx_ln_pt (map_version_id, from_point, to_point),
  CONSTRAINT fk_ln_ver FOREIGN KEY (map_version_id) REFERENCES t_map_version (id)
) COMMENT='线边：有向边；双向线边的正/反向可分别配置车头朝向与允许机型';

-- ---------------- 地图区域（P14 中控地图） ----------------
CREATE TABLE t_map_zone (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  map_version_id  BIGINT       NOT NULL,
  code            VARCHAR(16)  NOT NULL COMMENT 'WK-001 / HO-001 / CG-001 / BF-001 / HOMER-01',
  name            VARCHAR(64)  NOT NULL COMMENT '工作站区 / 交接区 / 充电区 / 缓存区 / 归巢区',
  zone_type       VARCHAR(16)  NOT NULL COMMENT '作业区/交接区/充电区/缓存区/归巢区',
  x               INT          NOT NULL,
  y               INT          NOT NULL,
  w               INT          NOT NULL,
  h               INT          NOT NULL,
  fixed_zone      BIT(1)       NOT NULL DEFAULT b'0' COMMENT '归巢区 / 停放区：可显隐但不可删除',
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_zone (map_version_id, code),
  CONSTRAINT fk_mz_ver FOREIGN KEY (map_version_id) REFERENCES t_map_version (id)
) COMMENT='地图区域：拖框新建，编码由系统按类型缩写生成';

-- ---------------- 货架类型 / 充电桩类型 ----------------
CREATE TABLE t_shelf_model (
  code            VARCHAR(16)  NOT NULL,
  name            VARCHAR(64)  NOT NULL,
  model_style     VARCHAR(32)           COMMENT '模型样式',
  layers          INT          NOT NULL,
  columns_        INT          NOT NULL,
  first_layer_height_mm INT    NOT NULL DEFAULT 0 COMMENT '第一层距地高度(mm)，第 N 层 = 首层高度 + (N-1)×每层高度',
  layer_height_mm INT          NOT NULL COMMENT '每层实际高度(mm)',
  layer_usable_height_mm INT   NOT NULL DEFAULT 0 COMMENT '每层可用高度(mm)，0 表示未独立配置',
  load_kg         INT          NOT NULL,
  status          VARCHAR(8)   NOT NULL DEFAULT '启用',
  operator        VARCHAR(32)           COMMENT '最后操作人',
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (code)
) COMMENT='货架类型';

CREATE TABLE t_pile_type (
  code             VARCHAR(16)  NOT NULL COMMENT 'CHG-MODEL-A1',
  name             VARCHAR(64)  NOT NULL,
  charge_mode      VARCHAR(16)  NOT NULL COMMENT '物理接触/自动对接/换电',
  rated_power_kw   DECIMAL(6,2) NOT NULL,
  output_voltage_v DECIMAL(6,2) NOT NULL,
  output_current_a DECIMAL(6,2) NOT NULL,
  slots            INT          NOT NULL,
  fit_models       VARCHAR(255),
  status           VARCHAR(8)   NOT NULL DEFAULT '启用',
  operator         VARCHAR(32)           COMMENT '最后操作人',
  created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (code)
) COMMENT='充电桩类型';

-- ---------------- 库位（第一轮核心） ----------------
CREATE TABLE t_location (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  code            VARCHAR(32)  NOT NULL COMMENT '系统生成，不可改',
  loc_type        VARCHAR(8)   NOT NULL COMMENT '货架库位/地堆库位',
  shelf_code      VARCHAR(16)           COMMENT '地堆库位为空',
  layer           INT                   COMMENT '地堆库位为空',
  col             INT                   COMMENT '地堆库位为空',
  face            VARCHAR(8)            COMMENT '左面/右面/双面',
  aisle           VARCHAR(16)           COMMENT '所属巷道',
  warehouse_code  VARCHAR(16)  NOT NULL COMMENT '所属仓库（冗余，随 zone_code 推导，便于按仓筛选）',
  zone_code       VARCHAR(16)           COMMENT '所属库区，可空（随货架，无库区时为空）',
  height_mm       INT          NOT NULL DEFAULT 0,
  point_code      VARCHAR(16)           COMMENT '作业点绑定（可空）',
  point_bind_at   DATETIME,
  point_bind_by   VARCHAR(32),
  bind_invalid    BIT(1)       NOT NULL DEFAULT b'0' COMMENT '换版本后绑定失效标记',
  status          VARCHAR(8)   NOT NULL DEFAULT '启用',
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  version         INT          NOT NULL DEFAULT 0 COMMENT '乐观锁',
  PRIMARY KEY (id),
  UNIQUE KEY uk_loc_code (code),
  KEY idx_loc_wh (warehouse_code),
  KEY idx_loc_zone (zone_code),
  KEY idx_loc_shelf (shelf_code, layer, col),
  KEY idx_loc_point (point_code),
  CONSTRAINT fk_loc_wh FOREIGN KEY (warehouse_code) REFERENCES t_warehouse (code),
  CONSTRAINT fk_loc_zone FOREIGN KEY (zone_code) REFERENCES t_zone (code),
  CONSTRAINT fk_loc_shelf FOREIGN KEY (shelf_code) REFERENCES t_shelf (code),
  CONSTRAINT ck_loc_type CHECK (
    (loc_type = '货架库位' AND shelf_code IS NOT NULL AND layer IS NOT NULL AND col IS NOT NULL)
    OR
    (loc_type = '地堆库位' AND shelf_code IS NULL AND layer IS NULL AND col IS NULL AND height_mm = 0)
  )
) COMMENT='库位台账：不含绑定关系列，绑定通过 point_code 承载';

-- ---------------- 充电桩 / 机器人 ----------------
CREATE TABLE t_pile (
  code            VARCHAR(16)  NOT NULL,
  name            VARCHAR(64)  NOT NULL,
  type_code       VARCHAR(16)  NOT NULL,
  point_code      VARCHAR(16),
  status          VARCHAR(8)   NOT NULL DEFAULT '空闲' COMMENT '空闲/充电中/故障/离线/停用',
  voltage         DECIMAL(6,2),
  current_a       DECIMAL(6,2),
  power_kw        DECIMAL(6,2),
  charging_robot  VARCHAR(16),
  robot_battery   TINYINT,
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (code),
  KEY idx_pile_pt (point_code),
  CONSTRAINT fk_pile_type FOREIGN KEY (type_code) REFERENCES t_pile_type (code)
) COMMENT='充电桩：多数无网络通讯，故障由人工标记';

CREATE TABLE t_robot (
  code            VARCHAR(16)  NOT NULL,
  name            VARCHAR(64)  NOT NULL,
  model_code      VARCHAR(16)  NOT NULL,
  warehouse_code  VARCHAR(16)  NOT NULL COMMENT '所属仓库 → t_warehouse.code',
  slots           INT          NOT NULL,
  serial_no       VARCHAR(64)  NOT NULL,
  ip_address      VARCHAR(45)           COMMENT '设备 IP（非必填，IPv4/IPv6）',
  dispatch_priority INT        NOT NULL DEFAULT 50 COMMENT '派单优先级（数值越小越优先）',
  run_state       VARCHAR(8)   NOT NULL DEFAULT '空闲',
  job_state       VARCHAR(16),
  current_task    VARCHAR(16),
  battery         TINYINT      NOT NULL DEFAULT 100,
  online          BIT(1)       NOT NULL DEFAULT b'1',
  map_x           INT                   COMMENT '中控地图坐标 X（像素，画布 1100×780）',
  map_y           INT                   COMMENT '中控地图坐标 Y（像素，y 向下）',
  heading         INT          NOT NULL DEFAULT 0 COMMENT '车头方向（度，0=东，顺时针）',
  current_point   VARCHAR(16)           COMMENT '当前点位 → t_map_point.code',
  parking_point   VARCHAR(16)           COMMENT '停放点位 → t_map_point.code',
  remark          VARCHAR(255),
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (code),
  UNIQUE KEY uk_robot_sn (serial_no),
  KEY idx_robot_wh (warehouse_code),
  CONSTRAINT fk_robot_wh FOREIGN KEY (warehouse_code) REFERENCES t_warehouse (code)
) COMMENT='机器人台账';

-- ---------------- 绑定变更日志（审计） ----------------
CREATE TABLE t_loc_point_bind_log (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  loc_code        VARCHAR(32)  NOT NULL,
  old_point_code  VARCHAR(16),
  new_point_code  VARCHAR(16),
  source          VARCHAR(16)  NOT NULL COMMENT '单个/批量/换版本校验/解绑',
  operator        VARCHAR(32)  NOT NULL,
  operated_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  trace_id        VARCHAR(64),
  PRIMARY KEY (id),
  KEY idx_bindlog_loc (loc_code, operated_at)
) COMMENT='作业点绑定变更日志';

-- ---------------- 权限（按钮级） ----------------
CREATE TABLE t_permission (
  code            VARCHAR(32)  NOT NULL COMMENT 'location:bind / pile:state',
  name            VARCHAR(64)  NOT NULL,
  module          VARCHAR(32)  NOT NULL,
  PRIMARY KEY (code)
) COMMENT='按钮级权限点';

-- =============================================================
-- 种子数据（来自原型 prototype_data.py，可直接导入）
-- =============================================================
INSERT INTO t_warehouse (code, name, org, city, address, warehouse_type) VALUES
('WH-01', '平顶山主仓', '仓储部', '河南 · 平顶山', '示范区沙河一路 16 号', '立体库 + 拣选区'),
('WH-02', '二号成品仓', '生产部', '河南 · 平顶山', '示范区沙河一路 16 号 2F', '多层货架库'),
('WH-03', '备件缓存仓', '计划部', '河南 · 平顶山', '示范区兴业路 8 号', '缓存区 + 备件区');

INSERT INTO t_zone (code, name, warehouse_code, zone_type) VALUES
('ZONE-A01', 'A 区 · 拣选作业区', 'WH-01', '拣选区'),
('ZONE-B01', 'B 区 · 补货作业区', 'WH-01', '补货区'),
('ZONE-CG01', '充电与缓存区', 'WH-01', '充电区'),
('ZONE-C01', 'C 区 · 高位货架区', 'WH-03', '存储区'),
('ZONE-D01', '2F 高位货架区', 'WH-02', '存储区'),
('ZONE-2F01', '2F 成品暂存区', 'WH-02', '暂存区'),
('ZONE-BF01', '备件缓存区', 'WH-03', '缓存区'),
('ZONE-RJ01', '返修待检区', 'WH-03', '待检区');

INSERT INTO t_shelf_model (code, name, layers, columns_, layer_height_mm, load_kg, operator) VALUES
('SH-A', '标准拣选货架', 5, 12, 1200, 500, '陈钱宽'),
('SH-B', '补货货架', 4, 10, 1100, 800, '张伟'),
('MH-C', '高位货架', 1, 8, 1350, 1000, '陈钱宽'),
('MH-D', '2F 高位货架', 1, 8, 0, 1000, '刘强');

INSERT INTO t_shelf (code, name, model_code, warehouse_code, zone_code, layers, columns_, layer_height_mm) VALUES
('SH-A01', 'A01 拣选货架', 'SH-A', 'WH-01', 'ZONE-A01', 5, 12, 1200),
('SH-A02', 'A02 拣选货架', 'SH-A', 'WH-01', 'ZONE-A01', 5, 12, 1200),
('SH-B01', 'B01 补货货架', 'SH-B', 'WH-01', 'ZONE-B01', 4, 10, 1100),
('SH-B02', 'B02 补货货架', 'SH-B', 'WH-01', 'ZONE-B01', 4, 10, 1100),
('MH-C01', 'C01 高位货架', 'MH-C', 'WH-03', 'ZONE-C01', 1, 8, 1350),
('MH-D01', 'D01 2F 高位货架', 'MH-D', 'WH-02', 'ZONE-D01', 1, 8, 0);

INSERT INTO t_pile_type (code, name, charge_mode, rated_power_kw, output_voltage_v, output_current_a, slots, fit_models, operator) VALUES
('CHG-MODEL-A1', '标准物理接触桩', '物理接触', 3.00, 48.0, 60.0, 1, 'RK-500 / RK-800', '刘强'),
('CHG-MODEL-B2', '大功率物理接触桩', '物理接触', 5.00, 48.0, 100.0, 1, 'RK-800 / RK-1200', '刘强'),
('CHG-MODEL-C3', '换电站', '换电', 0.00, 0.00, 0.00, 6, 'RK-1200', '刘强');

-- ---------------- 载具类型（P17）----------------
CREATE TABLE t_carrier_type (
  code              VARCHAR(16)  NOT NULL COMMENT '类型编码 CT-xxx',
  name              VARCHAR(64)  NOT NULL COMMENT '类型名称',
  size_mm           VARCHAR(40)           COMMENT '外形尺寸 长×宽×高',
  self_weight_kg    DECIMAL(10,2)         COMMENT '自重 kg',
  rated_load_kg     DECIMAL(10,2)         COMMENT '额定载重 kg',
  fit_location_slots INT                  COMMENT '适配库位数',
  box_specs         VARCHAR(128)          COMMENT '适用箱规，斜杠分隔',
  status            VARCHAR(8)   NOT NULL DEFAULT '启用' COMMENT '启用/停用',
  remark            VARCHAR(255)          COMMENT '备注',
  operator          VARCHAR(32)           COMMENT '最后操作人',
  created_at        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (code),
  KEY idx_ct_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='载具类型';

-- ---------------- 载具（P07）----------------
CREATE TABLE t_carrier (
  code          VARCHAR(32)  NOT NULL COMMENT '载具编号 CR-0001',
  name          VARCHAR(64)  NOT NULL COMMENT '载具名称',
  type_code     VARCHAR(16)  NOT NULL COMMENT '载具类型 → t_carrier_type.code',
  size_mm       VARCHAR(40)           COMMENT '外形尺寸',
  rated_load_kg DECIMAL(10,2)         COMMENT '额定载重 kg',
  zone_code     VARCHAR(16)           COMMENT '所属区域 → t_zone.code',
  location_code VARCHAR(32)           COMMENT '当前库位 → t_location.code',
  use_status    VARCHAR(8)   NOT NULL DEFAULT '空闲' COMMENT '在库/在车/在途/空闲/停用',
  enabled       VARCHAR(8)   NOT NULL DEFAULT '启用' COMMENT '启用/停用（运行期开关）',
  box_spec      VARCHAR(64)           COMMENT '适用箱规',
  remark        VARCHAR(255)          COMMENT '备注',
  operator      VARCHAR(32)           COMMENT '最后操作人',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (code),
  KEY idx_c_type (type_code),
  KEY idx_c_zone (zone_code),
  KEY idx_c_loc (location_code),
  KEY idx_c_status (use_status, enabled),
  CONSTRAINT fk_carrier_type FOREIGN KEY (type_code) REFERENCES t_carrier_type (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='载具台账';

-- ---------------- 库存（P08）----------------
CREATE TABLE t_stock (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  location_code VARCHAR(32)  NOT NULL COMMENT '库位编码 → t_location.code',
  warehouse_code VARCHAR(16)          COMMENT '仓库（冗余，便于按仓统计）',
  zone_code     VARCHAR(16)           COMMENT '库区（冗余）',
  carrier_code  VARCHAR(32)           COMMENT '载具编号 → t_carrier.code',
  carrier_type  VARCHAR(16)           COMMENT '载具类型（冗余自载具）',
  material_code VARCHAR(40)           COMMENT '物料编码',
  box_count     INT          NOT NULL DEFAULT 0 COMMENT '箱数',
  in_time       DATETIME              COMMENT '入库时间',
  stock_status  VARCHAR(8)   NOT NULL DEFAULT '占用' COMMENT '空闲/占用/锁定',
  source        VARCHAR(64)           COMMENT '入库来源',
  last_change   DATETIME              COMMENT '最后变动',
  PRIMARY KEY (id),
  UNIQUE KEY uk_stock_loc (location_code),
  KEY idx_s_status (stock_status),
  KEY idx_s_carrier (carrier_code),
  KEY idx_s_material (material_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='库位库存';

-- ---------------- 机器人型号 / 目标对象（原型 P12 / P27） ----------------
CREATE TABLE t_robot_model (
  code             VARCHAR(24)  NOT NULL COMMENT '型号编码 R-MODEL-X1',
  name             VARCHAR(64)  NOT NULL,
  wheel_type       VARCHAR(16)           COMMENT '两轮差速/四轮差速/麦克纳姆轮',
  size_mm          VARCHAR(32)           COMMENT '外形尺寸 长×宽×高',
  chassis_rotate_mm INT                 COMMENT '底盘旋转范围（直径 mm）',
  top_idle_mm      VARCHAR(24)           COMMENT '上装空闲范围，如 R≤680',
  top_work_mm      VARCHAR(24)           COMMENT '上装作业范围，如 R≤1850',
  rated_load_kg    DECIMAL(8,2) NOT NULL COMMENT '额定载重',
  cargo_scope      VARCHAR(16)  NOT NULL DEFAULT '整箱,整托' COMMENT '可承接承载单位：整箱/整托/整箱,整托（K200 只整箱，K1000 只整托）',
  speed_mps        DECIMAL(5,2)          COMMENT '运行速度 m/s',
  battery_ah       INT                   COMMENT '电池容量 Ah',
  charge_mode      VARCHAR(24)           COMMENT '自动对接接触式/自动对接无线/手动插枪/换电',
  charge_position  VARCHAR(16)           COMMENT '侧充/尾充/不适用',
  fit_pile_model   VARCHAR(32)           COMMENT '匹配充电桩型号 → t_pile_type.code',
  auto_dispatch    VARCHAR(8)   NOT NULL DEFAULT '是' COMMENT '自动接单 是/否',
  status           VARCHAR(8)   NOT NULL DEFAULT '启用',
  remark           VARCHAR(255),
  operator         VARCHAR(32),
  created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='机器人型号';

CREATE TABLE t_robot_target (
  id                BIGINT      NOT NULL AUTO_INCREMENT,
  model_code        VARCHAR(24) NOT NULL COMMENT '→ t_robot_model.code',
  carrier_type_code VARCHAR(16) NOT NULL COMMENT '→ t_carrier_type.code',
  status            VARCHAR(8)  NOT NULL DEFAULT '启用',
  remark            VARCHAR(255),
  operator          VARCHAR(32),
  created_at        DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at        DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_target_model_type (model_code, carrier_type_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='机器人目标对象配置：型号 × 载具类型';

-- ---------------- 用户 / 角色（原型 P18 / P19） ----------------
CREATE TABLE t_role (
  code         VARCHAR(24)  NOT NULL COMMENT 'ROLE-ADMIN',
  name         VARCHAR(32)  NOT NULL,
  data_scope   VARCHAR(16)  NOT NULL DEFAULT '本仓' COMMENT '全部数据/本仓',
  menu_count   INT          NOT NULL DEFAULT 0 COMMENT '可访问菜单数',
  button_count INT          NOT NULL DEFAULT 0 COMMENT '可操作按钮数',
  status       VARCHAR(8)   NOT NULL DEFAULT '启用',
  remark       VARCHAR(255),
  operator     VARCHAR(32),
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色';

CREATE TABLE t_user (
  account            VARCHAR(32)  NOT NULL COMMENT '登录账号',
  name               VARCHAR(32)  NOT NULL,
  role_code          VARCHAR(24)  NOT NULL COMMENT '→ t_role.code',
  dept               VARCHAR(32)           COMMENT '所属部门（仓储行业枚举，见前端 USER_DEPTS）',
  visible_warehouses VARCHAR(128)          COMMENT '可见仓库，斜杠分隔；全部仓库 表示不限。数据范围只按可见仓库区分',
  phone              VARCHAR(20),
  expire_at          DATE                  COMMENT '账号有效期',
  pwd_hash           CHAR(64)              COMMENT '口令摘要（SHA-256，仅演示用途）',
  pwd_updated_at     DATETIME              COMMENT '口令最后修改时间',
  last_login         DATETIME,
  login_count        INT          NOT NULL DEFAULT 0,
  status             VARCHAR(8)   NOT NULL DEFAULT '启用' COMMENT '启用/停用/锁定',
  remark             VARCHAR(255),
  operator           VARCHAR(32),
  created_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (account),
  KEY idx_u_role (role_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户';

-- ---------------- 任务池 / 导入批次 / 机器人任务 / 作业日志 / 自身库位（原型 P01 / P02 / P15 / P03 / P05） ----------------
CREATE TABLE t_task (
  task_no          VARCHAR(24)  NOT NULL COMMENT 'WCS 订单号 WCS-0028',
  external_no      VARCHAR(32)           COMMENT '外部订单号 WO-20261124-0028',
  source           VARCHAR(24)  NOT NULL DEFAULT '上游系统 · WMS' COMMENT '上游系统 · WMS / 人工建单 / Excel 导入',
  task_type        VARCHAR(16)  NOT NULL COMMENT '拣货出库 / 补货入库 / 移库 / 盘点',
  location_code    VARCHAR(32)           COMMENT '作业点位 → t_location.code',
  target_location_code VARCHAR(32)       COMMENT '目标库位（放货点）',
  cargo_type       VARCHAR(8)   NOT NULL DEFAULT '整箱' COMMENT '承载单位：整箱 / 整托，决定可派机型',
  box_count        INT          NOT NULL DEFAULT 1 COMMENT '件数明细：一件 = 1 箱或 1 托',
  priority         VARCHAR(8)   NOT NULL DEFAULT '普通' COMMENT '紧急 / 普通，默认普通',
  deadline_time    DATETIME              COMMENT '截止时间 deadline：上游下发 / 导入带值才有，可空',
  access_time      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '接入时间',
  report_status    VARCHAR(16)  NOT NULL DEFAULT '未回报' COMMENT '已回报 / 未回报 / 回报失败',
  robot_task_count INT          NOT NULL DEFAULT 0 COMMENT '已生成的机器人任务数',
  task_status      VARCHAR(16)  NOT NULL DEFAULT '待执行' COMMENT '待执行 / 执行中 / 已完成 / 已取消',
  remark           VARCHAR(255),
  operator         VARCHAR(32),
  created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (task_no),
  KEY idx_task_status (task_status),
  KEY idx_task_access (access_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='任务池：WCS 订单';

CREATE TABLE t_import_batch (
  batch_no    VARCHAR(24) NOT NULL COMMENT 'IMP-20261124-07',
  mode        VARCHAR(16) NOT NULL DEFAULT '订单生成' COMMENT '订单生成 / Excel 导入',
  range_text  VARCHAR(128)         COMMENT '源文件 / 订单范围',
  row_count   INT         NOT NULL DEFAULT 0 COMMENT '提交行数',
  ok_count    INT         NOT NULL DEFAULT 0,
  fail_count  INT         NOT NULL DEFAULT 0,
  dup_count   INT         NOT NULL DEFAULT 0 COMMENT '重复拦截',
  created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  operator    VARCHAR(32),
  status      VARCHAR(16) NOT NULL DEFAULT '已完成' COMMENT '已完成 / 部分失败 / 失败',
  remark      VARCHAR(255),
  PRIMARY KEY (batch_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='手动建单 / 导入批次';

CREATE TABLE t_robot_task (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  task_no     VARCHAR(24) NOT NULL COMMENT '机器人任务号 RTK-0099',
  seq         INT         NOT NULL DEFAULT 1 COMMENT '同一任务号下的子任务序号',
  wcs_no      VARCHAR(24)          COMMENT '→ t_task.task_no',
  robot_code  VARCHAR(24) NOT NULL COMMENT '→ t_robot.code',
  task_type   VARCHAR(16) NOT NULL COMMENT '移动 / 拣货出库 / 补货入库',
  from_point  VARCHAR(64)          COMMENT '起点（点位码 · 名称）',
  to_point    VARCHAR(64)          COMMENT '终点（点位码 · 名称）',
  status      VARCHAR(16) NOT NULL DEFAULT '执行中' COMMENT '执行中 / 已挂起 / 已完成 / 人工完成 / 已取消 / 异常',
  dispatch_at DATETIME,
  finish_at   DATETIME,
  path_nodes  VARCHAR(255)         COMMENT '路径节点数 / 摘要',
  remark      VARCHAR(255),
  operator    VARCHAR(32),
  created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_rt_task (task_no),
  KEY idx_rt_robot (robot_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='机器人任务：机器人侧执行记录';

CREATE TABLE t_robot_subtask (
  id             BIGINT      NOT NULL AUTO_INCREMENT,
  subtask_no     VARCHAR(32) NOT NULL COMMENT '子任务号 RST-00009-02（主任务id + 序号）',
  robot_task_id  BIGINT      NOT NULL COMMENT '→ t_robot_task.id（主键关联，重派换号不失联）',
  wcs_no         VARCHAR(24)          COMMENT '→ t_task.task_no，冗余便于按订单追溯',
  robot_code     VARCHAR(24) NOT NULL COMMENT '→ t_robot.code',
  seq            INT         NOT NULL DEFAULT 1 COMMENT '主任务内执行顺序，从 1 开始',
  subtask_type   VARCHAR(16) NOT NULL COMMENT '移动 / 取货 / 放货 / 盘点 / 充电 / 等待',
  from_point     VARCHAR(64)          COMMENT '本段起点',
  to_point       VARCHAR(64)          COMMENT '本段终点 / 作业点位',
  payload        VARCHAR(255)         COMMENT '动作参数：库位、货架、箱数、目标电量等',
  status         VARCHAR(16) NOT NULL DEFAULT '待执行' COMMENT '待执行 / 执行中 / 已完成 / 已跳过 / 已取消 / 异常',
  start_at       DATETIME             COMMENT '实际开始时间',
  end_at         DATETIME             COMMENT '实际结束时间',
  cost_ms        INT                  COMMENT '耗时（毫秒）',
  path_nodes     VARCHAR(255)         COMMENT '路径节点数 / 摘要（移动类）',
  fail_reason    VARCHAR(255)         COMMENT '失败 / 跳过原因',
  remark         VARCHAR(255),
  operator       VARCHAR(32),
  created_at     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_subtask_no (subtask_no),
  UNIQUE KEY uk_subtask_seq (robot_task_id, seq),
  KEY idx_sub_wcs (wcs_no),
  KEY idx_sub_robot (robot_code),
  KEY idx_sub_type (subtask_type),
  KEY idx_sub_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='机器人子任务：主任务下的分步执行明细，界面不展示';

CREATE TABLE t_job_log (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  log_time    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  device_code VARCHAR(24)          COMMENT '机器人编码 → t_robot.code，人工操作为空',
  task_no     VARCHAR(24)          COMMENT 'WCS 订单号，如 WCS-0043',
  robot_task_no VARCHAR(24)        COMMENT '机器人任务号 RTK-0099，无则为空',
  log_type    VARCHAR(16) NOT NULL COMMENT '任务 / 操作 / 设备 / 异常',
  level       VARCHAR(8)  NOT NULL DEFAULT 'INFO' COMMENT 'INFO / WARN / ERROR',
  content     VARCHAR(512) NOT NULL,
  source      VARCHAR(32)          COMMENT '调度算法 / WCS / 下位机 / Robot OS',
  detail      VARCHAR(512),
  operator    VARCHAR(32),
  PRIMARY KEY (id),
  KEY idx_log_time (log_time),
  KEY idx_log_device (device_code),
  KEY idx_log_rt (robot_task_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='作业日志';

CREATE TABLE t_robot_state_stat (
  id           BIGINT      NOT NULL AUTO_INCREMENT,
  robot_code   VARCHAR(24) NOT NULL COMMENT '→ t_robot.code',
  stat_date    DATE        NOT NULL COMMENT '统计日',
  run_state    VARCHAR(8)  NOT NULL COMMENT '空闲/调度中/作业中/充电/离线/异常',
  duration_sec INT         NOT NULL DEFAULT 0 COMMENT '当日该状态持续秒数',
  PRIMARY KEY (id),
  UNIQUE KEY uk_rss (robot_code, stat_date, run_state),
  KEY idx_rss_date (stat_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='机器人运行态时长日汇总（闲忙统计口径）';

CREATE TABLE t_role_permission (
  role_code VARCHAR(24) NOT NULL COMMENT '→ t_role.code',
  perm_code VARCHAR(48) NOT NULL COMMENT 'MENU:P06 菜单可见 / BTN:P06:CREATE 按钮',
  PRIMARY KEY (role_code, perm_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色-菜单/按钮权限';

CREATE TABLE t_robot_status_log (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  report_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '上报时间',
  level       VARCHAR(8)   NOT NULL DEFAULT 'INFO' COMMENT 'ERROR / WARN / INFO / DEBUG',
  robot_code  VARCHAR(24)  NOT NULL COMMENT '→ t_robot.code',
  report_type VARCHAR(16)  NOT NULL COMMENT '心跳 / 位姿 / 电量 / 任务状态 / 故障码 / 扫码 / 急停 / 充电 / 交通',
  status_code VARCHAR(32)           COMMENT '上报状态码，如 E-204 / BAT-LOW',
  content     VARCHAR(512) NOT NULL COMMENT '上报内容',
  task_no     VARCHAR(32)           COMMENT '关联任务号，无则空',
  source      VARCHAR(32)           COMMENT '下位机 / Robot OS / WCS',
  detail      TEXT                  COMMENT '原始报文 / 调试明细',
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_rsl_time (report_time),
  KEY idx_rsl_robot (robot_code, report_time),
  KEY idx_rsl_level (level)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='机器人状态上报日志（P29）';

-- 机器人自身库位（按型号定义载货位模板，同一型号的所有机器人共用这套布局）
-- 位置三维：层 layer × 层内行 grid_row × 层内列 grid_col，支持「每层 2×2 / 1×2 / 2×3」这类分格
CREATE TABLE t_self_slot (
  slot_code   VARCHAR(40)  NOT NULL COMMENT 'SLF-RM001-1-1-1（型号去连字符-层-行-列）',
  wh_code     VARCHAR(16)  NOT NULL DEFAULT 'WH-01' COMMENT '所属仓库 → t_warehouse.code',
  model_code  VARCHAR(24)  NOT NULL COMMENT '→ t_robot_model.code（按型号，不按机器人）',
  layer       INT          NOT NULL COMMENT '层号（第几层）',
  grid_row    INT          NOT NULL DEFAULT 1 COMMENT '层内行号（每层分格的行）',
  grid_col    INT          NOT NULL DEFAULT 1 COMMENT '层内列号（每层分格的列）',
  lock_rule   VARCHAR(24)  NOT NULL DEFAULT '取放箱时锁定' COMMENT '不锁定 / 取放箱时锁定 / 常驻锁定',
  remark      VARCHAR(255),
  operator    VARCHAR(32),
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (slot_code),
  UNIQUE KEY uk_self_slot (model_code, layer, grid_row, grid_col),
  KEY idx_self_slot_model (model_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='机器人自身库位配置（型号级载货位模板）';

-- ---------------- 演进记录 ----------------
-- 2026-11-30 库位台账不再维护「巡检状态」（建表语句已不含该列）
-- 注意：以下为「老库升级」语句，未加过该列的环境执行会报 1091（列不存在），按需放开；
--       早前加过 inspection_status 的环境放开执行即可。
-- ALTER TABLE t_location DROP COLUMN inspection_status;

-- 2026-11-27 仓库模块：t_warehouse 增加备注列与查询索引（建表语句已含，老库按需执行）
-- ALTER TABLE t_warehouse ADD COLUMN remark VARCHAR(255) NULL COMMENT '备注' AFTER warehouse_type;
-- ALTER TABLE t_warehouse ADD KEY idx_wh_name (name),
--                          ADD KEY idx_wh_status (status),
--                          ADD KEY idx_wh_type (warehouse_type);
