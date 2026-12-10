<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { locationApi } from '@/api/location'
import { shelfApi } from '@/api/shelf'
import { useWarehouses, useZones } from '@/composables/useOptions'
import {
  LOC_TYPES,
  type Location
} from '@/types/domain'

/* ---------------- 列表 ---------------- */
const loading = ref(false)
const rows = ref<Location[]>([])
const total = ref(0)

const query = reactive({
  keyword: '',
  zoneCode: '',
  shelfCode: '',
  locType: '',
  page: 1,
  size: 10
})

const { warehouses, currentWarehouse, currentWarehouseText } = useWarehouses()
const { zones } = useZones(ref<string | undefined>(undefined))

/** 勾选的库位：批量绑定 / 批量解绑 / 批量删除用 */
const selection = ref<Location[]>([])
const onSelectionChange = (list: Location[]) => {
  selection.value = list
}

/** 批量删除：有库存或在途任务的库位会逐条失败 */
const deleting = ref(false)
async function batchDelete() {
  if (!selection.value.length) {
    ElMessage.warning('请先勾选要删除的库位')
    return
  }
  const codes = selection.value.map((l) => l.code)
  const preview = codes.slice(0, 3).join('、')
  const more = codes.length > 3 ? ` 等 ${codes.length} 条` : ''
  try {
    await ElMessageBox.confirm(
      `确认删除 ${codes.length} 个库位（${preview}${more}）？有库存或在途任务的库位会逐条失败并提示原因，其余照常删除。`,
      '批量删除库位',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  deleting.value = true
  try {
    const res = await locationApi.batchRemove(codes)
    if (res.failCount > 0) {
      const first = res.failures[0]
      ElMessage.warning(
        `成功 ${res.successCount} 条，失败 ${res.failCount} 条；首个失败：${first?.code} ${first?.reason}`
      )
    } else {
      ElMessage.success(`已删除 ${res.successCount} 个库位`)
    }
    selection.value = []
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    deleting.value = false
  }
}

/** 货架下钻：库区 → 货架两段级联，断开上游即清空下游，避免查出空集 */
const filterShelves = ref<{ code: string; name: string; layers: number; columns: number }[]>([])

async function reloadFilterShelves() {
  try {
    filterShelves.value = await shelfApi.options(query.zoneCode || undefined)
  } catch {
    filterShelves.value = []
  }
}

watch(
  () => query.zoneCode,
  async () => {
    if (query.shelfCode && !filterShelves.value.some((s) => s.code === query.shelfCode)) query.shelfCode = ''
    await reloadFilterShelves()
  }
)

async function load() {
  loading.value = true
  try {
    const data = await locationApi.page({ ...query })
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
  query.zoneCode = ''
  query.shelfCode = ''
  query.locType = ''
  query.page = 1
  reloadFilterShelves()
  load()
}

/* ---------------- 新增库位（只做地堆库位） ---------------- */
const genDialog = reactive({ visible: false })
/** 编号类输入统一按字符串保存：保留前导 0（如 007），不参与数字归一 */
const genForm = reactive({
  warehouseCode: '',
  zoneCode: '',
  prefix: 'LOC-FLOOR',
  /** 起始编号：第几号开始，无默认值，必须手填 */
  startRow: '',
  /** 排数：生成多少个编号 */
  rows: '1',
  /** 每排数量：每个编号下几个位 */
  positions: '10',
  /** 起始序号位数 */
  startRowDigits: 2,
  /** 排数位数 */
  rowDigits: 2,
  /** 每排数量位数 */
  colDigits: 2,
  /** 作业高度(mm)：地堆库位统一设置，生成后可对单个库位单独改；默认 0 */
  heightMm: 0
})
/** 新增库位可选的库区：只列当前仓库下的库区 */
const genZoneWarehouse = ref<string | undefined>(undefined)
const { zones: genZones } = useZones(genZoneWarehouse)

/** 字符串 → 正整数，非法值按 1 处理 */
const toNum = (v: string | number | undefined | null, def = 1) => {
  const n = Number(String(v ?? '').trim())
  return Number.isFinite(n) && n >= 1 ? Math.floor(n) : def
}

const genCount = computed(() => toNum(genForm.rows) * toNum(genForm.positions))

const pad = (n: number, digits: number) => String(n).padStart(digits, '0')

/** 位数三段必须都填，缺一个就报错 */
const digitsValid = computed(
  () => !!genForm.startRowDigits && !!genForm.rowDigits && !!genForm.colDigits
)

/** 库区必填校验 */
const zoneError = computed(() => (genForm.zoneCode ? '' : '请选择所属库区'))

/** 起始编号校验：纯数字，且长度必须等于「起始序号位数」 */
const startRowError = computed(() => {
  const d = genForm.startRowDigits
  if (!d) return '请先填写起始序号位数'
  const v = String(genForm.startRow ?? '').trim()
  if (!v) return '请填写起始编号'
  if (!/^\d+$/.test(v)) return '起始编号只能是数字'
  if (v.length !== d) return `起始编号必须是 ${d} 位数字（如 ${'1'.padStart(d, '0')}）`
  return ''
})

/** 编码预览：前缀（可空）-起始编号-位号，三段位数各自独立 */
const genCodeSample = computed(() => {
  if (startRowError.value) return ''
  const base = (genForm.prefix || '').trim().replace(/-+$/, '').toUpperCase()
  const rows = toNum(genForm.rows)
  const positions = toNum(genForm.positions)
  if (!rows || !positions) return ''
  const start = toNum(genForm.startRow)
  const rowText = (n: number) => pad(n, genForm.rowDigits)
  const colText = (n: number) => pad(n, genForm.colDigits)
  const body = (r: number, c: number) => (base ? `${base}-${rowText(r)}-${colText(c)}` : `${rowText(r)}-${colText(c)}`)
  const first = body(start, 1)
  const last = body(start + rows - 1, positions)
  return first === last ? first : `${first} … ${last}`
})

async function openGenerate() {
  genForm.warehouseCode = currentWarehouse.value?.code || ''
  genZoneWarehouse.value = genForm.warehouseCode || undefined
  genForm.zoneCode = query.zoneCode || ''
  genForm.prefix = 'LOC-FLOOR'
  genForm.startRow = ''
  genForm.rows = '1'
  genForm.positions = '10'
  genForm.startRowDigits = 2
  genForm.rowDigits = 2
  genForm.colDigits = 2
  genForm.heightMm = 0
  genDialog.visible = true
}

const generating = ref(false)

async function doGenerate() {
  if (!genForm.zoneCode) {
    ElMessage.warning('请选择所属库区')
    return
  }
  if (!digitsValid.value) {
    ElMessage.warning('数字位数的三个值都必须填写')
    return
  }
  if (startRowError.value) {
    ElMessage.warning(startRowError.value)
    return
  }
  generating.value = true
  try {
    const n = await locationApi.generate({
      locType: '地堆库位',
      warehouseCode: genForm.warehouseCode || undefined,
      zoneCode: genForm.zoneCode || undefined,
      prefix: genForm.prefix.trim() || undefined,
      startRow: toNum(genForm.startRow),
      rows: toNum(genForm.rows),
      positions: toNum(genForm.positions),
      startRowDigits: genForm.startRowDigits,
      rowDigits: genForm.rowDigits,
      colDigits: genForm.colDigits,
      heightMm: genForm.heightMm || 0
    })
    ElMessage.success(n > 0 ? `新增 ${n} 个地堆库位` : '对应编码已存在，未新增库位')
    genDialog.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    generating.value = false
  }
}

/* ---------------- 编辑 ---------------- */
const editDialog = reactive({ visible: false, code: '', locType: '', shelfHint: '', maxHeight: 0 })
const editForm = reactive({
  code: '',
  zoneCode: '',
  heightMm: 0,
  status: '启用' as '启用' | '停用',
  remark: ''
})

function openEdit(row: Location) {
  editDialog.visible = true
  editDialog.code = row.code
  editDialog.locType = row.locType
  editDialog.shelfHint = row.shelfCode ? `${row.shelfCode} · 第 ${row.layer} 层第 ${row.col} 列` : '地堆'
  Object.assign(editForm, {
    code: row.code,
    zoneCode: row.zoneCode,
    heightMm: row.heightMm || 0,
    status: row.status,
    remark: row.remark || ''
  })
}

const saving = ref(false)

async function submitEdit() {
  saving.value = true
  try {
    await locationApi.update(editDialog.code, {
      locType: editDialog.locType,
      zoneCode: editForm.zoneCode,
      heightMm: editForm.heightMm,
      status: editForm.status,
      remark: editForm.remark
    })
    ElMessage.success('库位已更新')
    editDialog.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    saving.value = false
  }
}

/* ---------------- 删除 ---------------- */
async function remove(row: Location) {
  try {
    await ElMessageBox.confirm(
      `确认删除库位「${row.code}」？存在库存或在途任务时会被拒绝（后端 3004）。`,
      '删除库位',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await locationApi.remove(row.code)
  } catch {
    return
  }
  ElMessage.success('库位已删除')
  if (rows.value.length === 1 && query.page > 1) query.page -= 1
  await load()
}

onMounted(() => {
  reloadFilterShelves()
  load()
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>库位管理
        <PageTip :width="520">
          <b>关联链：</b>仓库 → 库区（可空）→ 货架 → 库位。
          库位直接用 <code>warehouse_code</code> 归属仓库，库区随货架一起落下，货架没填库区时库位库区为空。<br />
          <b>新增库位：</b>选库位类型 + 仓库（必填）+ 库区（选填，仅用于筛选货架）+ 库位前缀，
          按「前缀-排号-位号」批量展开，排号 / 位号位数可配（1~4 位，默认 2 位）。
          货架库位的排 = 货架层、位 = 货架列，作业高度按「首层距地 + (层-1) × 每层高度」推算；
          地堆库位排 / 位手填，作业高度在新增时可统一设置、生成后可对单个库位单独修改。已存在的编码自动跳过，单次上限 2000 个。<br />
          <b>作业点绑定：</b>本页只维护库位台账，绑定关系在「作业点绑定」页通过模板导入维护。<br />
          <b>数据范围：</b>只显示当前登录人「可见仓库」下的库位（与仓库下拉一致）。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="search">
        <el-select v-model="query.zoneCode" placeholder="库区：全部" clearable style="width: 160px">
          <el-option v-for="z in zones" :key="z.code" :label="`${z.code} ${z.name}`" :value="z.code" />
        </el-select>
        <el-select v-model="query.shelfCode" placeholder="货架：全部" clearable style="width: 160px">
          <el-option v-for="s in filterShelves" :key="s.code" :label="`${s.code} ${s.name}（${s.layers}×${s.columns}）`" :value="s.code" />
        </el-select>
        <el-select v-model="query.locType" placeholder="类型：全部" clearable style="width: 130px">
          <el-option v-for="t in LOC_TYPES" :key="t" :label="t" :value="t" />
        </el-select>
        <el-input v-model="query.keyword" maxlength="64" placeholder="搜索库位编码" clearable style="width: 180px" />
        <el-button @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>

        <div class="action-bar">
          <el-button v-perm="'BTN:P06:DELETE'" type="danger" plain :disabled="!selection.length" :loading="deleting" @click="batchDelete">
            批量删除{{ selection.length ? `（${selection.length}）` : '' }}
          </el-button>
          <el-button v-perm="'BTN:P06:CREATE'" type="primary" @click="openGenerate">新增库位</el-button>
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
        <el-table-column prop="code" label="库位编码" width="140" />
        <el-table-column prop="warehouseCode" label="仓库" width="90" />
        <el-table-column prop="locType" label="类型" width="100" />
        <el-table-column label="货架 / 层-列" width="170">
          <template #default="{ row }">
            <template v-if="row.shelfCode">
              <div class="mono">{{ row.shelfCode }}</div>
              <div class="sub">第 {{ row.layer }} 层 · 第 {{ row.col }} 列</div>
            </template>
            <span v-else class="sub">地堆（无货架）</span>
          </template>
        </el-table-column>
        <el-table-column label="库区" width="110">
          <template #default="{ row }">
            <span v-if="row.zoneCode">{{ row.zoneCode }}</span>
            <span v-else class="sub">—</span>
          </template>
        </el-table-column>
        <el-table-column prop="heightMm" label="作业高度(mm)" width="120" align="right" />
        <el-table-column label="状态" width="86">
          <template #default="{ row }">
            <span class="status">
              <i class="dot" :class="row.status === '启用' ? 'on' : 'off'" />
              {{ row.status }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="更新时间" width="170">
          <template #default="{ row }">
            <span class="mono">{{ row.updatedAt ? row.updatedAt.replace('T', ' ').slice(0, 19) : '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <span class="op-link" v-perm="'BTN:P06:EDIT'" @click="openEdit(row)">编辑</span>
            <span class="op-divider">|</span>
            <span class="op-link" v-perm="'BTN:P06:DELETE'" @click="remove(row)">删除</span>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.size"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          @current-change="load"
          @size-change="search"
        />
      </div>
    </div>

    <!-- 新增库位：只做地堆库位，起始编号 + 生成数量 + 每排位数 -->
    <el-dialog v-model="genDialog.visible" title="新增地堆库位" width="580px" destroy-on-close>
      <el-form label-width="110px">
        <div class="form-grid">
          <el-form-item label="所属仓库">
            <el-input :model-value="currentWarehouseText" disabled />
          </el-form-item>
          <el-form-item label="所属库区" required :error="zoneError">
            <el-select v-model="genForm.zoneCode" style="width: 100%" placeholder="请选择库区（必填）">
              <el-option v-for="z in genZones" :key="z.code" :label="`${z.code} ${z.name}`" :value="z.code" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="库位前缀">
          <el-input v-model="genForm.prefix" maxlength="12" placeholder="选填，如 LOC-FLOOR；留空则编码为 排号-位号" />
        </el-form-item>

        <el-form-item label="数字位数">
          <div class="digit-row">
            <el-tooltip content="起始序号补零位数，如 2 位 → 01" placement="top">
              <el-input v-model.number="genForm.startRowDigits" maxlength="1" class="digit-input" />
            </el-tooltip>
            <span class="digit-sep">/</span>
            <el-tooltip content="排数补零位数，如 2 位 → 03" placement="top">
              <el-input v-model.number="genForm.rowDigits" maxlength="1" class="digit-input" />
            </el-tooltip>
            <span class="digit-sep">/</span>
            <el-tooltip content="每排数量补零位数，如 2 位 → 05" placement="top">
              <el-input v-model.number="genForm.colDigits" maxlength="1" class="digit-input" />
            </el-tooltip>
            <span class="digit-hint sub">依次为 起始序号 / 排数 / 每排数量</span>
          </div>
        </el-form-item>

        <div class="form-grid">
          <el-form-item label="起始编号" required :error="startRowError">
            <el-input
              v-model="genForm.startRow"
              maxlength="4"
              :placeholder="`共 ${genForm.startRowDigits || 2} 位，如 ${'1'.padStart(genForm.startRowDigits || 2, '0')}`"
            />
          </el-form-item>
          <el-form-item label="排数">
            <el-input v-model="genForm.rows" maxlength="4" placeholder="如 5" />
          </el-form-item>
        </div>
        <el-form-item label="每排数量">
          <el-input v-model="genForm.positions" maxlength="4" placeholder="如 10" />
        </el-form-item>

        <el-form-item label="作业高度(mm)">
          <el-input-number v-model="genForm.heightMm" :min="0" :max="99999" :step="50" style="width: 180px" />
          <span class="sub" style="margin-left: 8px">
            本次生成的库位统一使用该高度；生成后可在「编辑库位」里对单个库位单独修改
          </span>
        </el-form-item>

        <el-form-item label="将生成">
          <div class="dim-box">
            <div class="dim-row">
              共 <b>{{ genCount }}</b> 个地堆库位，已存在的编码自动跳过
            </div>
            <div class="dim-row">
              编码：<span class="mono">{{ genCodeSample || '—' }}</span>
            </div>
            <div class="dim-row sub">
              从 {{ toNum(genForm.startRow) }} 号起共 {{ toNum(genForm.rows) }} 排，每排 {{ toNum(genForm.positions) }} 个位；作业高度 {{ genForm.heightMm || 0 }} mm
            </div>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="genDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="generating" @click="doGenerate">确认新增</el-button>
      </template>
    </el-dialog>

    <!-- 编辑 -->
    <el-dialog v-model="editDialog.visible" title="编辑库位" width="540px" destroy-on-close>
      <el-form label-width="110px">
        <el-form-item label="库位编码">
          <el-input :model-value="editForm.code" disabled />
        </el-form-item>
        <el-form-item label="归属">
          <el-input :model-value="editDialog.shelfHint" disabled />
        </el-form-item>
        <el-form-item label="作业高度(mm)">
          <el-input-number
            v-model="editForm.heightMm"
            :min="0"
            :max="99999"
            :step="50"
            style="width: 100%"
          />
          <div class="sub" style="font-size: 12px; line-height: 1.6">
            {{ editDialog.locType === '地堆库位'
              ? '地堆库位可单独设置作业高度（如堆叠高度），0 表示地面'
              : '货架库位高度按货架层高推算，如需特殊值可在此覆盖' }}
          </div>
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="editForm.status">
            <el-radio value="启用">启用</el-radio>
            <el-radio value="停用">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="editForm.remark" type="textarea" :rows="2" placeholder="选填" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitEdit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
/* 位数组：排号 / 位号位数并排输入 */
.dim-inline { display: inline-flex; align-items: center; gap: 6px; flex-wrap: wrap; }
.dim-inline :deep(.el-input-number) { width: 96px; }

/* 位数一行三格：每个框 hover 显示说明 */
.digit-row { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.digit-row .digit-input { width: 76px; }
.digit-row .digit-input :deep(.el-input__inner) { text-align: center; }
.digit-sep { color: var(--wcs-border); }
.digit-hint { margin-left: 4px; }
/* 编码预览块 */
.dim-box {
  display: flex; flex-direction: column; gap: 4px; width: 100%;
  padding: 8px 10px; border-radius: 6px;
  background: #f7f8fa; font-size: 12px; line-height: 1.7; color: #1d2129;
}
.dim-row { display: flex; flex-wrap: wrap; align-items: baseline; gap: 8px; }
.dim-row b { font-weight: 600; }
</style>
