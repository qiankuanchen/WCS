-- =============================================================
-- WCS 主数据与绑定 · DDL V1.0
-- MySQL 8.0 / InnoDB / utf8mb4
-- 范围：仓库、库区、货架、库位、地图版本、点位、线边、桩类型、充电桩、机器人
-- 约定：code 为业务主键（可读），id 为自增主键；软删用 status，不做物理删除
-- =============================================================

-- ---------------- 仓库 ----------------
CREATE TABLE IF NOT EXISTS t_warehouse (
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
CREATE TABLE IF NOT EXISTS t_zone (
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
CREATE TABLE IF NOT EXISTS t_shelf (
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
CREATE TABLE IF NOT EXISTS t_map_version (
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
CREATE TABLE IF NOT EXISTS t_map_point (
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
CREATE TABLE IF NOT EXISTS t_map_line (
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
CREATE TABLE IF NOT EXISTS t_map_zone (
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
CREATE TABLE IF NOT EXISTS t_shelf_model (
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

CREATE TABLE IF NOT EXISTS t_pile_type (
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
CREATE TABLE IF NOT EXISTS t_location (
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
CREATE TABLE IF NOT EXISTS t_pile (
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

CREATE TABLE IF NOT EXISTS t_robot (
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
CREATE TABLE IF NOT EXISTS t_loc_point_bind_log (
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
CREATE TABLE IF NOT EXISTS t_permission (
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
CREATE TABLE IF NOT EXISTS t_carrier_type (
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
CREATE TABLE IF NOT EXISTS t_carrier (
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
CREATE TABLE IF NOT EXISTS t_stock (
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
CREATE TABLE IF NOT EXISTS t_robot_model (
  code             VARCHAR(24)  NOT NULL COMMENT '型号编码 R-MODEL-X1',
  name             VARCHAR(64)  NOT NULL,
  wheel_type       VARCHAR(16)           COMMENT '两轮差速/四轮差速/麦克纳姆轮',
  size_mm          VARCHAR(32)           COMMENT '外形尺寸 长×宽×高',
  chassis_rotate_mm INT                 COMMENT '底盘旋转范围（直径 mm）',
  top_idle_mm      VARCHAR(24)           COMMENT '上装空闲范围，如 R≤680',
  top_work_mm      VARCHAR(24)           COMMENT '上装作业范围，如 R≤1850',
  rated_load_kg    DECIMAL(8,2) NOT NULL COMMENT '额定载重',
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

CREATE TABLE IF NOT EXISTS t_robot_target (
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
CREATE TABLE IF NOT EXISTS t_role (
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

CREATE TABLE IF NOT EXISTS t_user (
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
CREATE TABLE IF NOT EXISTS t_task (
  task_no          VARCHAR(24)  NOT NULL COMMENT 'WCS 订单号 WCS-0028',
  external_no      VARCHAR(32)           COMMENT '外部订单号 WO-20261124-0028',
  source           VARCHAR(24)  NOT NULL DEFAULT '上游系统 · WMS' COMMENT '上游系统 · WMS / 人工建单 / Excel 导入',
  task_type        VARCHAR(16)  NOT NULL COMMENT '拣货出库 / 补货入库 / 移库 / 盘点',
  location_code    VARCHAR(32)           COMMENT '作业点位 → t_location.code',
  box_count        INT          NOT NULL DEFAULT 1,
  priority         VARCHAR(4)   NOT NULL DEFAULT '中' COMMENT '高 / 中 / 低',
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

CREATE TABLE IF NOT EXISTS t_import_batch (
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

CREATE TABLE IF NOT EXISTS t_robot_task (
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

CREATE TABLE IF NOT EXISTS t_job_log (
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

CREATE TABLE IF NOT EXISTS t_robot_state_stat (
  id           BIGINT      NOT NULL AUTO_INCREMENT,
  robot_code   VARCHAR(24) NOT NULL COMMENT '→ t_robot.code',
  stat_date    DATE        NOT NULL COMMENT '统计日',
  run_state    VARCHAR(8)  NOT NULL COMMENT '空闲/调度中/作业中/充电/离线/异常',
  duration_sec INT         NOT NULL DEFAULT 0 COMMENT '当日该状态持续秒数',
  PRIMARY KEY (id),
  UNIQUE KEY uk_rss (robot_code, stat_date, run_state),
  KEY idx_rss_date (stat_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='机器人运行态时长日汇总（闲忙统计口径）';

CREATE TABLE IF NOT EXISTS t_role_permission (
  role_code VARCHAR(24) NOT NULL COMMENT '→ t_role.code',
  perm_code VARCHAR(48) NOT NULL COMMENT 'MENU:P06 菜单可见 / BTN:P06:CREATE 按钮',
  PRIMARY KEY (role_code, perm_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色-菜单/按钮权限';

CREATE TABLE IF NOT EXISTS t_robot_status_log (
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
CREATE TABLE IF NOT EXISTS t_self_slot (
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


-- ---- policy-schema: dispatch policy & charge rule ----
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


-- ---- seed data ----
-- =====================================================================
-- 07 种子数据 V1.0（第二轮补充：地图/点位/充电桩/机器人/权限/库位台账）
-- 依赖 06_DDL 已建库建表；全部使用 INSERT IGNORE，可重复执行
-- 生成方式：runtime/gen-seed.mjs（按货架层列推导库位，编码规则同 LocRule.buildCode）
-- =====================================================================
-- 地图版本：同一仓库仅一个「生效」版本（MapVersionService.activate 保证）
INSERT IGNORE INTO t_map_version (id, warehouse_code, file_name, version_no, floor, scan_device, point_count, line_count, file_size, scanned_at, status) VALUES
(1, 'WH-01', 'WH-01-floor1-v11.smap', 'MAP-V11', '1F', 'SCAN-01', 18, 24, '18.4 MB', '2026-11-20 09:30:00', '失效'),
(2, 'WH-01', 'WH-01-floor1-v12.smap', 'MAP-V12', '1F', 'SCAN-01', 18, 24, '18.9 MB', '2026-11-20 09:30:00', '生效'),
(3, 'WH-02', 'WH-02-floor2-v21.smap', 'MAP-V21', '2F', 'SCAN-02', 12, 16, '12.1 MB', '2026-11-20 09:30:00', '生效'),
(4, 'WH-03', 'WH-03-floor1-v31.smap', 'MAP-V31', '1F', 'SCAN-03', 10, 14, '9.6 MB', '2026-11-20 09:30:00', '生效');

-- 地图点位：point_type 与 PointBindRule.BINDABLE_TYPES 严格对齐
INSERT IGNORE INTO t_map_point (map_version_id, code, name, point_type, x, y, zone, state, disabled, offline, fault) VALUES
(1, 'PG0001', 'A 区库位点 01', '库位点', 120, 140, 'ZONE-A01', '启用', 0, 0, 0),
(2, 'PG0001', 'A 区库位点 01', '库位点', 210, 140, 'ZONE-A01', '启用', 0, 0, 0),
(2, 'PG0002', 'A 区库位点 02', '库位点', 300, 140, 'ZONE-A01', '启用', 0, 0, 0),
(2, 'PG0003', 'A 区库位点 03', '库位点', 390, 140, 'ZONE-A01', '启用', 0, 0, 0),
(2, 'PG0004', 'A 区库位点 04', '库位点', 480, 140, 'ZONE-A01', '启用', 0, 0, 0),
(2, 'PG0005', 'A 区库位点 05', '库位点', 570, 140, 'ZONE-A01', '启用', 0, 0, 0),
(2, 'PG0006', 'A 区库位点 06', '库位点', 120, 220, 'ZONE-A01', '启用', 0, 0, 0),
(2, 'PG0007', 'A 区库位点 07', '库位点', 210, 220, 'ZONE-A01', '启用', 0, 0, 0),
(2, 'PG0008', 'A 区库位点 08', '库位点', 300, 220, 'ZONE-A01', '启用', 0, 0, 0),
(2, 'PP0001', '主通道路径点 1', '路径点', 390, 220, 'ZONE-A01', '启用', 0, 0, 0),
(2, 'PP0002', '主通道路径点 2', '路径点', 480, 220, 'ZONE-A01', '启用', 0, 0, 0),
(2, 'PP0003', '主通道路径点 3', '路径点', 570, 220, 'ZONE-A01', '启用', 0, 0, 0),
(2, 'PP0004', '主通道路径点 4', '路径点', 120, 300, 'ZONE-A01', '启用', 0, 0, 0),
(2, 'PP0005', 'B 区路径点 05', '路径点', 210, 300, 'ZONE-B01', '启用', 0, 0, 0),
(2, 'PJ0001', 'A 区交接位 01', '交接点', 300, 300, 'ZONE-A01', '启用', 0, 0, 0),
(2, 'PJ0002', 'B 区交接位 02', '交接点', 390, 300, 'ZONE-B01', '启用', 0, 0, 0),
(2, 'PW0001', 'A 区等待位 01', '等待点', 480, 300, 'ZONE-A01', '启用', 0, 0, 0),
(2, 'PW0002', '充电区等待位 02', '等待点', 570, 300, 'ZONE-CG01', '启用', 0, 0, 0),
(2, 'PS0001', 'A 区工作站 01', '工作站', 120, 380, 'ZONE-A01', '启用', 0, 0, 0),
(2, 'CW0001', '充电桩位 01', '充电桩', 210, 380, 'ZONE-CG01', '启用', 0, 0, 0),
(2, 'CW0002', '充电桩位 02', '充电桩', 300, 380, 'ZONE-CG01', '启用', 0, 0, 0),
(2, 'CW0003', '充电桩位 03', '充电桩', 390, 380, 'ZONE-CG01', '启用', 0, 0, 0),
(2, 'CW0004', '充电桩位 04', '充电桩', 480, 380, 'ZONE-CG01', '启用', 0, 0, 0),
(2, 'CW0005', '充电桩位 05', '充电桩', 570, 380, 'ZONE-CG01', '启用', 0, 0, 0),
(2, 'CW0006', '换电站位 06', '充电桩', 120, 460, 'ZONE-CG01', '启用', 0, 0, 0),
(2, 'PX0001', 'A 区禁行点 01', '禁行点', 210, 460, 'ZONE-A01', '停用', 1, 0, 0),
(3, 'PG1001', '2F 库位点 1', '库位点', 300, 460, 'ZONE-D01', '启用', 0, 0, 0),
(3, 'PG1002', '2F 库位点 2', '库位点', 390, 460, 'ZONE-D01', '启用', 0, 0, 0),
(3, 'PG1003', '2F 库位点 3', '库位点', 480, 460, 'ZONE-D01', '启用', 0, 0, 0),
(3, 'PG1004', '2F 库位点 4', '库位点', 570, 460, 'ZONE-D01', '启用', 0, 0, 0),
(3, 'PP1001', '2F 路径点 1', '路径点', 120, 540, 'ZONE-D01', '启用', 0, 0, 0),
(3, 'PP1002', '2F 路径点 2', '路径点', 210, 540, 'ZONE-D01', '启用', 0, 0, 0),
(3, 'PP1003', '2F 路径点 3', '路径点', 300, 540, 'ZONE-D01', '启用', 0, 0, 0),
(3, 'PJ1001', '2F 交接位 01', '交接点', 390, 540, 'ZONE-D01', '启用', 0, 0, 0),
(4, 'PG2001', '备件库位点 1', '库位点', 480, 540, 'ZONE-BF01', '启用', 0, 0, 0),
(4, 'PG2002', '备件库位点 2', '库位点', 570, 540, 'ZONE-BF01', '启用', 0, 0, 0),
(4, 'PG2003', '备件库位点 3', '库位点', 120, 620, 'ZONE-BF01', '启用', 0, 0, 0),
(4, 'PP2001', '备件路径点 1', '路径点', 210, 620, 'ZONE-BF01', '启用', 0, 0, 0),
(4, 'PP2002', '备件路径点 2', '路径点', 300, 620, 'ZONE-BF01', '启用', 0, 0, 0),
(4, 'PW2001', '备件等待位 01', '等待点', 390, 620, 'ZONE-BF01', '启用', 0, 0, 0);

-- 充电桩：type_code 外键 → t_pile_type；point_code 一个点位仅一台桩
INSERT IGNORE INTO t_pile (code, name, type_code, point_code, status, voltage, current_a, power_kw, remark) VALUES
('PILE-A01', 'A 区 01 号桩', 'CHG-MODEL-A1', 'CW0001', '空闲', 220.00, 10.00, 2.20, '靠近 A 区交接位'),
('PILE-A02', 'A 区 02 号桩', 'CHG-MODEL-A1', 'CW0002', '空闲', 220.00, 10.00, 2.20, NULL),
('PILE-A03', 'A 区 03 号桩', 'CHG-MODEL-A1', 'CW0003', '故障', 220.00, 10.00, 2.20, '接触片磨损，待更换'),
('PILE-B01', 'B 区 01 号桩', 'CHG-MODEL-B2', 'CW0004', '充电中', 380.00, 32.00, 12.16, NULL),
('PILE-B02', 'B 区 02 号桩', 'CHG-MODEL-B2', 'CW0005', '停用', 380.00, 32.00, 12.16, '现场检修下线'),
('PILE-C01', '换电站 01', 'CHG-MODEL-C3', 'CW0006', '空闲', 380.00, 60.00, 22.80, '6 仓换电');
UPDATE t_pile SET charging_robot = 'RBT-05', robot_battery = 46 WHERE code = 'PILE-B01';

-- 机器人：serial_no 唯一；run_state ∈ 空闲/调度中/作业中/充电/离线/异常
-- job_state ∈ 待取箱/取箱中/放箱中/作业异常（仅作业中时有值），联动校验见 RobotService
INSERT IGNORE INTO t_robot (code, name, model_code, slots, serial_no, run_state, job_state, current_task, battery, online,
                            current_point, parking_point, dispatch_priority, remark) VALUES
('RBT-01', '搬运机器人 01', 'QC-A', 4, 'SN-QC-A-0001', '空闲', NULL, NULL, 92, b'1', 'PP0001', 'PW0001', 10, NULL),
('RBT-02', '搬运机器人 02', 'QC-A', 4, 'SN-QC-A-0002', '空闲', NULL, NULL, 88, b'1', 'PP0002', 'PW0001', 20, NULL),
('RBT-03', '搬运机器人 03', 'QC-A', 4, 'SN-QC-A-0003', '充电', NULL, NULL, 31, b'1', 'CW0002', 'PW0002', 30, '低电量自动回桩'),
('RBT-04', '搬运机器人 04', 'QC-B', 6, 'SN-QC-B-0004', '作业中', '取箱中', 'TASK-20261127-0001', 74, b'1', 'PJ0001', 'PW0001', 5, '优先承接出库任务'),
('RBT-05', '搬运机器人 05', 'QC-B', 6, 'SN-QC-B-0005', '充电', NULL, NULL, 46, b'1', 'CW0004', 'PW0002', 40, NULL),
('RBT-06', '搬运机器人 06', 'QC-B', 6, 'SN-QC-B-0006', '空闲', NULL, NULL, 100, b'1', 'PP0003', 'PW0001', 50, NULL),
('RBT-07', '搬运机器人 07', 'QC-A', 4, 'SN-QC-A-0007', '异常', '作业异常', NULL, 66, b'1', 'PP0005', 'PW0001', 60, '举升异常，待现场处理'),
('RBT-08', '备用机器人 08', 'QC-A', 4, 'SN-QC-A-0008', '离线', NULL, NULL, 0, b'0', 'PP0004', 'PW0002', 70, '备机，长期离线存放');

-- 按钮级权限点：code 与前端 v-perm / hasPerm(code) 一一对应
INSERT IGNORE INTO t_permission (code, name, module) VALUES
('warehouse:create', '仓库新增', '仓库'),
('warehouse:edit', '仓库编辑', '仓库'),
('warehouse:delete', '仓库删除', '仓库'),
('warehouse:status', '仓库启停', '仓库'),
('zone:create', '库区新增', '库区'),
('zone:edit', '库区编辑', '库区'),
('zone:delete', '库区删除', '库区'),
('shelf:create', '货架新增', '货架'),
('shelf:edit', '货架编辑', '货架'),
('shelf:delete', '货架删除', '货架'),
('location:create', '库位新增', '库位'),
('location:edit', '库位编辑', '库位'),
('location:delete', '库位删除', '库位'),
('location:bind', '作业点绑定', '库位'),
('location:bind_batch', '作业点批量绑定', '库位'),
('pile:create', '充电桩新增', '设备'),
('pile:state', '充电桩状态标记', '设备'),
('pile:delete', '充电桩删除', '设备'),
('robot:create', '机器人新增', '设备'),
('robot:state', '机器人状态变更', '设备'),
('map:activate', '地图版本生效切换', '地图');

-- 库位台账：按货架 layers × columns 推导，共 216 条；A 区前 24 条预绑定点位（共享点位）
INSERT IGNORE INTO t_location (code, loc_type, shelf_code, layer, col, face, aisle, zone_code, height_mm, point_code, point_bind_at, point_bind_by, status) VALUES
('LOC-A01-01-01', '货架库位', 'SH-A01', 1, 1, '左面', 'A 巷道', 'ZONE-A01', 1200, 'PG0001', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-01-02', '货架库位', 'SH-A01', 1, 2, '右面', 'A 巷道', 'ZONE-A01', 1200, 'PG0002', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-01-03', '货架库位', 'SH-A01', 1, 3, '左面', 'A 巷道', 'ZONE-A01', 1200, 'PG0003', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-01-04', '货架库位', 'SH-A01', 1, 4, '右面', 'A 巷道', 'ZONE-A01', 1200, 'PG0004', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-01-05', '货架库位', 'SH-A01', 1, 5, '左面', 'A 巷道', 'ZONE-A01', 1200, 'PG0005', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-01-06', '货架库位', 'SH-A01', 1, 6, '右面', 'A 巷道', 'ZONE-A01', 1200, 'PG0006', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-01-07', '货架库位', 'SH-A01', 1, 7, '左面', 'A 巷道', 'ZONE-A01', 1200, 'PG0007', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-01-08', '货架库位', 'SH-A01', 1, 8, '右面', 'A 巷道', 'ZONE-A01', 1200, 'PG0008', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-01-09', '货架库位', 'SH-A01', 1, 9, '左面', 'A 巷道', 'ZONE-A01', 1200, 'PG0001', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-01-10', '货架库位', 'SH-A01', 1, 10, '右面', 'A 巷道', 'ZONE-A01', 1200, 'PG0002', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-01-11', '货架库位', 'SH-A01', 1, 11, '左面', 'A 巷道', 'ZONE-A01', 1200, 'PG0003', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-01-12', '货架库位', 'SH-A01', 1, 12, '右面', 'A 巷道', 'ZONE-A01', 1200, 'PG0004', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-02-01', '货架库位', 'SH-A01', 2, 1, '左面', 'A 巷道', 'ZONE-A01', 2400, 'PG0005', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-02-02', '货架库位', 'SH-A01', 2, 2, '右面', 'A 巷道', 'ZONE-A01', 2400, 'PG0006', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-02-03', '货架库位', 'SH-A01', 2, 3, '左面', 'A 巷道', 'ZONE-A01', 2400, 'PG0007', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-02-04', '货架库位', 'SH-A01', 2, 4, '右面', 'A 巷道', 'ZONE-A01', 2400, 'PG0008', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-02-05', '货架库位', 'SH-A01', 2, 5, '左面', 'A 巷道', 'ZONE-A01', 2400, 'PG0001', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-02-06', '货架库位', 'SH-A01', 2, 6, '右面', 'A 巷道', 'ZONE-A01', 2400, 'PG0002', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-02-07', '货架库位', 'SH-A01', 2, 7, '左面', 'A 巷道', 'ZONE-A01', 2400, 'PG0003', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-02-08', '货架库位', 'SH-A01', 2, 8, '右面', 'A 巷道', 'ZONE-A01', 2400, 'PG0004', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-02-09', '货架库位', 'SH-A01', 2, 9, '左面', 'A 巷道', 'ZONE-A01', 2400, 'PG0005', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-02-10', '货架库位', 'SH-A01', 2, 10, '右面', 'A 巷道', 'ZONE-A01', 2400, 'PG0006', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-02-11', '货架库位', 'SH-A01', 2, 11, '左面', 'A 巷道', 'ZONE-A01', 2400, 'PG0007', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-02-12', '货架库位', 'SH-A01', 2, 12, '右面', 'A 巷道', 'ZONE-A01', 2400, 'PG0008', '2026-11-26 10:00:00', '陈钱宽', '启用'),
('LOC-A01-03-01', '货架库位', 'SH-A01', 3, 1, '左面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A01-03-02', '货架库位', 'SH-A01', 3, 2, '右面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A01-03-03', '货架库位', 'SH-A01', 3, 3, '左面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A01-03-04', '货架库位', 'SH-A01', 3, 4, '右面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A01-03-05', '货架库位', 'SH-A01', 3, 5, '左面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A01-03-06', '货架库位', 'SH-A01', 3, 6, '右面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A01-03-07', '货架库位', 'SH-A01', 3, 7, '左面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A01-03-08', '货架库位', 'SH-A01', 3, 8, '右面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A01-03-09', '货架库位', 'SH-A01', 3, 9, '左面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A01-03-10', '货架库位', 'SH-A01', 3, 10, '右面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A01-03-11', '货架库位', 'SH-A01', 3, 11, '左面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A01-03-12', '货架库位', 'SH-A01', 3, 12, '右面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A01-04-01', '货架库位', 'SH-A01', 4, 1, '左面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A01-04-02', '货架库位', 'SH-A01', 4, 2, '右面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A01-04-03', '货架库位', 'SH-A01', 4, 3, '左面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A01-04-04', '货架库位', 'SH-A01', 4, 4, '右面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A01-04-05', '货架库位', 'SH-A01', 4, 5, '左面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A01-04-06', '货架库位', 'SH-A01', 4, 6, '右面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A01-04-07', '货架库位', 'SH-A01', 4, 7, '左面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A01-04-08', '货架库位', 'SH-A01', 4, 8, '右面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A01-04-09', '货架库位', 'SH-A01', 4, 9, '左面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A01-04-10', '货架库位', 'SH-A01', 4, 10, '右面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A01-04-11', '货架库位', 'SH-A01', 4, 11, '左面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A01-04-12', '货架库位', 'SH-A01', 4, 12, '右面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A01-05-01', '货架库位', 'SH-A01', 5, 1, '左面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A01-05-02', '货架库位', 'SH-A01', 5, 2, '右面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A01-05-03', '货架库位', 'SH-A01', 5, 3, '左面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A01-05-04', '货架库位', 'SH-A01', 5, 4, '右面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A01-05-05', '货架库位', 'SH-A01', 5, 5, '左面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A01-05-06', '货架库位', 'SH-A01', 5, 6, '右面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A01-05-07', '货架库位', 'SH-A01', 5, 7, '左面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A01-05-08', '货架库位', 'SH-A01', 5, 8, '右面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A01-05-09', '货架库位', 'SH-A01', 5, 9, '左面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A01-05-10', '货架库位', 'SH-A01', 5, 10, '右面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A01-05-11', '货架库位', 'SH-A01', 5, 11, '左面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A01-05-12', '货架库位', 'SH-A01', 5, 12, '右面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A02-01-01', '货架库位', 'SH-A02', 1, 1, '左面', 'A 巷道', 'ZONE-A01', 1200, NULL, NULL, NULL, '启用'),
('LOC-A02-01-02', '货架库位', 'SH-A02', 1, 2, '右面', 'A 巷道', 'ZONE-A01', 1200, NULL, NULL, NULL, '启用'),
('LOC-A02-01-03', '货架库位', 'SH-A02', 1, 3, '左面', 'A 巷道', 'ZONE-A01', 1200, NULL, NULL, NULL, '启用'),
('LOC-A02-01-04', '货架库位', 'SH-A02', 1, 4, '右面', 'A 巷道', 'ZONE-A01', 1200, NULL, NULL, NULL, '启用'),
('LOC-A02-01-05', '货架库位', 'SH-A02', 1, 5, '左面', 'A 巷道', 'ZONE-A01', 1200, NULL, NULL, NULL, '启用'),
('LOC-A02-01-06', '货架库位', 'SH-A02', 1, 6, '右面', 'A 巷道', 'ZONE-A01', 1200, NULL, NULL, NULL, '启用'),
('LOC-A02-01-07', '货架库位', 'SH-A02', 1, 7, '左面', 'A 巷道', 'ZONE-A01', 1200, NULL, NULL, NULL, '启用'),
('LOC-A02-01-08', '货架库位', 'SH-A02', 1, 8, '右面', 'A 巷道', 'ZONE-A01', 1200, NULL, NULL, NULL, '启用'),
('LOC-A02-01-09', '货架库位', 'SH-A02', 1, 9, '左面', 'A 巷道', 'ZONE-A01', 1200, NULL, NULL, NULL, '启用'),
('LOC-A02-01-10', '货架库位', 'SH-A02', 1, 10, '右面', 'A 巷道', 'ZONE-A01', 1200, NULL, NULL, NULL, '启用'),
('LOC-A02-01-11', '货架库位', 'SH-A02', 1, 11, '左面', 'A 巷道', 'ZONE-A01', 1200, NULL, NULL, NULL, '启用'),
('LOC-A02-01-12', '货架库位', 'SH-A02', 1, 12, '右面', 'A 巷道', 'ZONE-A01', 1200, NULL, NULL, NULL, '启用'),
('LOC-A02-02-01', '货架库位', 'SH-A02', 2, 1, '左面', 'A 巷道', 'ZONE-A01', 2400, NULL, NULL, NULL, '启用'),
('LOC-A02-02-02', '货架库位', 'SH-A02', 2, 2, '右面', 'A 巷道', 'ZONE-A01', 2400, NULL, NULL, NULL, '启用'),
('LOC-A02-02-03', '货架库位', 'SH-A02', 2, 3, '左面', 'A 巷道', 'ZONE-A01', 2400, NULL, NULL, NULL, '启用'),
('LOC-A02-02-04', '货架库位', 'SH-A02', 2, 4, '右面', 'A 巷道', 'ZONE-A01', 2400, NULL, NULL, NULL, '启用'),
('LOC-A02-02-05', '货架库位', 'SH-A02', 2, 5, '左面', 'A 巷道', 'ZONE-A01', 2400, NULL, NULL, NULL, '启用'),
('LOC-A02-02-06', '货架库位', 'SH-A02', 2, 6, '右面', 'A 巷道', 'ZONE-A01', 2400, NULL, NULL, NULL, '启用'),
('LOC-A02-02-07', '货架库位', 'SH-A02', 2, 7, '左面', 'A 巷道', 'ZONE-A01', 2400, NULL, NULL, NULL, '启用'),
('LOC-A02-02-08', '货架库位', 'SH-A02', 2, 8, '右面', 'A 巷道', 'ZONE-A01', 2400, NULL, NULL, NULL, '启用'),
('LOC-A02-02-09', '货架库位', 'SH-A02', 2, 9, '左面', 'A 巷道', 'ZONE-A01', 2400, NULL, NULL, NULL, '启用'),
('LOC-A02-02-10', '货架库位', 'SH-A02', 2, 10, '右面', 'A 巷道', 'ZONE-A01', 2400, NULL, NULL, NULL, '启用'),
('LOC-A02-02-11', '货架库位', 'SH-A02', 2, 11, '左面', 'A 巷道', 'ZONE-A01', 2400, NULL, NULL, NULL, '启用'),
('LOC-A02-02-12', '货架库位', 'SH-A02', 2, 12, '右面', 'A 巷道', 'ZONE-A01', 2400, NULL, NULL, NULL, '启用'),
('LOC-A02-03-01', '货架库位', 'SH-A02', 3, 1, '左面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A02-03-02', '货架库位', 'SH-A02', 3, 2, '右面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A02-03-03', '货架库位', 'SH-A02', 3, 3, '左面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A02-03-04', '货架库位', 'SH-A02', 3, 4, '右面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A02-03-05', '货架库位', 'SH-A02', 3, 5, '左面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A02-03-06', '货架库位', 'SH-A02', 3, 6, '右面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A02-03-07', '货架库位', 'SH-A02', 3, 7, '左面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A02-03-08', '货架库位', 'SH-A02', 3, 8, '右面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A02-03-09', '货架库位', 'SH-A02', 3, 9, '左面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A02-03-10', '货架库位', 'SH-A02', 3, 10, '右面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A02-03-11', '货架库位', 'SH-A02', 3, 11, '左面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A02-03-12', '货架库位', 'SH-A02', 3, 12, '右面', 'A 巷道', 'ZONE-A01', 3600, NULL, NULL, NULL, '启用'),
('LOC-A02-04-01', '货架库位', 'SH-A02', 4, 1, '左面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A02-04-02', '货架库位', 'SH-A02', 4, 2, '右面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A02-04-03', '货架库位', 'SH-A02', 4, 3, '左面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A02-04-04', '货架库位', 'SH-A02', 4, 4, '右面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A02-04-05', '货架库位', 'SH-A02', 4, 5, '左面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A02-04-06', '货架库位', 'SH-A02', 4, 6, '右面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A02-04-07', '货架库位', 'SH-A02', 4, 7, '左面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A02-04-08', '货架库位', 'SH-A02', 4, 8, '右面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A02-04-09', '货架库位', 'SH-A02', 4, 9, '左面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A02-04-10', '货架库位', 'SH-A02', 4, 10, '右面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A02-04-11', '货架库位', 'SH-A02', 4, 11, '左面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A02-04-12', '货架库位', 'SH-A02', 4, 12, '右面', 'A 巷道', 'ZONE-A01', 4800, NULL, NULL, NULL, '启用'),
('LOC-A02-05-01', '货架库位', 'SH-A02', 5, 1, '左面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A02-05-02', '货架库位', 'SH-A02', 5, 2, '右面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A02-05-03', '货架库位', 'SH-A02', 5, 3, '左面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A02-05-04', '货架库位', 'SH-A02', 5, 4, '右面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A02-05-05', '货架库位', 'SH-A02', 5, 5, '左面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A02-05-06', '货架库位', 'SH-A02', 5, 6, '右面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A02-05-07', '货架库位', 'SH-A02', 5, 7, '左面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A02-05-08', '货架库位', 'SH-A02', 5, 8, '右面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A02-05-09', '货架库位', 'SH-A02', 5, 9, '左面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A02-05-10', '货架库位', 'SH-A02', 5, 10, '右面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A02-05-11', '货架库位', 'SH-A02', 5, 11, '左面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-A02-05-12', '货架库位', 'SH-A02', 5, 12, '右面', 'A 巷道', 'ZONE-A01', 6000, NULL, NULL, NULL, '启用'),
('LOC-B01-01-01', '货架库位', 'SH-B01', 1, 1, '左面', 'B 巷道', 'ZONE-B01', 1100, NULL, NULL, NULL, '启用'),
('LOC-B01-01-02', '货架库位', 'SH-B01', 1, 2, '右面', 'B 巷道', 'ZONE-B01', 1100, NULL, NULL, NULL, '启用'),
('LOC-B01-01-03', '货架库位', 'SH-B01', 1, 3, '左面', 'B 巷道', 'ZONE-B01', 1100, NULL, NULL, NULL, '启用'),
('LOC-B01-01-04', '货架库位', 'SH-B01', 1, 4, '右面', 'B 巷道', 'ZONE-B01', 1100, NULL, NULL, NULL, '启用'),
('LOC-B01-01-05', '货架库位', 'SH-B01', 1, 5, '左面', 'B 巷道', 'ZONE-B01', 1100, NULL, NULL, NULL, '启用'),
('LOC-B01-01-06', '货架库位', 'SH-B01', 1, 6, '右面', 'B 巷道', 'ZONE-B01', 1100, NULL, NULL, NULL, '启用'),
('LOC-B01-01-07', '货架库位', 'SH-B01', 1, 7, '左面', 'B 巷道', 'ZONE-B01', 1100, NULL, NULL, NULL, '启用'),
('LOC-B01-01-08', '货架库位', 'SH-B01', 1, 8, '右面', 'B 巷道', 'ZONE-B01', 1100, NULL, NULL, NULL, '启用'),
('LOC-B01-01-09', '货架库位', 'SH-B01', 1, 9, '左面', 'B 巷道', 'ZONE-B01', 1100, NULL, NULL, NULL, '启用'),
('LOC-B01-01-10', '货架库位', 'SH-B01', 1, 10, '右面', 'B 巷道', 'ZONE-B01', 1100, NULL, NULL, NULL, '启用'),
('LOC-B01-02-01', '货架库位', 'SH-B01', 2, 1, '左面', 'B 巷道', 'ZONE-B01', 2200, NULL, NULL, NULL, '启用'),
('LOC-B01-02-02', '货架库位', 'SH-B01', 2, 2, '右面', 'B 巷道', 'ZONE-B01', 2200, NULL, NULL, NULL, '启用'),
('LOC-B01-02-03', '货架库位', 'SH-B01', 2, 3, '左面', 'B 巷道', 'ZONE-B01', 2200, NULL, NULL, NULL, '启用'),
('LOC-B01-02-04', '货架库位', 'SH-B01', 2, 4, '右面', 'B 巷道', 'ZONE-B01', 2200, NULL, NULL, NULL, '启用'),
('LOC-B01-02-05', '货架库位', 'SH-B01', 2, 5, '左面', 'B 巷道', 'ZONE-B01', 2200, NULL, NULL, NULL, '启用'),
('LOC-B01-02-06', '货架库位', 'SH-B01', 2, 6, '右面', 'B 巷道', 'ZONE-B01', 2200, NULL, NULL, NULL, '启用'),
('LOC-B01-02-07', '货架库位', 'SH-B01', 2, 7, '左面', 'B 巷道', 'ZONE-B01', 2200, NULL, NULL, NULL, '启用'),
('LOC-B01-02-08', '货架库位', 'SH-B01', 2, 8, '右面', 'B 巷道', 'ZONE-B01', 2200, NULL, NULL, NULL, '启用'),
('LOC-B01-02-09', '货架库位', 'SH-B01', 2, 9, '左面', 'B 巷道', 'ZONE-B01', 2200, NULL, NULL, NULL, '启用'),
('LOC-B01-02-10', '货架库位', 'SH-B01', 2, 10, '右面', 'B 巷道', 'ZONE-B01', 2200, NULL, NULL, NULL, '启用'),
('LOC-B01-03-01', '货架库位', 'SH-B01', 3, 1, '左面', 'B 巷道', 'ZONE-B01', 3300, NULL, NULL, NULL, '启用'),
('LOC-B01-03-02', '货架库位', 'SH-B01', 3, 2, '右面', 'B 巷道', 'ZONE-B01', 3300, NULL, NULL, NULL, '启用'),
('LOC-B01-03-03', '货架库位', 'SH-B01', 3, 3, '左面', 'B 巷道', 'ZONE-B01', 3300, NULL, NULL, NULL, '启用'),
('LOC-B01-03-04', '货架库位', 'SH-B01', 3, 4, '右面', 'B 巷道', 'ZONE-B01', 3300, NULL, NULL, NULL, '启用'),
('LOC-B01-03-05', '货架库位', 'SH-B01', 3, 5, '左面', 'B 巷道', 'ZONE-B01', 3300, NULL, NULL, NULL, '启用'),
('LOC-B01-03-06', '货架库位', 'SH-B01', 3, 6, '右面', 'B 巷道', 'ZONE-B01', 3300, NULL, NULL, NULL, '启用'),
('LOC-B01-03-07', '货架库位', 'SH-B01', 3, 7, '左面', 'B 巷道', 'ZONE-B01', 3300, NULL, NULL, NULL, '启用'),
('LOC-B01-03-08', '货架库位', 'SH-B01', 3, 8, '右面', 'B 巷道', 'ZONE-B01', 3300, NULL, NULL, NULL, '启用'),
('LOC-B01-03-09', '货架库位', 'SH-B01', 3, 9, '左面', 'B 巷道', 'ZONE-B01', 3300, NULL, NULL, NULL, '启用'),
('LOC-B01-03-10', '货架库位', 'SH-B01', 3, 10, '右面', 'B 巷道', 'ZONE-B01', 3300, NULL, NULL, NULL, '启用'),
('LOC-B01-04-01', '货架库位', 'SH-B01', 4, 1, '左面', 'B 巷道', 'ZONE-B01', 4400, NULL, NULL, NULL, '启用'),
('LOC-B01-04-02', '货架库位', 'SH-B01', 4, 2, '右面', 'B 巷道', 'ZONE-B01', 4400, NULL, NULL, NULL, '启用'),
('LOC-B01-04-03', '货架库位', 'SH-B01', 4, 3, '左面', 'B 巷道', 'ZONE-B01', 4400, NULL, NULL, NULL, '启用'),
('LOC-B01-04-04', '货架库位', 'SH-B01', 4, 4, '右面', 'B 巷道', 'ZONE-B01', 4400, NULL, NULL, NULL, '启用'),
('LOC-B01-04-05', '货架库位', 'SH-B01', 4, 5, '左面', 'B 巷道', 'ZONE-B01', 4400, NULL, NULL, NULL, '启用'),
('LOC-B01-04-06', '货架库位', 'SH-B01', 4, 6, '右面', 'B 巷道', 'ZONE-B01', 4400, NULL, NULL, NULL, '启用'),
('LOC-B01-04-07', '货架库位', 'SH-B01', 4, 7, '左面', 'B 巷道', 'ZONE-B01', 4400, NULL, NULL, NULL, '启用'),
('LOC-B01-04-08', '货架库位', 'SH-B01', 4, 8, '右面', 'B 巷道', 'ZONE-B01', 4400, NULL, NULL, NULL, '启用'),
('LOC-B01-04-09', '货架库位', 'SH-B01', 4, 9, '左面', 'B 巷道', 'ZONE-B01', 4400, NULL, NULL, NULL, '启用'),
('LOC-B01-04-10', '货架库位', 'SH-B01', 4, 10, '右面', 'B 巷道', 'ZONE-B01', 4400, NULL, NULL, NULL, '启用'),
('LOC-B02-01-01', '货架库位', 'SH-B02', 1, 1, '左面', 'B 巷道', 'ZONE-B01', 1100, NULL, NULL, NULL, '启用'),
('LOC-B02-01-02', '货架库位', 'SH-B02', 1, 2, '右面', 'B 巷道', 'ZONE-B01', 1100, NULL, NULL, NULL, '启用'),
('LOC-B02-01-03', '货架库位', 'SH-B02', 1, 3, '左面', 'B 巷道', 'ZONE-B01', 1100, NULL, NULL, NULL, '启用'),
('LOC-B02-01-04', '货架库位', 'SH-B02', 1, 4, '右面', 'B 巷道', 'ZONE-B01', 1100, NULL, NULL, NULL, '启用'),
('LOC-B02-01-05', '货架库位', 'SH-B02', 1, 5, '左面', 'B 巷道', 'ZONE-B01', 1100, NULL, NULL, NULL, '启用'),
('LOC-B02-01-06', '货架库位', 'SH-B02', 1, 6, '右面', 'B 巷道', 'ZONE-B01', 1100, NULL, NULL, NULL, '启用'),
('LOC-B02-01-07', '货架库位', 'SH-B02', 1, 7, '左面', 'B 巷道', 'ZONE-B01', 1100, NULL, NULL, NULL, '启用'),
('LOC-B02-01-08', '货架库位', 'SH-B02', 1, 8, '右面', 'B 巷道', 'ZONE-B01', 1100, NULL, NULL, NULL, '启用'),
('LOC-B02-01-09', '货架库位', 'SH-B02', 1, 9, '左面', 'B 巷道', 'ZONE-B01', 1100, NULL, NULL, NULL, '启用'),
('LOC-B02-01-10', '货架库位', 'SH-B02', 1, 10, '右面', 'B 巷道', 'ZONE-B01', 1100, NULL, NULL, NULL, '启用'),
('LOC-B02-02-01', '货架库位', 'SH-B02', 2, 1, '左面', 'B 巷道', 'ZONE-B01', 2200, NULL, NULL, NULL, '启用'),
('LOC-B02-02-02', '货架库位', 'SH-B02', 2, 2, '右面', 'B 巷道', 'ZONE-B01', 2200, NULL, NULL, NULL, '启用'),
('LOC-B02-02-03', '货架库位', 'SH-B02', 2, 3, '左面', 'B 巷道', 'ZONE-B01', 2200, NULL, NULL, NULL, '启用'),
('LOC-B02-02-04', '货架库位', 'SH-B02', 2, 4, '右面', 'B 巷道', 'ZONE-B01', 2200, NULL, NULL, NULL, '启用'),
('LOC-B02-02-05', '货架库位', 'SH-B02', 2, 5, '左面', 'B 巷道', 'ZONE-B01', 2200, NULL, NULL, NULL, '启用'),
('LOC-B02-02-06', '货架库位', 'SH-B02', 2, 6, '右面', 'B 巷道', 'ZONE-B01', 2200, NULL, NULL, NULL, '启用'),
('LOC-B02-02-07', '货架库位', 'SH-B02', 2, 7, '左面', 'B 巷道', 'ZONE-B01', 2200, NULL, NULL, NULL, '启用'),
('LOC-B02-02-08', '货架库位', 'SH-B02', 2, 8, '右面', 'B 巷道', 'ZONE-B01', 2200, NULL, NULL, NULL, '启用'),
('LOC-B02-02-09', '货架库位', 'SH-B02', 2, 9, '左面', 'B 巷道', 'ZONE-B01', 2200, NULL, NULL, NULL, '启用'),
('LOC-B02-02-10', '货架库位', 'SH-B02', 2, 10, '右面', 'B 巷道', 'ZONE-B01', 2200, NULL, NULL, NULL, '启用'),
('LOC-B02-03-01', '货架库位', 'SH-B02', 3, 1, '左面', 'B 巷道', 'ZONE-B01', 3300, NULL, NULL, NULL, '启用'),
('LOC-B02-03-02', '货架库位', 'SH-B02', 3, 2, '右面', 'B 巷道', 'ZONE-B01', 3300, NULL, NULL, NULL, '启用'),
('LOC-B02-03-03', '货架库位', 'SH-B02', 3, 3, '左面', 'B 巷道', 'ZONE-B01', 3300, NULL, NULL, NULL, '启用'),
('LOC-B02-03-04', '货架库位', 'SH-B02', 3, 4, '右面', 'B 巷道', 'ZONE-B01', 3300, NULL, NULL, NULL, '启用'),
('LOC-B02-03-05', '货架库位', 'SH-B02', 3, 5, '左面', 'B 巷道', 'ZONE-B01', 3300, NULL, NULL, NULL, '启用'),
('LOC-B02-03-06', '货架库位', 'SH-B02', 3, 6, '右面', 'B 巷道', 'ZONE-B01', 3300, NULL, NULL, NULL, '启用'),
('LOC-B02-03-07', '货架库位', 'SH-B02', 3, 7, '左面', 'B 巷道', 'ZONE-B01', 3300, NULL, NULL, NULL, '启用'),
('LOC-B02-03-08', '货架库位', 'SH-B02', 3, 8, '右面', 'B 巷道', 'ZONE-B01', 3300, NULL, NULL, NULL, '启用'),
('LOC-B02-03-09', '货架库位', 'SH-B02', 3, 9, '左面', 'B 巷道', 'ZONE-B01', 3300, NULL, NULL, NULL, '启用'),
('LOC-B02-03-10', '货架库位', 'SH-B02', 3, 10, '右面', 'B 巷道', 'ZONE-B01', 3300, NULL, NULL, NULL, '启用'),
('LOC-B02-04-01', '货架库位', 'SH-B02', 4, 1, '左面', 'B 巷道', 'ZONE-B01', 4400, NULL, NULL, NULL, '启用'),
('LOC-B02-04-02', '货架库位', 'SH-B02', 4, 2, '右面', 'B 巷道', 'ZONE-B01', 4400, NULL, NULL, NULL, '启用'),
('LOC-B02-04-03', '货架库位', 'SH-B02', 4, 3, '左面', 'B 巷道', 'ZONE-B01', 4400, NULL, NULL, NULL, '启用'),
('LOC-B02-04-04', '货架库位', 'SH-B02', 4, 4, '右面', 'B 巷道', 'ZONE-B01', 4400, NULL, NULL, NULL, '启用'),
('LOC-B02-04-05', '货架库位', 'SH-B02', 4, 5, '左面', 'B 巷道', 'ZONE-B01', 4400, NULL, NULL, NULL, '启用'),
('LOC-B02-04-06', '货架库位', 'SH-B02', 4, 6, '右面', 'B 巷道', 'ZONE-B01', 4400, NULL, NULL, NULL, '启用'),
('LOC-B02-04-07', '货架库位', 'SH-B02', 4, 7, '左面', 'B 巷道', 'ZONE-B01', 4400, NULL, NULL, NULL, '启用'),
('LOC-B02-04-08', '货架库位', 'SH-B02', 4, 8, '右面', 'B 巷道', 'ZONE-B01', 4400, NULL, NULL, NULL, '启用'),
('LOC-B02-04-09', '货架库位', 'SH-B02', 4, 9, '左面', 'B 巷道', 'ZONE-B01', 4400, NULL, NULL, NULL, '启用'),
('LOC-B02-04-10', '货架库位', 'SH-B02', 4, 10, '右面', 'B 巷道', 'ZONE-B01', 4400, NULL, NULL, NULL, '启用'),
('LOC-C01-01-01', '货架库位', 'MH-C01', 1, 1, '左面', 'C 巷道', 'ZONE-C01', 1350, NULL, NULL, NULL, '启用'),
('LOC-C01-01-02', '货架库位', 'MH-C01', 1, 2, '右面', 'C 巷道', 'ZONE-C01', 1350, NULL, NULL, NULL, '启用'),
('LOC-C01-01-03', '货架库位', 'MH-C01', 1, 3, '左面', 'C 巷道', 'ZONE-C01', 1350, NULL, NULL, NULL, '启用'),
('LOC-C01-01-04', '货架库位', 'MH-C01', 1, 4, '右面', 'C 巷道', 'ZONE-C01', 1350, NULL, NULL, NULL, '启用'),
('LOC-C01-01-05', '货架库位', 'MH-C01', 1, 5, '左面', 'C 巷道', 'ZONE-C01', 1350, NULL, NULL, NULL, '启用'),
('LOC-C01-01-06', '货架库位', 'MH-C01', 1, 6, '右面', 'C 巷道', 'ZONE-C01', 1350, NULL, NULL, NULL, '启用'),
('LOC-C01-01-07', '货架库位', 'MH-C01', 1, 7, '左面', 'C 巷道', 'ZONE-C01', 1350, NULL, NULL, NULL, '启用'),
('LOC-C01-01-08', '货架库位', 'MH-C01', 1, 8, '右面', 'C 巷道', 'ZONE-C01', 1350, NULL, NULL, NULL, '启用'),
('LOC-D01-01-01', '货架库位', 'MH-D01', 1, 1, '左面', 'D 巷道', 'ZONE-D01', 0, NULL, NULL, NULL, '启用'),
('LOC-D01-01-02', '货架库位', 'MH-D01', 1, 2, '右面', 'D 巷道', 'ZONE-D01', 0, NULL, NULL, NULL, '启用'),
('LOC-D01-01-03', '货架库位', 'MH-D01', 1, 3, '左面', 'D 巷道', 'ZONE-D01', 0, NULL, NULL, NULL, '启用'),
('LOC-D01-01-04', '货架库位', 'MH-D01', 1, 4, '右面', 'D 巷道', 'ZONE-D01', 0, NULL, NULL, NULL, '启用'),
('LOC-D01-01-05', '货架库位', 'MH-D01', 1, 5, '左面', 'D 巷道', 'ZONE-D01', 0, NULL, NULL, NULL, '启用'),
('LOC-D01-01-06', '货架库位', 'MH-D01', 1, 6, '右面', 'D 巷道', 'ZONE-D01', 0, NULL, NULL, NULL, '启用'),
('LOC-D01-01-07', '货架库位', 'MH-D01', 1, 7, '左面', 'D 巷道', 'ZONE-D01', 0, NULL, NULL, NULL, '启用'),
('LOC-D01-01-08', '货架库位', 'MH-D01', 1, 8, '右面', 'D 巷道', 'ZONE-D01', 0, NULL, NULL, NULL, '启用');

-- 绑定变更日志：为预绑定的 24 条库位补审计记录
INSERT IGNORE INTO t_loc_point_bind_log (loc_code, old_point_code, new_point_code, source, operator, operated_at, trace_id) VALUES
('LOC-A01-01-01', NULL, 'PG0001', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-01-02', NULL, 'PG0002', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-01-03', NULL, 'PG0003', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-01-04', NULL, 'PG0004', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-01-05', NULL, 'PG0005', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-01-06', NULL, 'PG0006', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-01-07', NULL, 'PG0007', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-01-08', NULL, 'PG0008', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-01-09', NULL, 'PG0001', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-01-10', NULL, 'PG0002', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-01-11', NULL, 'PG0003', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-01-12', NULL, 'PG0004', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-02-01', NULL, 'PG0005', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-02-02', NULL, 'PG0006', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-02-03', NULL, 'PG0007', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-02-04', NULL, 'PG0008', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-02-05', NULL, 'PG0001', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-02-06', NULL, 'PG0002', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-02-07', NULL, 'PG0003', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-02-08', NULL, 'PG0004', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-02-09', NULL, 'PG0005', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-02-10', NULL, 'PG0006', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-02-11', NULL, 'PG0007', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01'),
('LOC-A01-02-12', NULL, 'PG0008', '批量', '陈钱宽', '2026-11-26 10:00:00', 'SEED-BIND-01');

-- 载具类型：箱体规格底座，被 t_carrier.type_code 引用（删除前需先清载具）
INSERT IGNORE INTO t_carrier_type (code, name, size_mm, self_weight_kg, rated_load_kg, fit_location_slots, box_specs, status, remark, operator) VALUES
('CT-TURN', '周转箱', '600×400×280', 2.5, 30, 60, '600×400×280 / 500×400×300', '启用', 'A 区拣选主力载具', '陈钱宽'),
('CT-SMALL', '小件箱', '400×300×200', 1.2, 15, 60, '400×300×200 / 350×250×150', '启用', '小件拆零拣选', '陈钱宽'),
('CT-CARTON', '纸箱', '500×400×300', 1, 20, 60, '500×400×300 / 450×350×250', '启用', '成品出库直接发运', '陈钱宽'),
('CT-REEL', '料盘', 'φ350×120', 2, 25, 30, 'φ350×120 / φ300×100', '启用', '线边供料', '陈钱宽'),
('CT-TALL', '高位箱', '700×500×600', 4, 50, 40, '700×500×600', '启用', 'C 区高位存储', '陈钱宽'),
('CT-PALLET', '托盘', '1200×1000×150', 18, 800, 8, '1200×1000×150', '启用', '整托出入库', '陈钱宽');

-- 载具台账：在库载具与库位一一对应（t_carrier.location_code），在车/在途无库位
INSERT IGNORE INTO t_carrier (code, name, type_code, size_mm, rated_load_kg, zone_code, location_code, use_status, enabled, box_spec, remark, operator) VALUES
('CR-0001', '周转箱 001', 'CT-TURN', '600×400×280', 30, 'ZONE-A01', 'LOC-A01-01-01', '在库', '停用', '600×400×280', NULL, '陈钱宽'),
('CR-0002', '小件箱 002', 'CT-SMALL', '400×300×200', 15, 'ZONE-A01', 'LOC-A01-01-02', '在库', '启用', '400×300×200', NULL, '陈钱宽'),
('CR-0003', '纸箱 003', 'CT-CARTON', '500×400×300', 20, 'ZONE-A01', 'LOC-A01-01-03', '在库', '启用', '500×400×300', NULL, '陈钱宽'),
('CR-0004', '料盘 004', 'CT-REEL', 'φ350×120', 25, 'ZONE-A01', 'LOC-A01-01-04', '在库', '启用', 'φ350×120', NULL, '陈钱宽'),
('CR-0005', '周转箱 005', 'CT-TURN', '600×400×280', 30, 'ZONE-A01', 'LOC-A01-01-05', '在库', '启用', '600×400×280', NULL, '陈钱宽'),
('CR-0006', '小件箱 006', 'CT-SMALL', '400×300×200', 15, 'ZONE-A01', 'LOC-A01-01-06', '在库', '启用', '400×300×200', NULL, '陈钱宽'),
('CR-0007', '纸箱 007', 'CT-CARTON', '500×400×300', 20, 'ZONE-A01', 'LOC-A01-01-07', '在库', '启用', '500×400×300', NULL, '陈钱宽'),
('CR-0008', '料盘 008', 'CT-REEL', 'φ350×120', 25, 'ZONE-A01', 'LOC-A01-01-08', '在库', '启用', 'φ350×120', NULL, '陈钱宽'),
('CR-0009', '周转箱 009', 'CT-TURN', '600×400×280', 30, 'ZONE-A01', 'LOC-A01-01-09', '在库', '启用', '600×400×280', NULL, '陈钱宽'),
('CR-0010', '小件箱 010', 'CT-SMALL', '400×300×200', 15, 'ZONE-A01', 'LOC-A01-01-10', '在库', '启用', '400×300×200', NULL, '陈钱宽'),
('CR-0011', '纸箱 011', 'CT-CARTON', '500×400×300', 20, 'ZONE-A01', 'LOC-A01-01-11', '在库', '启用', '500×400×300', NULL, '陈钱宽'),
('CR-0012', '料盘 012', 'CT-REEL', 'φ350×120', 25, 'ZONE-A01', 'LOC-A01-01-12', '在库', '启用', 'φ350×120', NULL, '陈钱宽'),
('CR-0013', '周转箱 013', 'CT-TURN', '600×400×280', 30, 'ZONE-A01', 'LOC-A01-02-01', '在库', '启用', '600×400×280', NULL, '陈钱宽'),
('CR-0014', '小件箱 014', 'CT-SMALL', '400×300×200', 15, 'ZONE-A01', 'LOC-A01-02-02', '在库', '启用', '400×300×200', NULL, '陈钱宽'),
('CR-0015', '纸箱 015', 'CT-CARTON', '500×400×300', 20, 'ZONE-A01', 'LOC-A01-02-03', '在库', '启用', '500×400×300', NULL, '陈钱宽'),
('CR-0016', '料盘 016', 'CT-REEL', 'φ350×120', 25, 'ZONE-A01', 'LOC-A01-02-04', '在库', '启用', 'φ350×120', NULL, '陈钱宽'),
('CR-0017', '周转箱 017', 'CT-TURN', '600×400×280', 30, 'ZONE-A01', 'LOC-A01-02-05', '在库', '启用', '600×400×280', NULL, '陈钱宽'),
('CR-0018', '小件箱 018', 'CT-SMALL', '400×300×200', 15, 'ZONE-A01', 'LOC-A01-02-06', '在库', '启用', '400×300×200', NULL, '陈钱宽'),
('CR-0019', '纸箱 019', 'CT-CARTON', '500×400×300', 20, 'ZONE-A01', 'LOC-A01-02-07', '在库', '启用', '500×400×300', NULL, '陈钱宽'),
('CR-0020', '料盘 020', 'CT-REEL', 'φ350×120', 25, 'ZONE-A01', 'LOC-A01-02-08', '在库', '启用', 'φ350×120', NULL, '陈钱宽'),
('CR-0021', '周转箱 021', 'CT-TURN', '600×400×280', 30, 'ZONE-A01', 'LOC-A01-02-09', '在库', '启用', '600×400×280', NULL, '陈钱宽'),
('CR-0022', '小件箱 022', 'CT-SMALL', '400×300×200', 15, 'ZONE-A01', 'LOC-A01-02-10', '在库', '启用', '400×300×200', NULL, '陈钱宽'),
('CR-0023', '纸箱 023', 'CT-CARTON', '500×400×300', 20, 'ZONE-A01', 'LOC-A01-02-11', '在库', '启用', '500×400×300', NULL, '陈钱宽'),
('CR-0024', '料盘 024', 'CT-REEL', 'φ350×120', 25, 'ZONE-A01', 'LOC-A01-02-12', '在库', '启用', 'φ350×120', NULL, '陈钱宽'),
('CR-0025', '周转箱 025', 'CT-TURN', '600×400×280', 30, 'ZONE-A01', 'LOC-A01-03-01', '在库', '启用', '600×400×280', NULL, '陈钱宽'),
('CR-0026', '小件箱 026', 'CT-SMALL', '400×300×200', 15, 'ZONE-A01', 'LOC-A01-03-02', '在库', '启用', '400×300×200', NULL, '陈钱宽'),
('CR-0027', '纸箱 027', 'CT-CARTON', '500×400×300', 20, 'ZONE-A01', 'LOC-A01-03-03', '在库', '启用', '500×400×300', NULL, '陈钱宽'),
('CR-0028', '料盘 028', 'CT-REEL', 'φ350×120', 25, 'ZONE-A01', 'LOC-A01-03-04', '在库', '启用', 'φ350×120', NULL, '陈钱宽'),
('CR-0029', '周转箱 029', 'CT-TURN', '600×400×280', 30, 'ZONE-A01', 'LOC-A01-03-05', '在库', '启用', '600×400×280', NULL, '陈钱宽'),
('CR-0030', '小件箱 030', 'CT-SMALL', '400×300×200', 15, 'ZONE-A01', 'LOC-A01-03-06', '在库', '启用', '400×300×200', NULL, '陈钱宽'),
('CR-0031', '纸箱 031', 'CT-CARTON', '500×400×300', 20, 'ZONE-A01', NULL, '在车', '启用', '500×400×300', NULL, '陈钱宽'),
('CR-0032', '料盘 032', 'CT-REEL', 'φ350×120', 25, 'ZONE-A01', NULL, '在车', '启用', 'φ350×120', NULL, '陈钱宽'),
('CR-0033', '周转箱 033', 'CT-TURN', '600×400×280', 30, 'ZONE-A01', NULL, '在车', '启用', '600×400×280', NULL, '陈钱宽'),
('CR-0034', '小件箱 034', 'CT-SMALL', '400×300×200', 15, 'ZONE-A01', NULL, '在途', '启用', '400×300×200', NULL, '陈钱宽'),
('CR-0035', '纸箱 035', 'CT-CARTON', '500×400×300', 20, 'ZONE-A01', NULL, '在途', '启用', '500×400×300', NULL, '陈钱宽'),
('CR-0036', '料盘 036', 'CT-REEL', 'φ350×120', 25, 'ZONE-A01', NULL, '停用', '启用', 'φ350×120', NULL, '陈钱宽');

-- 库存：一个库位最多一个载具（uk_stock_loc）；空闲行无载具、箱数为 0
INSERT IGNORE INTO t_stock (location_code, warehouse_code, zone_code, carrier_code, carrier_type, material_code, box_count, in_time, stock_status, source, last_change) VALUES
('LOC-A01-01-01', 'WH-01', 'ZONE-A01', 'CR-0001', 'CT-TURN', 'MAT-1001', 1, '2026-11-24 08:00:00', '占用', '手动补录', '2026-11-24 08:00:00'),
('LOC-A01-01-02', 'WH-01', 'ZONE-A01', 'CR-0002', 'CT-SMALL', 'MAT-1002', 2, '2026-11-25 09:07:00', '占用', '入库任务', '2026-11-25 09:07:00'),
('LOC-A01-01-03', 'WH-01', 'ZONE-A01', 'CR-0003', 'CT-CARTON', 'MAT-1003', 3, '2026-11-26 10:14:00', '占用', '入库任务', '2026-11-26 10:14:00'),
('LOC-A01-01-04', 'WH-01', 'ZONE-A01', 'CR-0004', 'CT-REEL', 'MAT-1005', 4, '2026-11-24 11:21:00', '占用', '入库任务', '2026-11-24 11:21:00'),
('LOC-A01-01-05', 'WH-01', 'ZONE-A01', 'CR-0005', 'CT-TURN', 'MAT-1008', 5, '2026-11-25 12:28:00', '占用', '入库任务', '2026-11-25 12:28:00'),
('LOC-A01-01-06', 'WH-01', 'ZONE-A01', 'CR-0006', 'CT-SMALL', 'MAT-1011', 6, '2026-11-26 13:35:00', '占用', '手动补录', '2026-11-26 13:35:00'),
('LOC-A01-01-07', 'WH-01', 'ZONE-A01', 'CR-0007', 'CT-CARTON', 'MAT-1012', 1, '2026-11-24 14:42:00', '占用', '入库任务', '2026-11-24 14:42:00'),
('LOC-A01-01-08', 'WH-01', 'ZONE-A01', 'CR-0008', 'CT-REEL', 'MAT-2001', 2, '2026-11-25 15:49:00', '占用', '入库任务', '2026-11-25 15:49:00'),
('LOC-A01-01-09', 'WH-01', 'ZONE-A01', 'CR-0009', 'CT-TURN', 'MAT-2004', 3, '2026-11-26 16:56:00', '占用', '入库任务', '2026-11-26 16:56:00'),
('LOC-A01-01-10', 'WH-01', 'ZONE-A01', 'CR-0010', 'CT-SMALL', 'MAT-3002', 4, '2026-11-24 08:03:00', '占用', '入库任务', '2026-11-24 08:03:00'),
('LOC-A01-01-11', 'WH-01', 'ZONE-A01', 'CR-0011', 'CT-CARTON', 'MAT-1001', 5, '2026-11-25 09:10:00', '占用', '手动补录', '2026-11-25 09:10:00'),
('LOC-A01-01-12', 'WH-01', 'ZONE-A01', 'CR-0012', 'CT-REEL', 'MAT-1002', 6, '2026-11-26 10:17:00', '占用', '入库任务', '2026-11-26 10:17:00'),
('LOC-A01-02-01', 'WH-01', 'ZONE-A01', 'CR-0013', 'CT-TURN', 'MAT-1003', 1, '2026-11-24 11:24:00', '占用', '入库任务', '2026-11-24 11:24:00'),
('LOC-A01-02-02', 'WH-01', 'ZONE-A01', 'CR-0014', 'CT-SMALL', 'MAT-1005', 2, '2026-11-25 12:31:00', '占用', '入库任务', '2026-11-25 12:31:00'),
('LOC-A01-02-03', 'WH-01', 'ZONE-A01', 'CR-0015', 'CT-CARTON', 'MAT-1008', 3, '2026-11-26 13:38:00', '占用', '入库任务', '2026-11-26 13:38:00'),
('LOC-A01-02-04', 'WH-01', 'ZONE-A01', 'CR-0016', 'CT-REEL', 'MAT-1011', 4, '2026-11-24 14:45:00', '占用', '手动补录', '2026-11-24 14:45:00'),
('LOC-A01-02-05', 'WH-01', 'ZONE-A01', 'CR-0017', 'CT-TURN', 'MAT-1012', 5, '2026-11-25 15:52:00', '占用', '入库任务', '2026-11-25 15:52:00'),
('LOC-A01-02-06', 'WH-01', 'ZONE-A01', 'CR-0018', 'CT-SMALL', 'MAT-2001', 6, '2026-11-26 16:59:00', '占用', '入库任务', '2026-11-26 16:59:00'),
('LOC-A01-02-07', 'WH-01', 'ZONE-A01', 'CR-0019', 'CT-CARTON', 'MAT-2004', 1, '2026-11-24 08:06:00', '占用', '入库任务', '2026-11-24 08:06:00'),
('LOC-A01-02-08', 'WH-01', 'ZONE-A01', 'CR-0020', 'CT-REEL', 'MAT-3002', 2, '2026-11-25 09:13:00', '占用', '入库任务', '2026-11-25 09:13:00'),
('LOC-A01-02-09', 'WH-01', 'ZONE-A01', 'CR-0021', 'CT-TURN', 'MAT-1001', 3, '2026-11-26 10:20:00', '占用', '手动补录', '2026-11-26 10:20:00'),
('LOC-A01-02-10', 'WH-01', 'ZONE-A01', 'CR-0022', 'CT-SMALL', 'MAT-1002', 4, '2026-11-24 11:27:00', '占用', '入库任务', '2026-11-24 11:27:00'),
('LOC-A01-02-11', 'WH-01', 'ZONE-A01', 'CR-0023', 'CT-CARTON', 'MAT-1003', 5, '2026-11-25 12:34:00', '占用', '入库任务', '2026-11-25 12:34:00'),
('LOC-A01-02-12', 'WH-01', 'ZONE-A01', 'CR-0024', 'CT-REEL', 'MAT-1005', 6, '2026-11-26 13:41:00', '占用', '入库任务', '2026-11-26 13:41:00'),
('LOC-A01-03-01', 'WH-01', 'ZONE-A01', 'CR-0025', 'CT-TURN', 'MAT-1008', 1, '2026-11-24 14:48:00', '占用', '入库任务', '2026-11-24 14:48:00'),
('LOC-A01-03-02', 'WH-01', 'ZONE-A01', 'CR-0026', 'CT-SMALL', 'MAT-1011', 2, '2026-11-25 15:55:00', '占用', '手动补录', '2026-11-25 15:55:00'),
('LOC-A01-03-03', 'WH-01', 'ZONE-A01', 'CR-0027', 'CT-CARTON', 'MAT-1012', 3, '2026-11-26 16:02:00', '占用', '入库任务', '2026-11-26 16:02:00'),
('LOC-A01-03-04', 'WH-01', 'ZONE-A01', 'CR-0028', 'CT-REEL', 'MAT-2001', 4, '2026-11-24 08:09:00', '占用', '入库任务', '2026-11-24 08:09:00'),
('LOC-A01-03-05', 'WH-01', 'ZONE-A01', 'CR-0029', 'CT-TURN', 'MAT-2004', 5, '2026-11-25 09:16:00', '占用', '入库任务', '2026-11-25 09:16:00'),
('LOC-A01-03-06', 'WH-01', 'ZONE-A01', 'CR-0030', 'CT-SMALL', 'MAT-3002', 6, '2026-11-26 10:23:00', '占用', '入库任务', '2026-11-26 10:23:00'),
('LOC-A01-03-07', 'WH-01', 'ZONE-A01', NULL, NULL, 'MAT-1005', 2, '2026-11-26 19:30:00', '锁定', '盘点锁定', '2026-11-26 19:30:00'),
('LOC-A01-03-08', 'WH-01', 'ZONE-A01', NULL, NULL, 'MAT-1008', 2, '2026-11-26 19:30:00', '锁定', '盘点锁定', '2026-11-26 19:30:00'),
('LOC-A01-03-09', 'WH-01', 'ZONE-A01', NULL, NULL, 'MAT-1011', 2, '2026-11-26 19:30:00', '锁定', '盘点锁定', '2026-11-26 19:30:00'),
('LOC-A01-03-10', 'WH-01', 'ZONE-A01', NULL, NULL, 'MAT-1012', 2, '2026-11-26 19:30:00', '锁定', '盘点锁定', '2026-11-26 19:30:00'),
('LOC-A01-03-11', 'WH-01', 'ZONE-A01', NULL, NULL, NULL, 0, NULL, '空闲', '—', NULL),
('LOC-A01-03-12', 'WH-01', 'ZONE-A01', NULL, NULL, NULL, 0, NULL, '空闲', '—', NULL),
('LOC-A01-04-01', 'WH-01', 'ZONE-A01', NULL, NULL, NULL, 0, NULL, '空闲', '—', NULL),
('LOC-A01-04-02', 'WH-01', 'ZONE-A01', NULL, NULL, NULL, 0, NULL, '空闲', '—', NULL),
('LOC-A01-04-03', 'WH-01', 'ZONE-A01', NULL, NULL, NULL, 0, NULL, '空闲', '—', NULL),
('LOC-A01-04-04', 'WH-01', 'ZONE-A01', NULL, NULL, NULL, 0, NULL, '空闲', '—', NULL),
('LOC-A01-04-05', 'WH-01', 'ZONE-A01', NULL, NULL, NULL, 0, NULL, '空闲', '—', NULL),
('LOC-A01-04-06', 'WH-01', 'ZONE-A01', NULL, NULL, NULL, 0, NULL, '空闲', '—', NULL),
('LOC-A01-04-07', 'WH-01', 'ZONE-A01', NULL, NULL, NULL, 0, NULL, '空闲', '—', NULL),
('LOC-A01-04-08', 'WH-01', 'ZONE-A01', NULL, NULL, NULL, 0, NULL, '空闲', '—', NULL),
('LOC-A01-04-09', 'WH-01', 'ZONE-A01', NULL, NULL, NULL, 0, NULL, '空闲', '—', NULL),
('LOC-A01-04-10', 'WH-01', 'ZONE-A01', NULL, NULL, NULL, 0, NULL, '空闲', '—', NULL),
('LOC-A01-04-11', 'WH-01', 'ZONE-A01', NULL, NULL, NULL, 0, NULL, '空闲', '—', NULL),
('LOC-A01-04-12', 'WH-01', 'ZONE-A01', NULL, NULL, NULL, 0, NULL, '空闲', '—', NULL),
('LOC-A01-05-01', 'WH-01', 'ZONE-A01', NULL, NULL, NULL, 0, NULL, '空闲', '—', NULL),
('LOC-A01-05-02', 'WH-01', 'ZONE-A01', NULL, NULL, NULL, 0, NULL, '空闲', '—', NULL),
('LOC-A01-05-03', 'WH-01', 'ZONE-A01', NULL, NULL, NULL, 0, NULL, '空闲', '—', NULL),
('LOC-A01-05-04', 'WH-01', 'ZONE-A01', NULL, NULL, NULL, 0, NULL, '空闲', '—', NULL);

-- 台账补全：结构形式属策略配置项（取值对齐前端 SHELF_STYLES），备注/操作人用于审计展示
UPDATE t_shelf_model SET model_style = CASE code
  WHEN 'SH-A' THEN '料箱式'
  WHEN 'SH-B' THEN '托盘式'
  WHEN 'MH-C' THEN '托盘式'
  WHEN 'MH-D' THEN '地堆'
  ELSE model_style END
WHERE model_style IS NULL OR model_style = '';

UPDATE t_zone SET remark = CASE code
  WHEN 'ZONE-A01' THEN '拣选主作业区，配 SH-A01 / SH-A02 两列货架'
  WHEN 'ZONE-B01' THEN '补货上架区，配 SH-B01 / SH-B02'
  WHEN 'ZONE-C01' THEN '高位货架存储区，单列 8 库位'
  WHEN 'ZONE-D01' THEN '2F 高层存储区，配 MH-D01'
  WHEN 'ZONE-CG01' THEN '充电桩集中停靠区，机器人低电返航目标'
  WHEN 'ZONE-2F01' THEN '成品下线暂存，按波次周转'
  WHEN 'ZONE-BF01' THEN '备件缓存，波次间临时存放'
  WHEN 'ZONE-RJ01' THEN '返修 / 待检件隔离区，不参与正常派单'
  ELSE remark END
WHERE remark IS NULL OR remark = '';
UPDATE t_zone SET operator = CASE warehouse_code WHEN 'WH-01' THEN '张伟' WHEN 'WH-02' THEN '李娜' ELSE '陈钱宽' END
WHERE operator IS NULL;

UPDATE t_shelf SET remark = CASE code
  WHEN 'SH-A01' THEN 'A 区拣选主力货架，5 层 60 库位'
  WHEN 'SH-A02' THEN 'A 区拣选主力货架，与 A01 同规格'
  WHEN 'SH-B01' THEN '补货暂存货架，4 层 40 库位'
  WHEN 'SH-B02' THEN '补货暂存货架，与 B01 同规格'
  WHEN 'MH-C01' THEN 'C 区高位存储，单层 8 库位'
  WHEN 'MH-D01' THEN '2F 高层存储，单层 8 库位'
  ELSE remark END
WHERE remark IS NULL OR remark = '';
UPDATE t_shelf SET operator = CASE zone_code WHEN 'ZONE-A01' THEN '张伟' WHEN 'ZONE-B01' THEN '李娜' ELSE '陈钱宽' END
WHERE operator IS NULL;

-- 载具备注回填：接口按 non_null 序列化，备注为空会导致页面列整列空白
UPDATE t_carrier SET remark = CASE use_status
  WHEN '在库' THEN '在库位待命，可用于拣选出库'
  WHEN '在车' THEN '机器人背负执行搬运中'
  WHEN '在途' THEN '已出库在途，回库后重新上架'
  WHEN '停用' THEN '设备检修停用，不参与派单'
  ELSE remark END
WHERE remark IS NULL OR remark = '';
UPDATE t_carrier SET operator = '陈钱宽' WHERE operator IS NULL;

-- 机器人型号：code 对齐 t_robot.model_code（QC-A / QC-B 现有台账在用）
-- 注意：本体载货位不再放在型号上，改由「自身库配置」按型号维护层×行×列模板（见 t_self_slot）
INSERT IGNORE INTO t_robot_model (code, name, wheel_type, size_mm, chassis_rotate_mm, top_idle_mm, top_work_mm, rated_load_kg, speed_mps, battery_ah, charge_mode, charge_position, fit_pile_model, auto_dispatch, status, remark, operator) VALUES
('QC-A', '青龙一号（潜伏顶升）', '两轮差速', '1145*720*1250', 1145, 'R≤680', 'R≤1250', 500.00, 1.20, 48, '自动对接接触式', '侧充', 'CHG-MODEL-A1', '是', '启用', 'A 区拣选主力机型，顶升托盘至货架完成取放', '陈钱宽'),
('QC-B', '青龙二号（背负式）', '四轮差速', '1250*900*600', 1250, 'R≤900', 'R≤1500', 800.00, 1.00, 60, '自动对接接触式', '尾充', 'CHG-MODEL-B2', '是', '启用', 'B 区补货机型，背负料箱直接对接输送线', '张伟'),
('QC-C', '青龙三号（料箱机器人）', '麦克纳姆轮', '1000*700*1100', 1000, 'R≤600', 'R≤1850', 300.00, 1.50, 40, '自动对接无线', '侧充', 'CHG-MODEL-A1', '是', '启用', '高位货架料箱取放，支持横移与原地旋转', '陈钱宽'),
('QC-D', '重载搬运车', '四轮差速', '1600*1200*700', 1600, 'R≤1200', 'R≤1200', 1200.00, 0.80, 80, '换电', '不适用', 'CHG-MODEL-C3', '否', '启用', '整托搬运，换电模式 24h 连续作业', '刘强'),
('QC-E', '轻载分拣车', '两轮差速', '900*600*1000', 900, 'R≤500', 'R≤1000', 100.00, 1.80, 24, '手动插枪', '不适用', NULL, '是', '停用', '早期试制机型，已停止派单，仅留档', '刘强');

-- 目标对象配置：型号能承载哪些载具类型（uk_target_model_type 保证不重复）
INSERT IGNORE INTO t_robot_target (model_code, carrier_type_code, status, remark, operator) VALUES
('QC-A', 'CT-TURN', '启用', '周转箱直接顶升，最常用组合', '陈钱宽'),
('QC-A', 'CT-SMALL', '启用', '小箱型需加装限位挡块', '陈钱宽'),
('QC-A', 'CT-PALLET', '启用', '单托盘满垛，注意额定载重上限 500kg', '张伟'),
('QC-B', 'CT-CARTON', '启用', '纸箱背负，配防滑垫', '张伟'),
('QC-B', 'CT-TALL', '启用', '高箱型需确认上装作业范围 R≤1500', '张伟'),
('QC-B', 'CT-PALLET', '停用', '满载托盘超出额定载重，暂停派单', '李娜'),
('QC-C', 'CT-SMALL', '启用', '高位料箱取放主力组合', '陈钱宽'),
('QC-C', 'CT-REEL', '启用', '卷料需专用抱夹，取放前二次确认', '陈钱宽'),
('QC-D', 'CT-PALLET', '启用', '整托重载搬运唯一组合', '刘强'),
('QC-E', 'CT-TURN', '停用', '机型已停用，配置仅留档', '刘强');

-- 自身库位：按「机器人型号」维护载货位模板（同型号机器人共用），位置 = 层 × 层内行 × 层内列
-- 编码规则 SLF-{型号编码去连字符}-{层}-{行}-{列}；lock_rule ∈ 不锁定/取放箱时锁定/常驻锁定
-- 这里给 QC-A 铺 3 层、每层 1 行 × 2 列（共 6 格）；QC-B 铺 2 层、每层 2 行 × 2 列（共 8 格）
INSERT IGNORE INTO t_self_slot (wh_code, slot_code, model_code, layer, grid_row, grid_col, lock_rule, remark, operator)
WITH RECURSIVE seq AS (
  SELECT 1 AS n
  UNION ALL
  SELECT n + 1 FROM seq WHERE n < 20
)
SELECT 'WH-01',
       CONCAT('SLF-QCA-', CEIL(seq.n / 2), '-1-', MOD(seq.n - 1, 2) + 1),
       'QC-A', CEIL(seq.n / 2), 1, MOD(seq.n - 1, 2) + 1,
       '取放箱时锁定', 'QC-A 每层 1 行 2 列模板', '系统'
FROM seq WHERE seq.n <= 6;

INSERT IGNORE INTO t_self_slot (wh_code, slot_code, model_code, layer, grid_row, grid_col, lock_rule, remark, operator)
WITH RECURSIVE seq AS (
  SELECT 1 AS n
  UNION ALL
  SELECT n + 1 FROM seq WHERE n < 20
)
SELECT 'WH-01',
       CONCAT('SLF-QCB-', CEIL(seq.n / 4), '-', CEIL(MOD(seq.n - 1, 4) / 2) + 1, '-', MOD(seq.n - 1, 2) + 1),
       'QC-B', CEIL(seq.n / 4), CEIL(MOD(seq.n - 1, 4) / 2) + 1, MOD(seq.n - 1, 2) + 1,
       '取放箱时锁定', 'QC-B 每层 2 行 2 列模板', '系统'
FROM seq WHERE seq.n <= 8;

-- 角色：菜单/按钮计数与权限点维护页保持同一口径
INSERT IGNORE INTO t_role (code, name, data_scope, menu_count, button_count, status, remark, operator) VALUES
('ROLE-ADMIN', '系统管理员', '全部数据', 22, 86, '启用', '全部菜单与按钮，可维护用户角色', '陈钱宽'),
('ROLE-WH-MGR', '仓储主管', '本仓', 18, 52, '启用', '本仓主数据 + 任务调度，不能维护用户', '陈钱宽'),
('ROLE-OP', '库内作业员', '本仓', 9, 18, '启用', '任务执行与作业日志查看，主数据只读', '张伟'),
('ROLE-DEVICE', '设备运维', '本仓', 7, 15, '启用', '机器人/充电桩/地图维护，可远程恢复', '刘强'),
('ROLE-VIEW', '只读访客', '本仓', 6, 0, '启用', '仅查询类接口，全部写操作按钮隐藏', '李娜');

-- 用户：口令统一为初始口令摘要（SHA-256），首次登录后应强制修改
INSERT IGNORE INTO t_user (account, name, role_code, dept, org, visible_warehouses, phone, expire_at, pwd_hash, pwd_updated_at, last_login, login_count, status, remark, operator) VALUES
('admin', '陈钱宽', 'ROLE-ADMIN', '信息技术部', '总部', '全部仓库', '13800000001', '2027-12-31', 'c47acba4ca3a23dd269fb7e95394ec37c401db8273c25f4ea9e1bdf96a1ee15c', '2026-11-20 09:00:00', '2026-11-27 08:12:00', 426, '启用', '系统内置管理员，不允许删除或停用', '陈钱宽'),
('zhangwei', '张伟', 'ROLE-WH-MGR', '仓储部', '华东仓', 'WH-01 / WH-02', '13800000002', '2027-06-30', 'c47acba4ca3a23dd269fb7e95394ec37c401db8273c25f4ea9e1bdf96a1ee15c', '2026-09-01 10:00:00', '2026-11-27 07:58:00', 312, '启用', 'A 区 / B 区现场负责人', '陈钱宽'),
('lina', '李娜', 'ROLE-OP', '仓储部', '华东仓', 'WH-01', '13800000003', '2027-03-31', 'c47acba4ca3a23dd269fb7e95394ec37c401db8273c25f4ea9e1bdf96a1ee15c', '2026-08-15 14:20:00', '2026-11-26 18:40:00', 208, '启用', 'B 区补货上架作业员', '张伟'),
('wangfang', '王芳', 'ROLE-OP', '仓储部', '华东仓', 'WH-01', '13800000004', '2027-03-31', 'c47acba4ca3a23dd269fb7e95394ec37c401db8273c25f4ea9e1bdf96a1ee15c', '2026-08-15 14:22:00', '2026-11-26 17:05:00', 176, '启用', 'A 区拣选作业员', '张伟'),
('liuqiang', '刘强', 'ROLE-DEVICE', '设备部', '总部', '全部仓库', '13800000005', '2028-01-31', 'c47acba4ca3a23dd269fb7e95394ec37c401db8273c25f4ea9e1bdf96a1ee15c', '2026-07-02 09:30:00', '2026-11-27 09:01:00', 521, '启用', '机器人 / 充电桩 / 地图维护责任人', '陈钱宽'),
('sunqi', '孙琪', 'ROLE-VIEW', '运营部', '总部', '全部仓库', '13800000006', '2027-09-30', 'c47acba4ca3a23dd269fb7e95394ec37c401db8273c25f4ea9e1bdf96a1ee15c', '2026-10-08 11:10:00', '2026-11-25 15:22:00', 64, '启用', '数据分析只读账号，不参与现场操作', '陈钱宽'),
('zhaolei', '赵磊', 'ROLE-OP', '仓储部', '华南仓', 'WH-02', '13800000007', '2026-11-30', 'c47acba4ca3a23dd269fb7e95394ec37c401db8273c25f4ea9e1bdf96a1ee15c', '2026-06-01 09:00:00', '2026-11-10 08:30:00', 97, '停用', '已调岗至华南仓，账号暂停使用', '陈钱宽'),
('chenxi', '陈曦', 'ROLE-WH-MGR', '仓储部', '华南仓', 'WH-02', '13800000008', '2027-04-30', 'c47acba4ca3a23dd269fb7e95394ec37c401db8273c25f4ea9e1bdf96a1ee15c', '2026-05-20 16:40:00', '2026-11-19 10:02:00', 143, '锁定', '连续 5 次口令错误触发锁定，待管理员解锁', '陈钱宽');

-- 机器人状态上报日志（P29）：level ∈ ERROR/WARN/INFO/DEBUG，source ∈ 下位机/Robot OS/WCS
INSERT IGNORE INTO t_robot_status_log (id, report_time, level, robot_code, report_type, status_code, content, task_no, source, detail) VALUES
(1,  '2026-11-26 18:52:41', 'ERROR', 'RBT-03', '故障码', 'E-204', '双腕相机识别失败 3 次，本体停机；保持现场占用，需人工清错后方可复位', 'RTK-0107', '下位机', '下层报文：{"seq":10241,"can_id":"0x18F","err":204,"retry":3}'),
(2,  '2026-11-26 18:52:39', 'WARN',  'RBT-03', '扫码', 'SCAN-RETRY', '第 2 次读码失败，进入第 3 次重试（重试上限 3 次，间隔 800 ms）', 'RTK-0107', '下位机', NULL),
(3,  '2026-11-26 18:52:30', 'INFO',  'RBT-01', '任务状态', 'TASK-RUN', '取箱动作开始，目标库位 LOC-A01-03-03，双臂协同就绪', 'RTK-0104', 'Robot OS', NULL),
(4,  '2026-11-26 18:52:28', 'DEBUG', 'RBT-01', '位姿', 'POSE', 'x=200 y=330 θ=180°，与停靠点偏差 6 mm（容差 30 mm）', 'RTK-0104', '下位机', '{"x":200,"y":330,"theta":180,"dev":6}'),
(5,  '2026-11-26 18:52:12', 'WARN',  'RBT-02', '电量', 'BAT-LOW', '电量 18%，低于最低接单电量 25%，按 CHG-RUL-001 自动转回充', NULL, 'Robot OS', NULL),
(6,  '2026-11-26 18:51:58', 'ERROR', 'RBT-05', '充电', 'CHG-FAIL', '充电桩 PILE-B01 握手失败，重试 3 次后放弃并推送告警', NULL, 'Robot OS', NULL),
(7,  '2026-11-26 18:51:40', 'INFO',  'RBT-07', '心跳', 'HB-OK', '心跳正常，运行态 空闲，位姿稳定在待命点', NULL, '下位机', NULL),
(8,  '2026-11-26 18:51:30', 'DEBUG', 'RBT-08', '位姿', 'POSE', 'x=900 y=350 θ=180°，东主干道中段，线速度 1.1 m/s', 'RTK-0106', '下位机', NULL),
(9,  '2026-11-26 18:51:05', 'ERROR', 'RBT-03', '急停', 'ESTOP', '本体急停按钮触发，全部动作立即停止；任务与点位占用保持不释放', 'RTK-0107', '下位机', '{"estop":1,"hold_task":true,"hold_point":true}'),
(10, '2026-11-26 18:50:47', 'INFO',  'RBT-03', '故障码', 'E-RESET', '人工清错完成，本体自检通过，恢复为急停前运行态', 'RTK-0107', 'Robot OS', NULL),
(11, '2026-11-26 18:50:22', 'WARN',  'RBT-08', '交通', 'TRAFFIC-REROUTE', '前方点位被 RBT-01 占用，按绕行策略改道，路径增加 18 m', 'RTK-0106', 'Robot OS', NULL),
(12, '2026-11-26 18:50:03', 'INFO',  'RBT-01', '任务状态', 'TASK-STEP', '第 3/5 箱取箱完成，箱码 BOX-88230115 校验通过', 'RTK-0104', 'Robot OS', NULL),
(13, '2026-11-26 18:49:58', 'DEBUG', 'RBT-01', '扫码', 'SCAN-OK', '读码耗时 46 ms，置信度 0.98，箱码 BOX-88230115', 'RTK-0104', '下位机', NULL),
(14, '2026-11-26 18:49:31', 'ERROR', 'RBT-05', '故障码', 'E-118', '电池管理系统通讯中断（CAN 丢帧率 12%），转停用待检', NULL, '下位机', '{"can_loss":0.12,"code":118}'),
(15, '2026-11-26 18:49:12', 'INFO',  'RBT-05', '充电', 'CHG-START', '开始充电，当前电量 12%，目标 90%，预计 22 min', NULL, 'Robot OS', NULL),
(16, '2026-11-26 18:48:56', 'WARN',  'RBT-07', '任务状态', 'TASK-IDLE', '待命超过 30 min，按「待命超时」策略归巢断电待机', NULL, 'Robot OS', NULL),
(17, '2026-11-26 18:48:40', 'DEBUG', 'RBT-07', '心跳', 'HB-DBG', '心跳包 200 ms 抖动 3 ms，链路质量良好', NULL, '下位机', NULL),
(18, '2026-11-26 18:48:19', 'INFO',  'RBT-08', '任务状态', 'TASK-ASSIGN', '接单 RTK-0106，起点东主干道中段，终点南主干道 → 电梯口', 'RTK-0106', 'Robot OS', NULL),
(19, '2026-11-26 18:47:52', 'ERROR', 'RBT-02', '充电', 'CHG-ABORT', '充电中被调度打断，按「充电优先」策略拒绝本次派单', NULL, 'Robot OS', NULL),
(20, '2026-11-26 18:47:30', 'INFO',  'RBT-01', '电量', 'BAT-OK', '电量 82%，满足接单阈值，参与派单候选', 'RTK-0104', 'Robot OS', NULL),
(21, '2026-11-26 18:46:48', 'WARN',  'RBT-01', '位姿', 'POSE-DEV', '与目标点位横向偏差 38 mm，超出停靠容差 30 mm，执行二次对位', 'RTK-0104', '下位机', NULL),
(22, '2026-11-26 18:46:20', 'INFO',  'RBT-03', '任务状态', 'TASK-SUSPEND', '任务 RTK-0107 挂起（异常不可自恢复），等待人工处置', 'RTK-0107', 'Robot OS', NULL),
(23, '2026-11-26 18:45:57', 'DEBUG', 'RBT-08', '交通', 'TRAFFIC-DBG', '前方 5 点位预占成功，通行令牌已获取', 'RTK-0106', 'Robot OS', NULL),
(24, '2026-11-26 18:45:12', 'INFO',  'RBT-06', '任务状态', 'TASK-DONE', '任务 RTK-0105 放箱完成，载具 CR-0003 已入库位 LOC-B02-01-02', 'RTK-0105', 'Robot OS', NULL);

-- 角色权限（P20 权限维护）：MENU:{P编号} 菜单可见，BTN:{P编号}:{动作} 按钮可操作
-- 系统管理员为内置角色，接口侧按「全量」返回，不落库
DELETE FROM t_role_permission WHERE role_code <> 'ROLE-ADMIN';
INSERT IGNORE INTO t_role_permission (role_code, perm_code)
SELECT 'ROLE-WH-MGR', CONCAT('MENU:', code) FROM (
  SELECT 'P26' code UNION ALL SELECT 'P21' UNION ALL SELECT 'P22' UNION ALL SELECT 'P06'
  UNION ALL SELECT 'P28' UNION ALL SELECT 'P23' UNION ALL SELECT 'P24' UNION ALL SELECT 'P08'
  UNION ALL SELECT 'P17' UNION ALL SELECT 'P07' UNION ALL SELECT 'P01' UNION ALL SELECT 'P02'
  UNION ALL SELECT 'P15' UNION ALL SELECT 'P03' UNION ALL SELECT 'P29' UNION ALL SELECT 'P04'
  UNION ALL SELECT 'P12' UNION ALL SELECT 'P27' UNION ALL SELECT 'P11' UNION ALL SELECT 'P09'
  UNION ALL SELECT 'P14' UNION ALL SELECT 'P10'
) m;
INSERT IGNORE INTO t_role_permission (role_code, perm_code)
SELECT 'ROLE-WH-MGR', CONCAT('BTN:', code, ':', act) FROM (
  SELECT 'P21' code, 'VIEW' act UNION ALL SELECT 'P21','CREATE' UNION ALL SELECT 'P21','EDIT' UNION ALL SELECT 'P21','TOGGLE'
  UNION ALL SELECT 'P22','VIEW' UNION ALL SELECT 'P22','CREATE' UNION ALL SELECT 'P22','EDIT' UNION ALL SELECT 'P22','TOGGLE'
  UNION ALL SELECT 'P06','VIEW' UNION ALL SELECT 'P06','CREATE' UNION ALL SELECT 'P06','EDIT' UNION ALL SELECT 'P06','DELETE'
  UNION ALL SELECT 'P28','VIEW' UNION ALL SELECT 'P28','EDIT' UNION ALL SELECT 'P28','IMPORT'
  UNION ALL SELECT 'P01','VIEW' UNION ALL SELECT 'P01','CREATE' UNION ALL SELECT 'P01','EXPORT'
  UNION ALL SELECT 'P02','VIEW' UNION ALL SELECT 'P02','IMPORT'
  UNION ALL SELECT 'P15','VIEW' UNION ALL SELECT 'P15','EDIT'
  UNION ALL SELECT 'P04','VIEW' UNION ALL SELECT 'P04','EDIT' UNION ALL SELECT 'P04','TOGGLE'
  UNION ALL SELECT 'P11','VIEW' UNION ALL SELECT 'P11','EDIT' UNION ALL SELECT 'P11','TOGGLE'
  UNION ALL SELECT 'P12','VIEW' UNION ALL SELECT 'P12','EDIT'
  UNION ALL SELECT 'P08','VIEW' UNION ALL SELECT 'P03','VIEW' UNION ALL SELECT 'P29','VIEW'
  UNION ALL SELECT 'P09','VIEW' UNION ALL SELECT 'P14','VIEW' UNION ALL SELECT 'P10','VIEW' UNION ALL SELECT 'P10','EDIT'
) b;
INSERT IGNORE INTO t_role_permission (role_code, perm_code) VALUES
('ROLE-OP','MENU:P01'),('ROLE-OP','MENU:P02'),('ROLE-OP','MENU:P15'),
('ROLE-OP','MENU:P03'),('ROLE-OP','MENU:P08'),('ROLE-OP','MENU:P14'),
('ROLE-OP','BTN:P01:VIEW'),('ROLE-OP','BTN:P01:CREATE'),
('ROLE-OP','BTN:P02:VIEW'),('ROLE-OP','BTN:P02:IMPORT'),
('ROLE-OP','BTN:P15:VIEW'),('ROLE-OP','BTN:P15:EDIT'),
('ROLE-OP','BTN:P03:VIEW'),('ROLE-OP','BTN:P08:VIEW'),('ROLE-OP','BTN:P14:VIEW'),
('ROLE-DEVICE','MENU:P09'),('ROLE-DEVICE','MENU:P14'),('ROLE-DEVICE','MENU:P06'),
('ROLE-DEVICE','MENU:P28'),('ROLE-DEVICE','MENU:P04'),('ROLE-DEVICE','MENU:P11'),('ROLE-DEVICE','MENU:P05'),
('ROLE-DEVICE','BTN:P09:VIEW'),('ROLE-DEVICE','BTN:P09:CREATE'),('ROLE-DEVICE','BTN:P09:EDIT'),
('ROLE-DEVICE','BTN:P09:IMPORT'),('ROLE-DEVICE','BTN:P14:VIEW'),
('ROLE-DEVICE','BTN:P06:VIEW'),('ROLE-DEVICE','BTN:P28:VIEW'),('ROLE-DEVICE','BTN:P28:EDIT'),
('ROLE-DEVICE','BTN:P28:IMPORT'),('ROLE-DEVICE','BTN:P04:VIEW'),('ROLE-DEVICE','BTN:P04:TOGGLE'),
('ROLE-DEVICE','BTN:P11:VIEW'),('ROLE-DEVICE','BTN:P05:VIEW'),
('ROLE-VIEW','MENU:P26'),('ROLE-VIEW','MENU:P01'),('ROLE-VIEW','MENU:P08'),('ROLE-VIEW','MENU:P03'),
('ROLE-VIEW','BTN:P26:VIEW'),('ROLE-VIEW','BTN:P01:VIEW'),('ROLE-VIEW','BTN:P08:VIEW'),('ROLE-VIEW','BTN:P03:VIEW');
UPDATE t_role r SET
  r.menu_count = (SELECT COUNT(*) FROM t_role_permission p WHERE p.role_code = r.code AND p.perm_code LIKE 'MENU:%'),
  r.button_count = (SELECT COUNT(*) FROM t_role_permission p WHERE p.role_code = r.code AND p.perm_code LIKE 'BTN:%')
WHERE r.code <> 'ROLE-ADMIN';

-- 机器人运行态时长日汇总（P26 闲忙口径）：按 机器人 × 日期 × 状态 生成近 30 天
DELETE FROM t_robot_state_stat;
INSERT INTO t_robot_state_stat (robot_code, stat_date, run_state, duration_sec)
WITH RECURSIVE days AS (
  SELECT 0 AS d UNION ALL SELECT d + 1 FROM days WHERE d < 29
), states AS (
  SELECT '空闲' AS st UNION ALL SELECT '调度中' UNION ALL SELECT '作业中'
  UNION ALL SELECT '充电' UNION ALL SELECT '离线' UNION ALL SELECT '异常'
)
SELECT r.code, DATE_SUB(CURDATE(), INTERVAL days.d DAY), states.st,
       CASE states.st
         WHEN '空闲'   THEN 86400 - (20000 + MOD(CRC32(CONCAT(r.code, days.d, 'b')), 12000))
         WHEN '作业中' THEN 12000 + MOD(CRC32(CONCAT(r.code, days.d, 'o')), 9000)
         WHEN '调度中' THEN 3000  + MOD(CRC32(CONCAT(r.code, days.d, 'd')), 4000)
         WHEN '充电'   THEN 4000  + MOD(CRC32(CONCAT(r.code, days.d, 'c')), 5000)
         WHEN '异常'   THEN MOD(CRC32(CONCAT(r.code, days.d, 'e')), 1800)
         ELSE MOD(CRC32(CONCAT(r.code, days.d, 'f')), 900)
       END
FROM t_robot r CROSS JOIN days CROSS JOIN states;

-- 点位数回填：t_map_version.point_count 以真实点位行数为准，避免台账数字与明细不一致
UPDATE t_map_version v SET v.point_count = (SELECT COUNT(*) FROM t_map_point p WHERE p.map_version_id = v.id);

SELECT 'seed done' AS msg, (SELECT COUNT(*) FROM t_location) AS locs, (SELECT COUNT(*) FROM t_map_point) AS points, (SELECT COUNT(*) FROM t_pile) AS piles, (SELECT COUNT(*) FROM t_robot) AS robots;
