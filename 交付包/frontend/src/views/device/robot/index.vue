<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { robotApi } from '@/api/robot'
import { robotModelApi } from '@/api/robotModel'
import { mapPointApi } from '@/api/map'
import { chargeRuleApi } from '@/api/policy'
import {
  ROBOT_STATES,
  type ChargeRule,
  type MapPoint,
  type Robot,
  type RobotModelVO,
  type RobotSaveReq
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
  online: '' as '' | 'true' | 'false',
  page: 1,
  size: 10
})

/** 型号 / 停靠点位 / 充电规则：弹窗里的只读派生字段都从这三处带出 */
const models = ref<RobotModelVO[]>([])
const points = ref<MapPoint[]>([])
const chargeRules = ref<ChargeRule[]>([])

async function loadRefs() {
  const [ms, ps, rs] = await Promise.allSettled([
    robotModelApi.list(),
    mapPointApi.page({ page: 1, size: 500 }),
    chargeRuleApi.page({ page: 1, size: 200 })
  ])
  models.value = ms.status === 'fulfilled' ? ms.value : []
  points.value =
    ps.status === 'fulfilled'
      ? ps.value.records.filter((p) => !p.disabled && ['路径点', '等待点'].includes(p.pointType))
      : []
  chargeRules.value = rs.status === 'fulfilled' ? rs.value.records.filter((r) => r.status === '启用') : []
}

/** 停放点位下拉：只列未禁用、类型可停靠的点位，同区域优先 */
const pointOptions = computed(() => {
  const area = form.floorArea?.trim()
  if (!area) return points.value
  const hit = points.value.filter((p) => p.zone === area)
  return hit.length ? hit : points.value
})

/** 当前所选型号（派生字段来源） */
const currentModel = computed(() => models.value.find((m) => m.code === form.modelCode))

/** 最低接单电量：取该机型启用的充电规则，机型专属优先于全部机型兜底 */
const modelMinSoc = computed(() => {
  const model = form.modelCode
  const own = chargeRules.value
    .filter((r) => r.modelCode === model)
    .sort((a, b) => a.ruleCode.localeCompare(b.ruleCode))[0]
  const all = chargeRules.value
    .filter((r) => r.modelCode === '全部机型')
    .sort((a, b) => a.ruleCode.localeCompare(b.ruleCode))[0]
  return (own || all)?.minOrderSoc
})

async function load() {
  loading.value = true
  try {
    const data = await robotApi.page({
      page: query.page,
      size: query.size,
      keyword: query.keyword || undefined,
      runState: query.runState || undefined,
      online: query.online === '' ? undefined : query.online === 'true'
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
  query.online = ''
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

/** 作业态：异常红、取/放箱进行中蓝、待取箱橙 */
function jobClass(state?: string) {
  if (!state) return 'off'
  if (state === '作业异常') return 'err'
  if (state === '待取箱') return 'warn'
  return 'info'
}

/* ---------------- 新增 / 编辑 ---------------- */
const dialog = reactive({ visible: false, mode: 'create' as 'create' | 'edit', code: '' })
const formRef = ref<FormInstance>()
/** 所属楼层区域（原型下拉值） */
const FLOOR_AREAS = ['1F A 巷', '1F B 巷', '1F C 巷', '1F D 区', '2F A 巷']

/** 编辑态回显当前点位（只读，由上报写入） */
const editingPoint = ref('')

const blank = (): RobotSaveReq => ({
  code: '',
  name: '',
  modelCode: '',
  warehouseCode: '',
  slots: 0,
  serialNo: '',
  floorArea: '',
  dispatchPriority: 50,
  runState: '空闲',
  parkingPoint: '',
  remark: '',
  battery: 100,
  online: true
})
const form = reactive<RobotSaveReq>(blank())

const rules: FormRules = {
  name: [{ required: true, message: '请输入机器人名称', trigger: 'blur' }],
  modelCode: [{ required: true, message: '请选择机器人型号', trigger: 'change' }],
  serialNo: [{ required: true, message: '请输入序列号', trigger: 'blur' }],
  floorArea: [{ required: true, message: '请选择所属楼层区域', trigger: 'change' }],
  dispatchPriority: [{ required: true, message: '请输入派单优先级', trigger: 'blur' }]
}

/** 选型号后带出货位数（派生只读） */
function onModelChange() {
  const m = currentModel.value
  if (m) form.slots = m.cargoSlots
}

function openCreate() {
  dialog.mode = 'create'
  dialog.code = ''
  editingPoint.value = ''
  Object.assign(form, blank())
  // 默认落到当前筛选仓库或第一个可见仓库，避免空提交
  form.warehouseCode = currentWarehouse.value?.code || ''
  dialog.visible = true
  formRef.value?.clearValidate()
}

function openEdit(row: Robot) {
  dialog.mode = 'edit'
  dialog.code = row.code
  editingPoint.value = row.currentPoint ?? ''
  Object.assign(form, {
    code: row.code,
    name: row.name,
    modelCode: row.modelCode,
    warehouseCode: row.warehouseCode ?? '',
    slots: row.slots,
    serialNo: row.serialNo,
    floorArea: row.floorArea ?? '',
    dispatchPriority: row.dispatchPriority ?? 50,
    runState: row.runState,
    parkingPoint: row.parkingPoint ?? '',
    remark: row.remark ?? '',
    battery: row.battery,
    online: row.online
  })
  dialog.visible = true
  formRef.value?.clearValidate()
}

const saving = ref(false)

async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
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

/* ---------------- 运行状态 ---------------- */
async function changeState(row: Robot, state: string) {
  try {
    await ElMessageBox.confirm(`确认将机器人「${row.name}」置为「${state}」？`, '状态流转', {
      type: 'warning',
      confirmButtonText: '确认',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await robotApi.changeRunState(row.code, state)
    ElMessage.success(`已置为${state}`)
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

onMounted(() => {
  loadRefs()
  load()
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
          <b>口径：</b>运行态决定是否可被派单（仅「空闲」进入选机池），作业态与当前任务由任务系统写入；
          本体载货位数 / 额定载重 / 充电方式 / 匹配充电桩型号为机型派生字段，随型号带出。<br />
          <b>数据范围：</b>只显示当前登录人「可见仓库」下的机器人。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="search">
        <el-select v-model="query.runState" placeholder="运行态：全部" clearable style="width: 150px" @change="search">
          <el-option v-for="s in ROBOT_STATES" :key="s" :label="s" :value="s" />
        </el-select>
        <el-select v-model="query.online" placeholder="在线：全部" clearable style="width: 120px" @change="search">
          <el-option label="在线" value="true" />
          <el-option label="离线" value="false" />
        </el-select>
        <el-input v-model="query.keyword" placeholder="搜索编码 / 名称 / 序列号" clearable style="width: 200px" />
        <el-button @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>

        <div class="action-bar">
          <el-button type="primary" @click="openCreate">新增机器人</el-button>
          <el-button type="danger" plain :disabled="!selectedCount" :loading="deleting" @click="batchDelete">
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
        <el-table-column prop="modelCode" label="机器人型号" width="110" />
        <el-table-column prop="slots" label="载货位数" width="96" align="right" />
        <el-table-column prop="serialNo" label="序列号" width="150" />
        <el-table-column label="运行态" width="104">
          <template #default="{ row }">
            <span class="status">
              <i class="dot" :class="stateClass(row.runState)" />
              {{ row.runState }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="作业态" width="104">
          <template #default="{ row }">
            <span v-if="row.jobState" class="status">
              <i class="dot" :class="jobClass(row.jobState)" />
              {{ row.jobState }}
            </span>
            <span v-else class="sub">—</span>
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
        <el-table-column label="在线" width="80">
          <template #default="{ row }">
            <span class="status">
              <i class="dot" :class="row.online ? 'on' : 'off'" />
              {{ row.online ? '在线' : '离线' }}
            </span>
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
            <span class="op-link" @click="openEdit(row)">编辑</span>
            <span class="op-divider">|</span>
            <el-dropdown trigger="click" @command="(s: string) => changeState(row, s)">
              <span class="op-link" :class="{ 'is-disabled': row.runState === '作业中' }">改状态</span>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item
                    v-for="s in ROBOT_STATES"
                    :key="s"
                    :command="s"
                    :disabled="s === row.runState || s === '作业中'"
                  >
                    置为{{ s }}
                  </el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
            <span class="op-divider">|</span>
            <span class="op-link" @click="remove(row)">删除</span>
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
            <el-input v-model="form.serialNo" placeholder="设备唯一序列号" />
          </el-form-item>
          <el-form-item label="所属楼层区域" prop="floorArea">
            <el-select v-model="form.floorArea" placeholder="请选择楼层区域" style="width: 100%">
              <el-option v-for="a in FLOOR_AREAS" :key="a" :label="a" :value="a" />
            </el-select>
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="派单优先级" prop="dispatchPriority">
            <el-input-number v-model="form.dispatchPriority" :min="1" :max="999" style="width: 100%" />
          </el-form-item>
        </div>

        <div class="derived">
          <div class="derived-hd">机型派生（只读）</div>
          <div class="derived-grid">
            <div class="derived-i">
              <span>本体载货位数</span>
              <b>{{ currentModel ? currentModel.cargoSlots : '—' }}</b>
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
              <span>匹配充电桩型号</span>
              <b>{{ currentModel?.fitPileModelName || currentModel?.fitPileModel || '—' }}</b>
            </div>
            <div class="derived-i">
              <span>最低接单电量(%)</span>
              <b>{{ modelMinSoc ?? '—' }}</b>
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
            <span class="mono sub">{{ editingPoint || '由机器人上报写入' }}</span>
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="运行态">
            <el-select v-model="form.runState" style="width: 100%">
              <el-option v-for="s in ROBOT_STATES" :key="s" :label="s" :value="s" />
            </el-select>
          </el-form-item>
          <el-form-item label="电量(%)">
            <el-input-number v-model="form.battery" :min="0" :max="100" style="width: 100%" />
          </el-form-item>
        </div>
        <el-form-item label="在线">
          <el-switch v-model="form.online" active-text="在线" inactive-text="离线" />
        </el-form-item>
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
