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
    await stockApi.exportCsv({ ...query })
    ElMessage.success('库存快照已导出')
  } finally {
    exporting.value = false
  }
}

function statusClass(status: string) {
  if (status === '占用') return 'on'
  if (status === '锁定') return 'warn'
  return 'off'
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
          <b>排序：</b>按入库时间倒序，最新入库排在最前。<br />
          <b>数据范围：</b>只显示当前登录人「可见仓库」下的库存，导出同样受此限制。
        </PageTip></h2>
      </div>
      <el-button :loading="exporting" @click="exportSnapshot">导出库存快照</el-button>
    </header>

    <div class="stat-row">
      <div class="stat-card">
        <span class="stat-label">占用</span>
        <b class="stat-value">{{ summary['占用'] }}</b>
      </div>
      <div class="stat-card">
        <span class="stat-label">空闲</span>
        <b class="stat-value">{{ summary['空闲'] }}</b>
      </div>
      <div class="stat-card">
        <span class="stat-label">锁定</span>
        <b class="stat-value">{{ summary['锁定'] }}</b>
      </div>
      <div class="stat-card">
        <span class="stat-label">筛选命中</span>
        <b class="stat-value">{{ total }}</b>
      </div>
    </div>

    <section class="card">
      <div class="filter-bar" @keyup.enter="search">
        <el-input
          v-model="query.keyword"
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
  </div>
</template>
