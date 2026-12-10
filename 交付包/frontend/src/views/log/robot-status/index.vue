<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { onMounted, reactive, ref } from 'vue'
import { robotStatusLogApi } from '@/api/robotStatusLog'
import {
  ROBOT_LOG_LEVELS,
  ROBOT_REPORT_TYPES,
  type RobotStatusLog
} from '@/types/domain'

const loading = ref(false)
const rows = ref<RobotStatusLog[]>([])
const total = ref(0)

const query = reactive({
  keyword: '',
  level: '',
  reportType: '',
  dateFrom: '',
  dateTo: '',
  page: 1,
  size: 20
})

async function load() {
  loading.value = true
  try {
    const data = await robotStatusLogApi.page({ ...query })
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
  Object.assign(query, { keyword: '', level: '', reportType: '', dateFrom: '', dateTo: '', page: 1 })
  load()
}

const fmt = (t?: string | null) => (t ? t.replace('T', ' ').slice(0, 19) : '—')
/** 机器人任务号是 32 位 UID，列表里截断显示，完整值放 title 悬浮 */
const shortNo = (s: string) => (s.length > 12 ? `${s.slice(0, 10)}…` : s)

function levelType(l?: string) {
  if (l === 'ERROR') return 'danger'
  if (l === 'WARN') return 'warning'
  if (l === 'DEBUG') return 'info'
  return 'primary'
}

/* 详情 */
const detail = ref<RobotStatusLog | null>(null)
const detailVisible = ref(false)
const detailLoading = ref(false)

async function openDetail(row: RobotStatusLog) {
  detail.value = row
  detailVisible.value = true
  detailLoading.value = true
  try {
    detail.value = await robotStatusLogApi.detail(row.id)
  } catch {
    /* 列表行兜底展示 */
  } finally {
    detailLoading.value = false
  }
}

/** 导出按当前筛选条件取前 500 条生成 CSV，避免整表导出压垮前端 */
const exporting = ref(false)
async function exportLogs() {
  exporting.value = true
  try {
    const data = await robotStatusLogApi.page({ ...query, page: 1, size: 500 })
    const head = ['时间', '级别', '机器人编码', '上报类型', '状态码', '内容', '机器人任务号', '上报来源']
    const lines = data.records.map((r) =>
      [fmt(r.reportTime), r.level, r.robotCode, r.reportType, r.statusCode || '', r.content, r.taskNo || '', r.source || '']
        .map((v) => `"${String(v).replace(/"/g, '""')}"`)
        .join(',')
    )
    const blob = new Blob(['\uFEFF' + head.join(',') + '\n' + lines.join('\n')], {
      type: 'text/csv;charset=utf-8'
    })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `机器人状态上报日志_${new Date().toISOString().slice(0, 10)}.csv`
    a.click()
    URL.revokeObjectURL(url)
  } catch {
    /* 提示已弹出 */
  } finally {
    exporting.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>机器人状态上报日志
        <PageTip>
          <b>上报链路：</b>下位机（本体控制器 / 驱动）→ 上位机（Robot OS）→ WCS（本页），WCS 只落库与展示，不参与实时控制。<br />
          <b>级别口径：</b>ERROR = 停机 / 故障码 / 急停；WARN = 可自恢复的降级（读码重试、电量偏低、绕行）；INFO = 常规状态变更；DEBUG = 位姿与调试明细（排查时勾选）。<br />
          <b>上报频率：</b>心跳 3 s、位姿 200 ms、电量 30 s、任务状态变化即报；ERROR 级同时推送中控地图消息栏并置红，日志在线保留 30 天。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="search">
        <el-select v-model="query.level" placeholder="级别：全部" clearable style="width: 130px" @change="search">
          <el-option v-for="l in ROBOT_LOG_LEVELS" :key="l" :label="l" :value="l" />
        </el-select>
        <el-select v-model="query.reportType" placeholder="上报类型：全部" clearable style="width: 150px" @change="search">
          <el-option v-for="t in ROBOT_REPORT_TYPES" :key="t" :label="t" :value="t" />
        </el-select>
        <el-input v-model="query.keyword" placeholder="搜索机器人编码 / 状态码 / 内容关键字" clearable style="width: 250px" @clear="search" />
        <el-date-picker v-model="query.dateFrom" type="date" placeholder="开始日期" value-format="YYYY-MM-DD" style="width: 140px" />
        <span class="sub">至</span>
        <el-date-picker v-model="query.dateTo" type="date" placeholder="结束日期" value-format="YYYY-MM-DD" style="width: 140px" />
        <el-button @click="reset">重置</el-button>

        <div class="action-bar">
          <el-button v-perm="'BTN:P29:EXPORT'" type="primary" :loading="exporting" @click="exportLogs">导出日志</el-button>
        </div>
      </div>

      <el-table v-loading="loading" :data="rows" border style="width: 100%">
        <el-table-column label="时间" width="170">
          <template #default="{ row }"><span class="mono">{{ fmt(row.reportTime) }}</span></template>
        </el-table-column>
        <el-table-column label="级别" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="levelType(row.level)" effect="light">{{ row.level }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="机器人编码" width="110">
          <template #default="{ row }">
            <span class="mono">{{ row.robotCode }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="reportType" label="上报类型" width="110" />
        <el-table-column label="状态码" width="140">
          <template #default="{ row }"><span class="mono">{{ row.statusCode || '—' }}</span></template>
        </el-table-column>
        <el-table-column prop="content" label="内容" min-width="320" show-overflow-tooltip />
        <el-table-column label="机器人任务号" width="150">
          <template #default="{ row }">
            <span v-if="row.taskNo" class="mono" :title="row.taskNo">{{ shortNo(row.taskNo) }}</span>
            <span v-else class="sub">—</span>
          </template>
        </el-table-column>
        <el-table-column prop="source" label="上报来源" width="110" />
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
          layout="total, sizes, prev, pager, next, jumper"
          background
          @current-change="load"
          @size-change="search"
        />
      </div>
    </div>

    <el-drawer v-model="detailVisible" title="上报详情" size="460px">
      <div v-loading="detailLoading">
        <template v-if="detail">
          <el-descriptions :column="1" border size="small">
            <el-descriptions-item label="上报时间">{{ fmt(detail.reportTime) }}</el-descriptions-item>
            <el-descriptions-item label="级别">
              <el-tag size="small" :type="levelType(detail.level)">{{ detail.level }}</el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="机器人编码">
              <span class="mono">{{ detail.robotCode }}</span>
              <span v-if="detail.robotName" class="sub"> · {{ detail.robotName }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="机型">{{ detail.modelCode || '—' }}</el-descriptions-item>
            <el-descriptions-item label="上报类型">{{ detail.reportType }}</el-descriptions-item>
            <el-descriptions-item label="状态码">
              <span class="mono">{{ detail.statusCode || '—' }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="机器人任务号">{{ detail.taskNo || '—' }}</el-descriptions-item>
            <el-descriptions-item label="上报来源">{{ detail.source || '—' }}</el-descriptions-item>
            <el-descriptions-item label="上报内容">{{ detail.content }}</el-descriptions-item>
          </el-descriptions>
          <div class="raw">
            <div class="raw-t">原始报文 / 调试明细</div>
            <pre>{{ detail.detail || '无附加明细' }}</pre>
          </div>
        </template>
      </div>
    </el-drawer>
  </div>
</template>

<style scoped lang="scss">
.raw {
  margin-top: 14px;

  .raw-t {
    font-size: 12px;
    color: var(--wcs-sub);
    margin-bottom: 6px;
  }

  pre {
    margin: 0;
    padding: 10px;
    background: #f7f8fb;
    border: 1px solid #eef0f4;
    border-radius: 4px;
    font-size: 12px;
    line-height: 1.7;
    color: #4e5969;
    white-space: pre-wrap;
    word-break: break-all;
  }
}
</style>
