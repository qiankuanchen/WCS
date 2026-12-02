<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { locationApi, pointBindApi } from '@/api/location'
import { mapVersionApi } from '@/api/map'
import { zoneApi } from '@/api/zone'
import { warehouseApi } from '@/api/warehouse'
import type { Location, MapPointBrief, Zone } from '@/types/domain'
import type { Warehouse } from '@/types/warehouse'

const router = useRouter()

const loading = ref(false)
const rows = ref<Location[]>([])
const total = ref(0)
const selection = ref<Location[]>([])

const query = reactive({
  warehouseCode: '',
  keyword: '',
  bindStatus: '',
  zoneCode: '',
  page: 1,
  size: 20
})

const zones = ref<Zone[]>([])
const warehouses = ref<Warehouse[]>([])
const points = ref<MapPointBrief[]>([])
/** 有生效地图的仓库：可绑定点位只来自生效地图，没有生效地图的仓库没有点位可选 */
const mapWarehouses = ref<string[]>([])
/** 当前 points 对应的仓库 */
const pointWarehouse = ref('')
/** 点位为空的说明（无生效地图 / 地图内无可绑定点位） */
const pointsHint = ref('')

const warehouseOptions = computed(() =>
  warehouses.value.map((w) => ({ code: w.code, label: `${w.code} · ${w.name}` }))
)
const zoneOptions = computed(() =>
  query.warehouseCode ? zones.value.filter((z) => z.warehouseCode === query.warehouseCode) : zones.value
)
/** 库区编码 → 所属仓库，绑定弹窗按库位所属仓库取点位 */
const zoneWarehouse = computed(() => {
  const m = new Map<string, string>()
  zones.value.forEach((z) => m.set(z.code, z.warehouseCode))
  return m
})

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

const whLabel = (code: string) => {
  const w = warehouses.value.find((x) => x.code === code)
  return w ? `${w.code} · ${w.name}` : code
}

async function loadRefs() {
  try {
    const [zs, whs, maps] = await Promise.all([
      zoneApi.options(),
      warehouseApi.page({ page: 1, size: 50 }),
      mapVersionApi.list({ status: '生效' })
    ])
    zones.value = zs
    warehouses.value = whs.records
    mapWarehouses.value = maps.map((m) => m.warehouseCode)
  } catch {
    zones.value = []
    warehouses.value = []
    mapWarehouses.value = []
  }
  await loadPoints()
}

/** 按仓库取可绑定点位；不传仓库时用第一个有生效地图的仓库 */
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

/** 按点位类型分组，弹窗下拉同原型分组展示 */
function groupByType(list: MapPointBrief[]) {
  const map = new Map<string, MapPointBrief[]>()
  list.forEach((p) => {
    const k = p.type || '其他'
    if (!map.has(k)) map.set(k, [])
    map.get(k)!.push(p)
  })
  return [...map.entries()].map(([type, items]) => ({ type, items }))
}

function search() {
  query.page = 1
  load()
}

function reset() {
  Object.assign(query, { warehouseCode: '', keyword: '', bindStatus: '', zoneCode: '', page: 1 })
  loadPoints()
  load()
}

function onWarehouseChange() {
  query.zoneCode = ''
  query.page = 1
  loadPoints()
  load()
}

const fmt = (t?: string) => (t ? t.replace('T', ' ').slice(0, 16) : '—')

const bound = (l: Location) => !!l.pointCode
const invalid = (l: Location) => !!l.bindInvalid

/* ---------------- 行内绑定 ---------------- */
const bindDialog = reactive({
  visible: false,
  loc: null as Location | null,
  pointCode: ''
})
const bindGroups = computed(() => groupByType(points.value))

async function openBind(loc: Location) {
  bindDialog.loc = loc
  bindDialog.pointCode = loc.pointCode || ''
  bindDialog.visible = true
  const wh = zoneWarehouse.value.get(loc.zoneCode) || ''
  if (!wh) {
    points.value = []
    pointsHint.value = '该库位未关联库区，无法确定所属仓库'
    return
  }
  if (wh !== pointWarehouse.value) {
    await fetchPoints(wh)
  }
}

async function submitBind() {
  if (!bindDialog.loc) return
  if (!bindDialog.pointCode) {
    ElMessage.warning('请选择要绑定的作业点')
    return
  }
  try {
    await pointBindApi.bindOne(bindDialog.loc.code, bindDialog.pointCode)
    ElMessage.success(`库位 ${bindDialog.loc.code} 已绑定 ${bindDialog.pointCode}`)
    bindDialog.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  }
}

/* ---------------- 解绑 ---------------- */
async function unbind(loc: Location) {
  try {
    await ElMessageBox.confirm(
      `解绑库位 ${loc.code} 与作业点 ${loc.pointCode} 的关系？解绑后该库位不再参与调度取放。`,
      '解绑确认',
      { type: 'warning', confirmButtonText: '解绑', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await pointBindApi.unbindOne(loc.code)
    ElMessage.success('已解绑')
    await load()
  } catch {
    /* 提示已弹出 */
  }
}

/* ---------------- 批量绑定 ---------------- */
const batchDialog = reactive({ visible: false, pointCode: '' })
const batchGroups = computed(() => groupByType(points.value))

async function openBatch() {
  if (!selection.value.length) {
    ElMessage.warning('请先勾选要绑定的库位')
    return
  }
  batchDialog.pointCode = ''
  batchDialog.visible = true
  const wh = query.warehouseCode || mapWarehouses.value[0] || ''
  if (wh && wh !== pointWarehouse.value) {
    await fetchPoints(wh)
  }
}

async function submitBatch() {
  if (!batchDialog.pointCode) {
    ElMessage.warning('请选择作业点')
    return
  }
  try {
    const res = await pointBindApi.batchBind({
      locCodes: selection.value.map((l) => l.code),
      pointCode: batchDialog.pointCode
    })
    if (res.failed?.length) {
      ElMessage.warning(`成功 ${res.successCount} 条，失败 ${res.failed.length} 条`)
    } else {
      ElMessage.success(`已批量绑定 ${res.successCount} 条`)
    }
    batchDialog.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  }
}

function onSelectionChange(list: Location[]) {
  selection.value = list
}

/* ---------------- 表格导入绑定 ---------------- */
interface ImportRow {
  rowNo: number
  locCode: string
  pointCode: string
  /** 本地预校验结果，空串表示可提交 */
  error: string
}

const importDialog = reactive({ visible: false, text: '', fileName: '' })
const importRows = ref<ImportRow[]>([])
const importing = ref(false)
const importResult = ref<{ total: number; successCount: number; failCount: number; failures: { rowNo: number; reason: string }[] } | null>(null)

/** 本地可判定的校验：两个字段都必填、格式、库位是否在当前台账 */
const locCodeSet = computed(() => new Set(rows.value.map((l) => l.code)))

function parseText(text: string): ImportRow[] {
  const out: ImportRow[] = []
  const lines = text.split(/\r?\n/).filter((l) => l.trim())
  lines.forEach((line, i) => {
    // 支持逗号 / 制表符 / 分号分隔（Excel 复制粘贴为制表符）
    const cells = line.split(/[,\t;]/).map((c) => c.trim().replace(/^"|"$/g, ''))
    if (i === 0 && /库位|位置编码|loc/i.test(cells[0] || '') && /点位|point|id/i.test(cells[1] || '')) {
      return // 跳过表头
    }
    if (!cells.length || (!cells[0] && !cells[1])) return
    const locCode = cells[0] || ''
    const pointCode = cells[1] || ''
    let error = ''
    if (!locCode && !pointCode) error = '整行空'
    else if (!locCode) error = '缺少库位编码'
    else if (!pointCode) error = '缺少点位ID'
    out.push({ rowNo: i + 1, locCode, pointCode, error })
  })
  return out
}

function refreshPreview() {
  importRows.value = parseText(importDialog.text)
  importResult.value = null
}

const importValid = computed(() => importRows.value.filter((r) => !r.error).length)
const importInvalid = computed(() => importRows.value.filter((r) => r.error).length)

function onFileChange(file: { raw?: File }) {
  const f = file.raw
  if (!f) return
  if (!/\.(csv|txt)$/i.test(f.name)) {
    ElMessage.warning('请上传 CSV / TXT（Excel 可直接选中区域复制后粘贴到下方文本框）')
    return
  }
  importDialog.fileName = f.name
  const reader = new FileReader()
  reader.onload = () => {
    importDialog.text = String(reader.result || '')
    refreshPreview()
  }
  reader.readAsText(f, 'UTF-8')
}

function openImport() {
  importDialog.visible = true
  importDialog.text = ''
  importDialog.fileName = ''
  importRows.value = []
  importResult.value = null
}

async function submitImport() {
  refreshPreview()
  const valid = importRows.value.filter((r) => !r.error)
  if (!valid.length) {
    ElMessage.warning('没有可导入的有效行（需要库位编码 + 点位ID）')
    return
  }
  importing.value = true
  try {
    const res = await pointBindApi.importBind({
      rows: valid.map((r) => ({ locCode: r.locCode, pointCode: r.pointCode, rowNo: r.rowNo }))
    })
    importResult.value = res
    if (res.failCount) {
      ElMessage.warning(`导入完成：成功 ${res.successCount} 条，失败 ${res.failCount} 条`)
    } else {
      ElMessage.success(`导入完成：成功绑定 ${res.successCount} 条`)
    }
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    importing.value = false
  }
}

const downloadTemplate = () => {
  const csv = '库位编码,点位ID\nLOC-A01-01-01,PG0001\nLOC-A01-01-02,PG0001\n'
  const blob = new Blob(['\uFEFF' + csv], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = '作业点绑定导入模板.csv'
  a.click()
  URL.revokeObjectURL(url)
}

/** 批量解绑：只处理勾选中已绑定的库位，未绑定的自动跳过 */
async function batchUnbind() {
  if (!selection.value.length) {
    ElMessage.warning('请先勾选要解绑的库位')
    return
  }
  const bound = selection.value.filter((l) => l.pointCode)
  if (!bound.length) {
    ElMessage.warning('勾选的库位都没有绑定作业点')
    return
  }
  try {
    await ElMessageBox.confirm(
      `确认解除这 ${bound.length} 个库位与作业点的绑定？解绑后不再参与调度取放，操作记入绑定日志。`,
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

onMounted(async () => {
  await Promise.all([load(), loadRefs()])
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>作业点绑定
        <PageTip :width="560">
          <b>作用：</b>维护库位与作业点（取放点）的绑定关系，作业点全部取自当前生效地图，支持单个绑定、批量绑定与表格导入。<br />
          <b>作业点来源：</b>枚举来自「当前仓库的生效地图」，按点位类型分组，支持编码 / 名称模糊搜索；
          没有生效地图的仓库暂无可用作业点。<br />
          <b>批量绑定：</b>勾选多个库位 + 选一个作业点，一次性更新；批量解绑 = 勾选多个已绑定库位后一键解除。
          一次批量操作只能在同一仓库内进行，跨仓库请分批操作。<br />
          <b>关系口径：</b>一个作业点可被多个库位共用；一个库位只保留一个作业点，重新绑定即覆盖；解绑后回到未绑定，不参与派单。<br />
          <b>列：</b>库位编码、库位类型、仓库、库区、作业点 ID、绑定状态、绑定时间。<br />
          <b>校验：</b>点位冲突只提示不阻断；每次变更记入绑定日志。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="search">
        <el-select v-model="query.bindStatus" placeholder="绑定状态：全部" clearable style="width: 150px" @change="search">
          <el-option label="已绑定" value="已绑定" />
          <el-option label="未绑定" value="未绑定" />
        </el-select>
        <el-select v-model="query.zoneCode" placeholder="所属库区：全部" clearable filterable style="width: 170px" @change="search">
          <el-option v-for="z in zoneOptions" :key="z.code" :label="`${z.code} ${z.name || ''}`" :value="z.code" />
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
        <el-button type="primary" plain :disabled="!selection.length" @click="openBatch">
        批量绑定{{ selection.length ? `（${selection.length}）` : '' }}
        </el-button>
        <el-button :disabled="!selection.length" @click="batchUnbind">
        批量解绑{{ selection.length ? `（${selection.length}）` : '' }}
        </el-button>
        <el-button @click="openImport">表格导入</el-button>
        <el-button link type="primary" @click="router.push('/master/bind-log')">绑定日志</el-button>
        </div>
      </div>

      <el-table v-loading="loading" :data="rows" border @selection-change="onSelectionChange">
        <el-table-column type="selection" width="44" />
        <el-table-column label="库位编码" width="170" fixed>
          <template #default="{ row }">
            <span class="mono">{{ row.code }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="locType" label="库位类型" width="110" />
        <el-table-column prop="warehouseCode" label="仓库" width="90" />
        <el-table-column prop="zoneCode" label="库区" width="120" />
        <el-table-column label="作业点 ID" width="150">
          <template #default="{ row }">
            <span v-if="row.pointCode" class="mono">{{ row.pointCode }}</span>
            <span v-else class="sub">—</span>
          </template>
        </el-table-column>
        <el-table-column label="绑定状态" width="110">
          <template #default="{ row }">
            <el-tag v-if="invalid(row)" size="small" type="danger">绑定失效</el-tag>
            <el-tag v-else-if="bound(row)" size="small" type="success">已绑定</el-tag>
            <el-tag v-else size="small" type="info">未绑定</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="绑定时间" width="160">
          <template #default="{ row }">{{ fmt(row.pointBindAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <el-button v-if="!bound(row) || invalid(row)" link type="primary" @click="openBind(row)">
              绑定
            </el-button>
            <template v-else>
              <el-button link type="primary" @click="openBind(row)">绑定</el-button>
              <span class="sep">｜</span>
              <el-button link type="danger" @click="unbind(row)">解绑</el-button>
            </template>
          </template>
        </el-table-column>
        <template #empty>
          <div class="pan-empty">没有符合条件的库位</div>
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

    <!-- 行内绑定 -->
    <el-dialog v-model="bindDialog.visible" title="绑定点位" width="520px">
      <div v-if="bindDialog.loc" class="bd-hd">
        库位 <b class="mono">{{ bindDialog.loc.code }}</b>
        <span class="sub"> · {{ bindDialog.loc.locType }} · {{ bindDialog.loc.zoneCode }}</span>
      </div>
      <el-form label-width="72px" class="bd-form">
        <el-form-item label="作业点" required>
          <el-select
            v-model="bindDialog.pointCode"
            filterable
            clearable
            placeholder="请选择作业点（可输入编码 / 名称搜索）"
            style="width: 100%"
            :no-data-text="pointsHint || '没有可选作业点'"
          >
            <el-option-group v-for="g in bindGroups" :key="g.type" :label="g.type">
              <el-option
                v-for="p in g.items"
                :key="p.code"
                :value="p.code"
                :label="`${p.code} · ${p.name || '未命名点位'}`"
              >
                <span class="mono">{{ p.code }}</span>
                <span class="opname">{{ p.name || '未命名点位' }}</span>
                <span class="sub opzone">{{ p.zone || '' }}</span>
              </el-option>
            </el-option-group>
          </el-select>
        </el-form-item>
      </el-form>
      <p class="bd-tip">
        <template v-if="pointsHint">{{ pointsHint }}</template>
        <template v-else>点位来自 {{ whLabel(pointWarehouse) }} 的生效地图；绑定关系变更记入作业日志。</template>
      </p>
      <template #footer>
        <el-button @click="bindDialog.visible = false">取消</el-button>
        <el-button type="primary" @click="submitBind">确认绑定</el-button>
      </template>
    </el-dialog>

    <!-- 批量绑定 -->
    <el-dialog v-model="batchDialog.visible" title="批量绑定" width="520px">
      <div class="bd-hd">
        已选 <b>{{ selection.length }}</b> 个库位，批量绑定到同一个作业点
        <span class="sub">（点位已被占用或库位不可绑时该条会失败）</span>
      </div>
      <el-form label-width="72px" class="bd-form">
        <el-form-item label="作业点" required>
          <el-select
            v-model="batchDialog.pointCode"
            filterable
            clearable
            placeholder="请选择作业点（可输入编码 / 名称搜索）"
            style="width: 100%"
            :no-data-text="pointsHint || '没有可选作业点'"
          >
            <el-option-group v-for="g in batchGroups" :key="g.type" :label="g.type">
              <el-option
                v-for="p in g.items"
                :key="p.code"
                :value="p.code"
                :label="`${p.code} · ${p.name || '未命名点位'}`"
              >
                <span class="mono">{{ p.code }}</span>
                <span class="opname">{{ p.name || '未命名点位' }}</span>
                <span class="sub opzone">{{ p.zone || '' }}</span>
              </el-option>
            </el-option-group>
          </el-select>
        </el-form-item>
      </el-form>
      <p class="bd-tip">
        <template v-if="pointsHint">{{ pointsHint }}</template>
        <template v-else>同排左右库位共用一个停靠点时用批量绑定；变更将记入操作日志。</template>
      </p>
      <template #footer>
        <el-button @click="batchDialog.visible = false">取消</el-button>
        <el-button type="primary" @click="submitBatch">确认绑定 {{ selection.length }} 条</el-button>
      </template>
    </el-dialog>

    <!-- 表格导入绑定：库位编码 + 点位ID -->
    <el-dialog v-model="importDialog.visible" title="表格导入绑定" width="760px" destroy-on-close>
      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="每行两个字段：库位编码、点位ID；不做点位唯一性校验（一个点位可被多个库位共用）"
        description="导入时逐行校验：库位编码必须存在于库位台账，点位ID必须存在于该库位所属仓库的生效地图且类型可绑。失败行会回显原因，其余行正常绑定。"
      />
      <div class="imp-tools">
        <el-upload :auto-upload="false" :show-file-list="false" accept=".csv,.txt" :on-change="onFileChange">
          <el-button>选择 CSV 文件</el-button>
        </el-upload>
        <el-button link type="primary" @click="downloadTemplate">下载模板</el-button>
        <span class="sub">也可直接从 Excel 选中两列复制，粘贴到下方文本框</span>
      </div>
      <el-input
        v-model="importDialog.text"
        type="textarea"
        :rows="7"
        placeholder="库位编码,点位ID&#10;LOC-A01-01-01,PG0001&#10;LOC-A01-01-02,PG0001"
        @input="refreshPreview"
      />
      <div class="imp-sum">
        解析 <b>{{ importRows.length }}</b> 行 · 可导入 <b class="ok">{{ importValid }}</b> 行 ·
        缺字段 <b class="bad">{{ importInvalid }}</b> 行
        <span v-if="importDialog.fileName" class="sub">（文件：{{ importDialog.fileName }}）</span>
      </div>

      <el-table
        v-if="importRows.length"
        :data="importRows.slice(0, 100)"
        border
        size="small"
        max-height="220"
        style="width: 100%"
      >
        <el-table-column prop="rowNo" label="行号" width="70" align="center" />
        <el-table-column label="库位编码" width="200">
          <template #default="{ row }">
            <span class="mono">{{ row.locCode || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="点位ID" width="160">
          <template #default="{ row }">
            <span class="mono">{{ row.pointCode || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="校验" min-width="160">
          <template #default="{ row }">
            <el-tag v-if="row.error" size="small" type="danger">{{ row.error }}</el-tag>
            <el-tag v-else size="small" type="success">可导入</el-tag>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="importRows.length > 100" class="sub" style="margin-top: 4px">
        预览仅显示前 100 行，提交时按全部 {{ importRows.length }} 行处理
      </div>

      <div v-if="importResult" class="imp-result">
        <div class="ir-hd">
          导入结果：成功 <b class="ok">{{ importResult.successCount }}</b> ·
          失败 <b class="bad">{{ importResult.failCount }}</b>
        </div>
        <ul v-if="importResult.failures.length" class="ir-list">
          <li v-for="(f, i) in importResult.failures" :key="i">第 {{ f.rowNo }} 行：{{ f.reason }}</li>
        </ul>
      </div>

      <template #footer>
        <el-button @click="importDialog.visible = false">关闭</el-button>
        <el-button type="primary" :loading="importing" :disabled="!importValid" @click="submitImport">
          确认导入 {{ importValid }} 行
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.card-head .hint {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.bd-hd { font-size: 13px; color: var(--wcs-text); margin-bottom: 12px; }
.bd-form { margin-top: 4px; }
.bd-tip { margin: 0; font-size: 12px; color: var(--wcs-sub); line-height: 1.7; }
.sep { color: var(--wcs-border); font-size: 12px; }
.opname { margin-left: 8px; }
.opzone { float: right; font-size: 11px; }

.imp-tools {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 12px 0 8px;
  flex-wrap: wrap;
}
.imp-sum {
  margin: 8px 0;
  font-size: 12px;
  color: var(--wcs-sub);
}
.imp-sum b.ok { color: #00b42a; }
.imp-sum b.bad { color: #f53f3f; }
.imp-result {
  margin-top: 10px;
  padding: 8px 10px;
  border: 1px solid var(--wcs-border);
  border-radius: 4px;
  background: #fafbfd;
  font-size: 12px;
}
.ir-hd { margin-bottom: 4px; }
.ir-hd b.ok { color: #00b42a; }
.ir-hd b.bad { color: #f53f3f; }
.ir-list {
  margin: 0;
  padding-left: 18px;
  max-height: 120px;
  overflow-y: auto;
  color: #cb2634;
  line-height: 1.8;
}
</style>
