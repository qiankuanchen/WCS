/**
 * 全域类型：与后端 VO / Entity / DTO 一一对齐。
 * 关联字段命名约定：
 *  - xxxCode：指向主数据的业务主键（不在前端做名称映射，名称一律取后端回填的 xxxName）
 *  - 计数类字段（shelfCount / locationCount / boundLocCount）是后端为「删除守卫」「共享提示」算好的结果
 */

export interface PageResult<T> {
  total: number
  page: number
  size: number
  records: T[]
}

export interface PageQuery {
  page: number
  size: number
}

export type SwitchStatus = '启用' | '停用'

/* ---------------- 仓库（菜单：仓库管理） ---------------- */
export interface WarehouseBrief {
  code: string
  name: string
  status: SwitchStatus
}

/* ---------------- 库区 ---------------- */
export interface Zone {
  code: string
  name: string
  warehouseCode: string
  warehouseName?: string
  status: SwitchStatus
  remark?: string
  operator?: string
  shelfCount: number
  locationCount: number
  updatedAt?: string
}

export interface ZoneQuery extends PageQuery {
  keyword?: string
  warehouseCode?: string
  status?: string
}

export interface ZoneSaveReq {
  code?: string
  name: string
  warehouseCode: string
  status?: SwitchStatus
  remark?: string
}

/* ---------------- 货架型号（策略配置底座） ---------------- */
export interface ShelfModel {
  code: string
  name: string
  layers: number
  columns: number
  /** 第一层距地高度(mm)：第一层最低，往上按每层高度累加 */
  firstLayerHeightMm?: number
  layerHeightMm: number
  layerUsableHeightMm?: number
  loadKg: number
  status: SwitchStatus
  /** 最后操作人 */
  operator?: string | null
  createdAt?: string | null
  updatedAt?: string | null
}

export interface ShelfModelSaveReq {
  code?: string
  name: string
  layers: number
  columns: number
  firstLayerHeightMm?: number
  layerHeightMm: number
  layerUsableHeightMm?: number
  loadKg?: number
  status?: SwitchStatus
}

/* ---------------- 充电桩类型 ---------------- */
export interface PileType {
  code: string
  name: string
  chargeMode: string
  /** 是否需要通讯：是=走协议对接（可上报在线/离线与电气参数），否=纯物理桩 */
  needComm: boolean
  slots: number
  status: SwitchStatus
  /** 最后操作人 */
  operator?: string | null
  createdAt?: string | null
  updatedAt?: string | null
}

export interface PileTypeSaveReq {
  code?: string
  name: string
  chargeMode?: string
  needComm?: boolean
  slots?: number
  status?: SwitchStatus
}

export const CHARGE_MODES = ['物理接触', '自动对接', '换电'] as const

/* ---------------- 货架 ---------------- */
export interface Shelf {
  code: string
  name: string
  modelCode: string
  modelName?: string
  warehouseCode?: string
  warehouseName?: string
  /** 库区可空：货架只挂仓库 */
  zoneCode?: string
  zoneName?: string
  layers: number
  columns: number
  firstLayerHeightMm?: number
  layerHeightMm: number
  /** 库位编码层号 / 列号位数 */
  locLayerDigits?: number
  locColDigits?: number
  /** 货架序号位数（LOC-{货架尾号}-层-列 中货架段补零位数） */
  locShelfNoDigits?: number
  status: SwitchStatus
  remark?: string
  operator?: string
  capacity: number
  locationCount: number
  updatedAt?: string
}

export interface ShelfQuery extends PageQuery {
  keyword?: string
  warehouseCode?: string
  zoneCode?: string
  modelCode?: string
  status?: string
}

export interface ShelfSaveReq {
  code?: string
  /** 留空默认取货架编码，创建后可改 */
  name?: string
  modelCode: string
  /** 货架只挂仓库；库区是基础数据，不在货架表单里选 */
  warehouseCode: string
  /** 库区可空 */
  zoneCode?: string
  locLayerDigits?: number
  locColDigits?: number
  /** 货架序号位数 */
  locShelfNoDigits?: number
  status?: SwitchStatus
  remark?: string
}

/** 批量建货架：前缀 + 流水生成编码，层数列数取货架类型 */
export interface ShelfBatchSaveReq {
  prefix: string
  startNo: number
  count: number
  noDigits?: number
  layerDigits?: number
  colDigits?: number
  /** 货架序号位数：LOC-{货架尾号}-层-列 中货架段补零位数 */
  shelfNoDigits?: number
  modelCode: string
  warehouseCode: string
  zoneCode?: string
  nameFollowCode?: boolean
  status?: SwitchStatus
  remark?: string
}

export interface ShelfBatchResult {
  shelfCount: number
  locationCount: number
  codes: string[]
  skipped: { code: string; reason: string }[]
}

/** 货架下拉精简体（GET /shelves/options） */
export interface ShelfOption {
  code: string
  name: string
  zoneCode?: string
  layers: number
  columns: number
  layerHeightMm: number
  status: SwitchStatus
}

/* ---------------- 库位管理（库位台账） ---------------- */
export interface Location {
  id: number
  code: string
  locType: string
  shelfCode?: string
  layer?: number
  col?: number
  /** 作业面：左 / 右（按巷道模板生成绑定时写入） */
  workSide?: string
  /** 所属巷道（绑定生成时写入） */
  aisleCode?: string
  /** 所属仓库：随 zoneCode 由后端推导 */
  warehouseCode?: string
  zoneCode: string
  heightMm?: number
  pointCode?: string
  pointBindAt?: string
  pointBindBy?: string
  bindInvalid?: boolean
  status: SwitchStatus
  remark?: string
  createdAt?: string
  updatedAt?: string
}

export interface LocationQuery extends PageQuery {
  keyword?: string
  zoneCode?: string
  /** 按仓库过滤（后端按 仓库 → 库区 → 库位 展开） */
  warehouseCode?: string
  /** 按货架下钻（t_location.shelf_code） */
  shelfCode?: string
  locType?: string
  /** 已绑定 / 未绑定 */
  bindStatus?: string
}

export interface LocationSaveReq {
  locType: string
  shelfCode?: string
  layer?: number
  col?: number
  face?: string
  aisle?: string
  zoneCode: string
  heightMm?: number
  status?: SwitchStatus
  remark?: string
}

/** 手动新增地堆库位：前缀（可空）+ 起始编号 + 排数 + 每排位数 */
export interface LocationGenReq {
  locType: string
  /** 所属仓库：单仓部署可留空，后端落到当前仓库 */
  warehouseCode?: string
  /** 所属库区：可空 */
  zoneCode?: string
  /** 库位编码前缀（非必填）：为空则编码只由「排号-位号」组成 */
  prefix?: string
  /** 起始编号 */
  startRow?: number
  /** 排数（生成多少个编号） */
  rows?: number
  /** 每排数量 */
  positions?: number
  /** 起始序号位数（默认 2） */
  startRowDigits?: number
  /** 排数位数（默认 2） */
  rowDigits?: number
  /** 每排数量位数（默认 2） */
  colDigits?: number
  /** 作业高度(mm)：地堆库位新增时统一设置，默认 0；生成后可对单个库位单独修改 */
  heightMm?: number
}

export const LOC_TYPES = ['货架库位', '地堆库位'] as const
export const LOC_FACES = ['左面', '右面'] as const

/* ---------------- 作业点绑定 ---------------- */
export interface MapPointBrief {
  code: string
  name?: string
  type: string
  zone?: string
  x?: number
  y?: number
  displayY?: number
}

export interface BatchBindReq {
  locCodes: string[]
  pointCode: string
  warehouseCode?: string
}

export interface BatchBindFail {
  locCode: string
  reason: string
}

export interface BatchBindResp {
  successCount: number
  failed: BatchBindFail[]
}

export interface BindLog {
  id: number
  locCode: string
  oldPointCode?: string
  newPointCode?: string
  source: string
  operator?: string
  operatedAt?: string
  traceId?: string
}

export interface BindLogQuery extends PageQuery {
  locCode?: string
  source?: string
  operator?: string
  start?: string
  end?: string
}

/** 绑定列表行：一行 = 一个库位 + 一个作业点 + 一个作业面（左/右），左右各占一行 */
export interface LocationBindRow {
  id: number
  locCode: string
  locType: string
  warehouseCode?: string
  zoneCode?: string
  shelfCode?: string
  layer?: number
  col?: number
  /** 作业面：左 / 右 */
  workSide?: string
  /** 所属巷道 */
  aisleCode?: string
  pointCode?: string
  pointName?: string
  pointType?: string
  pointBindAt?: string
  pointBindBy?: string
  updatedAt?: string
}

export interface LocationBindQuery extends PageQuery {
  keyword?: string
  warehouseCode?: string
  side?: string
  aisleCode?: string
  pointCode?: string
  locType?: string
}

/**
 * 按模板生成绑定的一行。
 * 多层货架：巷道编码（选填）+ 起始/终点点位，列由地图线边路径自动推出；
 * 地堆库位：点位 + 左右库位编码（左右可只填一侧）。
 */
export interface AisleBindGenRow {
  col?: number
  pointCode?: string
  /** 巷道编码：仅用于筛点位，非必填 */
  aisleCode?: string
  /** 起始点位ID */
  startPointCode?: string
  /** 终点点位ID */
  endPointCode?: string
  leftShelfCode?: string
  leftLocCode?: string
  rightShelfCode?: string
  rightLocCode?: string
}

export interface AisleBindGenReq {
  /** 货架库位 / 地堆库位；模板导入不传，由每行编码自动判定 */
  locType?: string
  warehouseCode?: string
  rows: AisleBindGenRow[]
}

export interface AisleBindGenFail {
  side?: string
  col?: number
  layer?: number
  locCode?: string
  pointCode?: string
  reason: string
}

export interface AisleBindGenResult {
  created: number
  skipped: number
  updated: number
  totalLocCount: number
  warnings: string[]
  failures: AisleBindGenFail[]
}

/* ---------------- 充电桩 ---------------- */
export interface Pile {
  code: string
  name: string
  typeCode: string
  typeName?: string
  pointCode?: string
  pointName?: string
  status: string
  voltage?: number
  currentA?: number
  powerKw?: number
  chargingRobot?: string
  robotBattery?: number
  remark?: string
  operator?: string
  updatedAt?: string
}

export interface PileQuery extends PageQuery {
  keyword?: string
  typeCode?: string
  status?: string
  pointCode?: string
}

export interface PileSaveReq {
  code?: string
  name: string
  typeCode: string
  pointCode?: string
  status?: string
  /** 电压 / 电流 / 功率由上位机上报，不在建档时提交 */
  remark?: string
}

export const PILE_STATUSES = ['空闲', '充电中', '故障', '离线', '停用'] as const
/** 允许人工流转的目标态（充电中由任务系统写入） */
export const PILE_MANUAL_STATUSES = ['空闲', '停用', '故障'] as const

/* ---------------- 机器人 ---------------- */
export interface Robot {
  code: string
  name: string
  modelCode: string
  /** 所属仓库 */
  warehouseCode?: string
  /** 库区范围：ALL = 全部库区；否则为逗号分隔的库区编码 */
  zoneScope?: string
  slots: number
  serialNo: string
  /** 设备 IP（非必填） */
  ipAddress?: string | null
  /** 派单优先级，数值越小越优先 */
  dispatchPriority?: number
  runState: string
  jobState?: string
  currentTask?: string
  battery?: number
  online?: boolean
  /** 当前点位 → t_map_point.code */
  currentPoint?: string
  /** 停放点位 → t_map_point.code */
  parkingPoint?: string
  remark?: string
  createdAt?: string
  updatedAt?: string
}

export interface RobotQuery extends PageQuery {
  keyword?: string
  runState?: string
  online?: boolean
  /** 按所属仓库筛选（数据范围之外的可选条件） */
  warehouseCode?: string
}

export interface RobotSaveReq {
  code?: string
  name: string
  modelCode: string
  /** 所属仓库：机器人挂在仓库下 */
  warehouseCode: string
  /** 库区范围：ALL = 全部库区；否则为逗号分隔的库区编码 */
  zoneScope?: string
  slots: number
  /** 序列号：非必填 */
  serialNo?: string
  /** 设备 IP：必填，与上位机通讯用 */
  ipAddress?: string
  dispatchPriority?: number
  /** 运行态不随台账提交：由上报 / 任务派发 / 急停驱动，人工只做上下线 */
  currentPoint?: string
  parkingPoint?: string
  remark?: string
  battery?: number
  online?: boolean
}

/** 运行态（与原型 P04 / 契约一致） */
export const ROBOT_STATES = ['空闲', '调度中', '作业中', '充电', '离线', '异常'] as const
/** 作业态（与原型 P04 / 契约一致） */
export const ROBOT_JOB_STATES = ['作业异常', '取箱中', '待取箱', '放箱中'] as const

/* ---------------- 地图版本 ---------------- */
export interface MapVersion {
  id: number
  warehouseCode: string
  fileName: string
  versionNo: string
  floor?: string
  scanDevice?: string
  pointCount?: number
  lineCount?: number
  fileSize?: string
  scannedAt?: string
  status: '生效' | '失效'
}

export interface MapVersionSaveReq {
  warehouseCode: string
  versionNo: string
  fileName: string
  floor?: string
  scanDevice?: string
  pointCount?: number
  lineCount?: number
  fileSize?: string
  status?: '生效' | '失效'
}

/* ---------------- 地图点位 ---------------- */
export interface MapPoint {
  id: number
  mapVersionId: number
  code: string
  name?: string
  pointType: string
  x?: number
  y?: number
  zone?: string
  state: SwitchStatus
  disabled?: boolean
  offline?: boolean
  fault?: boolean
  warehouseCode?: string
  versionNo?: string
  boundLocCode?: string
  boundLocCount: number
}

export interface MapPointQuery extends PageQuery {
  warehouseCode?: string
  versionId?: number
  pointType?: string
  state?: string
  keyword?: string
}

export interface MapPointSaveReq {
  mapVersionId: number
  code: string
  name?: string
  pointType: string
  x?: number
  y?: number
  zone?: string
  state?: SwitchStatus
  offline?: boolean
  fault?: boolean
  /** 仅充电桩：充电桩类型编码 → t_pile_type.code，必填 */
  pileType?: string
}

/** 可绑定类型：与后端 PointBindRule.BINDABLE_TYPES 严格一致 */
export const BINDABLE_POINT_TYPES = ['路径点', '库位点', '交接点', '工作站', '电梯口', '等待点'] as const
export const POINT_TYPES = [...BINDABLE_POINT_TYPES, '充电桩', '禁行点'] as const

/* ---------------- 权限点 ---------------- */
export interface Permission {
  code: string
  name: string
  module: string
}

/* ---------------- 载具类型 ---------------- */
export interface CarrierType {
  code: string
  name: string
  /** 承载单位：整箱 / 整托，决定配了这条载具的机型能搬箱还是搬托 */
  cargoType: string
  sizeMm?: string
  ratedLoadKg?: number
  status: SwitchStatus
  remark?: string
  operator?: string
  updatedAt?: string
}

export interface CarrierTypeSaveReq {
  code: string
  name: string
  /** 承载单位：整箱 / 整托 */
  cargoType?: string
  sizeMm?: string
  ratedLoadKg?: number
  status: SwitchStatus
  remark?: string
}

/** 载具使用状态：在库（占库位）/ 在车（机器人背上）/ 在途 / 空闲 / 停用 */
export const CARRIER_USE_STATUS = ['在库', '在车', '在途', '空闲', '停用'] as const

/* ---------------- 载具 ---------------- */
export interface CarrierVO {
  code: string
  name: string
  typeCode: string
  typeName?: string
  sizeMm?: string
  ratedLoadKg?: number
  zoneCode: string
  zoneName?: string
  locationCode?: string
  useStatus: string
  enabled: SwitchStatus
  boxSpec?: string
  remark?: string
  operator?: string
  updatedAt?: string
}

export interface CarrierSaveReq {
  code?: string
  name: string
  typeCode: string
  sizeMm?: string
  ratedLoadKg?: number
  zoneCode: string
  enabled?: SwitchStatus
  remark?: string
}

/** 载具批量生成：编号 = 前缀 + 起始序号按位数补零，依次累计 */
export interface CarrierBatchGenReq {
  /** 编号前缀，选填，如 CR- */
  codePrefix?: string
  startSeq: number
  /** 数字位数：决定编号上限（4 位 → 最大 9999） */
  digits: number
  count: number
  typeCode: string
  zoneCode: string
  /** 名称前缀，留空用类型名 */
  namePrefix?: string
  remark?: string
}

export interface CarrierBatchGenResult {
  created: number
  firstCode: string
  lastCode: string
  digits: number
  startSeq: number
  count: number
}

export interface CarrierQuery extends PageQuery {
  keyword?: string
  typeCode?: string
  useStatus?: string
  zoneCode?: string
  enabled?: string
}

/* ---------------- 库存 ---------------- */
export interface StockVO {
  id: number
  locationCode: string
  warehouseCode?: string
  zoneCode?: string
  zoneName?: string
  carrierCode?: string
  carrierType?: string
  carrierTypeName?: string
  materialCode?: string
  boxCount: number
  inTime?: string
  stockStatus: string
  source?: string
  lastChange?: string
}

export const STOCK_STATUS = ['空闲', '占用', '锁定'] as const

export interface StockQuery extends PageQuery {
  keyword?: string
  stockStatus?: string
  carrierType?: string
  zoneCode?: string
}

/** 库存人工调整：盘盈增加箱数 / 盘亏减少箱数 */
export interface StockAdjustReq {
  locationCode: string
  adjustType: '盘盈' | '盘亏'
  boxCount: number
  remark?: string
}

/** 库存快照记录：每天定时生成，保留 xlsx 文件 */
export interface StockSnapshot {
  id: number
  /** 快照日期 yyyy-MM-dd */
  snapshotDate: string
  /** 生成时间 */
  generatedAt?: string
  /** 记录条数 */
  rowCount: number
  /** 文件大小（字节） */
  fileSize?: number
  /** 文件名 */
  fileName: string
  /** 生成方式：定时 / 手动 */
  triggerType: string
  operator?: string
}

export interface StockSnapshotQuery extends PageQuery {
  start?: string
  end?: string
}

/** 快照定时配置：每天几点生成一次 */
export interface StockSnapshotConfig {
  enabled: boolean
  /** 生成时间 HH:mm */
  generateTime: string
  /** 保留天数，0 表示不清理 */
  keepDays: number
}


/* ---------------- 任务（P01 / P02） ---------------- */
/** 上游可下发的任务类型：手动建单、导入模板、任务池筛选统一用这一份，避免各处不一致 */
export const TASK_TYPE_OPTIONS = [
  '整箱出库',
  '整箱入库',
  '整托出库',
  '整托入库',
  '单品拆码垛',
  '混合拆码垛',
  '整箱移库',
  '整托移库',
  '定向供包投线'
] as const
/** 承载单位：决定可派机型（K200 只整箱，K1000 可整托） */
export const CARGO_TYPES = ['整箱', '整托'] as const

/* ---------------- 机器人型号 / 目标对象（原型 P12 / P27） ---------------- */
export const WHEEL_TYPES = ['两轮差速', '四轮差速', '麦克纳姆轮'] as const
/** 机器人补能方式：与充电桩类型的 CHARGE_MODES 不是同一口径（机器人按对接方式细分） */
export const ROBOT_CHARGE_MODES = ['自动对接接触式', '自动对接无线', '手动插枪', '换电'] as const
export const CHARGE_POSITIONS = ['侧充', '尾充', '不适用'] as const
export const AUTO_DISPATCH = ['是', '否'] as const

export interface RobotModelVO {
  code: string
  name: string
  wheelType: string
  sizeMm?: string
  chassisRotateMm?: number
  topIdleMm?: string
  topWorkMm?: string
  ratedLoadKg: number
  speedMps?: number
  /** 加速度 m/s² */
  accelMps2?: number
  /** 减速度 m/s² */
  decelMps2?: number
  /** 可承接承载单位（只读）：由目标对象配置 × 载具类型推导 */
  cargoScope?: string
  chargeMode?: string
  chargePosition?: string
  fitPileModel?: string
  fitPileModelName?: string
  autoDispatch: string
  robotCount: number
  targetCount: number
  status: string
  remark?: string
  operator?: string
  updatedAt?: string
}

export interface RobotModelSaveReq {
  code?: string
  name: string
  wheelType: string
  sizeMm?: string
  chassisRotateMm?: number
  topIdleMm?: string
  topWorkMm?: string
  ratedLoadKg: number
  speedMps?: number
  /** 加速度 m/s² */
  accelMps2?: number
  /** 减速度 m/s² */
  decelMps2?: number
  chargeMode?: string
  chargePosition?: string
  fitPileModel?: string
  autoDispatch: string
  status: string
  remark?: string
}

export interface RobotTargetVO {
  id: number
  modelCode: string
  modelName?: string
  carrierTypeCode: string
  carrierTypeName?: string
  /** 承载单位：整箱 / 整托（取自载具类型） */
  cargoType?: string
  cargoSlots?: number
  ratedLoadKg?: number
  status: string
  remark?: string
  operator?: string
  updatedAt?: string
}

export interface RobotTargetSaveReq {
  modelCode: string
  carrierTypeCode: string
  status: string
  remark?: string
}

/* ---------------- 角色 / 用户（原型 P19 / P18） ---------------- */
/**
 * 角色数据范围 = 授权上限（纵向能看多少层级），与用户的「可见仓库」取交集：
 * 最终可见 = 所属组织仓库 ∩ 用户可见仓库 ∩ 角色数据范围。
 */
export const DATA_SCOPES = ['全部数据', '本仓', '本巷道', '本人'] as const
export const USER_STATUS = ['启用', '停用', '锁定'] as const

/** 新建用户 / 管理员重置后的初始口令（与后端 AdminService.DEFAULT_PASSWORD 保持一致） */
export const DEFAULT_PASSWORD = 'quic@2025'

export interface RoleVO {
  code: string
  name: string
  dataScope: string
  userCount: number
  menuCount: number
  buttonCount: number
  status: string
  remark?: string
  operator?: string
  updatedAt?: string
}

export interface RoleSaveReq {
  code?: string
  name: string
  dataScope: string
  menuCount: number
  buttonCount: number
  status: string
  remark?: string
}

/**
 * 所属部门：仓储行业部门枚举，与后端 UserSaveReq.dept 校验保持一致。
 * 数据范围不按部门/组织划分，统一由「可见仓库」控制。
 */
export const USER_DEPTS = [
  '仓储运营部',
  '收货入库部',
  '上架存储部',
  '拣选作业部',
  '复核打包部',
  '出库发运部',
  '库存管理部',
  '设备运维部',
  '信息技术部',
  '质量安全部',
  '计划调度部',
  '单证客服部',
  '综合管理部'
] as const

export interface UserVO {
  account: string
  name: string
  roleCode: string
  roleName?: string
  dept?: string
  visibleWarehouses?: string
  phone?: string
  expireAt?: string
  lastLogin?: string
  loginCount: number
  status: string
  remark?: string
  operator?: string
  updatedAt?: string
}

export interface UserSaveReq {
  account?: string
  name: string
  roleCode: string
  dept?: string
  visibleWarehouses?: string
  phone?: string
  expireAt?: string
  status: string
  remark?: string
}

/* ---------------- 中控地图（P14） ---------------- */
export const MAP_ZONE_TYPES = ['巷道', '作业区', '交接区', '充电区', '缓存区', '归巢区'] as const
export const MAP_POINT_STATES = ['空闲', '占用', '锁定'] as const

/** 线边车头朝向：路径规划按此约束本体朝向；自动 = 沿线路方向 */
export const MAP_LINE_HEADINGS = ['自动', '上', '下', '左', '右'] as const

/** 线边通行方向（有向边）：单向 A→B / 单向 B→A / 双向 */
export const MAP_LINE_DIRS = ['顺向', '反向', '双向'] as const

/** 点位类型（与原型 P14 图标对照顺序一致） */
export const MAP_POINT_TYPES = ['路径点', '库位点', '充电桩', '等待点', '交接点', '工作站', '电梯口', '禁行点'] as const

export const MAP_POINT_TYPE_DESC: Record<string, string> = {
  路径点: '通行 / 停靠',
  库位点: '货架取放位',
  充电桩: '充电泊位',
  等待点: '待命 / 避让',
  交接点: '人机交接',
  工作站: '人工工位',
  电梯口: '跨层出入口',
  禁行点: '禁行封闭'
}

export interface MapConsoleStats {
  points: number
  disabledPoints: number
  lines: number
  zones: number
  robots: number
  onlineRobots: number
  runningRobots: number
  chargingRobots: number
  lowBatteryRobots: number
}

export interface MapConsoleZone {
  id?: number
  code: string
  name: string
  zoneType: string
  x: number
  y: number
  w: number
  h: number
  fixed?: boolean
}

export interface MapConsolePoint {
  id?: number
  code: string
  name: string
  pointType: string
  x: number
  y: number
  zone?: string
  state?: string
  disabled?: boolean
  /** 仅充电桩：人工下线 */
  offline?: boolean
  /** 仅充电桩：人工标记故障 */
  fault?: boolean
  /** 仅充电桩：充电桩类型编码 → t_pile_type.code，空 = 未设置 */
  pileType?: string
  /** 仅充电桩：充电桩类型名称（后端带出，用于详情展示） */
  pileTypeName?: string
  boundLocCode?: string
  boundLocCount?: number
  taskNo?: string
  attrs?: Record<string, unknown> | null
}

export interface MapConsoleLine {
  id?: number
  lineCode: string
  fromPoint: string
  toPoint: string
  x1?: number
  y1?: number
  x2?: number
  y2?: number
  forwardOn?: boolean
  backwardOn?: boolean
  /** 正向（起点→终点）允许机型，逗号分隔，空=全部 */
  allowModels?: string | null
  /** 正向车头朝向：自动 / 上 / 下 / 左 / 右（路径规划使用） */
  heading?: string
  /** 反向（终点→起点）车头朝向，仅双向时生效 */
  headingBack?: string
  /** 反向允许机型，空=全部 */
  allowModelsBack?: string | null
}

/** 机器人抽屉「任务」页：未结束的机器人任务 */
export interface MapConsoleRobotTask {
  taskNo: string
  taskType?: string
  status?: string
  fromPoint?: string | null
  toPoint?: string | null
  dispatchAt?: string | null
  remark?: string | null
}

export interface MapConsoleRobot {
  code: string
  name: string
  modelCode?: string
  runState?: string
  jobState?: string
  taskNo?: string | null
  battery?: number
  online?: boolean
  x?: number | null
  y?: number | null
  heading?: number
  pointCode?: string
  pointName?: string
  pausedTaskNo?: string | null
  /** 本体载荷（货位） */
  slots?: number
  /** 今日完成单量 */
  todayDone?: number
  /** 未结束的机器人任务 */
  tasks?: MapConsoleRobotTask[]
}

/** 手动调度：点位下发 / 充电下发 */
export interface MapConsoleDispatchReq {
  mode: 'move' | 'charge'
  pointCode?: string
  /** 空驶 / 取箱 / 放箱 / 交接 */
  jobType?: string
  /** now = 立即下发，after = 当前任务完成后下发 */
  way?: 'now' | 'after'
  chargeRule?: string
  targetSoc?: number
}

export interface MapConsoleDispatchResult {
  taskNo: string
  robotCode: string
  toPoint: string
  toPointName?: string
  taskType?: string
  status?: string
}

export interface MapConsoleAlert {
  id: number
  level: string
  /** 消息分类：任务异常 / 设备故障 / 电量告警 / 路径交通 / 人工操作 / 其他 */
  category?: string
  title: string
  detail: string
  time: string
  deviceCode?: string
  taskNo?: string
  source?: string
}

export interface MapConsole {
  versionId: number
  warehouseCode: string
  versionNo: string
  fileName?: string
  floor?: string
  scanDevice?: string
  scannedAt?: string
  canvasW: number
  canvasH: number
  /** 地图比例：1 米 = 多少画布像素（线边实际长度换算用） */
  pxPerMeter?: number
  stats: MapConsoleStats
  zones: MapConsoleZone[]
  points: MapConsolePoint[]
  lines: MapConsoleLine[]
  robots: MapConsoleRobot[]
  alerts: MapConsoleAlert[]
}

export interface MapLayoutSaveReq {
  versionId: number
  /** 画布宽（px）：不传则沿用版本原值 */
  canvasW?: number
  /** 画布高（px） */
  canvasH?: number
  zones: MapConsoleZone[]
  points: MapConsolePoint[]
  lines: MapConsoleLine[]
}

/* ================= 任务域（P01 任务池 / P02 手动建单 / P15 机器人任务） ================= */

/** 任务池一行：WCS 订单是调度与上游之间的对账单位，机器人任务由它拆分而来 */
export interface TaskVO {
  taskNo: string
  externalNo?: string
  source: string
  taskType: string
  locationCode: string
  locationName?: string
  /** 起点库位所属仓库 */
  warehouseCode?: string
  /** 目标库位（放货点） */
  targetLocationCode?: string
  /** 承载单位：整箱 / 整托，决定可派机型 */
  cargoType?: string
  /** 整箱 / 整托单件重量 kg */
  unitWeightKg?: number
  /** 规格：箱规 / 托盘尺寸 */
  spec?: string
  /** 件数明细（一件 = 1 箱或 1 托） */
  boxCount?: number
  priority?: string
  /** 截止时间：上游下发 / 导入带值才有，无值不显示 */
  deadlineTime?: string
  accessTime?: string
  reportStatus: string
  robotTaskCount?: number
  taskStatus: string
  remark?: string
  operator?: string
  updatedAt?: string
}

export interface TaskQuery extends PageQuery {  keyword?: string
  taskType?: string
  source?: string
  priority?: string
  reportStatus?: string
  taskStatus?: string
}

/** 中控地图「今日任务统计」：按入池时间统计当日任务 */
export interface TaskStatsRow {
  /** 待分车 / 已分车待执行 / 执行中 / 执行完成 / 异常 */
  key: string
  value: number
  taskNos: string[]
}

export interface TaskStats {
  date: string
  /** 当日无任务时回落到最近有任务的一天 */
  fallback: boolean
  total: number
  rows: TaskStatsRow[]
}

/** 任务池顶部统计：只统计今日入池的订单，按任务状态分组 */
export interface TaskPoolStatsRow {
  status: string
  count: number
}

export interface TaskPoolStats {
  date: string
  total: number
  rows: TaskPoolStatsRow[]
}

export interface TaskSaveReq {
  taskNo?: string
  externalNo?: string
  source: string
  taskType: string
  locationCode: string
  /** 目标库位（放货点）：移库 / 补货等需要落地时填写 */
  targetLocationCode?: string
  /** 承载单位：整箱 / 整托，留空按整箱 */
  cargoType?: string
  /** 载具编号：选填，策略要求时必须已登记 */
  carrierCode?: string
  /** 整箱 / 整托单件重量 kg */
  unitWeightKg?: number
  /** 规格：箱规 / 托盘尺寸 */
  spec?: string
  boxCount?: number
  /** 优先级：紧急 / 普通，默认普通 */
  priority?: string
  /** 截止时间，非必填 */
  deadlineTime?: string
  remark?: string
}

/** 表格导入结果：预览只返回统计与错误，正式导入额外返回批次号 */
export interface TaskImportResult {
  batchNo?: string | null
  dryRun: boolean
  fileName?: string
  rowCount: number
  okCount: number
  failCount: number
  dupCount: number
  created: string[]
  errors: { rowNo: number; message: string }[]
}

/** 机器人任务：调度派给具体机器人的执行单元，一个任务可挂多个 WCS 订单 */
export interface RobotTaskVO {
  id: number
  taskNo: string
  seq?: number
  wcsNo?: string
  robotCode?: string
  robotName?: string
  taskType?: string
  fromPoint?: string
  toPoint?: string
  status: string
  dispatchAt?: string
  finishAt?: string
  pathNodes?: string
  remark?: string
  operator?: string
  updatedAt?: string
}

export interface RobotTaskQuery extends PageQuery {
  keyword?: string
  robotCode?: string
  taskType?: string
  status?: string
  wcsNo?: string
}

export interface RobotTaskActionReq {
  status: string
  robotCode?: string
  remark?: string
}

/** 手动建单批次：一次导入 / 生成的留痕与结果统计 */
export interface ImportBatch {
  batchNo: string
  mode: string
  rangeText: string
  rowCount: number
  okCount: number
  failCount: number
  dupCount: number
  createdAt?: string
  operator?: string
  status: string
  /** 系统生成的结果说明 / 失败原因（人工不可改） */
  failReason?: string
  /** 建单人填写的人工备注 */
  remark?: string
}

export interface ImportBatchQuery extends PageQuery {
  keyword?: string
  mode?: string
  status?: string
}

export interface ImportBatchSaveReq {
  mode: string
  rangeText: string
  rowCount: number
  okCount: number
  failCount: number
  dupCount: number
  remark?: string
}

/* ================= 作业日志（P03） ================= */

export interface JobLogRow {
  id: number
  logTime: string
  deviceCode?: string
  /** WCS 订单号，如 WCSPK2026120800001（WCS+类型+8位日期+5位流水） */
  taskNo?: string
  /** 机器人任务号（32 位 UID，如 3F2504E04F8911D39A0C0305E82C3301） */
  robotTaskNo?: string
  logType?: string
  level?: string
  content: string
  source?: string
  detail?: string
  operator?: string
}

export interface JobLogQuery extends PageQuery {
  keyword?: string
  deviceCode?: string
  taskNo?: string
  logType?: string
  level?: string
  source?: string
  dateFrom?: string
  dateTo?: string
}

/* ---------------- 接口交互记录 ---------------- */

/** 与上游的每次接口交互留痕；失败的可人工重试 */
export interface ApiLog {
  id: number
  apiTime: string
  /** 下发（WCS→上游）/ 上报（上游→WCS） */
  direction: string
  /** 接口类型：任务回报 / 任务下发 / 状态上报 */
  apiType: string
  /** 业务单号：WCS 订单号或机器人任务号 */
  bizNo?: string | null
  endpoint?: string | null
  requestBody?: string | null
  responseBody?: string | null
  /** 成功 / 失败 */
  status: string
  failReason?: string | null
  retryCount?: number
  lastRetryAt?: string | null
  operator?: string | null
}

export interface ApiLogQuery extends PageQuery {
  keyword?: string
  apiType?: string
  status?: string
}

/* ================= 自身库配置（P05）：按机器人型号定义的载货位模板 ================= */

/** 载货位位置三维：层 × 层内行 × 层内列（每层可分格，如 2×2 / 1×2 / 2×3） */
export interface SelfSlot {
  slotCode: string
  /** 归属机器人编码：载货位按台区分 */
  robotCode: string
  robotName?: string
  modelCode: string
  modelName?: string
  layer: number
  gridRow: number
  gridCol: number
  lockRule: string
  remark?: string | null
  operator?: string | null
  updatedAt?: string | null
}

export interface SelfSlotQuery extends PageQuery {
  whCode?: string
  robotCode?: string
  modelCode?: string
  keyword?: string
}

export interface SelfSlotSaveReq {
  whCode?: string
  /** 单条维护：归属机器人 */
  robotCode?: string
  modelCode?: string
  layer?: number
  gridRow?: number
  gridCol?: number
  /** 批量铺满：人工勾选要生成自身库的机器人；含 ALL 表示全部 */
  robotCodes?: string[]
  /** 批量铺满：按型号过滤（选 ALL 时生效，也用于前端筛候选） */
  filterModelCode?: string
  /** 批量铺满：总层数 */
  layers?: number
  /** 批量铺满：每层行数 */
  rowsPerLayer?: number
  /** 批量铺满：每层列数 */
  colsPerLayer?: number
  lockRule?: string
  remark?: string
}

/** 批量铺满返回 */
export interface SelfSlotGenResult {
  robots: string[]
  layers: number
  rowsPerLayer: number
  colsPerLayer: number
  /** 每层容量 = 行 × 列 */
  perLayer: number
  /** 单台机器人的格数 */
  perRobot: number
  /** 合计计划生成数 = 单台 × 台数 */
  planned: number
  created: number
  skipped: number
  detail: { robotCode: string; robotName?: string; created: number; skipped: number }[]
}

/** 自身库位锁定规则（与原型 P05 一致） */
export const SELF_SLOT_LOCK_RULES = ['不锁定', '取放箱时锁定', '常驻锁定'] as const

/* ================= 机器人状态上报日志（P29） ================= */

export interface RobotStatusLog {
  id: number
  reportTime: string
  level: string
  robotCode: string
  robotName?: string | null
  modelCode?: string | null
  reportType: string
  statusCode?: string | null
  content: string
  taskNo?: string | null
  source?: string | null
  detail?: string | null
}

export interface RobotStatusLogQuery extends PageQuery {
  keyword?: string
  robotCode?: string
  level?: string
  reportType?: string
  dateFrom?: string
  dateTo?: string
}

/** 上报类型（与原型 P29 一致） */
export const ROBOT_REPORT_TYPES = [
  '心跳',
  '位姿',
  '电量',
  '任务状态',
  '故障码',
  '扫码',
  '急停',
  '充电',
  '交通'
] as const

/** 上报级别：ERROR 停机/故障码/急停，WARN 可自恢复降级，INFO 常规状态变更，DEBUG 位姿与调试明细 */
export const ROBOT_LOG_LEVELS = ['ERROR', 'WARN', 'INFO', 'DEBUG'] as const

/** 上报来源 */
export const ROBOT_LOG_SOURCES = ['下位机', 'Robot OS', 'WCS'] as const

/* ================= 调度策略（P10 / P13） ================= */

/** 调度策略参数：items 为「参数键 → 参数值」，未返回的键取系统基线值 */
export interface DispatchPolicy {
  whCode: string
  items: Record<string, string>
  updatedBy?: string | null
  updatedAt?: string | null
}

/** 智能充电策略规则 */
export interface ChargeRule {
  id?: number
  whCode?: string
  ruleCode: string
  ruleName: string
  modelCode?: string
  /** 适用机器人编号；空数组 = 该机型全部机器人 */
  robotCodes?: string[]
  /** 适用机器人展示串 */
  robotSummary?: string
  triggerSoc?: number | null
  targetSoc?: number | null
  minOrderSoc?: number | null
  /** 触发 → 目标，后端拼好的展示串 */
  triggerTarget?: string
  /** 闲时充电 开启 / 关闭 */
  idleChargeEnabled?: string
  idleChargeSoc?: number | null
  idleMinIdleMin?: number | null
  idleSummary?: string
  /** 低电量强制回充电量 %，0 表示不强制 */
  forceChargeSoc?: number | null
  forceSummary?: string
  swapLowSoc?: number | null
  swapGapSoc?: number | null
  swapSummary?: string
  /** 充电前是否放下带载物 开启 / 关闭 */
  unloadBeforeCharge?: string
  maxChargeMin?: number | null
  retryTimes?: number | null
  retryIntervalSec?: number | null
  retrySummary?: string
  allowOrderCharging?: string
  preemptRule?: string
  afterFullAction?: string
  activePeriod?: string
  status?: string
  remark?: string | null
  operator?: string | null
  createdAt?: string | null
  updatedAt?: string | null
}

export interface ChargeRuleSaveReq {
  ruleCode?: string
  ruleName: string
  modelCode?: string
  robotCodes?: string[]
  triggerSoc?: number | null
  targetSoc?: number | null
  minOrderSoc?: number | null
  idleChargeEnabled?: string
  idleChargeSoc?: number | null
  idleMinIdleMin?: number | null
  forceChargeSoc?: number | null
  swapLowSoc?: number | null
  swapGapSoc?: number | null
  unloadBeforeCharge?: string
  maxChargeMin?: number | null
  retryTimes?: number | null
  retryIntervalSec?: number | null
  allowOrderCharging?: string
  preemptRule?: string
  afterFullAction?: string
  activePeriod?: string
  status?: string
  remark?: string
}

export interface ChargeRuleQuery extends PageQuery {
  keyword?: string
  modelCode?: string
  preemptRule?: string
  status?: string
}
