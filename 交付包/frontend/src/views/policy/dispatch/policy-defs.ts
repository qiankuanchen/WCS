/**
 * 调度策略参数定义（P10）。
 * 分组、控件、基线值、说明固定在代码里，后端只按「参数键 → 参数值」存值；
 * 后端没返回的键即为基线值，「恢复基线值」= 清空本仓自定义参数。
 */

export type FieldType = 'number' | 'switch' | 'select' | 'text'

export interface PolicyField {
  key: string
  label: string
  type: FieldType
  /** 基线值；switch 用「开启 / 关闭」 */
  def: string
  unit?: string
  options?: string[]
  tip?: string
  required?: boolean
  /** 数值型取值范围；电量类一律 0~100 */
  min?: number
  max?: number
  /** 系统基线值，不可在线修改 */
  readonly?: boolean
  /** 硬约束，不可修改 */
  disabled?: boolean
  /** 关键项，标红点 */
  rec?: boolean
}

export interface PolicyGroup {
  title: string
  hint: string
  fields: PolicyField[]
}

export interface PolicyTab {
  key: string
  title: string
  hint: string
  groups: PolicyGroup[]
}

const ONOFF = ['开启', '关闭']

export const POLICY_TABS: PolicyTab[] = [
  {
    key: 'wcs',
    title: 'WCS 调度策略',
    hint: '影响任务生成、分配、交通管控与重试，保存后于下一个调度周期生效',
    groups: [
      {
        title: '任务生成与合单',
        hint: '同巷道订单任务合并后派给同一机器人，减少跨巷空驶',
        fields: [
          { key: 't_cycle', label: '调度周期', type: 'number', def: '15', unit: 's', readonly: true, tip: '系统基线值，每 15 s 跑一轮任务生成与分配' },
          { key: 'merge_same_aisle', label: '同巷道任务合单', type: 'switch', def: '开启', required: true, tip: '开启后同巷道多个订单任务合并为 1 个机器人任务' },
          { key: 'merge_max', label: '单机最大合单数', type: 'number', def: '3', unit: '个订单任务', required: true, tip: '一个批次最多合并的订单任务数，受机身货位约束' },
          { key: 'merge_overflow', label: '超出合单上限处理', type: 'select', def: '拆分至下一台机器人', options: ['拆分至下一台机器人', '整单排队等待', '按优先级抢占'], required: true, tip: '合单超限时多余订单任务的分流方式' },
          { key: 'merge_cross', label: '合单跨巷道允许', type: 'switch', def: '关闭', required: true, tip: '关闭时仅合并同巷道任务，分派后不追加其他巷道任务' }
        ]
      },
      {
        title: '任务分配',
        hint: '候选人筛选与最终指派排序；分车不做加权算分',
        fields: [
          { key: 'assign_policy', label: '分配策略', type: 'select', def: '就近原则优先', options: ['就近原则优先', '同库区优先', '同巷道优先'], required: true, tip: '先筛符合作业对象的机器人，再按就近或同库区排序取第一台' },
          { key: 'assign_max_parallel', label: '单机最大并行任务数', type: 'number', def: '1', unit: '个', required: true, tip: '一台机器人同时承接的机器人任务数上限，1 表示串行' },
          { key: 'filter_low_battery', label: '剔除条件 - 低电量', type: 'switch', def: '开启', required: true, rec: true, tip: '低于机型最低接单电量时不参与分配，但可执行在手任务' },
          { key: 'filter_abnormal', label: '剔除条件 - 异常 / 离线', type: 'switch', def: '开启', disabled: true, tip: '硬约束不可关闭，异常与离线机器人不进入候选池' }
        ]
      },
      {
        title: '机器人分车规则',
        hint: '只看两件事：符合作业对象的机器人 + 就近 / 同库区；不做距离、负载、电量、优先级加权评分',
        fields: [
          { key: 'cand_scope', label: '候选机器人范围', type: 'select', def: '符合作业对象的机器人', options: ['符合作业对象的机器人', '同库区机器人', '同巷道机器人', '当前仓库全部可用机器人'], required: true, tip: '符合作业对象 = 机型可作业该库位高度、货位足够、点位可用、电量不低于门槛' },
          { key: 'car_rule', label: '分车规则', type: 'select', def: '就近原则优先', options: ['就近原则优先', '同库区优先', '就近 + 同库区（先同库区再就近）'], required: true, tip: '在符合作业对象的候选集中排序：就近按到起点距离，同库区按库区编码' },
          { key: 'distance_basis', label: '就近判定口径', type: 'select', def: '按可行驶路径距离', options: ['按可行驶路径距离', '按直线距离'], required: true, rec: true, tip: '路径距离更贴近实际空驶成本，直线距离计算更快' },
          { key: 'zone_basis', label: '同库区判定', type: 'select', def: '库区编码相同', options: ['库区编码相同', '巷道编码相同'], required: true, tip: '只有同库区/同巷道的机器人才享受同库区优先' },
          { key: 'tie_break', label: '并列时取舍', type: 'select', def: '电量高者优先', options: ['电量高者优先', '在手任务少者优先', '等待最久者优先'], required: true, tip: '距离或库区完全相同时的裁决口径' },
          { key: 'resume_pref', label: '原机器人续接优先', type: 'switch', def: '开启', required: true, rec: true, tip: '合单或重派时上次执行该任务的机器人优先续接' },
          { key: 'cross_wh', label: '跨仓库 / 跨组织派单', type: 'switch', def: '关闭', disabled: true, tip: '硬约束不可开启：机器人、任务、仓库、组织必须一致' },
          { key: 'assign_trace', label: '指派结果留痕', type: 'text', def: '候选集 / 命中的分车规则 / 最终机器人 / 分派时间记入作业日志', required: true, tip: '人工重派同样留痕，原派发记录不删除' }
        ]
      },
      {
        title: '空闲调度',
        hint: '作业完成先去空巷道待命；超时仍无任务再集中到空闲停放区',
        fields: [
          { key: 'idle_enabled', label: '启用空闲调度', type: 'switch', def: '开启', required: true, tip: '关闭后机器人完成作业即原地待命' },
          { key: 'idle_park_mode', label: '待命停放方式', type: 'select', def: '就近空巷道停放点', options: ['就近空巷道停放点', '同库区空闲点', '指定空闲区'], required: true, tip: '作业完成后的第一落点，优先选择无机器人作业的巷道' },
          { key: 'idle_point_scope', label: '空闲点范围', type: 'select', def: '等待点 / 空闲点（点位类型 = 等待点）', options: ['等待点 / 空闲点（点位类型 = 等待点）', '充电区空闲泊位', '指定点位清单'], required: true, rec: true, tip: '可停放的点位类型，充电区泊位仅在电量不足时使用' },
          { key: 'idle_max_per_aisle', label: '单巷道最大停放台数', type: 'number', def: '2', unit: '台', required: true, tip: '同一巷道最多停放台数，超限自动找下一巷道' },
          { key: 'idle_aisle_rule', label: '巷道选择规则', type: 'select', def: '无机器人作业的巷道优先', options: ['无机器人作业的巷道优先', '同库区就近巷道', '指定巷道白名单'], required: true, tip: '避免停放机器人阻挡取放路径' },
          { key: 'idle_timeout_min', label: '待命超时时长', type: 'number', def: '10', unit: 'min', required: true, rec: true, tip: '超过该时长仍无任务则触发集中调度' },
          { key: 'idle_timeout_action', label: '超时后动作', type: 'select', def: '集中调度到空闲停放区', options: ['集中调度到空闲停放区', '继续原地待命并告警', '转低电量充电排队'], required: true, tip: '集中调度按批次执行，不打断作业中的机器人' },
          { key: 'idle_area', label: '空闲停放区', type: 'select', def: 'HOMER-01 主仓空闲停放区', options: ['HOMER-01 主仓空闲停放区', 'HOMER-02 成品仓空闲停放区', 'HOMER-03 备件仓空闲停放区'], required: true, tip: '一个仓库只允许指定一个空闲停放区' },
          { key: 'idle_batch_max', label: '集中调度批次上限', type: 'number', def: '6', unit: '台/批', required: true, rec: true, tip: '一轮最多下发的机器人数，避免入口拥堵' },
          { key: 'idle_power_off', label: '归巢后断电待机', type: 'switch', def: '关闭', required: true, tip: '开启后归巢即低功耗待机，唤醒会增加 3~5 s 响应' }
        ]
      },
      {
        title: '超时与提级',
        hint: '两个 30 min 阈值分别作用于普通任务提级与 deadline 强制',
        fields: [
          { key: 'timeout_min', label: '普通任务超时阈值', type: 'number', def: '30', unit: 'min', required: true, tip: '入池超过该时长仍未分派即触发提级' },
          { key: 'timeout_action', label: '超时动作', type: 'select', def: '提级并重新分配', options: ['提级并重新分配', '仅提级告警', '仅记录日志'], required: true, tip: '提级后对任务队列与机器人占用关系的处理' },
          { key: 'deadline_force', label: 'deadline 强制', type: 'switch', def: '开启', required: true, rec: true, tip: '临近 deadline 的任务优先占用机器人，可挤占普通任务名额' },
          { key: 'deadline_warn_min', label: 'deadline 临近预警', type: 'number', def: '5', unit: 'min', required: true, tip: '距要求完成时间小于该值时转预警色并提前排位' },
          { key: 'timeout_tie', label: '两类阈值同时命中', type: 'select', def: 'deadline 强制优先', options: ['deadline 强制优先', '超时提级优先', '合并为最高优先级'], required: true, tip: '超时提级与 deadline 强制同时生效时的裁决顺序' }
        ]
      },
      {
        title: '交通管控',
        hint: '按点位预占 + 物理侵占判定，避免同巷道对向死锁',
        fields: [
          { key: 'traffic_prelock', label: '前方点位预占数', type: 'number', def: '5', unit: '点', required: true, tip: '沿前进方向一并锁定的点位数，越大越保守' },
          { key: 'aisle_single_entry', label: '巷道单入口', type: 'switch', def: '开启', required: true, tip: '每条巷道仅允许一个进入方向，对向车辆同向排队' },
          { key: 'occupancy_basis', label: '侵占判定依据', type: 'select', def: '车体包络 + 车头方向', options: ['车体包络 + 车头方向', '仅点位占用'], disabled: true, rec: true, tip: '按机型尺寸计算车体包络并叠加车头方向' },
          { key: 'deadlock_action', label: '死锁解除方式', type: 'select', def: '普通任务强制让行', options: ['普通任务强制让行', '双方停车等人工介入'], required: true, tip: '同巷道对向相遇且无法绕行时的裁决' },
          { key: 'yield_timeout_s', label: '让行等待上限', type: 'number', def: '60', unit: 's', required: true, tip: '超时仍未解除让行则任务转异常并提示人工介入' }
        ]
      },
      {
        title: '失败与重试',
        hint: '取放失败与路径失败共用同一重试计数器',
        fields: [
          { key: 'retry_max', label: '最大重试次数', type: 'number', def: '3', unit: '次', required: true, tip: '单个任务同一环节的失败重试上限' },
          { key: 'retry_gap_s', label: '重试间隔', type: 'number', def: '60', unit: 's', required: true, tip: '两次重试之间的等待时长，机器人保持原位' },
          { key: 'retry_exhaust_action', label: '重试用尽动作', type: 'select', def: '挂起并转人工处理', options: ['挂起并转人工处理', '退回上游系统', '转派其他机器人'], required: true, rec: true, tip: '重试用尽后任务去向，退回时同步回传失败原因' },
          { key: 'fail_report', label: '失败原因回传', type: 'switch', def: '开启', required: true, tip: '是否把失败码与识别结果回传上游系统' }
        ]
      }
    ]
  },
  {
    key: 'scan',
    title: 'Basic',
    hint: '基础校验：机器人执行任务时的三段扫码校验、失败处理与载具来源校验，全局生效；关闭某环节后该环节不做校验，仅记录日志',
    groups: [
      {
        title: '校验环节',
        hint: '库位编码、箱码、SKU 编码分别控制，按顺序逐段校验，前一段不通过即中止',
        fields: [
          { key: 'scan_loc', label: '库位编码扫码校验', type: 'switch', def: '开启', required: true, tip: '到点扫库位码与任务目标库位比对，不一致拒绝取放' },
          { key: 'scan_case', label: '箱码扫码校验', type: 'switch', def: '开启', required: true, tip: '取箱前扫箱码，与任务承载箱号比对' },
          { key: 'scan_sku', label: 'SKU 编码扫码校验', type: 'switch', def: '开启', required: true, rec: true, tip: '按箱内 SKU 与点位库存比对，防止错拣' },
          { key: 'scan_order', label: '三段校验顺序', type: 'select', def: '库位 → 箱码 → SKU（推荐）', options: ['库位 → 箱码 → SKU（推荐）', '箱码 → 库位 → SKU', 'SKU → 箱码 → 库位'], required: true, tip: '顺序错误会导致重复对位，建议保持默认' },
          { key: 'scan_no_capability', label: '未配置扫码能力的机型', type: 'select', def: '阻断任务下发', options: ['阻断任务下发', '仅告警放行'], required: true, tip: '不具备读码能力的机型的处理方式' }
        ]
      },
      {
        title: '校验失败处理',
        hint: '校验失败统一计入取放异常，与失败重试共用计数器',
        fields: [
          { key: 'scan_fail_action', label: '校验失败动作', type: 'select', def: '拒绝取放并挂起任务', options: ['拒绝取放并挂起任务', '原地重试读码', '放行并记录异常'], required: true, tip: '连续失败后的处置方式' },
          { key: 'scan_retry_times', label: '读码重试次数', type: 'number', def: '3', unit: '次', required: true, tip: '同一环节读码失败后的原地重试上限' },
          { key: 'scan_retry_gap_s', label: '读码重试间隔', type: 'number', def: '5', unit: 's', required: true, rec: true, tip: '两次读码之间的等待，给相机重新对焦留时间' }
        ]
      },
      {
        title: '载具来源校验',
        hint: '上游原箱是否带载具编号，决定任务接收时校验还是自动生成',
        fields: [
          { key: 'carrier_auto_generate', label: '载具是否系统生成', type: 'switch', def: '关闭', required: true, rec: true, tip: '开启：任务下发时若上游原箱没有载具编号，系统自动创建一条载具记录并绑定作业库位，出库完成后自动删除该记录；关闭：任务下发时校验载具编号必须已存在，不存在则任务接收失败，由上游补齐后再下发。默认关闭。' }
        ]
      }
    ]
  },
  {
    key: 'upper',
    title: '上位机策略',
    hint: '参数经能力接口下发至 Robot OS，WCS 不参与实时闭环控制；避障、对位精度与读码失败处置由上位机自主执行',
    groups: [
      {
        title: '运动与速度',
        hint: '分空载 / 带载两档，实际限速取本参数与现场安全限速中的较小者',
        fields: [
          { key: 'speed_empty', label: '空载最大速度', type: 'number', def: '1.5', unit: 'm/s', required: true, tip: '无载荷时直线段速度上限' },
          { key: 'speed_loaded', label: '带载最大速度', type: 'number', def: '1', unit: 'm/s', required: true, tip: '载箱时直线段速度上限，须 ≤ 空载' },
          { key: 'speed_site_limit', label: '现场安全限速', type: 'number', def: '1.6', unit: 'm/s', required: true, rec: true, tip: '场地允许的最高速度，两档均取较小者' },
          { key: 'accel', label: '加速度', type: 'number', def: '0.5', unit: 'm/s²', required: true, tip: '起步与升速的加速度上限' },
          { key: 'decel', label: '减速度', type: 'number', def: '0.8', unit: 'm/s²', required: true, tip: '制动减速度上限，与避障减速距离联动' },
          { key: 'curve_ratio', label: '弯道降速比例', type: 'number', def: '60', unit: '%', required: true, rec: true, tip: '过弯速度相对当前档位速度的百分比' },
          { key: 'turn_rate', label: '转弯最大角速度', type: 'number', def: '45', unit: '°/s', required: true, tip: '行进转向与原地旋转的角速度上限' },
          { key: 'dock_settle_s', label: '停靠缓冲时间', type: 'number', def: '1.5', unit: 's', required: true, tip: '到位后等待车体稳定的时间，之后开始取放' },
          { key: 'dock_tolerance_mm', label: '到达点位容差', type: 'number', def: '30', unit: 'mm', required: true, rec: true, tip: '停靠位置允许偏差，超出需重新对位' }
        ]
      },
      {
        title: '取放作业',
        hint: '取放超时单独计时，与任务级超时互不替代',
        fields: [
          { key: 'pick_timeout_s', label: '取箱超时', type: 'number', def: '45', unit: 's', required: true, tip: '单箱取出动作的允许时长' },
          { key: 'place_timeout_s', label: '放箱超时', type: 'number', def: '45', unit: 's', required: true, tip: '单箱放入动作的允许时长' },
          { key: 'pick_retry_times', label: '取放重试次数', type: 'number', def: '3', unit: '次', required: true, rec: true, tip: '同一箱取放的原地重试上限' }
        ]
      },
      {
        title: '电量与充电',
        hint: '本区块为机型级默认值，具体机型策略以「智能充电配置」规则为准',
        fields: [
          { key: 'low_battery_soc', label: '低电量阈值', type: 'number', def: '20', unit: '%', min: 0, max: 100, required: true, tip: '低于该电量不再接新任务并触发回充判定' },
          { key: 'auto_charge', label: '自动回充', type: 'switch', def: '开启', required: true, tip: '是否允许按充电规则自动下发回充任务' },
          { key: 'pile_pick_rule', label: '充电桩选择规则', type: 'select', def: '就近空闲桩优先', options: ['就近空闲桩优先', '同库区空闲桩优先', '排队最短的桩优先'], required: true, rec: true, tip: '多台机器人同时回充时的选桩口径' },
          { key: 'charge_queue_max', label: '回充排队上限', type: 'number', def: '3', unit: '台', required: true, tip: '同一充电区允许排队的机器人数' },
          { key: 'charge_done_soc', label: '充电完成阈值', type: 'number', def: '90', unit: '%', min: 0, max: 100, required: true, tip: '达到该电量即结束充电并释放桩位' },
          { key: 'charge_full_action', label: '满电后动作', type: 'select', def: '释放充电桩并归巢待命', options: ['释放充电桩并归巢待命', '保留桩位等待任务', '转入空闲停放区'], required: true, tip: '满电后的处置方式' },
          { key: 'charge_allow_order', label: '充电中是否接单', type: 'switch', def: '开启', required: true, tip: '开启后可在充电中接取新任务并中断充电' },
          { key: 'charge_fail_action', label: '回充失败动作', type: 'select', def: '转人工并告警', options: ['转人工并告警', '换桩重试', '原地低电待命'], required: true, tip: '回充动作失败后的处置' }
        ]
      },
      {
        title: '通讯与安全',
        hint: '心跳、应答与断连判定均由上位机与 WCS 共同维护',
        fields: [
          { key: 'heartbeat_s', label: '心跳间隔', type: 'number', def: '2', unit: 's', required: true, tip: '机器人上报心跳的时间间隔' },
          { key: 'offline_timeout_s', label: '断连判定时长', type: 'number', def: '10', unit: 's', required: true, tip: '超过该时长未收到心跳即判离线' },
          { key: 'cmd_ack_timeout_s', label: '指令应答超时', type: 'number', def: '5', unit: 's', required: true, tip: '下发指令后等待应答的时长，超时按失败处理' },
          { key: 'estop_action', label: '急停响应', type: 'select', def: '立即停车并上报', options: ['立即停车并上报', '减速停车并上报'], disabled: true, tip: '安全硬约束，不可修改' },
          { key: 'offline_task_action', label: '断连后任务处理', type: 'select', def: '在手机器人任务转异常', options: ['在手机器人任务转异常', '保留任务等重连', '转派其他机器人'], required: true, tip: '机器人离线时其在手任务的处置方式' }
        ]
      },
      {
        title: '状态上报',
        hint: '上报内容决定中控地图能展示哪些实时信息',
        fields: [
          { key: 'report_freq_s', label: '上报频率', type: 'number', def: '1', unit: 's', required: true, tip: '位置与状态的上报频率' },
          { key: 'report_content', label: '上报内容', type: 'select', def: '位置 + 电量 + 任务状态 + 告警码', options: ['位置 + 电量 + 任务状态 + 告警码', '位置 + 任务状态', '位置 + 电量'], required: true, rec: true, tip: '上报内容越全，中控地图与统计越完整' },
          { key: 'report_buffer', label: '离线补传', type: 'switch', def: '开启', required: true, tip: '离线期间缓存状态，恢复连接后补传' }
        ]
      }
    ]
  }
]

/** 全部字段（含所属页签），用于基线快照与变更计数 */
export const ALL_FIELDS = POLICY_TABS.flatMap((t) =>
  t.groups.flatMap((g) => g.fields.map((f) => ({ ...f, tab: t.key })))
)

export function baselineValues(): Record<string, string> {
  const out: Record<string, string> = {}
  ALL_FIELDS.forEach((f) => {
    out[f.key] = f.def
  })
  return out
}

export function upperTabValues(values: Record<string, string>): Record<string, string> {
  const out: Record<string, string> = {}
  ALL_FIELDS.filter((f) => f.tab === 'upper').forEach((f) => {
    out[f.key] = values[f.key] ?? f.def
  })
  return out
}

export const ON_OFF = ONOFF
