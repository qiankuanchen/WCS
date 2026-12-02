<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { locationApi, pointBindApi } from '@/api/location'
import { mapVersionApi } from '@/api/map'
import { shelfApi } from '@/api/shelf'
import { useWarehouses, useZones } from '@/composables/useOptions'
import {
  LOC_FACES,
  LOC_TYPES,
  type Location,
  type MapPointBrief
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
  bindStatus: '',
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

/** 有生效地图的仓库：可绑定点位只来自生效地图，没生效地图的仓库没有点位可选 */
const mapWarehouses = ref<string[]>([])

async function loadMapWarehouses() {
  try {
    const maps = await mapVersionApi.list({ status: '生效' })
    mapWarehouses.value = maps.map((m) => m.warehouseCode)
  } catch {
    mapWarehouses.value = []
  }
}

/** 库区编码 → 所属仓库：绑点时按库位自己的仓库取点位，避免跨仓错绑 */
const zoneWarehouse = computed(() => {
  const m = new Map<string, string>()
  zones.value.forEach((z) => m.set(z.code, z.warehouseCode))
  return m
})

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
  query.bindStatus = ''
  query.page = 1
  reloadFilterShelves()
  load()
}

/* ---------------- 新增库位（按规则批量展开） ---------------- */
const genDialog = reactive({ visible: false })
const genForm = reactive({
  locType: '货架库位' as string,
  warehouseCode: '',
  zoneCode: '',
  shelfCode: '',
  prefix: 'LOC',
  rows: 1,
  positions: 10,
  rowDigits: 2,
  colDigits: 2
})
const { zones: genZones } = useZones(ref<string | undefined>(undefined))
const genShelves = ref<{ code: string; name: string; layers: number; columns: number; zoneCode?: string }[]>([])

const genShelf = computed(() => genShelves.value.find((x) => x.code === genForm.shelfCode))

/** 货架库位取货架层列，地堆库位用手填排数 / 每排位数 */
const genRows = computed(() => (genForm.locType === '货架库位' ? genShelf.value?.layers ?? 0 : genForm.rows))
const genPositions = computed(() =>
  genForm.locType === '货架库位' ? genShelf.value?.columns ?? 0 : genForm.positions
)
const genCount = computed(() => genRows.value * genPositions.value)

/** 编码预览：前缀-排号-位号，按位数补零 */
const pad = (n: number, digits: number) => String(n).padStart(digits, '0')
const genCodeSample = computed(() => {
  const base = (genForm.prefix || '').replace(/-+$/, '')
  if (!base || !genRows.value || !genPositions.value) return ''
  const first = `${base}-${pad(1, genForm.rowDigits)}-${pad(1, genForm.colDigits)}`
  const last = `${base}-${pad(genRows.value, genForm.rowDigits)}-${pad(genPositions.value, genForm.colDigits)}`
  return first === last ? first : `${first} … ${last}`
})

/** 前缀随库位类型给默认值，避免每次手改 */
function onGenTypeChange() {
  genForm.shelfCode = ''
  genForm.prefix = genForm.locType === '货架库位' ? 'LOC' : 'LOC-FLOOR'
  if (genForm.locType === '地堆库位') {
    genForm.rows = 1
    genForm.positions = 10
  }
}

async function openGenerate() {
  genForm.locType = '货架库位'
  genForm.warehouseCode = currentWarehouse.value?.code || ''
  genForm.zoneCode = query.zoneCode || ''
  genForm.shelfCode = ''
  genForm.prefix = 'LOC'
  genForm.rows = 1
  genForm.positions = 10
  genForm.rowDigits = 2
  genForm.colDigits = 2
  await reloadGenShelves()
  genDialog.visible = true
}

async function reloadGenShelves() {
  try {
    genShelves.value = await shelfApi.options(genForm.zoneCode || undefined)
  } catch {
    genShelves.value = []
  }
}

watch(() => genForm.zoneCode, reloadGenShelves)

const generating = ref(false)

async function doGenerate() {
  if (genForm.locType === '货架库位' && !genForm.shelfCode) {
    ElMessage.warning('货架库位必须选择货架')
    return
  }
  if (!genForm.prefix.trim()) {
    ElMessage.warning('请填写库位前缀')
    return
  }
  generating.value = true
  try {
    const n = await locationApi.generate({
      locType: genForm.locType,
      warehouseCode: genForm.warehouseCode || undefined,
      zoneCode: genForm.zoneCode || undefined,
      shelfCode: genForm.locType === '货架库位' ? genForm.shelfCode : undefined,
      prefix: genForm.prefix.trim(),
      rows: genForm.rows,
      positions: genForm.positions,
      rowDigits: genForm.rowDigits,
      colDigits: genForm.colDigits
    })
    ElMessage.success(n > 0 ? `新增 ${n} 个库位` : '对应编码已存在，未新增库位')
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
  face: '左面',
  aisle: '',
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
    face: row.face || '左面',
    aisle: row.aisle || '',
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
      face: editForm.face,
      aisle: editForm.aisle,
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

/* ---------------- 绑点 / 解绑 ---------------- */
const bindDialog = reactive({ visible: false, locCode: '', zoneHint: '', batch: false })
const bindPointCode = ref('')
const pointOptions = ref<MapPointBrief[]>([])
const pointWarehouse = ref('')

/** 库位 → 仓库：单仓部署，统一用当前仓库（库区归属优先） */
function warehouseOfLocation(loc?: Location) {
  return (loc ? zoneWarehouse.value.get(loc.zoneCode) : '') || currentWarehouse.value?.code || ''
}

async function fetchPoints(warehouse: string) {
  pointWarehouse.value = warehouse
  if (!warehouse) {
    pointOptions.value = []
    return
  }
  try {
    pointOptions.value = await pointBindApi.bindablePoints({ warehouseCode: warehouse })
  } catch {
    pointOptions.value = []
  }
}

async function openBind(row: Location) {
  bindDialog.visible = true
  bindDialog.batch = false
  bindDialog.locCode = row.code
  bindDialog.zoneHint = row.zoneCode
  bindPointCode.value = row.pointCode || ''
  await fetchPoints(warehouseOfLocation(row))
}

/* ---------------- 批量绑定 / 批量解绑 ---------------- */
const batchDialog = reactive({ visible: false, pointCode: '', warehouse: '', allFiltered: false, count: 0 })

/** 按当前筛选条件取全部库位编码（不止当前页），用于「作用于全部筛选结果」 */
async function collectFilteredCodes() {
  const codes: string[] = []
  const size = 200
  let page = 1
  for (;;) {
    const data = await locationApi.page({ ...query, page, size })
    codes.push(...data.records.map((l) => l.code))
    if (codes.length >= data.total || !data.records.length) break
    page += 1
    if (page > 50) break
  }
  return codes
}

const batchGroups = computed(() => {
  const map = new Map<string, MapPointBrief[]>()
  pointOptions.value.forEach((p) => {
    const k = p.type || '其他'
    if (!map.has(k)) map.set(k, [])
    map.get(k)!.push(p)
  })
  return [...map.entries()].map(([type, items]) => ({ type, items }))
})

/** 批量绑定：单仓部署，勾选库位统一归属当前仓库 */
const batchWarehouses = computed(() => {
  const set = new Set<string>()
  selection.value.forEach((l) => {
    const w = zoneWarehouse.value.get(l.zoneCode) || currentWarehouse.value?.code || ''
    if (w) set.add(w)
  })
  return [...set]
})

async function openBatchBind() {
  if (!selection.value.length) {
    ElMessage.warning('请先勾选要绑定的库位')
    return
  }
  if (batchWarehouses.value.length > 1) {
    ElMessage.warning(
      `勾选的库位分属多个仓库（${batchWarehouses.value.join('、')}），作业点不能跨仓库共用，请按仓库分批绑定`
    )
    return
  }
  batchDialog.pointCode = ''
  batchDialog.allFiltered = false
  batchDialog.count = selection.value.length
  batchDialog.warehouse = batchWarehouses.value[0] || mapWarehouses.value[0] || ''
  batchDialog.visible = true
  await fetchPoints(batchDialog.warehouse)
}

/** 勾选「作用于全部筛选结果」时，实时算出会命中的库位条数，避免误操作 */
async function onAllFilteredChange(val: boolean) {
  if (!val) {
    batchDialog.count = selection.value.length
    return
  }
  try {
    batchDialog.count = (await collectFilteredCodes()).length
  } catch {
    batchDialog.count = 0
  }
}

async function submitBatchBind() {
  if (!batchDialog.pointCode) {
    ElMessage.warning('请选择作业点')
    return
  }
  try {
    const codes = batchDialog.allFiltered
      ? await collectFilteredCodes()
      : selection.value.map((l) => l.code)
    if (!codes.length) {
      ElMessage.warning('没有可绑定的库位')
      return
    }
    const res = await pointBindApi.batchBind({ locCodes: codes, pointCode: batchDialog.pointCode })
    if (res.failed?.length) {
      ElMessage.warning(`成功 ${res.successCount} 条，失败 ${res.failed.length} 条`)
    } else {
      ElMessage.success(`已批量绑定 ${res.successCount} 条到 ${batchDialog.pointCode}`)
    }
    batchDialog.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  }
}

async function batchUnbind() {
  const bound = selection.value.filter((l) => l.pointCode)
  if (!selection.value.length) {
    ElMessage.warning('请先勾选要解绑的库位')
    return
  }
  if (!bound.length) {
    ElMessage.warning('勾选的库位都没有绑定作业点')
    return
  }
  try {
    await ElMessageBox.confirm(
      `确认解除 ${bound.length} 个库位与作业点的绑定？解绑后这些库位不再参与调度取放。`,
      '批量解绑',
      { type: 'warning', confirmButtonText: '确认解绑', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    const n = await pointBindApi.batchUnbind(bound.map((l) => l.code))
    ElMessage.success(`已解绑 ${n} 条`)
    await load()
  } catch {
    /* 提示已弹出 */
  }
}

async function submitBind() {
  if (!bindPointCode.value) {
    ElMessage.warning('请选择点位')
    return
  }
  try {
    await pointBindApi.bindOne(bindDialog.locCode, bindPointCode.value)
    ElMessage.success('绑定成功')
    bindDialog.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  }
}

async function unbind(row: Location) {
  try {
    await ElMessageBox.confirm(`确认解除库位「${row.code}」与点位 ${row.pointCode} 的绑定？`, '解除绑定', {
      type: 'warning',
      confirmButtonText: '确认解绑',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await pointBindApi.unbindOne(row.code)
    ElMessage.success('已解绑')
    await load()
  } catch {
    /* 提示已弹出 */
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
  loadMapWarehouses()
  load()
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>库位管理
        <PageTip :width="520">
          <b>关联链：</b>仓库 → 库区（可空）→ 货架 → 库位 → 地图点位（t_location.point_code → t_map_point.code）。
          库位直接用 <code>warehouse_code</code> 归属仓库，库区随货架一起落下，货架没填库区时库位库区为空。<br />
          <b>新增库位：</b>选库位类型 + 仓库（必填）+ 库区（选填，仅用于筛选货架）+ 库位前缀，
          按「前缀-排号-位号」批量展开，排号 / 位号位数可配（1~4 位，默认 2 位）。
          货架库位的排 = 货架层、位 = 货架列，作业高度按「首层距地 + (层-1) × 每层高度」推算；
          地堆库位排 / 位手填，高度固定 0。已存在的编码自动跳过，单次上限 2000 个。<br />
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
        <el-select v-model="query.bindStatus" placeholder="绑定：全部" clearable style="width: 120px">
          <el-option label="已绑定" value="已绑定" />
          <el-option label="未绑定" value="未绑定" />
        </el-select>
        <el-input v-model="query.keyword" placeholder="搜索库位编码" clearable style="width: 180px" />
        <el-button @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>

        <div class="action-bar">
          <el-button type="primary" plain :disabled="!selection.length" @click="openBatchBind">
            批量绑定{{ selection.length ? `（${selection.length}）` : '' }}
          </el-button>
          <el-button :disabled="!selection.length" @click="batchUnbind">
            批量解绑{{ selection.length ? `（${selection.length}）` : '' }}
          </el-button>
          <el-button type="danger" plain :disabled="!selection.length" :loading="deleting" @click="batchDelete">
            批量删除{{ selection.length ? `（${selection.length}）` : '' }}
          </el-button>
          <el-button type="primary" @click="openGenerate">新增库位</el-button>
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
        <el-table-column prop="aisle" label="巷道" width="90" />
        <el-table-column prop="face" label="作业面" width="90" />
        <el-table-column prop="heightMm" label="作业高度(mm)" width="120" align="right" />
        <el-table-column label="绑定点位" width="150">
          <template #default="{ row }">
            <template v-if="row.pointCode">
              <span class="mono">{{ row.pointCode }}</span>
              <el-tag v-if="row.bindInvalid" size="small" type="danger" style="margin-left: 6px">失效</el-tag>
            </template>
            <span v-else class="sub">未绑定</span>
          </template>
        </el-table-column>
        <el-table-column prop="pointBindBy" label="绑定人" width="90" />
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
        <el-table-column label="操作" width="220" fixed="right">
          <template #default="{ row }">
            <span class="op-link" @click="openEdit(row)">编辑</span>
            <span class="op-divider">|</span>
            <span class="op-link" @click="openBind(row)">{{ row.pointCode ? '换绑' : '绑点' }}</span>
            <span class="op-divider">|</span>
            <span class="op-link" :class="{ 'is-disabled': !row.pointCode }" @click="unbind(row)">解绑</span>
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
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          @current-change="load"
          @size-change="search"
        />
      </div>
    </div>

    <!-- 新增库位：库位类型 + 前缀 + 排 / 位（位数可配）批量展开 -->
    <el-dialog v-model="genDialog.visible" title="新增库位" width="580px" destroy-on-close>
      <el-form label-width="110px">
        <el-form-item label="库位类型">
          <el-select v-model="genForm.locType" style="width: 100%" @change="onGenTypeChange">
            <el-option v-for="t in LOC_TYPES" :key="t" :label="t" :value="t" />
          </el-select>
        </el-form-item>
        <div class="form-grid">
          <el-form-item label="所属仓库">
            <el-input :model-value="currentWarehouseText" disabled />
          </el-form-item>
          <el-form-item label="所属库区">
            <el-select v-model="genForm.zoneCode" clearable style="width: 100%" placeholder="选填，用于筛选货架">
              <el-option v-for="z in genZones" :key="z.code" :label="`${z.code} ${z.name}`" :value="z.code" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item v-if="genForm.locType === '货架库位'" label="所属货架">
          <el-select v-model="genForm.shelfCode" filterable style="width: 100%" placeholder="选择货架">
            <el-option
              v-for="s in genShelves"
              :key="s.code"
              :label="`${s.code} ${s.name}（${s.layers} × ${s.columns}）`"
              :value="s.code"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="库位前缀">
          <el-input v-model="genForm.prefix" placeholder="如 LOC-FLOOR、LOC-A01" />
        </el-form-item>
        <div class="form-grid">
          <el-form-item :label="genForm.locType === '货架库位' ? '排数（层）' : '排数'">
            <el-input-number
              v-if="genForm.locType === '地堆库位'"
              v-model="genForm.rows"
              :min="1"
              :max="50"
              style="width: 100%"
            />
            <el-input v-else :model-value="genShelf ? `${genShelf.layers}（来自货架）` : '选择货架后自动带出'" disabled />
          </el-form-item>
          <el-form-item :label="genForm.locType === '货架库位' ? '每排位数（列）' : '每排位数'">
            <el-input-number
              v-if="genForm.locType === '地堆库位'"
              v-model="genForm.positions"
              :min="1"
              :max="200"
              style="width: 100%"
            />
            <el-input v-else :model-value="genShelf ? `${genShelf.columns}（来自货架）` : '选择货架后自动带出'" disabled />
          </el-form-item>
        </div>
        <el-form-item label="数字位数">
          <span class="dim-inline">
            <span class="sub">排号</span>
            <el-input-number v-model="genForm.rowDigits" :min="1" :max="4" controls-position="right" />
            <span class="sub">位 · 位号</span>
            <el-input-number v-model="genForm.colDigits" :min="1" :max="4" controls-position="right" />
            <span class="sub">位（默认 2 位）</span>
          </span>
        </el-form-item>
        <el-form-item label="将生成">
          <div class="dim-box">
            <div class="dim-row">
              共 <b>{{ genCount }}</b> 个{{ genForm.locType }}，已存在的编码自动跳过
            </div>
            <div class="dim-row">
              编码：<span class="mono">{{ genCodeSample || '—' }}</span>
            </div>
            <div class="dim-row sub">
              {{
                genForm.locType === '货架库位'
                  ? '排 = 货架层、位 = 货架列，作业高度按货架「首层距地 + (层-1) × 每层高度」推算'
                  : '地堆库位作业高度固定 0，排 / 位按填写数量展开'
              }}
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
        <div class="form-grid">
          <el-form-item label="作业面">
            <el-select v-model="editForm.face" style="width: 100%">
              <el-option v-for="f in LOC_FACES" :key="f" :label="f" :value="f" />
            </el-select>
          </el-form-item>
          <el-form-item label="巷道">
            <el-input v-model="editForm.aisle" placeholder="如 A 巷道" />
          </el-form-item>
        </div>
        <el-form-item label="作业高度(mm)">
          <el-input-number
            v-model="editForm.heightMm"
            :min="0"
            :step="50"
            :disabled="editDialog.locType === '地堆库位'"
            style="width: 100%"
          />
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

    <!-- 绑定点位（单条） -->
    <el-dialog v-model="bindDialog.visible" title="绑定作业点" width="520px" destroy-on-close>
      <el-form label-width="100px">
        <el-form-item label="库位">
          <el-input :model-value="bindDialog.locCode" disabled />
        </el-form-item>
        <el-form-item label="作业点">
          <el-select v-model="bindPointCode" filterable style="width: 100%" placeholder="选择地图点位">
            <el-option
              v-for="p in pointOptions"
              :key="p.code"
              :label="`${p.code} · ${p.name || p.type}（${p.zone || '未分区'}）`"
              :value="p.code"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="提示">
          <span class="sub">
            可选作业点取自库位所属仓库（{{ pointWarehouse || '—' }}）的生效地图，仅「路径点 / 库位点 / 交接点 /
            工作站 / 电梯口 / 等待点」可绑定；一个点位允许被多个库位共用，冲突仅提示不阻断。
          </span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="bindDialog.visible = false">取消</el-button>
        <el-button type="primary" @click="submitBind">确认绑定</el-button>
      </template>
    </el-dialog>

    <!-- 批量绑定：勾选 N 个库位（或当前筛选全部）→ 绑同一个作业点 -->
    <el-dialog v-model="batchDialog.visible" title="批量绑定作业点" width="560px" destroy-on-close>
      <el-form label-width="110px">
        <el-form-item label="作用范围">
          <el-checkbox v-model="batchDialog.allFiltered" @change="onAllFilteredChange">
            作用于当前筛选的全部库位（不止本页）
          </el-checkbox>
        </el-form-item>
        <el-form-item label="将绑定库位">
          <span class="sub">
            共 <b>{{ batchDialog.allFiltered ? batchDialog.count : selection.length }}</b> 个库位，批量绑定到同一个作业点
            <template v-if="batchDialog.warehouse"> · 仓库 {{ batchDialog.warehouse }}</template>
          </span>
        </el-form-item>
        <el-form-item label="作业点">
          <el-select v-model="batchDialog.pointCode" filterable style="width: 100%" placeholder="选择地图点位">
            <el-option-group v-for="g in batchGroups" :key="g.type" :label="g.type">
              <el-option
                v-for="p in g.items"
                :key="p.code"
                :label="`${p.code} · ${p.name || ''}（${p.zone || '未分区'}）`"
                :value="p.code"
              />
            </el-option-group>
          </el-select>
        </el-form-item>
        <el-form-item label="提示">
          <span class="sub">
            同排左右库位共用一个停靠点时用批量绑定；一次操作只能绑一个仓库内的库位，
            跨仓库请按仓库分批。变更逐条记入绑定日志。
          </span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="batchDialog.visible = false">取消</el-button>
        <el-button type="primary" @click="submitBatchBind">
          确认绑定 {{ batchDialog.allFiltered ? batchDialog.count : selection.length }} 条
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
/* 位数组：排号 / 位号位数并排输入 */
.dim-inline { display: inline-flex; align-items: center; gap: 6px; flex-wrap: wrap; }
.dim-inline :deep(.el-input-number) { width: 96px; }
/* 编码预览块 */
.dim-box {
  display: flex; flex-direction: column; gap: 4px; width: 100%;
  padding: 8px 10px; border-radius: 6px;
  background: #f7f8fa; font-size: 12px; line-height: 1.7; color: #1d2129;
}
.dim-row { display: flex; flex-wrap: wrap; align-items: baseline; gap: 8px; }
.dim-row b { font-weight: 600; }
</style>
