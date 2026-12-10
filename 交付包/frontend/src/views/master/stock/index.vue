<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import PageTip from '@/components/PageTip.vue'
import { ElMessage } from 'element-plus'
import { stockApi } from '@/api/stock'
import { carrierTypeApi } from '@/api/carrier'
import { useZones } from '@/composables/useOptions'
import { STOCK_STATUS } from '@/types/domain'
import type { StockQuery, StockVO } from '@/types/domain'

const loading = ref(false)
const exporting = ref(false)
const rows = ref<StockVO[]>([])
const total = ref(0)
const summary = reactive<Record<string, number>>({ 空闲: 0, 占用: 0, 锁定: 0 })

const query = reactive<StockQuery>({
  keyword: '',
  stockStatus: '',
  carrierType: '',
  zoneCode: '',
  page: 1,
  size: 10
})

const { zones } = useZones(computed(() => ''))
const types = ref<{ code: string; name: string }[]>([])

/** 库存总量 = 三种状态之和，用于看板「合计」与占比 */
const summaryTotal = computed(() => summary['占用'] + summary['空闲'] + summary['锁定'])

/** 各状态占比，用于看板进度条 */
function ratio(n: number) {
  const t = summaryTotal.value
  return t > 0 ? Math.round((n / t) * 100) : 0
}

async function load() {
  loading.value = true
  try {
    const data = await stockApi.page({ ...query })
    rows.value = data.records
    total.value = data.total
  } finally {
    loading.value = false
  }
}

/** 三种库存状态的命中量：用于顶部看板，与筛选项口径一致 */
async function loadSummary() {
  const results = await Promise.all(
    STOCK_STATUS.map((s) =>
      stockApi.page({ keyword: query.keyword, carrierType: query.carrierType, zoneCode: query.zoneCode, stockStatus: s, page: 1, size: 1 })
    )
  )
  STOCK_STATUS.forEach((s, i) => {
    summary[s] = results[i].total
  })
}

function search() {
  query.page = 1
  load()
  loadSummary()
}

function reset() {
  Object.assign(query, { keyword: '', stockStatus: '', carrierType: '', zoneCode: '', page: 1 })
  load()
  loadSummary()
}

async function exportSnapshot() {
  exporting.value = true
  try {
    // 导出当前筛选条件下的实时库存数据（CSV，可直接用 Excel 打开）
    await stockApi.exportCsv({ ...query })
    ElMessage.success(`已导出当前实时库存 ${total.value} 条`)
  } finally {
    exporting.value = false
  }
}

function statusClass(status: string) {
  if (status === '占用') return 'on'
  if (status === '锁定') return 'warn'
  return 'off'
}

/* ---------------- 人工调整（盘盈 / 盘亏） ---------------- */
const adjustDialog = reactive({
  visible: false,
  submitting: false,
  locationCode: '',
  /** 当前箱数，用于展示与盘亏上限校验 */
  currentBoxCount: 0,
  adjustType: '盘盈' as '盘盈' | '盘亏',
  boxCount: 1,
  remark: ''
})

/** 可调整的库位：取当前筛选结果（同一库位只保留一行） */
const adjustLocationOptions = computed(() =>
  rows.value.map((r) => ({
    code: r.locationCode,
    boxCount: r.boxCount ?? 0,
    label: `${r.locationCode} · ${r.carrierCode || '无载具'} · ${r.boxCount ?? 0} 箱`
  }))
)

/** 选中库位后同步当前箱数 */
function onAdjustLocationChange(code: string) {
  const hit = adjustLocationOptions.value.find((x) => x.code === code)
  adjustDialog.currentBoxCount = hit ? hit.boxCount : 0
}

/** 调整后箱数预览：盘盈加、盘亏减 */
const afterBoxCount = computed(() => {
  const before = adjustDialog.currentBoxCount || 0
  const n = Number(adjustDialog.boxCount) || 0
  return adjustDialog.adjustType === '盘盈' ? before + n : before - n
})

/** 本地预校验：库位必选、盘亏不能超过当前箱数 */
const adjustError = computed(() => {
  if (!adjustDialog.locationCode) return '请选择要调整的库位'
  if (!adjustDialog.boxCount || adjustDialog.boxCount < 1) return '调整箱数至少 1'
  if (afterBoxCount.value < 0) return `盘亏 ${adjustDialog.boxCount} 箱超过当前库存 ${adjustDialog.currentBoxCount} 箱`
  return ''
})

function openAdjust(row?: StockVO) {
  adjustDialog.locationCode = row?.locationCode || ''
  adjustDialog.currentBoxCount = row?.boxCount ?? 0
  adjustDialog.adjustType = '盘盈'
  adjustDialog.boxCount = 1
  adjustDialog.remark = ''
  adjustDialog.visible = true
}

async function submitAdjust() {
  if (adjustError.value) {
    ElMessage.warning(adjustError.value)
    return
  }
  adjustDialog.submitting = true
  try {
    const res = await stockApi.adjust({
      locationCode: adjustDialog.locationCode,
      adjustType: adjustDialog.adjustType,
      boxCount: adjustDialog.boxCount,
      remark: adjustDialog.remark || undefined
    })
    ElMessage.success(
      `${adjustDialog.adjustType}完成：${res.locationCode} ${adjustDialog.currentBoxCount} → ${res.boxCount} 箱`
    )
    adjustDialog.visible = false
    await load()
    await loadSummary()
  } catch {
    /* 提示已弹出 */
  } finally {
    adjustDialog.submitting = false
  }
}

onMounted(async () => {
  types.value = await carrierTypeApi.list()
  await load()
  await loadSummary()
})
</script>

<template>
  <div class="page">
    <header class="page-head">
      <div>
        <h2>库存管理<PageTip :width="480">
          <b>关联关系：</b>库存 → 库位（<code>t_stock.location_code</code>）→ 货架 / 库区；→ 载具（<code>carrier_code</code>）→ 载具类型。
          仅「占用」计入库位容量，「锁定」不参与派单。<br />
          <b>人工调整：</b>盘盈增加箱数、盘亏减少箱数；盘亏不能超过当前箱数，调整后为 0 时库位回到空闲。
          每次调整写入作业日志，可在「日志管理」中追溯。<br />
          <b>导出实时数据：</b>按当前筛选条件导出此刻的库存明细（CSV）；
          需要每天定时的历史快照，请到「日志管理 → 库存快照记录」配置与下载。<br />
          <b>排序：</b>按入库时间倒序，最新入库排在最前。<br />
          <b>数据范围：</b>只显示当前登录人「可见仓库」下的库存，导出同样受此限制。
        </PageTip></h2>
      </div>
    </header>

    <!-- 统计看板：紧凑一行，左侧色条区分状态 -->
    <div class="stat-row">
      <div class="stat-card" style="--sc: #00b42a">
        <span class="sc-dot" />
        <span class="sc-lb">空闲</span>
        <b class="sc-val">{{ summary['空闲'] }}</b>
        <span class="sc-pct">{{ ratio(summary['空闲']) }}%</span>
      </div>

      <div class="stat-card" style="--sc: #1e5eff">
        <span class="sc-dot" />
        <span class="sc-lb">占用</span>
        <b class="sc-val">{{ summary['占用'] }}</b>
        <span class="sc-pct">{{ ratio(summary['占用']) }}%</span>
      </div>

      <div class="stat-card" style="--sc: #ff7d00">
        <span class="sc-dot" />
        <span class="sc-lb">锁定</span>
        <b class="sc-val">{{ summary['锁定'] }}</b>
        <span class="sc-pct">{{ ratio(summary['锁定']) }}%</span>
      </div>

      <div class="stat-card" style="--sc: #86909c">
        <span class="sc-dot" />
        <span class="sc-lb">合计</span>
        <b class="sc-val">{{ summaryTotal }}</b>
        <span class="sc-pct">命中 {{ total }}</span>
      </div>
    </div>

    <section class="card">
      <div class="filter-bar" @keyup.enter="search">
        <el-input
          v-model="query.keyword"
          maxlength="64"
          placeholder="按库位 / 载具 / 物料检索"
          clearable
          style="width: 240px"
        />
        <el-select v-model="query.stockStatus" placeholder="库存状态：全部" clearable style="width: 150px">
          <el-option v-for="s in STOCK_STATUS" :key="s" :label="s" :value="s" />
        </el-select>
        <el-select v-model="query.carrierType" placeholder="载具类型：全部" clearable style="width: 150px">
          <el-option v-for="t in types" :key="t.code" :label="t.name" :value="t.code" />
        </el-select>
        <el-select v-model="query.zoneCode" placeholder="库区：全部" clearable style="width: 170px">
          <el-option v-for="z in zones" :key="z.code" :label="`${z.code} ${z.name}`" :value="z.code" />
        </el-select>
        <el-button @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>

        <div class="action-bar">
          <el-button v-perm="'BTN:P08:EDIT'" type="primary" @click="openAdjust()">人工调整</el-button>
          <el-button v-perm="'BTN:P08:EXPORT'" :loading="exporting" @click="exportSnapshot">导出实时数据</el-button>
        </div>
      </div>

      <el-table v-loading="loading" :data="rows" border stripe>
        <el-table-column prop="locationCode" label="库位编码" width="150" />
        <el-table-column prop="warehouseCode" label="仓库" width="100" />
        <el-table-column prop="zoneCode" label="库区" width="120" />
        <el-table-column label="载具编号" width="120">
          <template #default="{ row }">{{ row.carrierCode || '—' }}</template>
        </el-table-column>
        <el-table-column label="载具类型" width="120">
          <template #default="{ row }">{{ row.carrierTypeName || row.carrierType || '—' }}</template>
        </el-table-column>
        <el-table-column label="物料编码" width="130">
          <template #default="{ row }">{{ row.materialCode || '—' }}</template>
        </el-table-column>
        <el-table-column prop="boxCount" label="箱数" width="90" align="right" />
        <el-table-column label="入库时间" width="170">
          <template #default="{ row }">{{ row.inTime ? row.inTime.replace('T', ' ').slice(0, 19) : '—' }}</template>
        </el-table-column>
        <el-table-column label="库存状态" width="100">
          <template #default="{ row }">
            <span class="status"><i class="dot" :class="statusClass(row.stockStatus)" />{{ row.stockStatus }}</span>
          </template>
        </el-table-column>
        <el-table-column label="入库来源" width="130">
          <template #default="{ row }">{{ row.source || '—' }}</template>
        </el-table-column>
        <el-table-column label="最后变动" width="170">
          <template #default="{ row }">{{ row.lastChange ? row.lastChange.replace('T', ' ').slice(0, 19) : '—' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <span class="op-link" v-perm="'BTN:P08:EDIT'" @click="openAdjust(row)">人工调整</span>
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
    </section>

    <!-- 人工调整：盘盈 / 盘亏 -->
    <el-dialog v-model="adjustDialog.visible" title="库存人工调整" width="520px" destroy-on-close>
      <el-form label-width="96px">
        <el-form-item label="库位编码" required>
          <el-select
            v-model="adjustDialog.locationCode"
            filterable
            placeholder="选择要调整的库位"
            style="width: 100%"
            @change="onAdjustLocationChange"
          >
            <el-option
              v-for="l in adjustLocationOptions"
              :key="l.code"
              :label="l.label"
              :value="l.code"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="当前箱数">
          <span class="mono">{{ adjustDialog.currentBoxCount }} 箱</span>
        </el-form-item>
        <el-form-item label="调整类型" required>
          <el-radio-group v-model="adjustDialog.adjustType">
            <el-radio-button value="盘盈">盘盈（增加）</el-radio-button>
            <el-radio-button value="盘亏">盘亏（减少）</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="调整箱数" required :error="adjustError">
          <el-input v-model.number="adjustDialog.boxCount" maxlength="4" placeholder="如 5" style="width: 200px" />
          <span class="sub" style="margin-left: 10px">盘亏不能超过当前箱数</span>
        </el-form-item>
        <el-form-item label="调整后">
          <span class="mono" :class="{ 'bad-text': afterBoxCount < 0 }">{{ afterBoxCount }} 箱</span>
          <span v-if="afterBoxCount === 0" class="sub" style="margin-left: 10px">库存清零后库位转为空闲</span>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="adjustDialog.remark" maxlength="255" show-word-limit type="textarea" :rows="2" placeholder="选填，记录盘点原因" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="adjustDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="adjustDialog.submitting" :disabled="!!adjustError" @click="submitAdjust">
          确认{{ adjustDialog.adjustType }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
/* 统计看板：紧凑一行，左侧色条标识状态 */
.stat-row {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
  margin-bottom: 8px;
}
@media (max-width: 1100px) {
  .stat-row { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}

.stat-card {
  position: relative;
  display: flex;
  align-items: center;
  gap: 6px;
  background: #fff;
  border: 1px solid var(--wcs-border);
  border-radius: 6px;
  padding: 7px 12px 7px 14px;
  overflow: hidden;
}
.stat-card::before {
  content: '';
  position: absolute;
  left: 0;
  top: 0;
  bottom: 0;
  width: 3px;
  background: var(--sc, var(--wcs-primary));
}
.sc-dot {
  width: 5px;
  height: 5px;
  border-radius: 1px;
  background: var(--sc, var(--wcs-primary));
  flex: none;
}
.sc-lb {
  font-size: 12px;
  color: var(--wcs-sub);
}
.sc-val {
  font-size: 16px;
  font-weight: 600;
  line-height: 1;
  color: var(--wcs-text);
}
.sc-pct {
  margin-left: auto;
  font-size: 11px;
  color: var(--wcs-sub);
}
.bad-text { color: #f53f3f; }
</style>
