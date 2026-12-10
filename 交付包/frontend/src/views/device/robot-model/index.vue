<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { robotModelApi } from '@/api/robotModel'
import { pileTypeApi } from '@/api/model'
import {
  AUTO_DISPATCH,
  CHARGE_POSITIONS,
  ROBOT_CHARGE_MODES,
  WHEEL_TYPES,
  type PileType,
  type RobotModelSaveReq,
  type RobotModelVO
} from '@/types/domain'
import { useBatchDelete } from '@/composables/useBatchDelete'

const loading = ref(false)
const rows = ref<RobotModelVO[]>([])
const piles = ref<PileType[]>([])
const query = reactive({ keyword: '', status: '', chargeMode: '' })

async function load() {
  loading.value = true
  try {
    rows.value = await robotModelApi.list({
      keyword: query.keyword || undefined,
      status: query.status || undefined,
      chargeMode: query.chargeMode || undefined
    })
  } catch {
    rows.value = []
  } finally {
    loading.value = false
  }
}

function reset() {
  query.keyword = ''
  query.status = ''
  query.chargeMode = ''
  load()
}

const summary = computed(() => {
  const total = rows.value.length
  const enabled = rows.value.filter((r) => r.status === '启用').length
  const robots = rows.value.reduce((s, r) => s + (r.robotCount || 0), 0)
  const targets = rows.value.reduce((s, r) => s + (r.targetCount || 0), 0)
  return { total, enabled, robots, targets }
})

const dialog = reactive({ visible: false, mode: 'create' as 'create' | 'edit', code: '' })
const formRef = ref<FormInstance>()
const blank = (): RobotModelSaveReq => ({
  code: '',
  name: '',
  wheelType: WHEEL_TYPES[0],
  sizeMm: '',
  chassisRotateMm: undefined,
  topIdleMm: '',
  topWorkMm: '',
  ratedLoadKg: 500,
  speedMps: 1,
  accelMps2: 0.5,
  decelMps2: 0.5,
  chargeMode: ROBOT_CHARGE_MODES[0],
  chargePosition: CHARGE_POSITIONS[0],
  fitPileModel: '',
  autoDispatch: '是',
  status: '启用',
  remark: ''
})
const form = reactive<RobotModelSaveReq>(blank())

const rules: FormRules = {
  code: [
    { required: true, message: '请输入型号编码', trigger: 'blur' },
    { pattern: /^[A-Z][A-Z0-9-]{1,23}$/, message: '大写字母开头，2~24 位大写字母 / 数字 / 短横线', trigger: 'blur' }
  ],
  name: [{ required: true, message: '请输入型号名称', trigger: 'blur' }],
  wheelType: [{ required: true, message: '请选择轮系', trigger: 'change' }],
  ratedLoadKg: [{ required: true, message: '请输入额定载重', trigger: 'blur' }]
}

function openCreate() {
  dialog.mode = 'create'
  dialog.code = ''
  Object.assign(form, blank())
  dialog.visible = true
  formRef.value?.clearValidate()
}

function openEdit(row: RobotModelVO) {
  dialog.mode = 'edit'
  dialog.code = row.code
  Object.assign(form, {
    code: row.code,
    name: row.name,
    wheelType: row.wheelType,
    sizeMm: row.sizeMm,
    chassisRotateMm: row.chassisRotateMm,
    topIdleMm: row.topIdleMm,
    topWorkMm: row.topWorkMm,
    ratedLoadKg: row.ratedLoadKg,
    speedMps: row.speedMps,
    accelMps2: row.accelMps2,
    decelMps2: row.decelMps2,
    chargeMode: row.chargeMode,
    chargePosition: row.chargePosition,
    fitPileModel: row.fitPileModel,
    autoDispatch: row.autoDispatch,
    status: row.status,
    remark: row.remark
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
      await robotModelApi.create({ ...form })
      ElMessage.success('机器人型号已创建')
    } else {
      await robotModelApi.update(dialog.code, { ...form })
      ElMessage.success('机器人型号已更新')
    }
    dialog.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    saving.value = false
  }
}

async function remove(row: RobotModelVO) {
  const busy = row.robotCount > 0
    ? `该型号已投产 ${row.robotCount} 台机器人，删除会被拒绝（后端 2082）。`
    : row.targetCount > 0
      ? `该型号仍有 ${row.targetCount} 条目标对象配置，需先删除配置（后端 2082）。`
      : '删除后型号不可恢复。'
  try {
    await ElMessageBox.confirm(`确认删除机器人型号「${row.name}」？${busy}`, '删除机器人型号', {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await robotModelApi.remove(row.code)
  } catch {
    return
  }
  ElMessage.success('机器人型号已删除')
  await load()
}

onMounted(async () => {
  piles.value = await pileTypeApi.list().catch(() => [])
  await load()
})

/* 批量删除：被机器人或目标对象引用的型号逐条失败，不影响其它行 */
const { selectedCount, onSelectionChange, batchDelete, deleting } = useBatchDelete<RobotModelVO>({
  api: (codes) => robotModelApi.batchRemove(codes),
  name: '机器人型号',
  onDone: load
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>机器人型号
        <PageTip :width="520">
          <b>当前统计：</b>筛选 {{ summary.total }} 个型号，启用 {{ summary.enabled }} 个；已投产机器人 {{ summary.robots }} 台，
          目标对象配置 {{ summary.targets }} 条。<br />
          <b>关联链：</b>机器人型号（t_robot_model.code）← 机器人（t_robot.model_code）、
          目标对象配置（t_robot_target.model_code）；型号 → 匹配充电桩类型（fit_pile_model → t_pile_type.code）。<br />
          <b>口径：</b>型号是机器人台账的规格模板，新建机器人时按型号带出额定载重 / 充电方式等参数，
          并作为「目标对象配置」与调度选车的约束来源。本体载货位（层 × 层内行 × 层内列）不在型号上维护，
          统一在「自身库配置」里按机器人配置。<br />
          <b>删除守卫：</b>型号被机器人台账或目标对象引用时拒绝删除（后端 2082）。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="load">
        <el-select v-model="query.chargeMode" placeholder="补能方式：全部" clearable style="width: 160px" @change="load">
          <el-option v-for="m in ROBOT_CHARGE_MODES" :key="m" :label="m" :value="m" />
        </el-select>
        <el-select v-model="query.status" placeholder="状态：全部" clearable style="width: 110px" @change="load">
          <el-option label="启用" value="启用" />
          <el-option label="停用" value="停用" />
        </el-select>
        <el-input v-model="query.keyword" placeholder="搜索型号编码 / 名称" clearable style="width: 200px" @clear="load" />
        <el-button @click="load">查询</el-button>
        <el-button @click="reset">重置</el-button>

        <div class="action-bar">
          <el-button v-perm="'BTN:P12:CREATE'" type="primary" @click="openCreate">新增型号</el-button>
          <el-button v-perm="'BTN:P12:DELETE'" type="danger" plain :disabled="!selectedCount" :loading="deleting" @click="batchDelete">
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
        <el-table-column prop="code" label="型号编码" width="120" />
        <el-table-column prop="name" label="型号名称" min-width="180" show-overflow-tooltip />
        <el-table-column prop="wheelType" label="轮系" width="110" />
        <el-table-column prop="sizeMm" label="外形尺寸(mm)" width="140" />
        <el-table-column label="底盘旋转范围" width="115" align="right">
          <template #default="{ row }">{{ row.chassisRotateMm != null ? `${row.chassisRotateMm} mm` : '—' }}</template>
        </el-table-column>
        <el-table-column label="上装空闲范围" width="115" show-overflow-tooltip>
          <template #default="{ row }">{{ row.topIdleMm || '—' }}</template>
        </el-table-column>
        <el-table-column label="上装作业范围" width="115" show-overflow-tooltip>
          <template #default="{ row }">{{ row.topWorkMm || '—' }}</template>
        </el-table-column>
        <el-table-column prop="ratedLoadKg" label="额定载重(kg)" width="120" align="right" />
        <el-table-column prop="speedMps" label="速度(m/s)" width="100" align="right" />
        <el-table-column label="加/减速度(m/s²)" width="140" align="right">
          <template #default="{ row }">
            {{ row.accelMps2 ?? '—' }} / {{ row.decelMps2 ?? '—' }}
          </template>
        </el-table-column>
        <el-table-column prop="chargeMode" label="充电方式" width="120" />
        <el-table-column prop="chargePosition" label="充电位置" width="110" />
        <el-table-column label="匹配充电桩类型" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">
            {{ row.fitPileModelName || '—' }}
            <span v-if="row.fitPileModel" class="mono">（{{ row.fitPileModel }}）</span>
          </template>
        </el-table-column>
        <el-table-column prop="autoDispatch" label="自动接单" width="90" align="center" />
        <el-table-column prop="robotCount" label="在用台数" width="90" align="right" />
        <el-table-column prop="targetCount" label="目标对象数" width="100" align="right" />
        <el-table-column label="状态" width="86">
          <template #default="{ row }">
            <span class="status">
              <i class="dot" :class="row.status === '启用' ? 'on' : 'off'" />
              {{ row.status }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="操作人" width="100">
          <template #default="{ row }">{{ row.operator || '—' }}</template>
        </el-table-column>
        <el-table-column label="更新时间" width="170">
          <template #default="{ row }">
            <span class="mono">{{ row.updatedAt ? row.updatedAt.replace('T', ' ').slice(0, 19) : '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="120" fixed="right">
          <template #default="{ row }">
            <span class="op-link" v-perm="'BTN:P12:EDIT'" @click="openEdit(row)">编辑</span>
            <span class="op-divider">|</span>
            <span class="op-link" v-perm="'BTN:P12:DELETE'" @click="remove(row)">删除</span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog
      v-model="dialog.visible"
      :title="dialog.mode === 'create' ? '新增机器人型号' : '编辑机器人型号'"
      width="720px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="130px">
        <div class="form-grid">
          <el-form-item label="型号编码" prop="code">
            <el-input v-model="form.code" :disabled="dialog.mode === 'edit'" placeholder="如 QC-F" />
          </el-form-item>
          <el-form-item label="型号名称" prop="name">
            <el-input v-model="form.name" placeholder="如 青龙四号（料箱）" />
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="轮系" prop="wheelType">
            <el-select v-model="form.wheelType" style="width: 100%">
              <el-option v-for="w in WHEEL_TYPES" :key="w" :label="w" :value="w" />
            </el-select>
          </el-form-item>
          <el-form-item label="外形尺寸(mm)">
            <el-input v-model="form.sizeMm" placeholder="长*宽*高，如 1145*720*1250" />
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="底盘旋转(mm)">
            <el-input-number v-model="form.chassisRotateMm" :min="0" :step="10" style="width: 100%" />
          </el-form-item>
          <el-form-item label="上装空闲范围">
            <el-input v-model="form.topIdleMm" placeholder="如 R≤680" />
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="上装作业范围">
            <el-input v-model="form.topWorkMm" placeholder="如 R≤1850" />
          </el-form-item>
          <el-form-item label="运行速度(m/s)">
            <el-input-number v-model="form.speedMps" :min="0" :step="0.1" :precision="2" style="width: 100%" />
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="额定载重(kg)" prop="ratedLoadKg">
            <el-input-number v-model="form.ratedLoadKg" :min="0" :step="50" style="width: 100%" />
          </el-form-item>
          <el-form-item label="补能方式">
            <el-select v-model="form.chargeMode" style="width: 100%">
              <el-option v-for="m in ROBOT_CHARGE_MODES" :key="m" :label="m" :value="m" />
            </el-select>
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="加速度(m/s²)">
            <el-input-number v-model="form.accelMps2" :min="0" :step="0.1" :precision="2" style="width: 100%" />
          </el-form-item>
          <el-form-item label="减速度(m/s²)">
            <el-input-number v-model="form.decelMps2" :min="0" :step="0.1" :precision="2" style="width: 100%" />
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="充电位置">
            <el-select v-model="form.chargePosition" style="width: 100%">
              <el-option v-for="p in CHARGE_POSITIONS" :key="p" :label="p" :value="p" />
            </el-select>
          </el-form-item>
          <el-form-item label="自动接单">
            <el-radio-group v-model="form.autoDispatch">
              <el-radio v-for="o in AUTO_DISPATCH" :key="o" :value="o">{{ o }}</el-radio>
            </el-radio-group>
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="匹配桩类型">
            <el-select v-model="form.fitPileModel" clearable placeholder="不指定" style="width: 100%">
              <el-option
                v-for="p in piles"
                :key="p.code"
                :label="`${p.name}（${p.code}）`"
                :value="p.code"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="状态">
            <el-radio-group v-model="form.status">
              <el-radio value="启用">启用</el-radio>
              <el-radio value="停用">停用</el-radio>
            </el-radio-group>
          </el-form-item>
        </div>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" placeholder="机型适用场景 / 使用限制" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>
