<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { robotApi } from '@/api/robot'
import { robotModelApi } from '@/api/robotModel'
import { selfSlotApi } from '@/api/selfSlot'
import {
  SELF_SLOT_LOCK_RULES,
  type Robot,
  type RobotModelVO,
  type SelfSlot,
  type SelfSlotSaveReq
} from '@/types/domain'
import { useBatchDelete } from '@/composables/useBatchDelete'

const loading = ref(false)
const rows = ref<SelfSlot[]>([])
const total = ref(0)
const robots = ref<Robot[]>([])
const models = ref<RobotModelVO[]>([])

const query = reactive({
  robotCode: '',
  modelCode: '',
  keyword: '',
  page: 1,
  size: 50
})

const modelNameMap = computed(() => new Map(models.value.map((m) => [m.code, m.name])))

/** 机器人下拉：显示「编码 · 名称（型号）」，同型号多台一眼可区分 */
const robotOptions = computed(() =>
  robots.value.map((r) => ({
    value: r.code,
    label: `${r.code} · ${r.name || '未命名'}（${r.modelCode}）`,
    modelCode: r.modelCode || ''
  }))
)

/** 按型号筛选后剩下的机器人，批量生成时按它出候选 */
const filteredRobots = computed(() =>
  query.modelCode ? robotOptions.value.filter((r) => r.modelCode === query.modelCode) : robotOptions.value
)

async function loadRobots() {
  try {
    const data = await robotApi.page({ page: 1, size: 500 })
    robots.value = data.records
  } catch {
    robots.value = []
  }
}

async function loadModels() {
  try {
    models.value = await robotModelApi.list()
  } catch {
    models.value = []
  }
}

async function load() {
  loading.value = true
  try {
    const data = await selfSlotApi.page({
      robotCode: query.robotCode || undefined,
      modelCode: query.modelCode || undefined,
      keyword: query.keyword || undefined,
      page: query.page,
      size: query.size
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
  query.robotCode = ''
  query.modelCode = ''
  query.keyword = ''
  query.page = 1
  load()
}

const fmt = (t?: string | null) => (t ? t.replace('T', ' ').slice(0, 19) : '—')

/* ---------------- 单条新增 / 编辑 ---------------- */
const dialog = reactive({ visible: false, slotCode: '' })
const formRef = ref<FormInstance>()
const form = reactive<SelfSlotSaveReq>({
  robotCode: '',
  layer: 1,
  gridRow: 1,
  gridCol: 1,
  lockRule: SELF_SLOT_LOCK_RULES[1],
  remark: ''
})

/** 编码预览：与后端 buildCode 一致（机器人编码-层-行-列） */
const codePreview = computed(() => {
  if (!form.robotCode) return '选择机器人后自动生成'
  return `${form.robotCode}-${form.layer || 1}-${form.gridRow || 1}-${form.gridCol || 1}`
})

const rules: FormRules = {
  robotCode: [{ required: true, message: '请选择机器人', trigger: 'change' }],
  layer: [{ required: true, message: '请输入层', trigger: 'blur' }],
  gridRow: [{ required: true, message: '请输入层内行', trigger: 'blur' }],
  gridCol: [{ required: true, message: '请输入层内列', trigger: 'blur' }],
  lockRule: [{ required: true, message: '请选择锁定规则', trigger: 'change' }]
}

function openEdit(row: SelfSlot) {
  dialog.slotCode = row.slotCode
  Object.assign(form, {
    robotCode: row.robotCode,
    layer: row.layer,
    gridRow: row.gridRow,
    gridCol: row.gridCol,
    lockRule: row.lockRule,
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
    await selfSlotApi.update(dialog.slotCode, { ...form })
    ElMessage.success('载货位已更新')
    dialog.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    saving.value = false
  }
}

/* ---------------- 批量铺满：型号筛选 + 机器人（含 ALL）× 层 × 行 × 列 ---------------- */
const genDialog = reactive({ visible: false })
const genFormRef = ref<FormInstance>()
const genForm = reactive({
  /** 型号筛选：只影响候选机器人，选 ALL 时后端也按此收窄 */
  filterModelCode: '',
  robotCodes: [] as string[],
  layers: 3,
  rowsPerLayer: 1,
  colsPerLayer: 2,
  lockRule: SELF_SLOT_LOCK_RULES[1],
  remark: ''
})
const genSaving = ref(false)

/** 候选机器人：按型号筛选（含 ALL 时不展示逐个选项） */
const genCandidates = computed(() => {
  const m = genForm.filterModelCode
  return m ? robotOptions.value.filter((r) => r.modelCode === m) : robotOptions.value
})

/** ALL 表示全部机器人（按型号过滤后） */
const isAll = computed(() => genForm.robotCodes.includes('ALL'))

/** 实际将生成的机器人台数：ALL 时取候选数量 */
const targetRobotCount = computed(() =>
  isAll.value ? genCandidates.value.length : genForm.robotCodes.length
)

const genPreview = computed(() => {
  const per = (genForm.rowsPerLayer || 0) * (genForm.colsPerLayer || 0)
  const perRobot = (genForm.layers || 0) * per
  return {
    per,
    perRobot,
    all: perRobot * targetRobotCount.value,
    robots: targetRobotCount.value
  }
})

const genRules: FormRules = {
  robotCodes: [{ required: true, message: '请至少选择一台机器人，或选 ALL', trigger: 'change' }]
}

function openGenerate() {
  Object.assign(genForm, {
    filterModelCode: query.modelCode || '',
    robotCodes: query.robotCode ? [query.robotCode] : [],
    layers: 3,
    rowsPerLayer: 1,
    colsPerLayer: 2,
    lockRule: SELF_SLOT_LOCK_RULES[1],
    remark: ''
  })
  genDialog.visible = true
  genFormRef.value?.clearValidate()
}

/** 型号切换时清空已选机器人，避免跨型号混选 */
function onGenModelChange() {
  genForm.robotCodes = []
}

/** 一键勾选当前筛选下全部机器人 */
function selectAllRobots() {
  genForm.robotCodes = genCandidates.value.map((r) => r.value)
}

/** 选中 ALL：整机队一次铺，按型号过滤后生效 */
function selectAllFlag() {
  genForm.robotCodes = ['ALL']
}
function clearRobots() {
  genForm.robotCodes = []
}

async function submitGenerate() {
  const valid = await genFormRef.value?.validate().catch(() => false)
  if (!valid) return
  const { per, perRobot, all, robots: n } = genPreview.value
  const sample = isAll.value
    ? (genCandidates.value[0]?.value || 'RBT-01')
    : genForm.robotCodes[0]
  try {
    await ElMessageBox.confirm(
      `将为 ${n} 台机器人各生成 ${genForm.layers} 层 × 每层 ${genForm.rowsPerLayer}行 ${genForm.colsPerLayer}列 = 每台 ${perRobot} 个，合计 ${all} 个载货位（每层 ${per} 格）。\n编码规则：机器人编码-层-行-列，如 ${sample}-1-1-1。已存在的相同位置会自动跳过。`,
      '批量生成载货位',
      { type: 'info', confirmButtonText: '开始生成', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  genSaving.value = true
  try {
    const r = await selfSlotApi.generate({ ...genForm })
    if (r.created > 0) {
      ElMessage.success(`已为 ${r.robots.length} 台生成 ${r.created} 个载货位${r.skipped ? `，跳过已存在 ${r.skipped} 个` : ''}`)
    } else {
      ElMessage.warning(`没有新增：${r.skipped} 个位置已存在`)
    }
    genDialog.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    genSaving.value = false
  }
}

async function remove(row: SelfSlot) {
  try {
    await ElMessageBox.confirm(`确认删除载货位「${row.slotCode}」？`, '删除载货位', {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await selfSlotApi.remove(row.slotCode)
  } catch {
    return
  }
  ElMessage.success('载货位已删除')
  await load()
}

onMounted(async () => {
  await Promise.all([loadRobots(), loadModels()])
  await load()
})

/* 批量删除 */
const { selectedCount, onSelectionChange, batchDelete, deleting } = useBatchDelete<SelfSlot>({
  api: (codes) => selfSlotApi.batchRemove(codes),
  keyOf: (row) => row.slotCode,
  labelOf: (row) => row.slotCode,
  name: '载货位',
  onDone: load
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>自身库配置
        <PageTip :width="620">
          <b>口径：</b>自身库是<b>机器人的本体载货位</b>，按台维护——
          同型号多台机器人是各自独立的物理机构，格位必须按台区分，型号只决定布局模板（层 × 每层行 × 每层列）。<br />
          <b>编码规则：</b><code>机器人编码-层-行-列</code>，如 <code>RBT-01-2-1-3</code>
          表示 RBT-01 第 2 层第 1 行第 3 列；同一机器人内「层+行+列」唯一。<br />
          <b>位置三维：</b>层 × 层内行 × 层内列。每层可分格摆放，例如每层 2 行 2 列 = 每层 4 格，
          5 层共 20 个载货位；也支持 1×2、2×3 等任意组合。<br />
          <b>批量铺满：</b>先勾选要生成自身库的机器人（可多选，支持按型号筛选后一键全选），
          再填层数 + 每层行数 + 每层列数，一次为每台车各生成一套，已存在的相同位置自动跳过。<br />
          <b>容量口径：</b>派车时单趟任务上限按该车实际载货位数计算，未配置自身库的车按策略基线兜底。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="search">
        <el-select v-model="query.modelCode" placeholder="型号：全部" clearable filterable style="width: 190px" @change="search">
          <el-option
            v-for="m in models"
            :key="m.code"
            :label="`${m.code} · ${m.name}`"
            :value="m.code"
          />
        </el-select>
        <el-select v-model="query.robotCode" placeholder="机器人：全部" clearable filterable style="width: 220px" @change="search">
          <el-option v-for="r in robotOptions" :key="r.value" :label="r.label" :value="r.value" />
        </el-select>
        <el-input v-model="query.keyword" placeholder="搜索载货位编码 / 机器人" clearable style="width: 200px" @clear="search" />
        <el-button @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>

        <div class="action-bar">
          <el-button v-perm="'BTN:P05:CREATE'" type="primary" @click="openGenerate">批量生成载货位</el-button>
          <el-button v-perm="'BTN:P05:DELETE'" type="danger" plain :disabled="!selectedCount" :loading="deleting" @click="batchDelete">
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
        <el-table-column prop="slotCode" label="载货位编码" width="190" />
        <el-table-column label="机器人" min-width="180">
          <template #default="{ row }">
            <span class="k">{{ row.robotCode }}</span>
            <span v-if="row.robotName" class="sub"> · {{ row.robotName }}</span>
          </template>
        </el-table-column>
        <el-table-column label="型号" min-width="150">
          <template #default="{ row }">
            <span class="sub">{{ row.modelCode }}<template v-if="row.modelName"> · {{ row.modelName }}</template></span>
          </template>
        </el-table-column>
        <el-table-column label="层" width="70" align="center">
          <template #default="{ row }">第 {{ row.layer }} 层</template>
        </el-table-column>
        <el-table-column label="层内位置" width="110" align="center">
          <template #default="{ row }">{{ row.gridRow }} 行 {{ row.gridCol }} 列</template>
        </el-table-column>
        <el-table-column prop="lockRule" label="锁定规则" width="130" />
        <el-table-column label="备注" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ row.remark || '—' }}</template>
        </el-table-column>
        <el-table-column label="操作人" width="100">
          <template #default="{ row }">{{ row.operator || '—' }}</template>
        </el-table-column>
        <el-table-column label="更新时间" width="170">
          <template #default="{ row }">{{ fmt(row.updatedAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <span class="op-link" v-perm="'BTN:P05:EDIT'" @click="openEdit(row)">编辑</span>
            <span class="op-divider">|</span>
            <span class="op-link danger" v-perm="'BTN:P05:DELETE'" @click="remove(row)">删除</span>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.size"
          :total="total"
          :page-sizes="[50, 100, 200, 500]"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @current-change="load"
          @size-change="search"
        />
      </div>
    </div>

    <!-- 批量生成：型号筛选 + 机器人（含 ALL）× 层 × 每层行 × 每层列 -->
    <el-dialog v-model="genDialog.visible" title="批量生成载货位" width="640px" destroy-on-close>
      <el-form ref="genFormRef" :model="genForm" :rules="genRules" label-width="110px">
        <el-form-item label="机器人型号">
          <el-select
            v-model="genForm.filterModelCode"
            placeholder="全部型号（仅用于筛选机器人）"
            clearable
            filterable
            style="width: 100%"
            @change="onGenModelChange"
          >
            <el-option
              v-for="m in models"
              :key="m.code"
              :label="`${m.code} · ${m.name}`"
              :value="m.code"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="选择机器人" prop="robotCodes">
          <div class="robot-pick">
            <el-select
              v-model="genForm.robotCodes"
              multiple
              filterable
              collapse-tags
              collapse-tags-tooltip
              placeholder="可多选机器人编码，或选 ALL 表示全部"
              style="width: 100%"
            >
              <el-option label="ALL（全部机器人）" value="ALL" />
              <el-option v-for="r in genCandidates" :key="r.value" :label="r.label" :value="r.value" />
            </el-select>
            <div class="pick-ops">
              <el-button link type="primary" @click="selectAllFlag">选 ALL（全部）</el-button>
              <el-button link type="primary" @click="selectAllRobots">
                全选{{ genForm.filterModelCode ? `型号 ${genForm.filterModelCode} 的` : '全部' }}机器人
              </el-button>
              <el-button link @click="clearRobots">清空</el-button>
              <span class="sub">
                已选 {{ isAll ? `ALL（按型号共 ${targetRobotCount} 台）` : `${targetRobotCount} 台` }}
              </span>
            </div>
          </div>
        </el-form-item>
        <div class="form-grid">
          <el-form-item label="总层数">
            <el-input-number v-model="genForm.layers" :min="1" :max="20" style="width: 100%" />
          </el-form-item>
          <el-form-item label="每层行数">
            <el-input-number v-model="genForm.rowsPerLayer" :min="1" :max="10" style="width: 100%" />
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="每层列数">
            <el-input-number v-model="genForm.colsPerLayer" :min="1" :max="20" style="width: 100%" />
          </el-form-item>
          <el-form-item label="锁定规则">
            <el-select v-model="genForm.lockRule" style="width: 100%">
              <el-option v-for="r in SELF_SLOT_LOCK_RULES" :key="r" :label="r" :value="r" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="备注">
          <el-input v-model="genForm.remark" placeholder="选填" maxlength="255" show-word-limit />
        </el-form-item>
        <el-form-item label="生成预览">
          <div class="gen-preview">
            每层 <b>{{ genPreview.per }}</b> 格（{{ genForm.rowsPerLayer }} 行 × {{ genForm.colsPerLayer }} 列），
            每台 <b>{{ genPreview.perRobot }}</b> 个，共 <b>{{ genPreview.robots }}</b> 台，
            合计 <b class="total">{{ genPreview.all }}</b> 个载货位
          </div>
        </el-form-item>
      </el-form>
      <div class="dlg-tip">
        编码 = 机器人编码-层-行-列（如 RBT-01-1-1-1）；已存在的相同位置会自动跳过；单台上限 600 个载货位。
      </div>
      <template #footer>
        <el-button @click="genDialog.visible = false">取消</el-button>
        <el-button v-perm="'BTN:P05:CREATE'" type="primary" :loading="genSaving" :disabled="!genForm.robotCodes.length" @click="submitGenerate">
          开始生成
        </el-button>
      </template>
    </el-dialog>

    <!-- 编辑单个载货位：只改锁定规则与备注，位置与编码不可改 -->
    <el-dialog v-model="dialog.visible" title="编辑载货位" width="560px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px">
        <el-form-item label="机器人" prop="robotCode">
          <el-select v-model="form.robotCode" placeholder="请选择机器人" filterable disabled style="width: 100%">
            <el-option v-for="r in robotOptions" :key="r.value" :label="r.label" :value="r.value" />
          </el-select>
        </el-form-item>
        <div class="form-grid">
          <el-form-item label="层" prop="layer">
            <el-input-number v-model="form.layer" :min="1" :max="20" disabled style="width: 100%" />
          </el-form-item>
          <el-form-item label="层内行" prop="gridRow">
            <el-input-number v-model="form.gridRow" :min="1" :max="10" disabled style="width: 100%" />
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="层内列" prop="gridCol">
            <el-input-number v-model="form.gridCol" :min="1" :max="20" disabled style="width: 100%" />
          </el-form-item>
          <el-form-item label="锁定规则" prop="lockRule">
            <el-select v-model="form.lockRule" style="width: 100%">
              <el-option v-for="r in SELF_SLOT_LOCK_RULES" :key="r" :label="r" :value="r" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="载货位编码">
          <el-input :model-value="codePreview" disabled />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="255" show-word-limit />
        </el-form-item>
      </el-form>
      <div class="dlg-tip">
        层 / 行 / 列确定后编码不可修改；同一机器人内的「层 + 行 + 列」组合唯一。
      </div>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.sub {
  color: var(--wcs-sub);
  font-size: 12px;
}

.op-link.danger {
  color: var(--el-color-danger);
}

.dlg-tip {
  margin-top: -4px;
  padding: 0 10px 4px 110px;
  font-size: 12px;
  color: var(--wcs-sub);
  line-height: 1.7;
}

.robot-pick {
  width: 100%;
}

.pick-ops {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 4px;
}

.gen-preview {
  font-size: 13px;
  color: var(--wcs-text);
  b {
    color: #1e5eff;
  }
  b.total {
    font-size: 15px;
  }
}

.pager {
  display: flex;
  justify-content: flex-end;
  padding: 12px 4px 4px;
}
</style>
