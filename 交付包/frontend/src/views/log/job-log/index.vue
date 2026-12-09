<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { jobLogApi } from '@/api/task'
import type { JobLogRow } from '@/types/domain'

const loading = ref(false)
const rows = ref<JobLogRow[]>([])
const total = ref(0)

const query = reactive({
  keyword: '',
  deviceCode: '',
  taskNo: '',
  logType: '',
  level: '',
  source: '',
  dateFrom: '',
  dateTo: '',
  page: 1,
  size: 20
})

/** 取值为日志表实际枚举：BATTERY / ROUTE / TASK / DEVICE，中文只做说明 */
const LOG_TYPES = [
  { value: 'TASK', label: 'TASK · 任务' },
  { value: 'ROUTE', label: 'ROUTE · 路径' },
  { value: 'BATTERY', label: 'BATTERY · 电量' },
  { value: 'DEVICE', label: 'DEVICE · 设备' }
]
const LEVELS = ['INFO', 'WARN', 'ERROR']
const SOURCES = ['调度引擎', '任务引擎', '设备网关', '系统']

async function load() {
  loading.value = true
  try {
    const data = await jobLogApi.page({ ...query })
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
  Object.assign(query, {
    keyword: '',
    deviceCode: '',
    taskNo: '',
    logType: '',
    level: '',
    source: '',
    dateFrom: '',
    dateTo: '',
    page: 1
  })
  load()
}

const fmt = (t?: string) => (t ? t.replace('T', ' ').slice(0, 19) : '—')
/** 机器人任务号是 32 位 UID，列表里截断显示，完整值放 title 悬浮 */
const shortNo = (s: string) => (s.length > 12 ? `${s.slice(0, 10)}…` : s)

function levelType(l?: string) {
  if (l === 'ERROR') return 'danger'
  if (l === 'WARN') return 'warning'
  return 'info'
}

/* 详情抽屉 */
const detail = ref<JobLogRow | null>(null)
const detailVisible = ref(false)
function openDetail(row: JobLogRow) {
  detail.value = row
  detailVisible.value = true
}

/** 级别分布：当前页直接统计，不额外请求 */
const levelStat = computed(() =>
  LEVELS.map((l) => ({ l, n: rows.value.filter((r) => r.level === l).length }))
)

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>作业日志查询
        <PageTip :width="520">
          <b>两个号别混：</b>「订单号（WCS）」是任务池的 WCS 订单，如 <code>WCS-0043</code>；
          「机器人任务号」是派给本体执行的 UID（32 位十六进制，如 <code>3F2504E04F8911D39A0C0305E82C3301</code>）。
          两者可同时存在，按需检索。<br />
          <b>检索：</b>关键字同时匹配内容 / 订单号 / 机器人任务号 / 机器人编码；下拉均可直接输入模糊筛选，筛选栏内按回车即查询。<br />
          <b>只读：</b>日志为流水，不可修改与删除。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="card-head">
        <span class="hint">
          <template v-for="s in levelStat" :key="s.l">
            <b :class="s.l">{{ s.n }}</b> {{ s.l }}
          </template>
        </span>
      </div>

      <div class="filter-bar" @keyup.enter="search">
        <el-input
          v-model="query.keyword"
          placeholder="内容 / 单号 / 机器人编码"
          clearable
          style="width: 200px"
          @clear="search"
        />
        <el-input v-model="query.deviceCode" placeholder="机器人编码" clearable style="width: 130px" />
        <el-input v-model="query.taskNo" placeholder="订单号 / 机器人任务号" clearable style="width: 180px" />
        <el-select v-model="query.logType" placeholder="日志类型：全部" clearable style="width: 150px">
          <el-option v-for="t in LOG_TYPES" :key="t.value" :label="t.label" :value="t.value" />
        </el-select>
        <el-select v-model="query.level" placeholder="级别：全部" clearable style="width: 120px">
          <el-option v-for="l in LEVELS" :key="l" :label="l" :value="l" />
        </el-select>
        <el-select v-model="query.source" placeholder="来源：全部" clearable style="width: 130px">
          <el-option v-for="s in SOURCES" :key="s" :label="s" :value="s" />
        </el-select>
        <el-date-picker
          v-model="query.dateFrom"
          type="date"
          placeholder="开始日期"
          value-format="YYYY-MM-DD"
          style="width: 140px"
        />
        <span class="sub">至</span>
        <el-date-picker
          v-model="query.dateTo"
          type="date"
          placeholder="结束日期"
          value-format="YYYY-MM-DD"
          style="width: 140px"
        />
        <el-button @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="rows" border>
        <el-table-column label="时间" width="170">
          <template #default="{ row }"><span class="mono">{{ fmt(row.logTime) }}</span></template>
        </el-table-column>
        <el-table-column label="机器人编码" width="110">
          <template #default="{ row }"><span class="mono">{{ row.deviceCode || '—' }}</span></template>
        </el-table-column>
        <el-table-column label="订单号（WCS）" width="130">
          <template #default="{ row }"><span class="mono">{{ row.taskNo || '—' }}</span></template>
        </el-table-column>
        <el-table-column label="机器人任务号" width="150">
          <template #default="{ row }">
            <span v-if="row.robotTaskNo" class="mono" :title="row.robotTaskNo">{{ shortNo(row.robotTaskNo) }}</span>
            <span v-else>—</span>
          </template>
        </el-table-column>
        <el-table-column prop="logType" label="日志类型" width="110" />
        <el-table-column label="级别" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="levelType(row.level)">{{ row.level }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="content" label="内容" min-width="280" show-overflow-tooltip />
        <el-table-column prop="source" label="来源" width="110" />
        <el-table-column label="操作" width="80" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">详情</el-button>
          </template>
        </el-table-column>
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

    <el-drawer v-model="detailVisible" title="日志详情" size="420px">
      <template v-if="detail">
        <el-descriptions :column="1" border size="small">
          <el-descriptions-item label="时间">{{ fmt(detail.logTime) }}</el-descriptions-item>
          <el-descriptions-item label="机器人编码">{{ detail.deviceCode || '—' }}</el-descriptions-item>
          <el-descriptions-item label="订单号（WCS）">{{ detail.taskNo || '—' }}</el-descriptions-item>
          <el-descriptions-item label="机器人任务号">{{ detail.robotTaskNo || '—' }}</el-descriptions-item>
          <el-descriptions-item label="日志类型">{{ detail.logType || '—' }}</el-descriptions-item>
          <el-descriptions-item label="级别">{{ detail.level || '—' }}</el-descriptions-item>
          <el-descriptions-item label="来源">{{ detail.source || '—' }}</el-descriptions-item>
          <el-descriptions-item label="内容">{{ detail.content }}</el-descriptions-item>
          <el-descriptions-item label="补充说明">{{ detail.detail || '—' }}</el-descriptions-item>
          <el-descriptions-item label="操作人">{{ detail.operator || '—' }}</el-descriptions-item>
        </el-descriptions>
      </template>
    </el-drawer>
  </div>
</template>

<style scoped>
.card-head .hint b { font-weight: 600; margin-left: 10px; }
.card-head .hint b.INFO { color: var(--wcs-sub); }
.card-head .hint b.WARN { color: #ff7d00; }
.card-head .hint b.ERROR { color: #f53f3f; }
</style>
