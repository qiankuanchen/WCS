<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { shelfApi } from '@/api/shelf'
import { shelfModelApi } from '@/api/model'
import { useWarehouses, useZones } from '@/composables/useOptions'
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
/** 库区：货架必须归属库区，"所属库区"为必填；只列当前仓库下的库区 */
const shelfZoneWarehouse = ref<string | undefined>(undefined)
const { zones } = useZones(shelfZoneWarehouse)
watch(
  currentWarehouse,
  (w) => {
    shelfZoneWarehouse.value = w?.code
  },
  { immediate: true }
)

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
  locShelfNoDigits: 2,
  locLayerDigits: 2,
  locColDigits: 2,
  status: '启用',
  remark: ''
})
const form = reactive<ShelfSaveReq>(blank())

/** 新增货架：前缀（非必填）+ 起始货架序号 + 创建数量；位数统一取「数字位数」三段 */
const createForm = reactive({
  prefix: '',
  /** 起始货架序号：按字符串保存，保留前导 0（如 007） */
  startNo: '1',
  /** 创建数量 */
  count: '1'
})

/** 字符串 → 正整数 */
const toNum = (v: string | number | undefined | null, def = 1) => {
  const n = Number(String(v ?? '').trim())
  return Number.isFinite(n) && n >= 1 ? Math.floor(n) : def
}

/** 前缀校验：非必填；填了只能是大写字母 / 数字 / 短横线，不能有其它特殊字符 */
const PREFIX_RE = /^[A-Z0-9-]*$/

const rules: FormRules = {
  modelCode: [{ required: true, message: '请选择货架类型', trigger: 'change' }],
  zoneCode: [{ required: true, message: '请选择所属库区', trigger: 'change' }]
}

/** 位数是否齐全：三段都必须有值 */
const digitsValid = computed(
  () => !!form.locShelfNoDigits && !!form.locLayerDigits && !!form.locColDigits
)

/** 起始货架序号校验：必须是纯数字，且长度等于「起始货架序号位数」 */
const startNoError = computed(() => {
  const d = form.locShelfNoDigits
  if (!d) return '请先填写起始货架序号位数'
  const v = (createForm.startNo ?? '').trim()
  if (!v) return '请填写起始货架序号'
  if (!/^\d+$/.test(v)) return '起始货架序号只能是数字'
  if (v.length !== d) return `起始货架序号必须是 ${d} 位数字（如 ${'1'.padStart(d, '0')}）`
  return ''
})

/** 新增时的编码预览：前缀 + 起始货架序号原样（保留前导 0），按数量累加，最多展示 5 个 */
const createCodePreview = computed(() => {
  if (startNoError.value) return []
  const d = form.locShelfNoDigits!
  const start = Number(createForm.startNo)
  const n = Math.min(toNum(createForm.count), 5)
  return Array.from({ length: n }, (_, i) =>
    `${createForm.prefix}${String(start + i).padStart(d, '0')}`
  )
})

/** 本次将创建的货架数与预计库位总数 */
const createTotals = computed(() => {
  const cap = dimPreview.value?.capacity || 0
  const n = toNum(createForm.count)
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
  // 起始货架序号按当前位数给出建议值（补零到位数长度）
  createForm.prefix = ''
  createForm.startNo = String(nextStartNo('')).padStart(form.locShelfNoDigits || 2, '0')
  createForm.count = '1'
  dialogLocationCount.value = 0
  dialog.visible = true
  formRef.value?.clearValidate()
}

/** 前缀失焦：按新前缀重算建议起始序号（按位数补零） */
function onPrefixBlur() {
  const d = form.locShelfNoDigits || 2
  createForm.startNo = String(nextStartNo(createForm.prefix)).padStart(d, '0')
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
    locShelfNoDigits: row.locShelfNoDigits ?? 2,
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
    // 位数不能为空
    if (!digitsValid.value) {
      ElMessage.warning('数字位数的三个值都必须填写')
      return
    }
    // 前缀非必填，填了不能有特殊字符
    if (!PREFIX_RE.test(createForm.prefix)) {
      ElMessage.warning('货架编码前缀只能包含字母 / 数字 / 短横线，不能有其它特殊字符')
      return
    }
    // 起始货架序号：必须是纯数字，且位数与「起始货架序号位数」一致
    if (startNoError.value) {
      ElMessage.warning(startNoError.value)
      return
    }
    saving.value = true
    try {
      // 新增统一走批量接口：前缀 + 起始序号 + 数量，后端逐个建架并同步铺库位
      const r = await shelfApi.createBatch({
        prefix: createForm.prefix,
        startNo: toNum(createForm.startNo),
        count: toNum(createForm.count),
        noDigits: form.locShelfNoDigits,
        shelfNoDigits: form.locShelfNoDigits,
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

/* ---------------- 启停 / 删除 ---------------- */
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
        <el-input v-model="query.keyword" maxlength="64" placeholder="搜索货架编码 / 名称" clearable style="width: 190px" />
        <el-button @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>

        <div class="action-bar">
          <el-button v-perm="'BTN:P24:CREATE'" type="primary" @click="openCreate">新增货架</el-button>
          <el-button v-perm="'BTN:P24:DELETE'" type="danger" plain :disabled="!selectedCount" :loading="deleting" @click="batchDelete">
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
        <el-table-column label="操作" width="170" fixed="right">
          <template #default="{ row }">
            <span class="op-link" v-perm="'BTN:P24:EDIT'" @click="openEdit(row)">编辑</span>
            <span class="op-divider">|</span>
            <span class="op-link" v-perm="'BTN:P24:TOGGLE'" @click="toggleStatus(row)">{{ row.status === '启用' ? '停用' : '启用' }}</span>
            <span class="op-divider">|</span>
            <span class="op-link" v-perm="'BTN:P24:DELETE'" :class="{ 'is-disabled': row.locationCount > 0 }" @click="remove(row)">删除</span>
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
        <!-- 位数在最前：一行三格，鼠标悬浮看说明 -->
        <el-form-item label="数字位数">
          <div class="digit-row">
            <el-tooltip content="起始货架序号补零位数，如 3 位 → 007" placement="top">
              <el-input v-model.number="form.locShelfNoDigits" class="digit-input" />
            </el-tooltip>
            <span class="digit-sep">/</span>
            <el-tooltip content="层数补零位数，如 2 位 → 03" placement="top">
              <el-input v-model.number="form.locLayerDigits" class="digit-input" />
            </el-tooltip>
            <span class="digit-sep">/</span>
            <el-tooltip content="流水（列号）补零位数，如 2 位 → 08" placement="top">
              <el-input v-model.number="form.locColDigits" class="digit-input" />
            </el-tooltip>
            <span class="digit-hint sub">依次为 起始货架序号 / 层数 / 流水</span>
          </div>
        </el-form-item>

        <!-- 新增：前缀（选填）+ 起始货架序号 + 数量 -->
        <template v-if="dialog.mode === 'create'">
          <div class="form-grid">
            <el-form-item label="货架编码前缀">
              <el-input
                v-model="createForm.prefix"
                maxlength="8"
                placeholder="选填，如 SH-A；不能有特殊字符"
                @blur="onPrefixBlur"
              />
            </el-form-item>
            <el-form-item label="起始货架序号" required>
              <el-input v-model="createForm.startNo" maxlength="3" :placeholder="`共 ${form.locShelfNoDigits || 2} 位，如 ${'1'.padStart(form.locShelfNoDigits || 2, '0')}`" />
            </el-form-item>
          </div>
          <div v-if="startNoError" class="tip-warn">{{ startNoError }}</div>
          <el-form-item label="创建数量">
            <el-input v-model="createForm.count" maxlength="3" placeholder="如 1" style="width: 200px" />
          </el-form-item>
          <el-form-item label="编码预览">
            <div class="sub">
              <template v-if="createCodePreview.length">
                <span class="mono">{{ createCodePreview.join('、') }}</span>
                <span v-if="toNum(createForm.count) > 5"> …</span>
                <div class="preview-note">
                  库位编码在货架编码后接「层号-列号」，
                  如 <span class="mono">{{ createCodePreview[0] }}-{{ '1'.padStart(form.locLayerDigits || 2, '0') }}-{{ '1'.padStart(form.locColDigits || 2, '0') }}</span>
                </div>
              </template>
              <template v-else>填写起始货架序号后显示预览</template>
            </div>
          </el-form-item>
        </template>
        <template v-else>
          <div class="form-grid">
            <el-form-item label="货架编码">
              <el-input v-model="form.code" disabled />
            </el-form-item>
            <el-form-item label="货架名称" prop="name">
              <el-input v-model="form.name" maxlength="64" placeholder="留空默认与货架编码一致" />
            </el-form-item>
          </div>
        </template>

        <el-form-item label="所属仓库">
          <el-input :model-value="currentWarehouseText" disabled />
        </el-form-item>
        <el-form-item label="所属库区" prop="zoneCode">
          <el-select v-model="form.zoneCode" style="width: 100%" placeholder="请选择库区（必填）">
            <el-option v-for="z in zones" :key="z.code" :label="`${z.code} ${z.name}`" :value="z.code" />
          </el-select>
        </el-form-item>
        <el-form-item label="货架类型" prop="modelCode">
          <el-select v-model="form.modelCode" style="width: 100%" placeholder="选择类型（全局共享，不区分仓库），层数/列数/层高自动带出">
            <el-option v-for="m in models" :key="m.code" :label="`${m.code} ${m.name}`" :value="m.code" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio value="启用">启用</el-radio>
            <el-radio value="停用">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" maxlength="255" show-word-limit type="textarea" :rows="2" placeholder="选填" />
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

  </div>
</template>

<style scoped>
/* 位数组：层 / 列位数并排输入，节省一行高度 */
.dim-inline { display: inline-flex; align-items: center; gap: 6px; }
.dim-inline :deep(.el-input-number) { width: 92px; }

/* 位数一行三格：每个框 hover 显示说明 */
.digit-row { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.digit-row .digit-input { width: 76px; }
.digit-row .digit-input :deep(.el-input__inner) { text-align: center; }
.digit-sep { color: var(--wcs-border); }
.digit-hint { margin-left: 4px; }
/* 校验失败提示：贴在相关输入框下方 */
.tip-warn {
  margin: -8px 0 10px 120px;
  font-size: 12px;
  color: #f53f3f;
}
.preview-note { margin-top: 4px; font-size: 12px; }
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
