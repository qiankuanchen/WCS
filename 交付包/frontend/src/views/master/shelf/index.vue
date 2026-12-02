<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { shelfApi } from '@/api/shelf'
import { shelfModelApi } from '@/api/model'
import { useWarehouses } from '@/composables/useOptions'
import type { Shelf, ShelfModel, ShelfSaveReq } from '@/types/domain'
import { useBatchDelete } from '@/composables/useBatchDelete'

/* ---------------- 列表 ---------------- */
const loading = ref(false)
const rows = ref<Shelf[]>([])
const total = ref(0)

const query = reactive({
  keyword: '',
  modelCode: '',
  status: '',
  page: 1,
  size: 10
})

const { warehouses, currentWarehouse, currentWarehouseText } = useWarehouses()

const models = ref<ShelfModel[]>([])
async function loadModels() {
  try {
    models.value = await shelfModelApi.list({ status: '启用' })
  } catch {
    models.value = []
  }
}

async function load() {
  loading.value = true
  try {
    const data = await shelfApi.page({ ...query })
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
  query.modelCode = ''
  query.status = ''
  query.page = 1
  load()
}

/* ---------------- 新增 / 编辑 ---------------- */
const dialog = reactive({ visible: false, mode: 'create' as 'create' | 'edit', code: '' })
const formRef = ref<FormInstance>()
const blank = (): ShelfSaveReq => ({
  code: '',
  name: '',
  modelCode: '',
  warehouseCode: '',
  zoneCode: '',
  locLayerDigits: 2,
  locColDigits: 2,
  status: '启用',
  remark: ''
})
const form = reactive<ShelfSaveReq>(blank())

/** 新增货架：编码前缀 + 起始序号 + 流水位数 + 创建数量（可一次建多个，同步铺库位） */
const createForm = reactive({
  prefix: 'SH-A',
  startNo: 1,
  noDigits: 2,
  count: 1
})

/** 编码前缀校验：2~3 位大写字母 + 短横线 + 可选字母数字，如 SH-A */
const PREFIX_RE = /^[A-Z]{2,3}-[A-Z0-9]{0,4}$/

const rules: FormRules = {
  modelCode: [{ required: true, message: '请选择货架类型', trigger: 'change' }]
}

/** 新增时的编码预览：前缀 + 补齐流水，最多展示 5 个 */
const createCodePreview = computed(() => {
  if (!PREFIX_RE.test(createForm.prefix)) return []
  const digits = Math.min(Math.max(createForm.noDigits || 2, 1), 3)
  const n = Math.min(createForm.count || 1, 5)
  return Array.from({ length: n }, (_, i) =>
    `${createForm.prefix}${String((createForm.startNo || 1) + i).padStart(digits, '0')}`
  )
})

/** 本次将创建的货架数与预计库位总数 */
const createTotals = computed(() => {
  const cap = dimPreview.value?.capacity || 0
  const n = Math.max(createForm.count || 1, 1)
  return { shelves: n, locations: cap * n }
})

/** 型号是策略配置底座：层数 / 列数 / 层高全部来自型号，货架上不再手填 */
const selectedModel = computed(() => models.value.find((m) => m.code === form.modelCode))

/** 选型号后带出层列与高度，仅用于展示与库位预览 */
const dimPreview = computed(() => {
  const m = selectedModel.value
  if (!m) return null
  return {
    layers: m.layers,
    columns: m.columns,
    firstLayerHeightMm: m.firstLayerHeightMm ?? 0,
    layerHeightMm: m.layerHeightMm,
    capacity: m.layers * m.columns
  }
})

/** 前若干层作业高度预览：首层 = 距地高度，往上按每层高度累加 */
const layerPreview = computed(() => {
  const d = dimPreview.value
  if (!d) return []
  const n = Math.min(d.layers, 5)
  return Array.from({ length: n }, (_, i) => ({
    layer: i + 1,
    height: d.firstLayerHeightMm + d.layerHeightMm * i
  }))
})

const editing = computed(() => dialog.mode === 'edit')
const dialogLocationCount = ref(0)
const lockDims = computed(() => editing.value && dialogLocationCount.value > 0)

function openCreate() {
  dialog.mode = 'create'
  dialog.code = ''
  Object.assign(form, blank())
  // 单仓部署：仓库固定为当前仓库，后端也会按默认仓库兜底
  form.warehouseCode = currentWarehouse.value?.code || ''
  form.modelCode = ''
  // 起始序号默认接在已有同类编码之后，避免每次手改
  createForm.prefix = 'SH-A'
  createForm.startNo = nextStartNo('SH-A')
  createForm.noDigits = 2
  createForm.count = 1
  dialogLocationCount.value = 0
  dialog.visible = true
  formRef.value?.clearValidate()
}

/** 建议起始序号：同前缀的已有货架中最大流水 + 1 */
function nextStartNo(prefix: string) {
  const nums = rows.value
    .filter((r) => r.code.startsWith(prefix))
    .map((r) => Number(r.code.slice(prefix.length)))
    .filter((n) => Number.isFinite(n) && n > 0)
  return nums.length ? Math.max(...nums) + 1 : 1
}

function openEdit(row: Shelf) {
  dialog.mode = 'edit'
  dialog.code = row.code
  Object.assign(form, {
    code: row.code,
    name: row.name,
    modelCode: row.modelCode,
    warehouseCode: row.warehouseCode,
    zoneCode: row.zoneCode || '',
    locLayerDigits: row.locLayerDigits ?? 2,
    locColDigits: row.locColDigits ?? 2,
    status: row.status,
    remark: row.remark || ''
  })
  dialogLocationCount.value = row.locationCount
  dialog.visible = true
  formRef.value?.clearValidate()
}

const saving = ref(false)

async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  if (dialog.mode === 'create') {
    // 前缀校验：格式不对时不发请求，直接在表单上提示
    if (!PREFIX_RE.test(createForm.prefix)) {
      ElMessage.warning('货架前缀格式不正确：2~3 位大写字母 + 短横线 + 可选字母数字，如 SH-A')
      return
    }
    if (!createForm.startNo || createForm.startNo < 1) {
      ElMessage.warning('起始货架序号至少为 1')
      return
    }
    saving.value = true
    try {
      // 新增统一走批量接口：前缀 + 起始序号 + 数量，后端逐个建架并同步铺库位
      const r = await shelfApi.createBatch({
        prefix: createForm.prefix,
        startNo: createForm.startNo,
        count: Math.max(createForm.count || 1, 1),
        noDigits: createForm.noDigits,
        layerDigits: form.locLayerDigits,
        colDigits: form.locColDigits,
        modelCode: form.modelCode,
        warehouseCode: form.warehouseCode,
        status: form.status,
        remark: form.remark
      })
      if (r.shelfCount > 0) {
        ElMessage.success(`已创建 ${r.shelfCount} 个货架，自动生成 ${r.locationCount} 个库位`)
      } else {
        ElMessage.warning('未创建任何货架，请检查编码前缀或起始序号是否与已有编码重复')
      }
      if (r.skipped?.length) {
        ElMessage.warning(`${r.skipped.length} 个编码被跳过：${r.skipped[0].code} ${r.skipped[0].reason}`)
      }
      dialog.visible = false
      await load()
    } catch {
      /* 提示已弹出 */
    } finally {
      saving.value = false
    }
    return
  }

  saving.value = true
  try {
    await shelfApi.update(dialog.code, { ...form })
    ElMessage.success('货架已更新')
    dialog.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    saving.value = false
  }
}

/* ---------------- 批量建货架 ---------------- */
const batchDialog = reactive({ visible: false })
const batchFormRef = ref<FormInstance>()
const batchForm = reactive({
  prefix: 'SH-A',
  startNo: 1,
  count: 5,
  noDigits: 2,
  layerDigits: 2,
  colDigits: 2,
  modelCode: '',
  warehouseCode: '',
  zoneCode: '',
  status: '启用' as '启用' | '停用',
  remark: ''
})
const batchSaving = ref(false)
const batchResult = ref<{ shelfCount: number; locationCount: number; codes: string[]; skipped: { code: string; reason: string }[] } | null>(null)

const batchModel = computed(() => models.value.find((m) => m.code === batchForm.modelCode))

/** 批量编码预览：前缀 + 流水位数，展示前 3 个 */
const batchPreview = computed(() => {
  if (!batchForm.prefix) return []
  const digits = Math.min(Math.max(batchForm.noDigits || 2, 1), 3)
  const n = Math.min(batchForm.count || 1, 3)
  return Array.from({ length: n }, (_, i) =>
    `${batchForm.prefix}${String((batchForm.startNo || 1) + i).padStart(digits, '0')}`
  )
})

/** 库位编码预览：LOC-{货架去前缀}-{层}-{列}，位数取表单 */
const batchLocHint = computed(() => {
  if (!batchForm.prefix) return ''
  const shelfShort = batchForm.prefix.replace(/^[A-Z]{2,3}-/, '') || batchForm.prefix
  const l = String(1).padStart(batchForm.layerDigits || 2, '0')
  const c = String(1).padStart(batchForm.colDigits || 2, '0')
  return `LOC-${shelfShort}01-${l}-${c}`
})

const batchRules: FormRules = {
  prefix: [{ required: true, message: '请输入货架前缀', trigger: 'blur' }],
  modelCode: [{ required: true, message: '请选择货架类型', trigger: 'change' }]
}

function openBatch() {
  Object.assign(batchForm, {
    prefix: 'SH-A',
    startNo: 1,
    count: 5,
    noDigits: 2,
    layerDigits: 2,
    colDigits: 2,
    modelCode: '',
    warehouseCode: currentWarehouse.value?.code || '',
    zoneCode: '',
    status: '启用',
    remark: ''
  })
  batchResult.value = null
  batchDialog.visible = true
  batchFormRef.value?.clearValidate()
}

async function submitBatch() {
  const valid = await batchFormRef.value?.validate().catch(() => false)
  if (!valid) return
  batchSaving.value = true
  try {
    const r = await shelfApi.createBatch({ ...batchForm })
    batchResult.value = r
    if (r.shelfCount > 0) {
      ElMessage.success(`已创建 ${r.shelfCount} 个货架，自动生成 ${r.locationCount} 个库位`)
    } else {
      ElMessage.warning('没有创建任何货架，请检查编码是否已存在')
    }
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    batchSaving.value = false
  }
}

/* ---------------- 启停 / 补生成库位 / 删除 ---------------- */
async function toggleStatus(row: Shelf) {
  const next = row.status === '启用' ? '停用' : '启用'
  try {
    await ElMessageBox.confirm(`确认${next}货架「${row.name}」？`, `${next}货架`, {
      type: 'warning',
      confirmButtonText: '确认',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await shelfApi.changeStatus(row.code, next)
    ElMessage.success(`已${next}`)
    await load()
  } catch {
    /* 提示已弹出 */
  }
}

async function generate(row: Shelf) {
  try {
    await ElMessageBox.confirm(
      `按 ${row.layers} 层 × ${row.columns} 列补生成库位，已存在的编码会跳过。是否继续？`,
      '补生成库位',
      { type: 'info', confirmButtonText: '开始生成', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    const n = await shelfApi.generateLocations(row.code)
    ElMessage.success(n > 0 ? `新增 ${n} 个库位` : '库位已铺满，无需生成')
    await load()
  } catch {
    /* 提示已弹出 */
  }
}

async function remove(row: Shelf) {
  if (row.locationCount > 0) {
    ElMessage.warning(`该货架下仍有 ${row.locationCount} 个库位，请先删除库位`)
    return
  }
  try {
    await ElMessageBox.confirm(`确认删除货架「${row.name}」？`, '删除货架', {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await shelfApi.remove(row.code)
  } catch {
    return
  }
  ElMessage.success('货架已删除')
  if (rows.value.length === 1 && query.page > 1) query.page -= 1
  await load()
}

onMounted(() => {
  loadModels()
  load()
})

/* 批量删除：仍有库位或库存的货架逐条失败 */
const { selectedCount, onSelectionChange, batchDelete, deleting } = useBatchDelete<Shelf>({
  api: (codes) => shelfApi.batchRemove(codes),
  name: '货架',
  onDone: load
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>货架管理
        <PageTip :width="540">
          <b>关联链：</b>仓库 → 货架（t_shelf.warehouse_code）→ 库位（t_location.shelf_code）。
          货架只挂仓库，库区是基础数据、不再在货架表单里选（已有库区保留，可空）。<br />
          <b>规格来自货架类型：</b>层数 / 列数 / 第一层距地高度 / 每层高度全部由所选型号带出，货架表单不再手填；
          第 N 层作业高度 = 首层距地 + (N−1) × 每层高度。建架即按「层 × 列」自动铺库位，已有库位时不允许换层列不同的型号。<br />
          <b>批量建货架：</b>货架编码 = 前缀 + 流水（位数可配），库位编码 = <code>LOC-货架短码-层-列</code>，
          层号 / 列号位数可配（1~3 位，默认 2 位）；已存在编码跳过并列出原因。货架名称默认等于编码，创建后可单独改名。<br />
          <b>数据范围：</b>只显示当前登录人「可见仓库」下的货架。删除守卫：有库位时拒绝删除（后端 2022）。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="search">
        <el-select v-model="query.modelCode" placeholder="货架类型：全部" clearable style="width: 170px">
          <el-option v-for="m in models" :key="m.code" :label="`${m.code} ${m.name}`" :value="m.code" />
        </el-select>
        <el-select v-model="query.status" placeholder="状态：全部" clearable style="width: 110px">
          <el-option label="启用" value="启用" />
          <el-option label="停用" value="停用" />
        </el-select>
        <el-input v-model="query.keyword" placeholder="搜索货架编码 / 名称" clearable style="width: 190px" />
        <el-button @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>

        <div class="action-bar">
          <el-button type="primary" @click="openCreate">新增货架</el-button>
          <el-button type="primary" plain @click="openBatch">批量建货架</el-button>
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
        <el-table-column prop="code" label="货架编码" width="110" />
        <el-table-column prop="name" label="货架名称" min-width="150" show-overflow-tooltip />
        <el-table-column prop="warehouseCode" label="所属仓库" width="100" />
        <el-table-column label="所属库区" width="130">
          <template #default="{ row }">
            <span v-if="row.zoneCode" class="mono">{{ row.zoneCode }}</span>
            <span v-else class="sub">—</span>
          </template>
        </el-table-column>
        <el-table-column prop="modelCode" label="货架类型" width="130" />
        <el-table-column label="层 × 列" width="90" align="center">
          <template #default="{ row }">{{ row.layers }} × {{ row.columns }}</template>
        </el-table-column>
        <el-table-column prop="layerHeightMm" label="每层高(mm)" width="110" align="right" />
        <el-table-column prop="capacity" label="理论库位" width="90" align="right" />
        <el-table-column label="实际库位" width="90" align="right">
          <template #default="{ row }">
            <span :style="{ color: row.locationCount < row.capacity ? '#FF7D00' : 'inherit' }">
              {{ row.locationCount }}
            </span>
          </template>
        </el-table-column>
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
        <el-table-column prop="updatedAt" label="更新时间" width="170" />
        <el-table-column label="操作" width="230" fixed="right">
          <template #default="{ row }">
            <span class="op-link" @click="openEdit(row)">编辑</span>
            <span class="op-divider">|</span>
            <span class="op-link" @click="toggleStatus(row)">{{ row.status === '启用' ? '停用' : '启用' }}</span>
            <span class="op-divider">|</span>
            <span class="op-link" @click="generate(row)">补库位</span>
            <span class="op-divider">|</span>
            <span class="op-link" :class="{ 'is-disabled': row.locationCount > 0 }" @click="remove(row)">删除</span>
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
      :title="dialog.mode === 'create' ? '新增货架' : '编辑货架'"
      width="600px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="120px">
        <!-- 新增：前缀 + 起始序号 + 数量，可一次建多个货架并同步铺库位 -->
        <template v-if="dialog.mode === 'create'">
          <div class="form-grid">
            <el-form-item label="货架编码前缀" required>
              <el-input v-model="createForm.prefix" placeholder="如 SH-A" @blur="createForm.startNo = nextStartNo(createForm.prefix) || createForm.startNo" />
            </el-form-item>
            <el-form-item label="起始货架序号" required>
              <el-input-number v-model="createForm.startNo" :min="1" :max="9999" style="width: 100%" />
            </el-form-item>
          </div>
          <div class="form-grid">
            <el-form-item label="流水位数">
              <el-input-number v-model="createForm.noDigits" :min="1" :max="3" style="width: 100%" />
            </el-form-item>
            <el-form-item label="创建数量">
              <el-input-number v-model="createForm.count" :min="1" :max="200" style="width: 100%" />
            </el-form-item>
          </div>
          <el-form-item label="编码预览">
            <div class="sub">
              <template v-if="createCodePreview.length">
                <span class="mono">{{ createCodePreview.join('、') }}</span>
                <span v-if="createForm.count > 5"> …</span>
              </template>
              <template v-else>前缀格式不正确（2~3 位大写字母 + 短横线 + 可选字母数字，如 SH-A）</template>
            </div>
          </el-form-item>
        </template>
        <template v-else>
          <div class="form-grid">
            <el-form-item label="货架编码">
              <el-input v-model="form.code" disabled />
            </el-form-item>
            <el-form-item label="货架名称" prop="name">
              <el-input v-model="form.name" placeholder="留空默认与货架编码一致" />
            </el-form-item>
          </div>
        </template>

        <el-form-item label="所属仓库">
          <el-input :model-value="currentWarehouseText" disabled />
        </el-form-item>
        <el-form-item label="货架类型" prop="modelCode">
          <el-select v-model="form.modelCode" style="width: 100%" placeholder="选择类型，层数 / 列数 / 层高自动带出">
            <el-option v-for="m in models" :key="m.code" :label="`${m.code} ${m.name}`" :value="m.code" />
          </el-select>
        </el-form-item>
        <el-form-item label="库位编码位数">
          <span class="dim-inline">
            <span class="sub">层</span>
            <el-input-number v-model="form.locLayerDigits" :min="1" :max="3" controls-position="right" />
            <span class="sub">位 · 列</span>
            <el-input-number v-model="form.locColDigits" :min="1" :max="3" controls-position="right" />
            <span class="sub">位</span>
          </span>
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio value="启用">启用</el-radio>
            <el-radio value="停用">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" placeholder="选填" />
        </el-form-item>
        <el-form-item label="规格与库位预览">
          <div v-if="!dimPreview" class="sub">选择货架类型后显示层数、列数与将生成的库位数量</div>
          <div v-else class="dim-box">
            <div class="dim-row">
              <span>层 × 列：<b>{{ dimPreview.layers }} × {{ dimPreview.columns }}</b></span>
              <span>首层距地：<b>{{ dimPreview.firstLayerHeightMm }}</b> mm</span>
              <span>每层高：<b>{{ dimPreview.layerHeightMm }}</b> mm</span>
            </div>
            <div class="dim-row">
              <span>各层作业高度：</span>
              <span class="mono">
                {{ layerPreview.map((x) => `第${x.layer}层 ${x.height}`).join(' · ')
                }}{{ dimPreview.layers > layerPreview.length ? ' …' : '' }}
              </span>
            </div>
            <div class="dim-row">
              <span class="sub">
                <template v-if="dialog.mode === 'create'">
                  本次将创建 <b>{{ createTotals.shelves }}</b> 个货架，自动生成
                  <b>{{ createTotals.locations }}</b> 个库位（每个货架 {{ dimPreview.capacity }} 个）
                </template>
                <template v-else-if="lockDims">
                  该货架已有 {{ dialogLocationCount }} 个库位，层 / 列由类型决定，如需调整请先删除库位
                </template>
                <template v-else>保存后自动生成 {{ dimPreview.capacity }} 个库位（编码 LOC-货架-层-列）</template>
              </span>
            </div>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>

    <!-- 批量建货架：前缀 + 流水，层数列数取型号 -->
    <el-dialog v-model="batchDialog.visible" title="批量建货架" width="640px" destroy-on-close>
      <el-form ref="batchFormRef" :model="batchForm" :rules="batchRules" label-width="120px">
        <el-form-item label="货架类型" prop="modelCode">
          <el-select v-model="batchForm.modelCode" style="width: 100%" placeholder="层数 / 列数 / 层高取自类型">
            <el-option v-for="m in models" :key="m.code" :label="`${m.code} ${m.name}（${m.layers}×${m.columns}）`" :value="m.code" />
          </el-select>
        </el-form-item>
        <el-form-item label="所属仓库">
          <el-input :model-value="currentWarehouseText" disabled />
        </el-form-item>
        <div class="form-grid">
          <el-form-item label="货架前缀" prop="prefix">
            <el-input v-model="batchForm.prefix" placeholder="如 SH-A" />
          </el-form-item>
          <el-form-item label="流水位数">
            <el-input-number v-model="batchForm.noDigits" :min="1" :max="3" style="width: 100%" />
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="起始流水">
            <el-input-number v-model="batchForm.startNo" :min="1" :max="999" style="width: 100%" />
          </el-form-item>
          <el-form-item label="创建数量">
            <el-input-number v-model="batchForm.count" :min="1" :max="200" style="width: 100%" />
          </el-form-item>
        </div>
        <el-form-item label="库位编码位数">
          <span class="dim-inline">
            <span class="sub">层</span>
            <el-input-number v-model="batchForm.layerDigits" :min="1" :max="3" controls-position="right" />
            <span class="sub">位 · 列</span>
            <el-input-number v-model="batchForm.colDigits" :min="1" :max="3" controls-position="right" />
            <span class="sub">位</span>
          </span>
        </el-form-item>
        <el-form-item label="完成后预览">
          <div class="dim-box">
            <div class="dim-row">
              <span>货架编码：<b class="mono">{{ batchPreview.join('、') }}{{ batchForm.count > 3 ? ' …' : '' }}</b></span>
            </div>
            <div class="dim-row">
              <span>库位编码：<b class="mono">{{ batchLocHint || '—' }}</b> 起</span>
            </div>
            <div class="dim-row sub">
              <template v-if="batchModel">
                每个货架 {{ batchModel.layers }} 层 × {{ batchModel.columns }} 列 = {{ batchModel.layers * batchModel.columns }} 个库位，
                合计约 {{ batchModel.layers * batchModel.columns * (batchForm.count || 0) }} 个；首层距地
                {{ batchModel.firstLayerHeightMm ?? 0 }} mm，每层高 {{ batchModel.layerHeightMm }} mm
              </template>
              <template v-else>选择型号后显示层数 / 列数与库位数量</template>
            </div>
            <div class="dim-row sub">货架名称默认与编码一致，创建后可在编辑里单独修改。</div>
          </div>
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="batchForm.status">
            <el-radio value="启用">启用</el-radio>
            <el-radio value="停用">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="batchResult" label="执行结果">
          <div class="dim-box">
            <div class="dim-row">
              成功 {{ batchResult.shelfCount }} 个货架 · 生成 {{ batchResult.locationCount }} 个库位
            </div>
            <div v-for="s in batchResult.skipped" :key="s.code" class="dim-row warn">
              {{ s.code }}：{{ s.reason }}
            </div>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="batchDialog.visible = false">关闭</el-button>
        <el-button type="primary" :loading="batchSaving" @click="submitBatch">开始创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
/* 位数组：层 / 列位数并排输入，节省一行高度 */
.dim-inline { display: inline-flex; align-items: center; gap: 6px; }
.dim-inline :deep(.el-input-number) { width: 92px; }
/* 规格预览块：型号带出的层列与各层高度 */
.dim-box {
  display: flex; flex-direction: column; gap: 4px;
  padding: 8px 10px; border-radius: 6px;
  background: #f7f8fa; font-size: 12px; line-height: 1.7; color: #1d2129;
}
.dim-row { display: flex; flex-wrap: wrap; align-items: baseline; gap: 14px; }
.dim-row b { font-weight: 600; }
.dim-row.warn { color: #ff7d00; }
</style>
