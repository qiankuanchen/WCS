<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { robotTaskApi, taskApi, taskStatsApi } from '@/api/task'
import { TASK_TYPE_OPTIONS } from '@/types/domain'
import type { RobotTaskVO, TaskPoolStats, TaskVO } from '@/types/domain'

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
const TASK_TYPES = [...TASK_TYPE_OPTIONS]
const PRIORITIES = ['紧急', '普通']
const REPORT_STATUS = ['未回报', '已回报', '回报失败']
const TASK_STATUS = ['待执行', '执行中', '已完成', '已取消']

/* ---------------- 列显示自定义：选择的列持久化到 localStorage ---------------- */
interface ColDef {
  key: string
  label: string
  /** 默认是否显示 */
  def: boolean
}

const COLUMN_DEFS: ColDef[] = [
  { key: 'taskNo', label: 'WCS 订单号', def: true },
  { key: 'externalNo', label: '外部订单号', def: false },
  { key: 'source', label: '来源', def: false },
  { key: 'taskType', label: '任务类型', def: true },
  { key: 'warehouseCode', label: '仓库', def: false },
  { key: 'locationCode', label: '起点库位', def: true },
  { key: 'targetLocationCode', label: '终点库位', def: true },
  { key: 'cargoType', label: '整箱/整托', def: true },
  { key: 'boxCount', label: '件数', def: true },
  { key: 'unitWeightKg', label: '整箱/整托重量(kg)', def: false },
  { key: 'spec', label: '规格(长宽高 mm)', def: false },
  { key: 'priority', label: '优先级', def: true },
  { key: 'deadlineTime', label: 'deadline', def: true },
  { key: 'accessTime', label: '接入时间', def: false },
  { key: 'reportStatus', label: '回报状态', def: false },
  { key: 'robotTaskCount', label: '机器人任务', def: true },
  { key: 'taskStatus', label: '任务状态', def: true }
]

const COL_STORAGE_KEY = 'wcs.taskPool.visibleCols'

function defaultCols(): string[] {
  return COLUMN_DEFS.filter((c) => c.def).map((c) => c.key)
}

const visibleCols = ref<string[]>(defaultCols())

function loadCols() {
  try {
    const raw = localStorage.getItem(COL_STORAGE_KEY)
    if (!raw) return
    const arr = JSON.parse(raw)
    if (Array.isArray(arr)) {
      // 只保留仍存在的键，避免历史配置里有已删除的列
      visibleCols.value = arr.filter((k: string) => COLUMN_DEFS.some((c) => c.key === k))
    }
  } catch {
    /* 配置损坏时用默认值 */
  }
}

function saveCols() {
  try {
    localStorage.setItem(COL_STORAGE_KEY, JSON.stringify(visibleCols.value))
  } catch {
    /* 忽略存储失败 */
  }
}

const col = (key: string) => visibleCols.value.includes(key)

function resetCols() {
  visibleCols.value = defaultCols()
  saveCols()
  ElMessage.success('已恢复默认列')
}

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
/** 重量：去掉无意义的 .00，保留实际精度 */
const fmtWeight = (w?: number) => (w == null ? '' : String(Number(w)))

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

async function doCancel(row: TaskVO) {
  try {
    await ElMessageBox.confirm(
      `取消任务 ${row.taskNo}？该订单下未结束的机器人任务会被一并取消（状态记为「已取消」· 系统取消），并自动回报上游系统。`,
      '取消任务',
      { type: 'warning', confirmButtonText: '确认取消', cancelButtonText: '再想想' }
    )
  } catch {
    return
  }
  running.value = row.taskNo
  try {
    await taskApi.cancel(row.taskNo)
    ElMessage.success('任务已取消，机器人任务已同步取消并回报上游')
    await Promise.all([load(), loadDayStats()])
  } catch {
    /* 提示已弹出 */
  } finally {
    running.value = ''
  }
}

/** 批量取消：逐条取消；每条会同步取消其未结束的机器人任务并回报上游，已结束的订单会被跳过 */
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
      `确认取消 ${nos.length} 条任务（${preview}${more}）？每条都会同步取消其未结束的机器人任务并回报上游；已完成 / 已取消的行会失败并提示原因，其余照常取消。`,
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
    await Promise.all([load(), loadDayStats()])
  } catch {
    /* 提示已弹出 */
  } finally {
    canceling.value = false
  }
}

/** 统计条：只统计今日入池的订单（后端聚合），不跟随筛选条件、不按当前页计算 */
const dayStats = ref<TaskPoolStats | null>(null)

async function loadDayStats() {
  try {
    dayStats.value = await taskStatsApi.pool()
  } catch {
    dayStats.value = null
  }
}

const stats = computed(() => {
  const cls: Record<string, string> = {
    待执行: 'warn',
    执行中: 'on',
    已完成: 'ok',
    已取消: 'off'
  }
  return (dayStats.value?.rows ?? []).map((r) => ({
    label: r.status,
    value: r.count,
    cls: cls[r.status] || 'off'
  }))
})

onMounted(() => {
  loadCols()
  load()
  loadDayStats()
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>任务池
        <PageTip :width="520">
          <b>数据来源：</b>上游 WMS 下发与手动建单（含 Excel 导入）的 WCS 订单先入任务池，再按现场情况拆成机器人任务派给设备；
          一个订单可拆多个机器人任务。任务入池后不一定立即拆分——现场无可用机器人时会保持「待执行」等待分派。<br />
          <b>关键字段：</b>起点库位（取货点）与终点库位（放货点）分开两列，不能只取货不放货；所属仓库按起点库位带出。<br />
          <b>重量与规格：</b>「整箱/整托重量(kg)」是单件重量（一件 = 1 箱或 1 托）；「规格(长宽高 mm)」按长×宽×高填写，如 600×400×300；两者均由上游下发（重量非必填）。<br />
          <b>码垛规则：</b>一趟内全部任务都带重量时，按「重不压轻」排序装载（重件先装在下层）；只要有一条缺重量，本趟不执行该规则，派车记录里会注明。<br />
          <b>优先级：</b>只有「紧急 / 普通」两档，默认普通；派车时紧急优先，同档按 deadline 近、接入时间早排序。<br />
          <b>deadline 与回报：</b>deadline（截止时间）上游 / 导入带值才显示，无值留空；
          回报状态由系统与上游交互后自动维护，失败的重试在「日志管理 → 接口交互记录」里操作。<br />
          <b>取消：</b>只对未结束的订单开放（待执行 / 执行中）；取消时该订单下未结束的机器人任务会一并置为「已取消」（系统取消，区别于人工点的「人工取消」），随后自动回报上游，失败可在「接口交互记录」里重试。<br />
          <b>整箱 / 整托：</b>承载单位决定可派机型——K200 只做整箱，K1000 等重载机型可整托；整托任务不会被派给只支持整箱的机型。<br />
          <b>数据范围：</b>只显示起点库位属于当前登录人「可见仓库」的订单。<br />
          <b>顶部统计：</b>只统计今日入池（按入池时间）的订单，按任务状态分组，不受下方筛选条件影响。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="card-head">
        <span class="hint">
          <span class="today-hd">
            今日入池 <b class="on">{{ dayStats?.total ?? 0 }}</b> 单
            <span v-if="dayStats" class="sub"> · {{ dayStats.date }}</span>
          </span>
          <span v-if="dayStats && dayStats.total === 0" class="sub">今日暂无入池订单</span>
          <template v-else>
            <template v-for="s in stats" :key="s.label">
              <b :class="s.cls">{{ s.value }}</b> {{ s.label }}
            </template>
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
          <el-popover placement="bottom-end" :width="300" trigger="click">
            <template #reference>
              <el-button>字段显示<span class="sub">（{{ visibleCols.length }}）</span></el-button>
            </template>
            <div class="col-set">
              <div class="col-set-hd">
                <span>勾选要在列表显示的字段</span>
                <el-button link type="primary" size="small" @click="resetCols">恢复默认</el-button>
              </div>
              <el-checkbox-group v-model="visibleCols" class="col-set-body" @change="saveCols">
                <el-checkbox v-for="c in COLUMN_DEFS" :key="c.key" :value="c.key">{{ c.label }}</el-checkbox>
              </el-checkbox-group>
            </div>
          </el-popover>
          <el-button
            v-perm="'BTN:P01:EDIT'"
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
        <el-table-column v-if="col('taskNo')" label="WCS 订单号" width="185">
          <template #default="{ row }">
            <span class="mono">{{ row.taskNo }}</span>
          </template>
        </el-table-column>
        <el-table-column v-if="col('externalNo')" prop="externalNo" label="外部订单号" width="140">
          <template #default="{ row }">{{ row.externalNo || '—' }}</template>
        </el-table-column>
        <el-table-column v-if="col('source')" prop="source" label="来源" width="100" />
        <el-table-column v-if="col('taskType')" prop="taskType" label="任务类型" width="110" />
        <el-table-column v-if="col('warehouseCode')" prop="warehouseCode" label="仓库" width="90" />
        <el-table-column v-if="col('locationCode')" label="起点库位" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="mono">{{ row.locationCode }}</span>
          </template>
        </el-table-column>
        <el-table-column v-if="col('targetLocationCode')" label="终点库位" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.targetLocationCode" class="mono">{{ row.targetLocationCode }}</span>
            <span v-else class="sub">—</span>
          </template>
        </el-table-column>
        <el-table-column v-if="col('cargoType')" label="整箱/整托" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="row.cargoType === '整托' ? 'warning' : 'info'" effect="plain">
              {{ row.cargoType || '整箱' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column v-if="col('boxCount')" prop="boxCount" label="件数" width="80" align="right" />
        <el-table-column v-if="col('unitWeightKg')" label="整箱/整托重量(kg)" width="140" align="right">
          <template #default="{ row }">
            <span v-if="row.unitWeightKg != null" class="mono">{{ fmtWeight(row.unitWeightKg) }}</span>
            <span v-else class="sub" title="上游未下发重量：派车时不执行「重不压轻」码垛规则">未填</span>
          </template>
        </el-table-column>
        <el-table-column v-if="col('spec')" label="规格(长宽高 mm)" min-width="170" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.spec" class="mono">{{ row.spec }}</span>
            <span v-else class="sub">—</span>
          </template>
        </el-table-column>
        <el-table-column v-if="col('priority')" label="优先级" width="80">
          <template #default="{ row }">
            <span :class="['pri', row.priority === '紧急' ? 'urgent' : '']">
              {{ row.priority || '普通' }}
            </span>
          </template>
        </el-table-column>
        <el-table-column v-if="col('deadlineTime')" label="deadline" width="140">
          <template #default="{ row }">
            <span v-if="row.deadlineTime" class="mono">{{ fmtDeadline(row.deadlineTime) }}</span>
          </template>
        </el-table-column>
        <el-table-column v-if="col('accessTime')" label="接入时间" width="140">
          <template #default="{ row }">{{ fmt(row.accessTime) }}</template>
        </el-table-column>
        <el-table-column v-if="col('reportStatus')" label="回报状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="reportType(row.reportStatus)">{{ row.reportStatus }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column v-if="col('robotTaskCount')" label="机器人任务" width="110">
          <template #default="{ row }">
            <a v-if="row.robotTaskCount" class="link" @click="gotoRobotTasks(row.taskNo)">
              {{ row.robotTaskCount }} 个
            </a>
            <span v-else class="sub">未拆分</span>
          </template>
        </el-table-column>
        <el-table-column v-if="col('taskStatus')" label="任务状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="statusType(row.taskStatus)">{{ row.taskStatus }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">详情</el-button>
            <el-button link type="danger" v-perm="'BTN:P01:EDIT'" :disabled="row.taskStatus === '已完成' || row.taskStatus === '已取消'" @click="doCancel(row)">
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
          <el-descriptions-item label="起点库位">{{ detail.locationCode }}</el-descriptions-item>
          <el-descriptions-item label="终点库位">{{ detail.targetLocationCode || '—' }}</el-descriptions-item>
          <el-descriptions-item label="整箱/整托">{{ detail.cargoType || '整箱' }}</el-descriptions-item>
          <el-descriptions-item label="整箱/整托重量(kg)">
            {{ detail.unitWeightKg != null ? fmtWeight(detail.unitWeightKg) : '—' }}
          </el-descriptions-item>
          <el-descriptions-item label="规格(长宽高 mm)">{{ detail.spec || '—' }}</el-descriptions-item>
          <el-descriptions-item label="件数">{{ detail.boxCount ?? '—' }}</el-descriptions-item>
          <el-descriptions-item label="优先级">{{ detail.priority || '普通' }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.deadlineTime" label="deadline">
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
.pri { font-size: 12px; color: var(--wcs-sub); }
.pri.urgent { color: #f53f3f; font-weight: 600; }
.card-head .hint b { font-weight: 600; margin-left: 10px; }
.card-head .hint b.ok { color: #00b42a; }
.card-head .hint b.on { color: var(--wcs-primary); }
.card-head .hint b.warn { color: #ff7d00; }
.card-head .hint b.off { color: #a9b0bc; }
/* 今日统计头：与状态分布之间用竖线分隔，避免读成同一组数字 */
.today-hd { padding-right: 10px; margin-right: 2px; border-right: 1px solid var(--wcs-border, #e5e6eb); }
.sub-hd {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 16px 0 8px;
  font-size: 13px;
  color: var(--wcs-text);
}
/* 字段显示设置 */
.col-set-hd {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
  font-size: 12px;
  color: var(--wcs-sub);
}
.col-set-body {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 2px 8px;
}
</style>
