<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { pileApi } from '@/api/pile'
import { pileTypeApi } from '@/api/model'
import { mapPointApi } from '@/api/map'
import { useBatchDelete } from '@/composables/useBatchDelete'
import { PILE_MANUAL_STATUSES, type MapPoint, type Pile, type PileSaveReq, type PileType } from '@/types/domain'

/* ---------------- 列表 ---------------- */
const loading = ref(false)
const rows = ref<Pile[]>([])
const total = ref(0)

const query = reactive({
  keyword: '',
  typeCode: '',
  status: '',
  page: 1,
  size: 10
})

const types = ref<PileType[]>([])

async function loadTypes() {
  try {
    types.value = await pileTypeApi.list({ status: '启用' })
  } catch {
    types.value = []
  }
}

async function load() {
  loading.value = true
  try {
    const data = await pileApi.page({ ...query })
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
  query.typeCode = ''
  query.status = ''
  query.page = 1
  load()
}

function statusClass(status: string) {
  if (status === '空闲') return 'on'
  if (status === '充电中') return 'info'
  if (status === '故障') return 'err'
  if (status === '停用' || status === '离线') return 'off'
  return 'warn'
}

/* ---------------- 新增 / 编辑 ---------------- */
const dialog = reactive({ visible: false, mode: 'create' as 'create' | 'edit', code: '' })
const formRef = ref<FormInstance>()
const blank = (): PileSaveReq => ({
  code: '',
  name: '',
  typeCode: '',
  pointCode: '',
  status: '空闲',
  voltage: 0,
  currentA: 0,
  powerKw: 0,
  remark: ''
})
const form = reactive<PileSaveReq>(blank())

const rules: FormRules = {
  name: [{ required: true, message: '请输入充电桩名称', trigger: 'blur' }],
  typeCode: [{ required: true, message: '请选择充电桩型号', trigger: 'change' }]
}

// 停靠点位：只取「充电桩」类型点位（与可绑定类型区分开）
const chargePoints = ref<MapPoint[]>([])
async function loadChargePoints() {
  try {
    const data = await mapPointApi.page({ pointType: '充电桩', page: 1, size: 200 })
    chargePoints.value = data.records
  } catch {
    chargePoints.value = []
  }
}

/** 型号 → 规格带出（策略配置项联动） */
function applyType(typeCode: string) {
  const t = types.value.find((x) => x.code === typeCode)
  if (!t) return
  form.voltage = t.outputVoltageV
  form.currentA = t.outputCurrentA
  form.powerKw = t.ratedPowerKw
}

function openCreate() {
  dialog.mode = 'create'
  dialog.code = ''
  Object.assign(form, blank())
  form.typeCode = types.value[0]?.code || ''
  if (form.typeCode) applyType(form.typeCode)
  dialog.visible = true
  formRef.value?.clearValidate()
}

function openEdit(row: Pile) {
  dialog.mode = 'edit'
  dialog.code = row.code
  Object.assign(form, {
    code: row.code,
    name: row.name,
    typeCode: row.typeCode,
    pointCode: row.pointCode || '',
    status: row.status,
    voltage: row.voltage,
    currentA: row.currentA,
    powerKw: row.powerKw,
    remark: row.remark || ''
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
      await pileApi.create({ ...form })
      ElMessage.success('充电桩已创建')
    } else {
      await pileApi.update(dialog.code, { ...form })
      ElMessage.success('充电桩已更新')
    }
    dialog.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    saving.value = false
  }
}

/* ---------------- 状态流转 ---------------- */
async function changeState(row: Pile, state: string) {
  try {
    await ElMessageBox.confirm(`确认将充电桩「${row.name}」置为「${state}」？`, '状态流转', {
      type: 'warning',
      confirmButtonText: '确认',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await pileApi.changeState(row.code, state)
    ElMessage.success(`已置为${state}`)
    await load()
  } catch {
    /* 提示已弹出 */
  }
}

async function remove(row: Pile) {
  if (row.status === '充电中') {
    ElMessage.warning('充电中不可删除，请先在任务侧结束充电')
    return
  }
  try {
    await ElMessageBox.confirm(`确认删除充电桩「${row.name}」？`, '删除充电桩', {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await pileApi.remove(row.code)
  } catch {
    return
  }
  ElMessage.success('充电桩已删除')
  if (rows.value.length === 1 && query.page > 1) query.page -= 1
  await load()
}

onMounted(() => {
  loadTypes()
  loadChargePoints()
  load()
})

/* 批量删除：充电中或仍占用机器人的桩逐条失败，不影响其它行 */
const { selectedCount, onSelectionChange, batchDelete, deleting } = useBatchDelete<Pile>({
  api: (codes) => pileApi.batchRemove(codes),
  name: '充电桩',
  onDone: load
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>充电桩管理
        <PageTip>
          <b>关联链：</b>充电桩型号（t_pile.type_code）→ 充电桩（t_pile.code）→ 停靠点位（t_pile.point_code）；
          充电中会回写充电机器人（t_pile.charging_robot）与电量。一个点位仅允许一台桩（后端 4012）。

          充电桩通过<b>型号</b>继承功率 / 电压 / 电流规格，通过<b>停靠点位</b>与地图绑定（点位类型须为「充电桩」）。
        人工只允许在「空闲 / 停用 / 故障」之间流转；「充电中」由任务系统写入，且在充电中不可改态与删除。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="search">
        <el-select v-model="query.typeCode" placeholder="型号：全部" clearable style="width: 160px">
          <el-option v-for="t in types" :key="t.code" :label="`${t.code} ${t.name}`" :value="t.code" />
        </el-select>
        <el-select v-model="query.status" placeholder="状态：全部" clearable style="width: 120px">
          <el-option label="空闲" value="空闲" />
          <el-option label="充电中" value="充电中" />
          <el-option label="故障" value="故障" />
          <el-option label="离线" value="离线" />
          <el-option label="停用" value="停用" />
        </el-select>
        <el-input v-model="query.keyword" placeholder="搜索编码 / 名称 / 点位" clearable style="width: 200px" />
        <el-button @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>

        <div class="action-bar">
          <el-button type="primary" @click="openCreate">新增充电桩</el-button>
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
        <el-table-column prop="code" label="桩编码" width="120" />
        <el-table-column prop="name" label="名称" min-width="140" show-overflow-tooltip />
        <el-table-column prop="typeCode" label="型号" width="130" />
        <el-table-column label="停靠点位" width="130">
          <template #default="{ row }">
            <span v-if="row.pointCode" class="mono">{{ row.pointCode }}</span>
            <span v-else class="sub">未绑定</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <span class="status">
              <i class="dot" :class="statusClass(row.status)" />
              {{ row.status }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="当前充电机器人" width="140">
          <template #default="{ row }">
            <span v-if="row.chargingRobot" class="mono">{{ row.chargingRobot }}</span>
            <span v-else class="sub">—</span>
          </template>
        </el-table-column>
        <el-table-column label="机器人电量" width="110" align="right">
          <template #default="{ row }">
            <span v-if="row.robotBattery != null">{{ row.robotBattery }}%</span>
            <span v-else class="sub">—</span>
          </template>
        </el-table-column>
        <el-table-column label="规格 (V / A / kW)" width="150" align="right">
          <template #default="{ row }">
            {{ row.voltage ?? '-' }} / {{ row.currentA ?? '-' }} / {{ row.powerKw ?? '-' }}
          </template>
        </el-table-column>
        <el-table-column prop="operator" label="操作人" width="90" />
        <el-table-column prop="updatedAt" label="更新时间" width="160" />
        <el-table-column label="操作" width="210" fixed="right">
          <template #default="{ row }">
            <span class="op-link" @click="openEdit(row)">编辑</span>
            <span class="op-divider">|</span>
            <el-dropdown trigger="click" @command="(s: string) => changeState(row, s)">
              <span class="op-link" :class="{ 'is-disabled': row.status === '充电中' }">改状态</span>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item
                    v-for="s in PILE_MANUAL_STATUSES"
                    :key="s"
                    :command="s"
                    :disabled="s === row.status"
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
      :title="dialog.mode === 'create' ? '新增充电桩' : '编辑充电桩'"
      width="580px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px">
        <el-form-item label="桩编码">
          <el-input v-model="form.code" :disabled="dialog.mode === 'edit'" placeholder="留空自动生成，如 PILE-B07" />
        </el-form-item>
        <el-form-item label="名称" prop="name">
          <el-input v-model="form.name" placeholder="如 B 区 07 号桩" />
        </el-form-item>
        <el-form-item label="充电桩型号" prop="typeCode">
          <el-select v-model="form.typeCode" style="width: 100%" placeholder="选择型号自动带出规格" @change="applyType">
            <el-option v-for="t in types" :key="t.code" :label="`${t.code} ${t.name}`" :value="t.code" />
          </el-select>
        </el-form-item>
        <el-form-item label="停靠点位">
          <el-select v-model="form.pointCode" filterable clearable style="width: 100%" placeholder="仅列出「充电桩」类型点位">
            <el-option
              v-for="p in chargePoints"
              :key="p.code"
              :label="`${p.code} · ${p.name || p.zone || '充电桩点位'}`"
              :value="p.code"
            />
          </el-select>
        </el-form-item>
        <div class="form-grid">
          <el-form-item label="电压(V)">
            <el-input-number v-model="form.voltage" :min="0" style="width: 100%" />
          </el-form-item>
          <el-form-item label="电流(A)">
            <el-input-number v-model="form.currentA" :min="0" style="width: 100%" />
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="功率(kW)">
            <el-input-number v-model="form.powerKw" :min="0" :step="0.5" style="width: 100%" />
          </el-form-item>
          <el-form-item label="状态">
            <el-select v-model="form.status" style="width: 100%">
              <el-option v-for="s in ['空闲', '故障', '停用']" :key="s" :label="s" :value="s" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" placeholder="选填" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>
