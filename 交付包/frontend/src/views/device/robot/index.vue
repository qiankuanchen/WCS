<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { subscribeRealtime } from '@/api/realtime'
import { robotApi } from '@/api/robot'
import { robotModelApi } from '@/api/robotModel'
import { mapPointApi } from '@/api/map'
import { zoneApi } from '@/api/zone'
import {
  ROBOT_STATES,
  type MapPoint,
  type Robot,
  type RobotModelVO,
  type RobotSaveReq,
  type Zone
} from '@/types/domain'
import { useBatchDelete } from '@/composables/useBatchDelete'
import { useWarehouses } from '@/composables/useOptions'

/* ---------------- 列表 ---------------- */
const loading = ref(false)
const rows = ref<Robot[]>([])
const total = ref(0)

/** 单仓部署：仓库固定为当前仓库，仅用于新增时的默认值 */
const { warehouses, currentWarehouse, currentWarehouseText } = useWarehouses()

const query = reactive({
  keyword: '',
  runState: '',
  page: 1,
  size: 10
})

/** 型号 / 停靠点位：弹窗里的只读派生字段从这两处带出 */
const models = ref<RobotModelVO[]>([])
const points = ref<MapPoint[]>([])

async function loadRefs() {
  const [ms, ps] = await Promise.allSettled([
    robotModelApi.list(),
    mapPointApi.page({ page: 1, size: 500 })
  ])
  models.value = ms.status === 'fulfilled' ? ms.value : []
  points.value =
    ps.status === 'fulfilled'
      ? ps.value.records.filter((p) => !p.disabled && ['路径点', '等待点'].includes(p.pointType))
      : []
}

/** 停放点位下拉：只列未禁用、类型可停靠的点位 */
const pointOptions = computed(() => points.value)

/** 当前所选型号（派生字段来源） */
const currentModel = computed(() => models.value.find((m) => m.code === form.modelCode))

async function load() {
  loading.value = true
  try {
    const data = await robotApi.page({
      page: query.page,
      size: query.size,
      keyword: query.keyword || undefined,
      runState: query.runState || undefined
    })
    rows.value = data.records
    total.value = data.total
  } catch {
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  load()
}

function reset() {
  query.keyword = ''
  query.runState = ''
  query.page = 1
  load()
}

function stateClass(state: string) {
  if (state === '空闲') return 'on'
  if (state === '调度中' || state === '作业中') return 'info'
  if (state === '充电') return 'warn'
  if (state === '异常') return 'err'
  return 'off'
}

/* ---------------- 新增 / 编辑 ---------------- */
const dialog = reactive({ visible: false, mode: 'create' as 'create' | 'edit', code: '' })
const formRef = ref<FormInstance>()
/** 编辑态回显机器人上报的当前点位（与人工校正值对比展示） */
const editingPoint = ref('')
/** 编辑态回显当前运行态（只读展示，不可改） */
const currentRowState = ref('')

const blank = (): RobotSaveReq => ({
  code: '',
  name: '',
  modelCode: '',
  warehouseCode: '',
  zoneScope: 'ALL',
  slots: 0,
  serialNo: '',
  ipAddress: '',
  dispatchPriority: 50,
  currentPoint: '',
  parkingPoint: '',
  remark: '',
  battery: 100,
  online: true
})
const form = reactive<RobotSaveReq>(blank())

/* ---------------- 所属库区 ----------------
   口径：ALL = 全仓通吃；否则只在这些库区作业。
   库区列表随「所属仓库」联动，跨仓库区不允许选。 */
const allZones = ref<Zone[]>([])
const zoneMode = ref<'all' | 'pick'>('all')
const pickedZones = ref<string[]>([])

async function loadZones() {
  try {
    allZones.value = await zoneApi.options()
  } catch {
    allZones.value = []
  }
}

/** 当前仓库下可选的库区：未挂仓库的库区（历史数据）一并放开，避免选不出来 */
const zoneOptions = computed(() =>
  allZones.value.filter((z) => !z.warehouseCode || !form.warehouseCode || z.warehouseCode === form.warehouseCode)
)

const zoneName = (code: string) => allZones.value.find((z) => z.code === code)?.name || code

/** 库区范围 → 展示文案：ALL 显示「全部库区」，其余列出库区名 */
function zoneScopeText(scope?: string) {
  if (!scope || scope === 'ALL') return '全部库区'
  const names = scope.split(',').filter(Boolean).map(zoneName)
  return names.length ? names.join('、') : '全部库区'
}

function applyZoneScope(scope?: string) {
  if (!scope || scope === 'ALL') {
    zoneMode.value = 'all'
    pickedZones.value = []
    return
  }
  zoneMode.value = 'pick'
  pickedZones.value = scope.split(',').filter(Boolean)
}

/** 提交前合成 zoneScope；选了「指定库区」但一个没选时拦下来 */
function composeZoneScope(): string | null {
  if (zoneMode.value === 'all') return 'ALL'
  if (!pickedZones.value.length) {
    ElMessage.warning('已选择「指定库区」，请至少勾选一个库区')
    return null
  }
  return pickedZones.value.join(',')
}

const rules: FormRules = {
  name: [{ required: true, message: '请输入机器人名称', trigger: 'blur' }],
  modelCode: [{ required: true, message: '请选择机器人型号', trigger: 'change' }],
  ipAddress: [
    {
      // 必填：IP 是与上位机打通的前提，没有 IP 无法下发与回传
      required: true,
      message: '请输入设备 IP（与上位机通讯必需）',
      trigger: 'blur'
    },
    {
      validator: (_r, v: string, cb) => {
        const s = (v || '').trim()
        if (!s) return cb(new Error('请输入设备 IP（与上位机通讯必需）'))
        const v4 = /^(?:(?:25[0-5]|2[0-4]\d|1\d{2}|[1-9]?\d)\.){3}(?:25[0-5]|2[0-4]\d|1\d{2}|[1-9]?\d)$/
        const v6 = /^[0-9a-fA-F:]{3,45}$/
        if (v4.test(s) || v6.test(s)) return cb()
        cb(new Error('IP 格式不正确，如 192.168.1.10'))
      },
      trigger: 'blur'
    }
  ],
  dispatchPriority: [{ required: true, message: '请输入派单优先级', trigger: 'blur' }]
}

/** 选型号后刷新派生展示：载货位改由「自身库配置」按型号维护，此处不再从型号带出 */
function onModelChange() {
  // 载货位布局统一在「自身库配置」里按型号维护（层 × 层内行 × 层内列），机器人台账不再派生该值
}

function openCreate() {
  dialog.mode = 'create'
  dialog.code = ''
  editingPoint.value = ''
  currentRowState.value = ''
  Object.assign(form, blank())
  // 默认落到当前筛选仓库或第一个可见仓库，避免空提交
  form.warehouseCode = currentWarehouse.value?.code || ''
  applyZoneScope('ALL')
  dialog.visible = true
  formRef.value?.clearValidate()
}

function openEdit(row: Robot) {
  dialog.mode = 'edit'
  dialog.code = row.code
  editingPoint.value = row.currentPoint ?? ''
  currentRowState.value = row.runState ?? ''
  Object.assign(form, {
    code: row.code,
    name: row.name,
    modelCode: row.modelCode,
    warehouseCode: row.warehouseCode ?? '',
    zoneScope: row.zoneScope ?? 'ALL',
    slots: row.slots,
    serialNo: row.serialNo,
    ipAddress: row.ipAddress ?? '',
    dispatchPriority: row.dispatchPriority ?? 50,
    currentPoint: row.currentPoint ?? '',
    parkingPoint: row.parkingPoint ?? '',
    remark: row.remark ?? '',
    battery: row.battery
  })
  applyZoneScope(row.zoneScope)
  dialog.visible = true
  formRef.value?.clearValidate()
}

const saving = ref(false)

async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    // 库区范围由单选 + 多选合成后提交
    const scope = composeZoneScope()
    if (scope === null) return
    form.zoneScope = scope
    if (dialog.mode === 'create') {
      await robotApi.create({ ...form })
      ElMessage.success('机器人已创建')
    } else {
      await robotApi.update(dialog.code, { ...form })
      ElMessage.success('机器人已更新')
    }
    dialog.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    saving.value = false
  }
}

/* ---------------- 上线 / 下线 ----------------
   运行态（空闲 / 调度中 / 作业中 / 充电 / 异常）由机器人上报、任务派发与急停驱动，
   台账只提供「上线 / 下线」这一种人工干预，避免把状态改乱。 */
async function toggleOnline(row: Robot) {
  const toOnline = row.online === false
  if (!toOnline && (row.runState === '作业中' || row.runState === '调度中')) {
    ElMessage.warning('机器人正在执行任务，请先结束任务再下线')
    return
  }
  try {
    await ElMessageBox.confirm(
      toOnline
        ? `确认将机器人「${row.name}」上线？上线后接入调度，可参与派单。`
        : `确认将机器人「${row.name}」下线？下线后退出调度，不再参与派单。`,
      toOnline ? '机器人上线' : '机器人下线',
      { type: 'warning', confirmButtonText: '确认', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await robotApi.command(row.code, toOnline ? '上线' : '下线')
    ElMessage.success(toOnline ? '已上线，可参与派单' : '已下线，退出调度')
    await load()
  } catch {
    /* 提示已弹出 */
  }
}

async function remove(row: Robot) {
  if (row.runState === '作业中') {
    ElMessage.warning('机器人作业中，请先结束任务')
    return
  }
  try {
    await ElMessageBox.confirm(`确认删除机器人「${row.name}」？`, '删除机器人', {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await robotApi.remove(row.code)
  } catch {
    return
  }
  ElMessage.success('机器人已删除')
  if (rows.value.length === 1 && query.page > 1) query.page -= 1
  await load()
}

/** 实时订阅：机器人状态变化时就地更新该行，不整表重载（避免翻页/勾选被重置） */
let unsubscribe: (() => void) | null = null

onMounted(() => {
  loadRefs()
  loadZones()
  load()
  unsubscribe = subscribeRealtime('robot', (msg) => {
    if (msg.event !== 'status-changed') return
    const next = msg.payload as Robot | null
    if (!next?.code) return
    const idx = rows.value.findIndex((r) => r.code === next.code)
    if (idx >= 0) rows.value[idx] = { ...rows.value[idx], ...next }
  })
})

onUnmounted(() => {
  unsubscribe?.()
})

/* 批量删除：作业中或仍有任务关联的机器人逐条失败，不影响其它行 */
const { selectedCount, onSelectionChange, batchDelete, deleting } = useBatchDelete<Robot>({
  api: (codes) => robotApi.batchRemove(codes),
  name: '机器人',
  onDone: load
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>机器人管理
        <PageTip :width="540">
          <b>关联链：</b>机器人（t_robot.warehouse_code）→ 仓库；机器人 → 型号（t_robot_model）→ 目标对象；
          当前点位 / 停放点位引用地图点位 t_map_point.code。<br />
          <b>所属仓库：</b>机器人挂在仓库下，中控地图只画当前地图所属仓库的机器人，
          派单选机接口 <code>/robots/options</code> 也只返回该范围内的「空闲」机器人。<br />
          <b>口径：</b>状态决定是否可被派单（仅「空闲」进入选机池），当前任务由任务系统写入；
          额定载重 / 充电方式 / 匹配充电桩类型为机型派生字段，随型号带出；本体载货位改由「自身库配置」按型号维护。
          IP 为必填项，是与上位机（RCS / Robot OS）打通的下发与回传入口。<br />
          <b>电量口径：</b>电量由上位机上报，本系统只接收展示；能否接单不在这里判断——有 WCS 时由「充电策略」的低电量阈值控制，
          无 WCS 时由上位机自身的电量管理逻辑控制。序列号为选填的铭牌号，不参与通讯。<br />
          <b>数据范围：</b>只显示当前登录人「可见仓库」下的机器人。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="search">
        <el-select v-model="query.runState" placeholder="状态：全部" clearable style="width: 150px" @change="search">
          <el-option v-for="s in ROBOT_STATES" :key="s" :label="s" :value="s" />
        </el-select>
        <el-input v-model="query.keyword" placeholder="搜索编码 / 名称 / 序列号" clearable style="width: 200px" />
        <el-button @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>

        <div class="action-bar">
          <el-button v-perm="'BTN:P04:CREATE'" type="primary" @click="openCreate">新增机器人</el-button>
          <el-button v-perm="'BTN:P04:DELETE'" type="danger" plain :disabled="!selectedCount" :loading="deleting" @click="batchDelete">
            批量删除{{ selectedCount ? `（${selectedCount}）` : '' }}
          </el-button>
        </div>
      </div>

      <el-table
        v-loading="loading"
        :data="rows"
        border
        style="width: 100%"
        @selection-change="onSelectionChange"
      >
        <el-table-column type="selection" width="44" />
        <el-table-column prop="code" label="机器人编码" width="112" fixed="left" />
        <el-table-column prop="name" label="机器人名称" min-width="120" show-overflow-tooltip />
        <el-table-column prop="warehouseCode" label="所属仓库" width="100" />
        <el-table-column label="所属库区" min-width="170" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="!row.zoneScope || row.zoneScope === 'ALL'" class="sub">全部库区</span>
            <span v-else>{{ zoneScopeText(row.zoneScope) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="modelCode" label="机器人型号" width="110" />
        <el-table-column prop="slots" label="载货位数" width="96" align="right" />
        <el-table-column prop="serialNo" label="序列号" width="150" />
        <el-table-column label="IP" width="140">
          <template #default="{ row }">
            <span v-if="row.ipAddress" class="mono">{{ row.ipAddress }}</span>
            <span v-else class="sub">—</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="104">
          <template #default="{ row }">
            <span class="status">
              <i class="dot" :class="stateClass(row.runState)" />
              {{ row.runState }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="currentTask" label="当前任务" min-width="130" show-overflow-tooltip />
        <el-table-column label="电量" width="130">
          <template #default="{ row }">
            <el-progress
              :percentage="row.battery ?? 0"
              :stroke-width="8"
              :color="(row.battery ?? 0) < 20 ? '#F53F3F' : (row.battery ?? 0) < 40 ? '#FF7D00' : '#00B42A'"
            />
          </template>
        </el-table-column>
        <el-table-column label="当前点位" width="118">
          <template #default="{ row }">
            <span v-if="row.currentPoint" class="mono">{{ row.currentPoint }}</span>
            <span v-else class="sub">—</span>
          </template>
        </el-table-column>
        <el-table-column label="停放点位" width="118">
          <template #default="{ row }">
            <span v-if="row.parkingPoint" class="mono">{{ row.parkingPoint }}</span>
            <span v-else class="sub">—</span>
          </template>
        </el-table-column>
        <el-table-column label="更新时间" width="170">
          <template #default="{ row }">
            <span class="mono">{{ row.updatedAt ? row.updatedAt.replace('T', ' ').slice(0, 19) : '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="210" fixed="right">
          <template #default="{ row }">
            <span class="op-link" v-perm="'BTN:P04:EDIT'" @click="openEdit(row)">编辑</span>
            <span class="op-divider">|</span>
            <!-- 只给上下线：运行态由上报与任务驱动，不提供人工改状态 -->
            <span
              class="op-link"
              v-perm="'BTN:P04:TOGGLE'"
              :class="{
                'is-disabled':
                  row.online !== false && (row.runState === '作业中' || row.runState === '调度中')
              }"
              @click="toggleOnline(row)"
            >
              {{ row.online === false ? '上线' : '下线' }}
            </span>
            <span class="op-divider">|</span>
            <span class="op-link" v-perm="'BTN:P04:DELETE'" @click="remove(row)">删除</span>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.size"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next, jumper"
          @current-change="load"
          @size-change="search"
        />
      </div>
    </div>

    <el-dialog
      v-model="dialog.visible"
      :title="dialog.mode === 'create' ? '新增机器人' : '编辑机器人'"
      width="720px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="128px">
        <div class="form-grid">
          <el-form-item label="机器人编码" prop="code">
            <el-input v-model="form.code" :disabled="dialog.mode === 'edit'" placeholder="留空自动生成，如 RBT-09" />
          </el-form-item>
          <el-form-item label="机器人名称" prop="name">
            <el-input v-model="form.name" placeholder="如 一号搬运机器人" />
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="机器人型号" prop="modelCode">
            <el-select v-model="form.modelCode" placeholder="请选择型号" style="width: 100%" @change="onModelChange">
              <el-option
                v-for="m in models"
                :key="m.code"
                :label="`${m.code} ${m.name}`"
                :value="m.code"
                :disabled="m.status === '停用'"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="所属仓库">
            <el-input :model-value="currentWarehouseText" disabled />
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="序列号" prop="serialNo">
            <el-input v-model="form.serialNo" placeholder="选填，设备唯一序列号" />
          </el-form-item>
          <el-form-item label="IP" prop="ipAddress">
            <el-input v-model="form.ipAddress" placeholder="必填，如 192.168.1.10（与上位机通讯）" clearable />
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="派单优先级" prop="dispatchPriority">
            <el-input-number v-model="form.dispatchPriority" :min="1" :max="999" style="width: 100%" />
          </el-form-item>
        </div>

        <!-- 所属库区：全部库区 / 指定若干库区，两种口径 -->
        <el-form-item label="所属库区">
          <div class="zone-scope">
            <el-radio-group v-model="zoneMode" size="small">
              <el-radio-button value="all">全部库区</el-radio-button>
              <el-radio-button value="pick">指定库区</el-radio-button>
            </el-radio-group>
            <el-select
              v-if="zoneMode === 'pick'"
              v-model="pickedZones"
              multiple
              collapse-tags
              collapse-tags-tooltip
              placeholder="选择库区，可多选"
              style="width: 100%"
            >
              <el-option
                v-for="z in zoneOptions"
                :key="z.code"
                :label="`${z.name}（${z.code}）`"
                :value="z.code"
              />
            </el-select>
            <div class="dlg-hint">
              <template v-if="zoneMode === 'all'">全仓所有库区都参与调度，未单独指定时默认此项。</template>
              <template v-else>
                只在这些库区作业，可多选；库区按「所属仓库」过滤，跨仓库的库区不能选。
              </template>
            </div>
          </div>
        </el-form-item>

        <div class="derived">
          <div class="derived-hd">机型派生（只读）</div>
          <div class="derived-grid">
            <div class="derived-i">
              <span>本体载货位</span>
              <b>{{ form.slots || '—' }}<em class="derived-hint">（见自身库配置）</em></b>
            </div>
            <div class="derived-i">
              <span>额定载重(kg)</span>
              <b>{{ currentModel?.ratedLoadKg ?? '—' }}</b>
            </div>
            <div class="derived-i">
              <span>充电方式</span>
              <b>{{ currentModel?.chargeMode || '—' }}</b>
            </div>
            <div class="derived-i">
              <span>匹配充电桩类型</span>
              <b>{{ currentModel?.fitPileModelName || currentModel?.fitPileModel || '—' }}</b>
            </div>
          </div>
        </div>

        <div class="form-grid">
          <el-form-item label="停放点位">
            <el-select
              v-model="form.parkingPoint"
              placeholder="路径点 / 等待点"
              clearable
              filterable
              style="width: 100%"
            >
              <el-option
                v-for="p in pointOptions"
                :key="p.code"
                :label="`${p.code} ${p.name || ''}`"
                :value="p.code"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="当前点位">
            <el-select
              v-model="form.currentPoint"
              placeholder="现场校正：选机器人实际所在点位"
              clearable
              filterable
              style="width: 100%"
            >
              <el-option
                v-for="p in pointOptions"
                :key="p.code"
                :label="`${p.code} ${p.name || ''}`"
                :value="p.code"
              />
            </el-select>
            <div class="sub" style="font-size: 12px; line-height: 1.6">
              正常由机器人上报写入；现场位置与系统不一致时可在此人工校正
              <template v-if="editingPoint"> · 上报值 <span class="mono">{{ editingPoint }}</span></template>
            </div>
          </el-form-item>
        </div>
        <div class="form-grid">
          <!-- 状态只读：由机器人上报、任务派发与急停驱动，人工只做上下线（列表操作） -->
          <el-form-item label="状态">
            <div class="ro-state">
              <span v-if="dialog.mode === 'create'" class="sub">新建后为空闲，上线即可参与派单</span>
              <template v-else>
                <span class="status">
                  <i class="dot" :class="stateClass(currentRowState)" />
                  {{ currentRowState || '—' }}
                </span>
                <span class="sub">由上报与任务驱动，不可手工改；上下线在列表操作</span>
              </template>
            </div>
          </el-form-item>
          <el-form-item label="电量(%)">
            <el-input-number v-model="form.battery" :min="0" :max="100" style="width: 100%" />
          </el-form-item>
        </div>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="255" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
/* 状态只读展示：状态点 + 说明竖排，说明不挤占标签列 */
.ro-state {
  display: flex;
  flex-direction: column;
  gap: 2px;
  line-height: 1.5;
}
/* 所属库区：单选切换后下拉撑满行宽，提示文案压在下方 */
.zone-scope {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.dlg-hint {
  font-size: 11.5px;
  line-height: 1.5;
  color: #86909c;
}
/* 机型派生只读区：不占表单校验，用浅底块与可编辑字段区分 */
.derived {
  margin: 2px 0 16px;
  padding: 8px 10px 10px;
  border: 1px dashed #e5e6eb;
  border-radius: 6px;
  background: #fafbfc;
}
.derived-hd {
  margin-bottom: 6px;
  font-size: 12px;
  color: #86909c;
}
.derived-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 6px 12px;
}
.derived-i {
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: 12px;
}
.derived-i span {
  color: #86909c;
}
.derived-i b {
  font-weight: 600;
  color: #1d2129;
}
</style>
