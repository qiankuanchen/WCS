<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { robotTaskApi, taskApi } from '@/api/task'
import type { RobotTaskVO, TaskVO } from '@/types/domain'

const router = useRouter()

const loading = ref(false)
const rows = ref<TaskVO[]>([])
const total = ref(0)

const query = reactive({
  keyword: '',
  source: '',
  taskType: '',
  priority: '',
  reportStatus: '',
  taskStatus: '',
  page: 1,
  size: 20
})

const SOURCES = ['上游系统 · WMS', '人工建单', 'Excel 导入']
const TASK_TYPES = ['拣货出库', '补货入库', '空箱回收']
const PRIORITIES = ['高', '中', '低']
const REPORT_STATUS = ['未回报', '已回报', '回报失败']
const TASK_STATUS = ['待执行', '执行中', '已完成', '已取消']

async function load() {
  loading.value = true
  try {
    const data = await taskApi.page({ ...query })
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
    source: '',
    taskType: '',
    priority: '',
    reportStatus: '',
    taskStatus: '',
    page: 1
  })
  load()
}

const fmt = (t?: string) => (t ? t.replace('T', ' ').slice(0, 16) : '—')
/** 截止时间：上游下发 / 导入带值才显示，无值返回空串（留空，不补占位符） */
const fmtDeadline = (t?: string) => (t ? t.replace('T', ' ').slice(0, 16) : '')

function statusType(s: string) {
  if (s === '已完成') return 'success'
  if (s === '执行中') return 'primary'
  if (s === '已取消') return 'info'
  return 'warning'
}

function reportType(s: string) {
  if (s === '已回报') return 'success'
  if (s === '回报失败') return 'danger'
  return 'info'
}

/* ---------------- 详情：任务 + 拆出的机器人任务 ---------------- */
const detail = ref<TaskVO | null>(null)
const detailVisible = ref(false)
const subTasks = ref<RobotTaskVO[]>([])
const subLoading = ref(false)

async function openDetail(row: TaskVO) {
  detail.value = row
  detailVisible.value = true
  subLoading.value = true
  try {
    const data = await robotTaskApi.page({ wcsNo: row.taskNo, page: 1, size: 50 })
    subTasks.value = data.records
  } catch {
    subTasks.value = []
  } finally {
    subLoading.value = false
  }
}

/** 串到机器人任务页：同一 WCS 订单的执行轨迹 */
function gotoRobotTasks(taskNo: string) {
  detailVisible.value = false
  router.push({ path: '/task/robot', query: { wcsNo: taskNo } })
}

/* ---------------- 行操作 ---------------- */
const running = ref('')
const selection = ref<TaskVO[]>([])
const canceling = ref(false)

function onSelectionChange(rows: TaskVO[]) {
  selection.value = rows
}

async function doReport(row: TaskVO) {
  running.value = row.taskNo
  try {
    await taskApi.report(row.taskNo)
    ElMessage.success(`已重新回报 ${row.taskNo}`)
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    running.value = ''
  }
}

async function doCancel(row: TaskVO) {
  try {
    await ElMessageBox.confirm(
      `取消任务 ${row.taskNo}？存在未结束的机器人任务时不允许取消，需先到「机器人任务」人工结束。`,
      '取消任务',
      { type: 'warning', confirmButtonText: '确认取消', cancelButtonText: '再想想' }
    )
  } catch {
    return
  }
  running.value = row.taskNo
  try {
    await taskApi.cancel(row.taskNo)
    ElMessage.success('任务已取消')
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    running.value = ''
  }
}

/** 批量取消：勾选后逐条执行单条取消规则，无可用机器人、尚未拆分的待执行任务可直接取消 */
async function batchCancel() {
  if (!selection.value.length) {
    ElMessage.warning('请先勾选要取消的任务')
    return
  }
  const nos = selection.value.map((r) => r.taskNo)
  const preview = nos.slice(0, 3).join('、')
  const more = nos.length > 3 ? ` 等 ${nos.length} 条` : ''
  try {
    await ElMessageBox.confirm(
      `确认取消 ${nos.length} 条任务（${preview}${more}）？存在未结束机器人任务的行会失败并提示原因，其余照常取消。`,
      '批量取消任务',
      { type: 'warning', confirmButtonText: '确认取消', cancelButtonText: '再想想' }
    )
  } catch {
    return
  }
  canceling.value = true
  try {
    const res = await taskApi.cancelBatch(nos)
    if (res.failCount > 0) {
      const first = res.failures[0]
      ElMessage.warning(
        `成功取消 ${res.successCount} 条，失败 ${res.failCount} 条；首个失败：${first?.code} ${first?.reason}`
      )
    } else {
      ElMessage.success(`已取消 ${res.successCount} 条任务`)
    }
    selection.value = []
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    canceling.value = false
  }
}

/** 统计条：用当前筛选结果里的状态分布，不额外请求 */
const stats = computed(() => {
  const count = (s: string) => rows.value.filter((r) => r.taskStatus === s).length
  return [
    { label: '待执行', value: count('待执行'), cls: 'warn' },
    { label: '执行中', value: count('执行中'), cls: 'on' },
    { label: '已完成', value: count('已完成'), cls: 'ok' },
    { label: '已取消', value: count('已取消'), cls: 'off' }
  ]
})

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>任务池
        <PageTip :width="520">
          <b>数据来源：</b>上游 WMS 下发与手动建单（含 Excel 导入）的 WCS 订单先入任务池，再按现场情况拆成机器人任务派给设备；
          一个订单可拆多个机器人任务。任务入池后不一定立即拆分——现场无可用机器人时会保持「待执行」等待分派。<br />
          <b>关键字段：</b>作业库位（只显示库位编码，所属仓库单独成列）、截止时间（deadline，上游 / 导入带值才显示，无值留空）、
          回报状态（用于与上游对账，失败可重新回报）。<br />
          <b>数据范围：</b>只显示作业库位属于当前登录人「可见仓库」的订单。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="card-head">
        <span class="hint">
          <template v-for="s in stats" :key="s.label">
            <b :class="s.cls">{{ s.value }}</b> {{ s.label }}
          </template>
        </span>
      </div>

      <div class="filter-bar" @keyup.enter="search">
        <el-input
          v-model="query.keyword"
          placeholder="WCS 订单号 / 外部单号 / 点位"
          clearable
          style="width: 210px"
          @clear="search"
        />
        <el-select v-model="query.source" placeholder="来源：全部" clearable style="width: 120px">
          <el-option v-for="o in SOURCES" :key="o" :label="o" :value="o" />
        </el-select>
        <el-select v-model="query.taskType" placeholder="任务类型：全部" clearable style="width: 130px">
          <el-option v-for="o in TASK_TYPES" :key="o" :label="o" :value="o" />
        </el-select>
        <el-select v-model="query.priority" placeholder="优先级：全部" clearable style="width: 120px">
          <el-option v-for="o in PRIORITIES" :key="o" :label="o" :value="o" />
        </el-select>
        <el-select v-model="query.reportStatus" placeholder="回报状态：全部" clearable style="width: 140px">
          <el-option v-for="o in REPORT_STATUS" :key="o" :label="o" :value="o" />
        </el-select>
        <el-select v-model="query.taskStatus" placeholder="任务状态：全部" clearable style="width: 140px">
          <el-option v-for="o in TASK_STATUS" :key="o" :label="o" :value="o" />
        </el-select>
        <el-button @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>

        <div class="action-bar">
          <el-button
            type="danger"
            plain
            :disabled="!selection.length"
            :loading="canceling"
            @click="batchCancel"
          >
            批量取消{{ selection.length ? `（${selection.length}）` : '' }}
          </el-button>
        </div>
      </div>

      <el-table v-loading="loading" :data="rows" border @selection-change="onSelectionChange">
        <el-table-column type="selection" width="44" />
        <el-table-column label="WCS 订单号" width="120">
          <template #default="{ row }">
            <span class="mono">{{ row.taskNo }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="externalNo" label="外部订单号" width="140">
          <template #default="{ row }">{{ row.externalNo || '—' }}</template>
        </el-table-column>
        <el-table-column prop="source" label="来源" width="100" />
        <el-table-column prop="taskType" label="任务类型" width="100" />
        <el-table-column prop="warehouseCode" label="仓库" width="90" />
        <el-table-column label="作业库位" min-width="150">
          <template #default="{ row }">
            <span class="mono">{{ row.locationCode }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="boxCount" label="箱数" width="70" align="right" />
        <el-table-column label="优先级" width="80">
          <template #default="{ row }">
            <span :class="['pri', row.priority === '高' ? 'hi' : row.priority === '低' ? 'lo' : '']">
              {{ row.priority || '中' }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="截止时间" width="140">
          <template #default="{ row }">
            <span v-if="row.deadlineTime" class="mono">{{ fmtDeadline(row.deadlineTime) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="接入时间" width="140">
          <template #default="{ row }">{{ fmt(row.accessTime) }}</template>
        </el-table-column>
        <el-table-column label="回报状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="reportType(row.reportStatus)">{{ row.reportStatus }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="机器人任务" width="110">
          <template #default="{ row }">
            <a v-if="row.robotTaskCount" class="link" @click="gotoRobotTasks(row.taskNo)">
              {{ row.robotTaskCount }} 个
            </a>
            <span v-else class="sub">未拆分</span>
          </template>
        </el-table-column>
        <el-table-column label="任务状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="statusType(row.taskStatus)">{{ row.taskStatus }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="180" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">详情</el-button>
            <el-button
              link
              type="primary"
              :loading="running === row.taskNo"
              :disabled="row.reportStatus === '已回报'"
              @click="doReport(row)"
            >
              回报
            </el-button>
            <el-button link type="danger" :disabled="row.taskStatus === '已完成' || row.taskStatus === '已取消'" @click="doCancel(row)">
              取消
            </el-button>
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

    <el-drawer v-model="detailVisible" :title="detail ? `任务 ${detail.taskNo}` : '任务详情'" size="520px">
      <template v-if="detail">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="WCS 订单号">{{ detail.taskNo }}</el-descriptions-item>
          <el-descriptions-item label="外部订单号">{{ detail.externalNo || '—' }}</el-descriptions-item>
          <el-descriptions-item label="任务状态">{{ detail.taskStatus }}</el-descriptions-item>
          <el-descriptions-item label="回报状态">{{ detail.reportStatus }}</el-descriptions-item>
          <el-descriptions-item label="来源">{{ detail.source }}</el-descriptions-item>
          <el-descriptions-item label="任务类型">{{ detail.taskType }}</el-descriptions-item>
          <el-descriptions-item label="仓库">{{ detail.warehouseCode || '—' }}</el-descriptions-item>
          <el-descriptions-item label="作业库位">{{ detail.locationCode }}</el-descriptions-item>
          <el-descriptions-item label="箱数">{{ detail.boxCount ?? '—' }}</el-descriptions-item>
          <el-descriptions-item label="优先级">{{ detail.priority || '中' }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.deadlineTime" label="截止时间">
            {{ fmt(detail.deadlineTime) }}
          </el-descriptions-item>
          <el-descriptions-item label="接入时间">{{ fmt(detail.accessTime) }}</el-descriptions-item>
          <el-descriptions-item label="最后更新">{{ fmt(detail.updatedAt) }}</el-descriptions-item>
          <el-descriptions-item label="备注" :span="2">{{ detail.remark || '—' }}</el-descriptions-item>
        </el-descriptions>

        <div class="sub-hd">
          <span>拆出的机器人任务（{{ subTasks.length }}）</span>
          <el-button link type="primary" size="small" @click="gotoRobotTasks(detail.taskNo)">
            在机器人任务中查看
          </el-button>
        </div>

        <el-table v-loading="subLoading" :data="subTasks" border size="small" empty-text="该订单尚未拆分机器人任务">
          <el-table-column label="机器人编码" width="100">
            <template #default="{ row }">
              <span class="mono">{{ row.robotCode || '待分派' }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="taskType" label="类型" width="90" />
          <el-table-column label="起点 → 终点" min-width="140">
            <template #default="{ row }">
              <span class="mono">{{ row.fromPoint || '—' }}</span>
              <span class="sub"> → </span>
              <span class="mono">{{ row.toPoint || '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="status" label="状态" width="90" />
        </el-table>
      </template>
    </el-drawer>
  </div>
</template>

<style scoped>
.link { color: var(--wcs-primary); cursor: pointer; }
.link:hover { text-decoration: underline; }
.pri { font-size: 12px; color: var(--wcs-text); }
.pri.hi { color: #f53f3f; font-weight: 600; }
.pri.lo { color: var(--wcs-sub); }
.card-head .hint b { font-weight: 600; margin-left: 10px; }
.card-head .hint b.ok { color: #00b42a; }
.card-head .hint b.on { color: var(--wcs-primary); }
.card-head .hint b.warn { color: #ff7d00; }
.card-head .hint b.off { color: #a9b0bc; }
.sub-hd {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 16px 0 8px;
  font-size: 13px;
  color: var(--wcs-text);
}
</style>
