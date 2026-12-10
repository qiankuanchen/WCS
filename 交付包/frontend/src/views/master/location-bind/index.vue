<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { pointBindApi, locationApi } from '@/api/location'
import { shelfApi } from '@/api/shelf'
import { mapVersionApi } from '@/api/map'
import { warehouseApi } from '@/api/warehouse'
import type {
  LocationBindRow,
  Location,
  MapPointBrief,
  Shelf
} from '@/types/domain'
import type { Warehouse } from '@/types/warehouse'

const router = useRouter()

const loading = ref(false)
/** 绑定列表：一行 = 一个库位 + 一个作业点 + 一个作业面，左右各占一行 */
const rows = ref<LocationBindRow[]>([])
const total = ref(0)

const query = reactive({
  warehouseCode: '',
  keyword: '',
  side: '',
  locType: '',
  page: 1,
  size: 20
})

const warehouses = ref<Warehouse[]>([])
const shelves = ref<Shelf[]>([])
const points = ref<MapPointBrief[]>([])
/** 有生效地图的仓库：可绑定点位只来自生效地图 */
const mapWarehouses = ref<string[]>([])
const pointWarehouse = ref('')
const pointsHint = ref('')

const warehouseOptions = computed(() =>
  warehouses.value.map((w) => ({ code: w.code, label: `${w.code} · ${w.name}` }))
)

async function load() {
  loading.value = true
  try {
    const data = await pointBindApi.bindList({ ...query })
    rows.value = data.records
    total.value = data.total
  } catch {
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

const whLabel = (code?: string) => {
  if (!code) return '—'
  const w = warehouses.value.find((x) => x.code === code)
  return w ? `${w.code} · ${w.name}` : code
}

async function loadRefs() {
  try {
    const [whs, maps, shelfPage] = await Promise.all([
      warehouseApi.page({ page: 1, size: 50 }),
      mapVersionApi.list({ status: '生效' }),
      shelfApi.page({ page: 1, size: 200 })
    ])
    warehouses.value = whs.records
    mapWarehouses.value = maps.map((m) => m.warehouseCode)
    shelves.value = shelfPage.records
  } catch {
    warehouses.value = []
    mapWarehouses.value = []
    shelves.value = []
  }
  await loadPoints()
}

async function loadPoints(warehouseCode?: string) {
  const target = warehouseCode || query.warehouseCode
  if (target) {
    await fetchPoints(target)
    return
  }
  const first = mapWarehouses.value[0] || ''
  if (!first) {
    points.value = []
    pointWarehouse.value = ''
    pointsHint.value = '系统内还没有生效地图，暂无可用作业点'
    return
  }
  await fetchPoints(first)
}

async function fetchPoints(warehouseCode: string) {
  pointWarehouse.value = warehouseCode
  if (!mapWarehouses.value.includes(warehouseCode)) {
    points.value = []
    pointsHint.value = `${whLabel(warehouseCode)} 当前没有生效地图，暂无可用作业点`
    return
  }
  try {
    points.value = await pointBindApi.bindablePoints({ warehouseCode })
    pointsHint.value = points.value.length
      ? ''
      : `${whLabel(warehouseCode)} 生效地图内没有可绑定的作业点`
  } catch {
    points.value = []
    pointsHint.value = `${whLabel(warehouseCode)} 可绑定点位加载失败`
  }
}

function search() {
  query.page = 1
  load()
}

function reset() {
  Object.assign(query, { warehouseCode: '', keyword: '', side: '', locType: '', page: 1 })
  loadPoints()
  load()
}

function onWarehouseChange() {
  query.page = 1
  loadPoints()
  load()
}

const fmt = (t?: string) => (t ? t.replace('T', ' ').slice(0, 16) : '—')

/* ---------------- 勾选 / 批量删除 ---------------- */
const selection = ref<LocationBindRow[]>([])
const onSelectionChange = (list: LocationBindRow[]) => {
  selection.value = list
}
const deleting = ref(false)

async function batchDelete() {
  if (!selection.value.length) {
    ElMessage.warning('请先勾选要删除的绑定')
    return
  }
  const codes = selection.value.map((r) => r.locCode)
  try {
    await ElMessageBox.confirm(
      `确认删除这 ${codes.length} 条绑定？删除后这些库位不再参与调度取放，操作记入绑定日志。`,
      '批量删除绑定',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  deleting.value = true
  try {
    const n = await pointBindApi.batchUnbind(codes)
    ElMessage.success(`已删除 ${n} 条绑定`)
    selection.value = []
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    deleting.value = false
  }
}

/* ---------------- 手动配置：仅地堆库位（按点位 + 左右库位编码） ---------------- */
interface GenRow {
  col: number
  pointCode: string
  leftLocCode: string
  rightLocCode: string
}

const genDialog = reactive({
  visible: false,
  warehouseCode: '',
  rows: [] as GenRow[]
})
const generating = ref(false)
const genResult = ref<{
  created: number
  skipped: number
  updated: number
  totalLocCount: number
  warnings: string[]
  failures: { side?: string; col?: number; layer?: number; locCode?: string; reason: string }[]
} | null>(null)

/** 地堆库位候选（当前仓库） */
const pileLocations = ref<Location[]>([])

/** 行数即配对数量 */
const colCount = computed(() => genDialog.rows.length)

function newRow(col: number): GenRow {
  return { col, pointCode: '', leftLocCode: '', rightLocCode: '' }
}

function addRow() {
  genDialog.rows.push(newRow(genDialog.rows.length + 1))
}

function removeRow(idx: number) {
  genDialog.rows.splice(idx, 1)
  genDialog.rows.forEach((r, i) => (r.col = i + 1))
}

watch(
  () => genDialog.warehouseCode,
  async (wh) => {
    genDialog.rows = []
    if (wh) {
      await fetchPoints(wh)
      await loadPileLocations(wh)
    }
  }
)

async function loadPileLocations(warehouseCode: string) {
  try {
    const data = await locationApi.page({
      page: 1,
      size: 500,
      warehouseCode,
      locType: '地堆库位'
    })
    pileLocations.value = data.records
  } catch {
    pileLocations.value = []
  }
}

async function openManual() {
  genDialog.visible = true
  genResult.value = null
  genDialog.warehouseCode = query.warehouseCode || warehouses.value[0]?.code || ''
  genDialog.rows = []
  if (genDialog.warehouseCode) {
    await fetchPoints(genDialog.warehouseCode)
    await loadPileLocations(genDialog.warehouseCode)
  }
}

async function submitGenerate() {
  if (!genDialog.warehouseCode) {
    ElMessage.warning('请选择仓库')
    return
  }
  if (!genDialog.rows.length) {
    ElMessage.warning('请至少添加一行绑定')
    return
  }
  for (const r of genDialog.rows) {
    if (!r.pointCode) {
      ElMessage.warning(`第 ${r.col} 行未选择作业点`)
      return
    }
    if (!r.leftLocCode && !r.rightLocCode) {
      ElMessage.warning(`第 ${r.col} 行至少填写一侧库位编码`)
      return
    }
  }
  const pts = genDialog.rows.map((r) => r.pointCode)
  const dup = pts.filter((c, i, a) => a.indexOf(c) !== i)
  if (dup.length) {
    ElMessage.warning(`作业点 ${dup[0]} 被重复使用，一个点位只能对应一组库位`)
    return
  }

  generating.value = true
  try {
    const res = await pointBindApi.generateByAisle({
      locType: '地堆库位',
      warehouseCode: genDialog.warehouseCode,
      rows: genDialog.rows.map((r) => ({
        col: r.col,
        pointCode: r.pointCode,
        leftLocCode: r.leftLocCode || undefined,
        rightLocCode: r.rightLocCode || undefined
      }))
    })
    genResult.value = res
    if (res.created || res.updated) {
      ElMessage.success(
        `绑定完成：新增 ${res.created} 条，改绑 ${res.updated} 条，跳过 ${res.skipped} 条`
      )
    } else {
      ElMessage.info(`与现有绑定一致，未产生变化（跳过 ${res.skipped} 条）`)
    }
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    generating.value = false
  }
}

onMounted(async () => {
  await Promise.all([load(), loadRefs()])
})

/* ---------------- 模板导入：两张模板（多层货架 / 地堆库位） ---------------- */
interface ImportRow {
  rowNo: number
  col: number
  /** 作业点ID（地堆模板有值；货架模板由起点~终点推出来，这里留空） */
  pointCode: string
  /** 巷道编码（货架模板用，非必填） */
  aisleCode: string
  /** 起始点位ID（货架模板必填） */
  startPointCode: string
  /** 终点点位ID（货架模板必填） */
  endPointCode: string
  leftCode: string
  rightCode: string
  error: string
}

const importDialog = reactive({
  visible: false,
  /** 当前模板：货架库位 / 地堆库位 */
  mode: '货架库位' as '货架库位' | '地堆库位',
  text: '',
  fileName: ''
})
const importRows = ref<ImportRow[]>([])
const importing = ref(false)

const importValidRows = computed(() => importRows.value.filter((r) => !r.error))
const importInvalidRows = computed(() => importRows.value.filter((r) => !!r.error))

const isPileImport = computed(() => importDialog.mode === '地堆库位')

/** 粘贴区示例：两张模板列不同 */
const importPlaceholder = computed(() => {
  if (isPileImport.value) {
    return [
      '作业点ID,左侧库位编码,右侧库位编码',
      'PG0001,LOC-FLOOR-01-01,LOC-FLOOR-01-02',
      'PG0002,LOC-FLOOR-01-03,LOC-FLOOR-01-04',
      'PG0003,LOC-FLOOR-01-05,'
    ].join('\n')
  }
  return [
    '巷道编码,起始点位ID,终点点位ID,左侧货架编码,右侧货架编码',
    'A 巷,IYiIP9,f1BTHa,SH-A01,SH-A02',
    ',2suOoO,8pRA2p,SH-B01,SH-B02'
  ].join('\n')
})

/** 全量地堆库位：地堆模板预览时校验编码 */
const pileLocationsAll = ref<Location[]>([])

async function loadPileLocationsAll() {
  try {
    const data = await locationApi.page({ page: 1, size: 500, locType: '地堆库位' })
    pileLocationsAll.value = data.records
  } catch {
    pileLocationsAll.value = []
  }
}

/** 本地编码索引：预览阶段判定填的是不是对应类型的编码 */
const shelfCodeSet = computed(() => new Set(shelves.value.map((s) => s.code)))
const pileCodeSet = computed(() => new Set(pileLocationsAll.value.map((l) => l.code)))
/** 生效地图的点位编码集合：货架模板校验起点 / 终点是否存在（不依赖仓库选择） */
const mapPointCodeSet = ref<Set<string>>(new Set())

async function loadMapPointCodes() {
  try {
    const codes = await pointBindApi.allPointCodes()
    mapPointCodeSet.value = new Set(codes)
  } catch {
    mapPointCodeSet.value = new Set()
  }
}

/** 校验一行的左右编码：货架模板必须是货架，地堆模板必须是地堆库位 */
function checkCodes(leftCode: string, rightCode: string): string {
  const codes = [leftCode, rightCode].filter((c) => !!c)
  if (isPileImport.value) {
    const bad = codes.find((c) => !pileCodeSet.value.has(c))
    return bad ? `库位 ${bad} 不存在或不是地堆库位` : ''
  }
  const bad = codes.find((c) => !shelfCodeSet.value.has(c))
  return bad ? `编码 ${bad} 不是货架` : ''
}

/**
 * 解析粘贴文本：
 * 货架模板 5 列 = 巷道编码、起始点位ID、终点点位ID、左侧货架编码、右侧货架编码
 * 地堆模板 3 列 = 作业点ID、左侧库位编码、右侧库位编码（列号按行序自动生成）
 */
function parseImportText(text: string): ImportRow[] {
  const out: ImportRow[] = []
  const lines = text.split(/\r?\n/).filter((l) => l.trim())
  lines.forEach((line, i) => {
    const cells = line.split(/[,\t;]/).map((c) => c.trim().replace(/^"|"$/g, ''))
    // 跳过表头
    if (i === 0 && /巷道|点位|作业点|货架|库位|左侧|右侧/i.test(cells[0] || '')) return

    const rowNo = i + 2
    if (isPileImport.value) {
      const pointCode = cells[0] || ''
      const leftCode = cells[1] || ''
      const rightCode = cells[2] || ''
      if (!pointCode && !leftCode && !rightCode) return
      let error = ''
      const seq = out.length + 1
      if (!pointCode) error = '缺少作业点ID'
      else if (!leftCode && !rightCode) error = '左侧与右侧至少填一侧'
      else error = checkCodes(leftCode, rightCode)
      out.push({
        rowNo,
        col: seq,
        pointCode,
        aisleCode: '',
        startPointCode: '',
        endPointCode: '',
        leftCode,
        rightCode,
        error
      })
    } else {
      const aisleCode = cells[0] || ''
      const startPointCode = cells[1] || ''
      const endPointCode = cells[2] || ''
      const leftCode = cells[3] || ''
      const rightCode = cells[4] || ''
      if (!aisleCode && !startPointCode && !endPointCode && !leftCode && !rightCode) return
      let error = ''
      if (!startPointCode) error = '缺少起始点位ID'
      else if (!endPointCode) error = '缺少终点点位ID'
      else if (startPointCode === endPointCode) error = '起始点位与终点点位不能相同'
      else if (!mapPointCodeSet.value.has(startPointCode)) error = `起始点位 ${startPointCode} 不在生效地图中`
      else if (!mapPointCodeSet.value.has(endPointCode)) error = `终点点位 ${endPointCode} 不在生效地图中`
      else if (!leftCode && !rightCode) error = '左侧与右侧至少填一侧'
      else error = checkCodes(leftCode, rightCode)
      out.push({
        rowNo,
        col: out.length + 1,
        pointCode: startPointCode,
        aisleCode,
        startPointCode,
        endPointCode,
        leftCode,
        rightCode,
        error
      })
    }
  })
  return out
}

function refreshImportPreview() {
  importRows.value = parseImportText(importDialog.text)
}

/** 切换模板：清空已输入的文本与预览，避免两种格式串味 */
function onImportModeChange() {
  importDialog.text = ''
  importDialog.fileName = ''
  importRows.value = []
}

function onImportFileChange(file: { raw?: File }) {
  const f = file.raw
  if (!f) return
  if (!/\.(csv|txt)$/i.test(f.name)) {
    ElMessage.warning('请上传 CSV / TXT（Excel 可直接选中区域复制后粘贴到文本框）')
    return
  }
  importDialog.fileName = f.name
  const reader = new FileReader()
  reader.onload = () => {
    importDialog.text = String(reader.result || '')
    refreshImportPreview()
  }
  reader.readAsText(f, 'UTF-8')
}

async function openImport() {
  importDialog.visible = true
  importDialog.mode = '货架库位'
  importDialog.text = ''
  importDialog.fileName = ''
  importRows.value = []
  // 两种模板都要参照数据做预览校验
  await Promise.all([loadRefs(), loadPileLocationsAll(), loadMapPointCodes()])
}

function downloadImportTemplate() {
  const sample = isPileImport.value
    ? [
        '作业点ID,左侧库位编码,右侧库位编码',
        'PG0001,LOC-FLOOR-01-01,LOC-FLOOR-01-02',
        'PG0002,LOC-FLOOR-01-03,LOC-FLOOR-01-04',
        'PG0003,LOC-FLOOR-01-05,'
      ].join('\n')
    : [
        '巷道编码,起始点位ID,终点点位ID,左侧货架编码,右侧货架编码',
        'A 巷,IYiIP9,f1BTHa,SH-A01,SH-A02',
        ',2suOoO,8pRA2p,SH-B01,SH-B02'
      ].join('\n')
  const blob = new Blob(['\uFEFF' + sample + '\n'], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = isPileImport.value ? '作业点绑定模板-地堆库位.csv' : '作业点绑定模板-多层货架.csv'
  a.click()
  URL.revokeObjectURL(url)
}

async function submitImport() {
  refreshImportPreview()
  const valid = importValidRows.value
  if (!valid.length) {
    ElMessage.warning('没有可导入的有效行')
    return
  }
  importing.value = true
  try {
    const pile = isPileImport.value
    const res = await pointBindApi.importBinds({
      locType: importDialog.mode,
      rows: valid.map((r) => ({
        col: pile ? r.col : undefined,
        pointCode: pile ? r.pointCode : undefined,
        aisleCode: pile ? undefined : r.aisleCode || undefined,
        startPointCode: pile ? undefined : r.startPointCode,
        endPointCode: pile ? undefined : r.endPointCode,
        leftShelfCode: pile ? undefined : r.leftCode || undefined,
        rightShelfCode: pile ? undefined : r.rightCode || undefined,
        leftLocCode: pile ? r.leftCode || undefined : undefined,
        rightLocCode: pile ? r.rightCode || undefined : undefined
      }))
    })
    if (res.created || res.updated) {
      ElMessage.success(
        `导入完成：新增 ${res.created} 条，改绑 ${res.updated} 条，跳过 ${res.skipped} 条`
      )
    } else {
      ElMessage.info(`数据与现有绑定一致，未产生变化（跳过 ${res.skipped} 条）`)
    }
    importDialog.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    importing.value = false
  }
}
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>
        作业点绑定
        <PageTip :width="620">
          <b>作用：</b>维护库位与作业点（取放点）的绑定关系，作业点全部取自当前生效地图。<br />
          <b>模板导入（多层货架）：</b>一行 = 一条巷道的一对左右货架。填巷道编码（选填）+ 起始点位ID + 终点点位ID，
          系统按地图线边从起点走到终点，路径上的点位数必须等于货架列数。<br />
          <b>为什么不用填列号：</b>列与点位的对应由地图路径自动推出来，避免人工逐列配置出错；两点之间没有连线即报「走不通」。<br />
          <b>模板导入只管多层货架：</b>左右两侧填货架编码 + 列号，该列左右全部层都绑到这个点位；地堆库位请用「手动配置地堆」。<br />
          <b>为什么分左右：</b>取放货时要让机器人知道站在货架哪一面作业，所以每个点位都要指明左右两侧各对应哪一个货架或库位。<br />
          <b>多层货架：</b>填货架编码 + 列号，该列左右两侧全部层都绑到这个点位。<br />
          <b>地堆库位：</b>填左右库位编码，一个点位绑一对；也可用「手动配置地堆」逐条维护。<br />
          <b>支持单侧：</b>靠墙货架或单边地堆只有一侧有库位时，另一侧留空即可。<br />
          <b>校验：</b>点位数量 = 列数；同一点位不能重复；点位 + 侧 + 列 不可重复；一个库位只能绑一个点位。
        </PageTip>
      </h1>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="search">
        <el-select
          v-model="query.warehouseCode"
          placeholder="仓库：全部"
          clearable
          style="width: 190px"
          @change="onWarehouseChange"
        >
          <el-option v-for="w in warehouseOptions" :key="w.code" :label="w.label" :value="w.code" />
        </el-select>
        <el-select v-model="query.side" placeholder="作业面：全部" clearable style="width: 130px" @change="search">
          <el-option label="左侧" value="左" />
          <el-option label="右侧" value="右" />
        </el-select>
        <el-select v-model="query.locType" placeholder="库位类型：全部" clearable style="width: 140px" @change="search">
          <el-option label="货架库位" value="货架库位" />
          <el-option label="地堆库位" value="地堆库位" />
        </el-select>
        <el-input
          v-model="query.keyword"
          placeholder="库位编码 / 作业点 ID / 名称"
          clearable
          style="width: 220px"
          @clear="search"
        />
        <el-button @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>

        <div class="action-bar">
          <el-button v-perm="'BTN:P28:IMPORT'" type="primary" @click="openImport">模板导入</el-button>
          <el-button v-perm="'BTN:P28:EDIT'" @click="openManual">手动配置地堆</el-button>
          <el-button
            v-perm="'BTN:P28:DELETE'"
            type="danger"
            plain
            :disabled="!selection.length"
            :loading="deleting"
            @click="batchDelete"
          >
            批量删除{{ selection.length ? `（${selection.length}）` : '' }}
          </el-button>
          <el-button link type="primary" @click="router.push('/master/bind-log')">绑定日志</el-button>
        </div>
      </div>

      <el-table v-loading="loading" :data="rows" border @selection-change="onSelectionChange">
        <el-table-column type="selection" width="44" />
        <el-table-column label="库位编码" width="170" fixed>
          <template #default="{ row }">
            <span class="mono">{{ row.locCode }}</span>
          </template>
        </el-table-column>
        <el-table-column label="作业点 ID" width="150">
          <template #default="{ row }">
            <span class="mono">{{ row.pointCode }}</span>
          </template>
        </el-table-column>
        <el-table-column label="作业面" width="90" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.workSide" size="small" :type="row.workSide === '左' ? 'primary' : 'warning'">
              {{ row.workSide }}侧
            </el-tag>
            <span v-else class="sub">—</span>
          </template>
        </el-table-column>
        <el-table-column prop="locType" label="库位类型" width="105" />
        <el-table-column label="货架" width="110">
          <template #default="{ row }">
            <span v-if="row.shelfCode" class="mono">{{ row.shelfCode }}</span>
            <span v-else class="sub">—</span>
          </template>
        </el-table-column>
        <el-table-column label="绑定时间" width="160">
          <template #default="{ row }">{{ fmt(row.pointBindAt) }}</template>
        </el-table-column>
        <el-table-column label="操作人" width="110">
          <template #default="{ row }">{{ row.pointBindBy || '—' }}</template>
        </el-table-column>
        <template #empty>
          <div class="pan-empty">没有符合条件的绑定记录</div>
        </template>
      </el-table>

      <div class="pager">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.size"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          small
          @current-change="load"
          @size-change="search"
        />
      </div>
    </div>

    <!-- 手动配置：仅地堆库位（仓库取当前仓库，无需选择） -->
    <el-dialog v-model="genDialog.visible" title="手动配置地堆库位绑定" width="820px" destroy-on-close>
      <div class="gen-hd">
        <span class="sub">
          一行 = 一个作业点 + 左右两个地堆库位编码，一个点位绑一对。
          货架库位请用「模板导入」，本页只处理地堆库位。
        </span>
      </div>

      <div class="gen-tools">
        <el-button v-perm="'BTN:P28:EDIT'" size="small" @click="addRow">+ 添加一行</el-button>
        <span class="sub ml">共 {{ colCount }} 行</span>
      </div>

      <el-table :data="genDialog.rows" border size="small" max-height="320" style="width: 100%">
        <el-table-column label="行" width="56" align="center">
          <template #default="{ row }">
            <span class="mono">{{ row.col }}</span>
          </template>
        </el-table-column>

        <el-table-column label="作业点" width="200">
          <template #default="{ row }">
            <el-select
              v-model="row.pointCode"
              filterable
              clearable
              size="small"
              placeholder="选择点位"
              :no-data-text="pointsHint || '没有可选作业点'"
            >
              <el-option
                v-for="p in points"
                :key="p.code"
                :label="`${p.code} · ${p.name || '未命名'}`"
                :value="p.code"
              />
            </el-select>
          </template>
        </el-table-column>

        <el-table-column label="左侧库位编码" min-width="150">
          <template #default="{ row }">
            <el-select v-model="row.leftLocCode" filterable clearable size="small" placeholder="选择左侧库位">
              <el-option v-for="l in pileLocations" :key="l.code" :label="l.code" :value="l.code" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="右侧库位编码" min-width="150">
          <template #default="{ row }">
            <el-select v-model="row.rightLocCode" filterable clearable size="small" placeholder="选择右侧库位">
              <el-option v-for="l in pileLocations" :key="l.code" :label="l.code" :value="l.code" />
            </el-select>
          </template>
        </el-table-column>

        <el-table-column label="" width="70" align="center">
          <template #default="{ $index }">
            <el-button link type="danger" size="small" @click="removeRow($index)">删除</el-button>
          </template>
        </el-table-column>

        <template #empty>
          <div class="pan-empty">点击「+ 添加一行」开始配置</div>
        </template>
      </el-table>

      <div v-if="genResult" class="gen-result">
        <div class="gr-hd">
          绑定结果：新增 <b class="ok">{{ genResult.created }}</b> 条 ·
          改绑 <b class="warn">{{ genResult.updated }}</b> 条 ·
          跳过 <b>{{ genResult.skipped }}</b> 条 ·
          共覆盖 <b>{{ genResult.totalLocCount }}</b> 个库位
        </div>
        <ul v-if="genResult.failures.length" class="gr-list">
          <li v-for="(f, i) in genResult.failures" :key="i">
            {{ f.side ? f.side + '侧' : '' }}{{ f.col ? ' 第' + f.col + '行' : '' }}：{{ f.reason }}
          </li>
        </ul>
      </div>

      <template #footer>
        <el-button @click="genDialog.visible = false">关闭</el-button>
        <el-button v-perm="'BTN:P28:EDIT'" type="primary" :loading="generating" @click="submitGenerate">确认绑定</el-button>
      </template>
    </el-dialog>

    <!-- 模板导入：两张模板分开（多层货架 / 地堆库位） -->
    <el-dialog v-model="importDialog.visible" title="模板导入作业点绑定" width="900px" destroy-on-close>
      <el-tabs v-model="importDialog.mode" class="imp-tabs" @tab-change="onImportModeChange">
        <el-tab-pane label="多层货架" name="货架库位" />
        <el-tab-pane label="地堆库位" name="地堆库位" />
      </el-tabs>

      <el-alert
        type="info"
        :closable="false"
        show-icon
        style="margin-bottom: 10px"
        :title="
          isPileImport
            ? '地堆模板字段：作业点ID、左侧库位编码、右侧库位编码'
            : '货架模板字段：巷道编码（选填）、起始点位ID、终点点位ID、左侧货架编码、右侧货架编码'
        "
        :description="
          isPileImport
            ? '一行 = 一个作业点 + 一对地堆库位，列号按行序自动生成。左右可只填一侧；不用选仓库，由库位归属推导。'
            : '一行 = 一条巷道的一对左右货架。系统按地图线边从起点走到终点，路径上的点位数必须等于货架列数，逐个对应第 1~N 列；两点没有连线即视为走不通，不生成绑定。'
        "
      />

      <div class="imp-tools">
        <el-upload :auto-upload="false" :show-file-list="false" accept=".csv,.txt" :on-change="onImportFileChange">
          <el-button>选择 CSV 文件</el-button>
        </el-upload>
        <el-button link type="primary" @click="downloadImportTemplate">下载本模板</el-button>
        <span class="sub">
          也可直接从 Excel 选中{{ isPileImport ? '三' : '四' }}列复制，粘贴到下方文本框
        </span>
      </div>

      <el-input
        v-model="importDialog.text"
        type="textarea"
        :rows="8"
        :placeholder="importPlaceholder"
        @input="refreshImportPreview"
      />

      <div class="imp-sum">
        解析 <b>{{ importRows.length }}</b> 行 · 可导入 <b class="ok">{{ importValidRows.length }}</b> 行 ·
        有问题 <b class="bad">{{ importInvalidRows.length }}</b> 行
        <span v-if="importDialog.fileName" class="sub">（文件：{{ importDialog.fileName }}）</span>
      </div>

      <el-table
        v-if="importRows.length"
        :data="importRows.slice(0, 100)"
        border
        size="small"
        max-height="240"
        style="width: 100%"
      >
        <el-table-column prop="rowNo" label="行号" width="60" align="center" />
        <!-- 货架模板：巷道 + 起点/终点点位；地堆模板：作业点ID -->
        <template v-if="!isPileImport">
          <el-table-column label="巷道编码" width="110">
            <template #default="{ row }">
              <span v-if="row.aisleCode">{{ row.aisleCode }}</span>
              <span v-else class="sub">—</span>
            </template>
          </el-table-column>
          <el-table-column label="起始点位ID" width="120">
            <template #default="{ row }">
              <span class="mono">{{ row.startPointCode || '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="终点点位ID" width="120">
            <template #default="{ row }">
              <span class="mono">{{ row.endPointCode || '—' }}</span>
            </template>
          </el-table-column>
        </template>
        <el-table-column v-else label="作业点ID" width="110">
          <template #default="{ row }">
            <span class="mono">{{ row.pointCode || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column :label="isPileImport ? '左侧库位编码' : '左侧货架编码'" width="160">
          <template #default="{ row }">
            <span class="mono">{{ row.leftCode || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column :label="isPileImport ? '右侧库位编码' : '右侧货架编码'" width="160">
          <template #default="{ row }">
            <span class="mono">{{ row.rightCode || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="校验" min-width="200">
          <template #default="{ row }">
            <el-tag v-if="row.error" size="small" type="danger">{{ row.error }}</el-tag>
            <el-tag v-else size="small" type="success">可导入</el-tag>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="importRows.length > 100" class="sub" style="margin-top: 4px">
        预览仅显示前 100 行，提交时按全部 {{ importRows.length }} 行处理
      </div>

      <template #footer>
        <el-button @click="importDialog.visible = false">关闭</el-button>
        <el-button
          v-perm="'BTN:P28:IMPORT'"
          type="primary"
          :loading="importing"
          :disabled="!importValidRows.length"
          @click="submitImport"
        >
          确认导入 {{ importValidRows.length }} 行
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.gen-form { margin-top: 4px; }
.gen-hd {
  margin: 4px 0 10px;
  padding: 8px 10px;
  border-radius: 4px;
  background: #f7f8fa;
  font-size: 12px;
  line-height: 1.7;
}
.gen-tools {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 8px;
}
.ml { margin-left: 6px; }
/* 导入模板切换：两个 tab 明确区分货架 / 地堆 */
.imp-tabs { margin-bottom: 6px; }
.imp-tabs :deep(.el-tabs__header) { margin-bottom: 10px; }
.gen-result {
  margin-top: 10px;
  padding: 8px 10px;
  border: 1px solid var(--wcs-border);
  border-radius: 4px;
  background: #fafbfd;
  font-size: 12px;
}
.gr-hd b.ok { color: #00b42a; }
.gr-hd b.warn { color: #ff7d00; }
.gr-list {
  margin: 6px 0 0;
  padding-left: 18px;
  max-height: 120px;
  overflow-y: auto;
  color: #cb2634;
  line-height: 1.8;
}
</style>
