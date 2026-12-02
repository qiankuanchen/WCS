<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { robotApi } from '@/api/robot'
import { robotModelApi } from '@/api/robotModel'
import { dashboardApi, type DashboardUsage } from '@/api/dashboard'
import { jobLogApi, robotTaskApi, taskApi } from '@/api/task'
import type { JobLogRow, Robot, RobotTaskVO, TaskVO } from '@/types/domain'

type Range = 'today' | '7d' | '30d' | 'custom'
type DetailKey = 'state' | 'usage' | 'task' | 'rt' | 'fault'

const RANGE_OPTIONS: { k: Range; t: string }[] = [
  { k: 'today', t: '今日' },
  { k: '7d', t: '近 7 日' },
  { k: '30d', t: '近 30 日' }
]

const range = ref<Range>('today')
const customFrom = ref('')
const customTo = ref('')
const loading = ref(false)
const asOf = ref('')
const detailVisible = ref(false)
const detailKey = ref<DetailKey>('state')

/* ---------------- 数据 ---------------- */
const robots = ref<Robot[]>([])
const modelNames = ref<Record<string, string>>({})
const tasks = ref<TaskVO[]>([])
const robotTasks = ref<RobotTaskVO[]>([])
const errorLogs = ref<JobLogRow[]>([])
const usage = ref<DashboardUsage | null>(null)

const DETAIL_TITLES: Record<DetailKey, string> = {
  state: '状态 · 电量 · 注册',
  usage: '使用率 · 闲忙（按状态时长累计）',
  task: '任务统计',
  rt: '机器人任务',
  fault: '故障率'
}

const ymd = (d: Date) =>
  `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`

/** 区间：今日 / 近 7 日 / 近 30 日 / 自定义 */
const dateRange = computed(() => {
  const today = new Date()
  if (range.value === 'custom' && customFrom.value && customTo.value) {
    return { from: customFrom.value, to: customTo.value }
  }
  const to = new Date(today)
  const from = new Date(today)
  if (range.value === '7d') from.setDate(from.getDate() - 6)
  if (range.value === '30d') from.setDate(from.getDate() - 29)
  return { from: ymd(from), to: ymd(to) }
})

const rangeText = computed(() => {
  if (range.value === 'custom') return `${dateRange.value.from} ~ ${dateRange.value.to}`
  return range.value === 'today' ? '今日' : range.value === '7d' ? '近 7 日' : '近 30 日'
})

const rangeStart = computed(() => new Date(`${dateRange.value.from}T00:00:00`))
const rangeEnd = computed(() => new Date(`${dateRange.value.to}T23:59:59`))

const inRange = (t?: string | null) => {
  if (!t) return false
  const d = new Date(t.replace(' ', 'T'))
  return d >= rangeStart.value && d <= rangeEnd.value
}

/**
 * 拉取看板数据。
 * silent=true 用于定时静默刷新：不加 loading 遮罩、不清空旧数据，界面不跳动。
 */
async function load(silent = false) {
  if (!silent) loading.value = true
  try {
    // 单仓部署：本部署即一个仓库，接口不再传仓库条件，也不再对其它面板做二次范围过滤
    const usageData = await dashboardApi.usage({
      dateFrom: dateRange.value.from,
      dateTo: dateRange.value.to
    })

    const [robotPage, models, taskPage, rtPage, logPage] = await Promise.all([
      robotApi.page({ page: 1, size: 500 }),
      robotModelApi.list(),
      taskApi.page({ page: 1, size: 500 }),
      robotTaskApi.page({ page: 1, size: 500 }),
      jobLogApi.page({ page: 1, size: 200, level: 'ERROR' })
    ])

    robots.value = robotPage.records
    modelNames.value = Object.fromEntries(models.map((m) => [m.code, m.name]))
    tasks.value = taskPage.records
    robotTasks.value = rtPage.records
    errorLogs.value = logPage.records
    usage.value = usageData
    const now = new Date()
    asOf.value = `${now.toLocaleDateString('zh-CN')} ${now.toTimeString().slice(0, 5)}`
  } catch {
    // 静默刷新失败时保留上一屏数据，避免整页突然变空
    if (!silent) {
      robots.value = []
      tasks.value = []
      robotTasks.value = []
      errorLogs.value = []
      usage.value = null
    }
  } finally {
    if (!silent) loading.value = false
  }
}

/* ---------------- 实时快照（仅用于「当前运行态」柱状图） ---------------- */
const BUSY_STATES = ['作业中', '调度中', '充电']
const onlineRobots = computed(() => robots.value.filter((r) => r.online !== false))
const offlineCount = computed(() => robots.value.length - onlineRobots.value.length)
const lowBattery = computed(() => onlineRobots.value.filter((r) => (r.battery ?? 100) < 20).length)

const STATE_ROWS = [
  { k: '作业中', c: '#1e5eff' },
  { k: '调度中', c: '#6c9bff' },
  { k: '充电', c: '#ff9a2e' },
  { k: '空闲', c: '#00b42a' },
  { k: '异常', c: '#f53f3f' },
  { k: '离线', c: '#c9cdd4' }
]
const stateRows = computed(() =>
  STATE_ROWS.map((s) => ({
    ...s,
    n:
      s.k === '离线'
        ? offlineCount.value
        : robots.value.filter((r) => r.online !== false && r.runState === s.k).length
  }))
)
const stateMax = computed(() => Math.max(1, ...stateRows.value.map((s) => s.n)))

const BATTERY_ROWS = [
  { k: '0-20%', min: 0, max: 20, c: '#f53f3f' },
  { k: '20-40%', min: 20, max: 40, c: '#ff7d00' },
  { k: '40-60%', min: 40, max: 60, c: '#1e5eff' },
  { k: '60-80%', min: 60, max: 80, c: '#00b42a' },
  { k: '80-100%', min: 80, max: 101, c: '#00a854' }
]
const batteryRows = computed(() =>
  BATTERY_ROWS.map((b) => ({
    ...b,
    n: robots.value.filter((r) => (r.battery ?? 0) >= b.min && (r.battery ?? 0) < b.max).length
  }))
)
const batteryTotal = computed(() => Math.max(1, robots.value.length))

const modelName = (code?: string | null) => (code ? modelNames.value[code] || code : '未配置机型')

const modelAgg = computed(() => {
  const map = new Map<string, { code: string; reg: number; on: number; busy: number; idle: number; off: number }>()
  for (const r of robots.value) {
    const key = r.modelCode || '未配置机型'
    const cell = map.get(key) || { code: key, reg: 0, on: 0, busy: 0, idle: 0, off: 0 }
    cell.reg += 1
    if (r.online === false) {
      cell.off += 1
    } else {
      cell.on += 1
      if (BUSY_STATES.includes(r.runState)) cell.busy += 1
      else if (r.runState !== '异常') cell.idle += 1
    }
    map.set(key, cell)
  }
  return [...map.values()]
    .sort((a, b) => b.reg - a.reg)
    .map((c) => ({ ...c, name: modelName(c.code), rate: c.on ? (c.busy / c.on) * 100 : 0 }))
})

/* ---------------- 闲忙：状态时长累计（后端聚合） ---------------- */
const usageStates = computed(() => usage.value?.states ?? [])
const usageTotalSec = computed(() => usageStates.value.reduce((s, x) => s + x.sec, 0))
const usageRate = computed(() => usage.value?.usageRate ?? 0)
const STATE_COLOR: Record<string, string> = {
  空闲: '#00b42a',
  调度中: '#6c9bff',
  作业中: '#1e5eff',
  充电: '#ff9a2e',
  离线: '#c9cdd4',
  异常: '#f53f3f'
}
const hourText = (sec: number) => `${(sec / 3600).toFixed(1)} h`
const usageModels = computed(() => [...(usage.value?.byModel ?? [])].sort((a, b) => b.usageRate - a.usageRate))
const usageRobots = computed(() => usage.value?.byRobot ?? [])

/* ---------------- WCS 订单 ---------------- */
const periodOrders = computed(() => tasks.value.filter((t) => inRange(t.updatedAt)))
const orderTotal = computed(() => periodOrders.value.length)

function groupBy<T>(list: T[], pick: (x: T) => string) {
  const map = new Map<string, number>()
  for (const x of list) {
    const k = pick(x) || '未填写'
    map.set(k, (map.get(k) || 0) + 1)
  }
  return [...map.entries()].map(([k, n]) => ({ k, n })).sort((a, b) => b.n - a.n)
}

/**
 * 来源简称：卡片与详情空间有限，「上游系统 · WMS」「Excel 导入」这类全称太长，
 * 统一收成 WMS / 导入 / 人工建单，避免出现一长串多余的字。
 */
function sourceShort(raw?: string) {
  const s = (raw || '').trim()
  if (!s) return '未填写'
  if (s.includes('WMS') || s.includes('上游')) return 'WMS'
  if (s.includes('导入')) return '导入'
  if (s.includes('人工')) return '人工建单'
  return s
}

const orderByKind = computed(() => groupBy(periodOrders.value, (t) => t.taskType))
const orderBySrc = computed(() => groupBy(periodOrders.value, (t) => sourceShort(t.source)))
const orderByRep = computed(() => groupBy(periodOrders.value, (t) => t.reportStatus))

/** 任务类型环形图（conic-gradient 分段） */
const KIND_COLORS = ['#1e5eff', '#00b42a', '#ff7d00', '#7b61ff', '#f53f3f', '#86909c']
const donut = computed(() => {
  const list = orderByKind.value
  const total = list.reduce((s, x) => s + x.n, 0) || 1
  let acc = 0
  const segs = list.map((x, i) => {
    const from = (acc / total) * 360
    acc += x.n
    const to = (acc / total) * 360
    return { ...x, color: KIND_COLORS[i % KIND_COLORS.length], from, to }
  })
  return { segs, total }
})
const donutStyle = computed(() => {
  if (!donut.value.segs.length) return { background: '#f2f4f8' }
  const parts = donut.value.segs.map((s) => `${s.color} ${s.from}deg ${s.to}deg`)
  return { background: `conic-gradient(${parts.join(',')})` }
})

/* ---------------- 机器人任务 ---------------- */
const periodRt = computed(() => robotTasks.value.filter((t) => inRange(t.updatedAt)))
const rtTotal = computed(() => periodRt.value.length)
const RT_ROWS = [
  { k: '已完成', c: '#00b42a' },
  { k: '人工完成', c: '#7b61ff' },
  { k: '已取消', c: '#86909c' },
  { k: '执行中', c: '#1e5eff' },
  { k: '待分派', c: '#ff7d00' },
  { k: '已分派', c: '#ff9a2e' },
  { k: '已挂起', c: '#f53f3f' },
  { k: '异常', c: '#cb2634' }
]
const rtRows = computed(() => RT_ROWS.map((s) => ({ ...s, n: periodRt.value.filter((t) => t.status === s.k).length })))
const rtByType = computed(() => groupBy(periodRt.value, (t) => t.taskType || ''))
const DONE_STATES = ['已完成', '人工完成']
const WIP_STATES = ['待分派', '已分派', '执行中', '已挂起']
const rtDone = computed(() => periodRt.value.filter((t) => DONE_STATES.includes(t.status)).length)
const rtWip = computed(() => periodRt.value.filter((t) => WIP_STATES.includes(t.status)).length)
const doneRate = computed(() => (rtTotal.value ? (rtDone.value / rtTotal.value) * 100 : 0))

/* ---------------- 故障 ---------------- */
const faultCount = computed(() => periodRt.value.filter((t) => t.status === '异常').length)
const faultRate = computed(() => (rtTotal.value ? (faultCount.value / rtTotal.value) * 100 : 0))
const robotModelMap = computed(() => Object.fromEntries(robots.value.map((r) => [r.code, r.modelCode])))
const modelOfTask = (t: RobotTaskVO) => (t.robotCode ? robotModelMap.value[t.robotCode] : '') || '未指派机型'
const faultByModel = computed(() => {
  const map = new Map<string, { code: string; run: number; faults: number; tasks: number }>()
  for (const m of modelAgg.value) map.set(m.code, { code: m.code, run: m.reg, faults: 0, tasks: 0 })
  for (const t of periodRt.value) {
    const key = modelOfTask(t)
    const cell = map.get(key) || { code: key, run: 0, faults: 0, tasks: 0 }
    cell.tasks += 1
    if (t.status === '异常') cell.faults += 1
    map.set(key, cell)
  }
  return [...map.values()]
    .sort((a, b) => b.tasks - a.tasks)
    .map((c) => ({ ...c, name: modelName(c.code), rate: c.tasks ? (c.faults / c.tasks) * 100 : 0 }))
})

/** 故障趋势：区间逐日异常任务数（曲线图） */
const trendDays = computed(() => {
  const from = new Date(rangeStart.value)
  const to = new Date(rangeEnd.value)
  const diff = Math.round((to.getTime() - from.getTime()) / 86400000) + 1
  return Math.min(Math.max(diff, 1), 31)
})
const faultTrend = computed(() => {
  const days: { d: string; n: number; label: string }[] = []
  const base = new Date(rangeEnd.value)
  base.setHours(0, 0, 0, 0)
  for (let i = trendDays.value - 1; i >= 0; i--) {
    const d = new Date(base)
    d.setDate(d.getDate() - i)
    days.push({
      d: `${d.getMonth() + 1}-${String(d.getDate()).padStart(2, '0')}`,
      label: `${d.getMonth() + 1}/${d.getDate()}`,
      n: 0
    })
  }
  const idx = new Map(days.map((x, i) => [x.d, i]))
  for (const t of robotTasks.value) {
    if (t.status !== '异常' || !t.updatedAt) continue
    const d = new Date(t.updatedAt.replace(' ', 'T'))
    const i = idx.get(`${d.getMonth() + 1}-${String(d.getDate()).padStart(2, '0')}`)
    if (i !== undefined) days[i].n += 1
  }
  return days
})
const trendMax = computed(() => Math.max(1, ...faultTrend.value.map((x) => x.n)))

/** 曲线坐标（viewBox 320×100） */
const lineChart = computed(() => {
  const pts = faultTrend.value
  const w = 320
  const h = 100
  const pad = 6
  if (!pts.length) return { line: '', area: '', dots: [] as { x: number; y: number; n: number }[], w, h }
  const step = pts.length > 1 ? (w - pad * 2) / (pts.length - 1) : 0
  const coords = pts.map((p, i) => ({
    x: pad + i * step,
    y: h - pad - (p.n / trendMax.value) * (h - pad * 2),
    n: p.n
  }))
  let line = `M ${coords[0].x.toFixed(1)} ${coords[0].y.toFixed(1)}`
  for (let i = 1; i < coords.length; i++) {
    const prev = coords[i - 1]
    const cur = coords[i]
    const cx = (prev.x + cur.x) / 2
    line += ` Q ${prev.x.toFixed(1)} ${prev.y.toFixed(1)} ${cx.toFixed(1)} ${((prev.y + cur.y) / 2).toFixed(1)}`
    line += ` T ${cur.x.toFixed(1)} ${cur.y.toFixed(1)}`
  }
  const area = `${line} L ${coords[coords.length - 1].x.toFixed(1)} ${h} L ${coords[0].x.toFixed(1)} ${h} Z`
  return { line, area, dots: coords, w, h }
})

const recentErrors = computed(() => errorLogs.value.filter((l) => inRange(l.logTime)).slice(0, 8))

const openDetail = (k: DetailKey) => {
  detailKey.value = k
  detailVisible.value = true
}

const pct = (n: number) => `${n.toFixed(1)}%`

/* ---------------- 自动刷新：每 5 s 静默刷新，不闪遮罩、不清空数据 ---------------- */
let timer: ReturnType<typeof setInterval> | undefined
onMounted(async () => {
  await load()
  timer = setInterval(() => load(true), 5_000)
})
onUnmounted(() => {
  if (timer) clearInterval(timer)
})

watch([range, customFrom, customTo], () => {
  if (range.value === 'custom' && (!customFrom.value || !customTo.value)) return
  load()
})
</script>

<template>
  <div class="page dash">
    <div class="page-head">
      <div class="hd-row">
        <div>
          <h1>运营仪表盘
        <PageTip :width="520">
          全仓机器人、任务与故障的运营总览：注册与在线、电量、<b>闲忙使用率（按状态时长累计）</b>、
          任务与机器人任务分布、故障率；口径与机器人管理 / 任务池 / 机器人任务 / 作业日志一致。<br />
          <b>单仓部署：</b>只统计本机部署仓库的数据，不提供仓库切换。
        </PageTip></h1>
        </div>
        <div class="hd-right">
          <div class="chips">
            <button
              v-for="r in RANGE_OPTIONS"
              :key="r.k"
              class="chip"
              :class="{ act: range === r.k }"
              @click="range = r.k"
            >
              {{ r.t }}
            </button>
            <el-date-picker
              v-model="customFrom"
              type="date"
              placeholder="开始日"
              value-format="YYYY-MM-DD"
              size="small"
              style="width: 124px"
              @change="range = 'custom'"
            />
            <span class="sub">至</span>
            <el-date-picker
              v-model="customTo"
              type="date"
              placeholder="结束日"
              value-format="YYYY-MM-DD"
              size="small"
              style="width: 124px"
              @change="range = 'custom'"
            />
          </div>
          <div class="meta">
            统计截止 <b>{{ asOf || '—' }}</b> · 每 5 s 静默刷新
            <el-button link type="primary" :loading="loading" @click="load()">刷新</el-button>
          </div>
        </div>
      </div>
    </div>

    <div v-loading="loading" class="dash-body">
      <div class="kpis">
        <div class="kpi" style="--kc: #1e5eff">
          <div class="lb">
            <span class="dot" />在册机器人
            <el-tooltip content="在册 = 机器人台账台数；低电 = 电量低于 20% 的台数" placement="top">
              <span class="info">i</span>
            </el-tooltip>
          </div>
          <div class="vv">{{ robots.length }}<i>台</i></div>
          <div class="sb">在线 {{ onlineRobots.length }} 台 · 离线 {{ offlineCount }} 台 · 低电 {{ lowBattery }} 台</div>
        </div>
        <div class="kpi" style="--kc: #00b42a">
          <div class="lb">
            <span class="dot" />使用率（时长）
            <el-tooltip
              content="使用率 = 区间内（作业中 + 调度中 + 充电）累计时长 ÷（忙 + 闲）累计时长；离线与异常不计入分母"
              placement="top"
            >
              <span class="info">i</span>
            </el-tooltip>
          </div>
          <div class="vv">{{ pct(usageRate) }}</div>
          <div class="sb">
            忙 {{ hourText(usage?.busySec ?? 0) }} · 闲 {{ hourText(usage?.idleSec ?? 0) }} · {{ rangeText }}累计
          </div>
        </div>
        <div class="kpi" style="--kc: #ff7d00">
          <div class="lb">
            <span class="dot" />任务完成率
            <el-tooltip content="完成率 =（已完成 + 人工完成）÷ 区间机器人任务数" placement="top">
              <span class="info">i</span>
            </el-tooltip>
          </div>
          <div class="vv">{{ pct(doneRate) }}</div>
          <div class="sb">完成 + 人工 {{ rtDone }} / {{ rangeText }}机器人任务 {{ rtTotal }} 条</div>
        </div>
        <div class="kpi" style="--kc: #f53f3f">
          <div class="lb">
            <span class="dot" />任务故障率
            <el-tooltip content="故障率 = 故障次数 ÷ 机器人任务数，故障按任务状态「异常」计" placement="top">
              <span class="info">i</span>
            </el-tooltip>
          </div>
          <div class="vv">{{ pct(faultRate) }}</div>
          <div class="sb">异常 {{ faultCount }} 条 / 机器人任务 {{ rtTotal }} 条</div>
        </div>
      </div>

      <div class="dgrid">
        <!-- ① 柱状图：当前运行态 + 电量分段 -->
        <section class="dcard c3" style="--cc: #1e5eff" @click="openDetail('state')">
          <div class="dh">
            <h3>
              <i class="cbar" />状态 · 电量 · 注册
              <el-tooltip content="柱状图为当前时刻运行态分布（实时快照），下方为电量分段与机型注册" placement="top">
                <span class="info">i</span>
              </el-tooltip>
            </h3>
            <span class="more">详情 ›</span>
          </div>
          <div class="dsec">当前运行态（实时）</div>
          <div class="vchart">
            <div v-for="s in stateRows" :key="s.k" class="vcol" :title="`${s.k} ${s.n} 台`">
              <span class="vnum">{{ s.n }}</span>
              <div class="vtrack">
                <div
                  class="vbar"
                  :style="{ height: Math.max((s.n / stateMax) * 100, s.n ? 6 : 2) + '%', background: s.c }"
                />
              </div>
              <span class="vlab">{{ s.k }}</span>
            </div>
          </div>
          <div class="dsec">电量分布</div>
          <div class="battery-bar">
            <div
              v-for="b in batteryRows"
              :key="b.k"
              class="bb-seg"
              :style="{ width: (b.n / batteryTotal) * 100 + '%', background: b.c }"
              :title="`${b.k} · ${b.n} 台`"
            />
          </div>
          <div class="legend">
            <span v-for="b in batteryRows" :key="b.k"><i :style="{ background: b.c }" />{{ b.k }} {{ b.n }}</span>
          </div>
          <table class="mini">
            <thead>
              <tr><th>机型</th><th class="r">在册</th><th class="r">在线</th><th class="r">在用</th></tr>
            </thead>
            <tbody>
              <tr v-for="m in modelAgg" :key="m.code">
                <td class="ell" :title="m.name">{{ m.name }}</td>
                <td class="r">{{ m.reg }}</td>
                <td class="r">{{ m.on }}</td>
                <td class="r">{{ m.busy }}</td>
              </tr>
              <tr v-if="!modelAgg.length"><td colspan="4" class="empty">暂无机器人</td></tr>
            </tbody>
          </table>
        </section>

        <!-- ② 横向进度条：闲忙（状态时长累计） -->
        <section class="dcard c3" style="--cc: #00b42a" @click="openDetail('usage')">
          <div class="dh">
            <h3>
              <i class="cbar" />使用率 · 闲忙（时长累计）
              <el-tooltip
                content="统计区间内每台机器人各运行态的持续时长累计；忙 = 作业中 + 调度中 + 充电，闲 = 空闲，离线/异常单列"
                placement="top"
              >
                <span class="info">i</span>
              </el-tooltip>
            </h3>
            <span class="more">详情 ›</span>
          </div>
          <div class="dsec">
            {{ rangeText }} · {{ usage?.days ?? 0 }} 天累计
            <b class="big">{{ pct(usageRate) }}</b>
          </div>
          <div class="stack">
            <div
              v-for="s in usageStates"
              :key="s.state"
              class="stack-seg"
              :style="{
                width: (usageTotalSec ? (s.sec / usageTotalSec) * 100 : 0) + '%',
                background: STATE_COLOR[s.state] || '#86909c'
              }"
              :title="`${s.state} ${hourText(s.sec)}（${s.ratio}%）`"
            />
          </div>
          <div class="hrows">
            <div v-for="s in usageStates" :key="s.state" class="hrow">
              <span class="hname"><i :style="{ background: STATE_COLOR[s.state] || '#86909c' }" />{{ s.state }}</span>
              <div class="htrack">
                <div
                  class="hfill"
                  :style="{
                    width: (usageTotalSec ? (s.sec / usageTotalSec) * 100 : 0) + '%',
                    background: STATE_COLOR[s.state] || '#86909c'
                  }"
                />
              </div>
              <span class="hval">{{ hourText(s.sec) }} · {{ s.ratio }}%</span>
            </div>
            <div v-if="!usageStates.length" class="empty">区间内暂无状态时长数据</div>
          </div>
        </section>

        <!-- ③ 环形图：任务类型 -->
        <section class="dcard c3" style="--cc: #ff7d00" @click="openDetail('task')">
          <div class="dh">
            <h3>
              <i class="cbar" />任务统计
              <el-tooltip content="统计区间内 WCS 订单；环图为任务类型占比，下方为回报状态与来源" placement="top">
                <span class="info">i</span>
              </el-tooltip>
            </h3>
            <span class="more">详情 ›</span>
          </div>
          <div class="dsec">{{ rangeText }} · WCS 订单 <b class="big">{{ orderTotal }}</b> 条</div>
          <div class="donut-wrap">
            <div class="donut" :style="donutStyle">
              <div class="donut-hole">
                <b>{{ orderTotal }}</b>
                <span>订单</span>
              </div>
            </div>
            <div class="donut-legend">
              <div v-for="s in donut.segs" :key="s.k" class="dl-row">
                <i :style="{ background: s.color }" />
                <span class="dl-k ell">{{ s.k }}</span>
                <span class="dl-n">{{ s.n }}</span>
              </div>
              <div v-if="!donut.segs.length" class="empty">无</div>
            </div>
          </div>
          <div class="dsec">按回报状态</div>
          <div class="rep-bars">
            <div v-for="x in orderByRep" :key="x.k" class="hrow">
              <span class="hname">{{ x.k }}</span>
              <div class="htrack">
                <div
                  class="hfill"
                  :style="{
                    width: (orderTotal ? (x.n / orderTotal) * 100 : 0) + '%',
                    background: x.k === '已回报' ? '#00b42a' : x.k === '回报失败' ? '#f53f3f' : '#ff7d00'
                  }"
                />
              </div>
              <span class="hval">{{ x.n }}</span>
            </div>
            <div v-if="!orderByRep.length" class="empty">无</div>
          </div>
          <div class="dsec">按来源</div>
          <div class="tags">
            <span v-for="x in orderBySrc" :key="x.k" class="tag info">{{ x.k }} <b>{{ x.n }}</b></span>
            <span v-if="!orderBySrc.length" class="empty">无</span>
          </div>
        </section>

        <!-- ④ 堆叠进度条 + 标签：机器人任务 -->
        <section class="dcard c3" style="--cc: #1e5eff" @click="openDetail('rt')">
          <div class="dh">
            <h3>
              <i class="cbar" />机器人任务
              <el-tooltip content="已完成 / 人工完成 / 已取消 按区间累计；执行中 / 待分派 / 挂起 为区间内出现的状态" placement="top">
                <span class="info">i</span>
              </el-tooltip>
            </h3>
            <span class="more">详情 ›</span>
          </div>
          <div class="dsec">
            {{ rangeText }} · 共 <b class="big">{{ rtTotal }}</b> 条（完成 {{ rtDone }} · 在途 {{ rtWip }}）
          </div>
          <div class="progress">
            <i class="pg-done" :style="{ width: (rtTotal ? (rtDone / rtTotal) * 100 : 0) + '%' }" />
            <i class="pg-wip" :style="{ width: (rtTotal ? (rtWip / rtTotal) * 100 : 0) + '%' }" />
          </div>
          <div class="tags">
            <span v-for="s in rtRows" :key="s.k" class="tag" :style="{ borderColor: s.c, color: s.c }">
              {{ s.k }} <b>{{ s.n }}</b>
            </span>
          </div>
        </section>

        <!-- ⑤ 曲线图：故障趋势 -->
        <section class="dcard c2" style="--cc: #f53f3f" @click="openDetail('fault')">
          <div class="dh">
            <h3>
              <i class="cbar" />故障率 · 趋势
              <el-tooltip content="曲线为区间内每日异常任务数；故障率 = 故障次数 ÷ 机器人任务数" placement="top">
                <span class="info">i</span>
              </el-tooltip>
            </h3>
            <span class="more">详情 ›</span>
          </div>
          <div class="frow">
            <div class="fnum">
              <b>{{ pct(faultRate) }}</b>
              <span>故障 {{ faultCount }} / 任务 {{ rtTotal }}</span>
            </div>
            <div class="fmodels">
              <div v-for="m in faultByModel" :key="m.code" class="hrow">
                <span class="hname ell" :title="m.name">{{ m.name }}</span>
                <div class="htrack"><div class="hfill red" :style="{ width: Math.min(m.rate, 100) + '%' }" /></div>
                <span class="hval">{{ m.faults }}/{{ m.tasks }}</span>
              </div>
              <div v-if="!faultByModel.length" class="empty">暂无数据</div>
            </div>
          </div>
          <div class="dsec">每日异常任务数（{{ trendDays }} 天）</div>
          <svg class="linechart" :viewBox="`0 0 ${lineChart.w} ${lineChart.h}`" preserveAspectRatio="none">
            <defs>
              <linearGradient id="faultArea" x1="0" y1="0" x2="0" y2="1">
                <stop offset="0%" stop-color="#f53f3f" stop-opacity="0.28" />
                <stop offset="100%" stop-color="#f53f3f" stop-opacity="0.02" />
              </linearGradient>
            </defs>
            <line
              v-for="i in 4"
              :key="i"
              :x1="0"
              :x2="lineChart.w"
              :y1="(lineChart.h / 4) * i"
              :y2="(lineChart.h / 4) * i"
              stroke="#f2f4f8"
              stroke-width="1"
            />
            <path :d="lineChart.area" fill="url(#faultArea)" />
            <path :d="lineChart.line" fill="none" stroke="#f53f3f" stroke-width="1.8" stroke-linejoin="round" />
            <circle
              v-for="(p, i) in lineChart.dots"
              :key="i"
              :cx="p.x"
              :cy="p.y"
              r="2.2"
              fill="#fff"
              stroke="#f53f3f"
              stroke-width="1.6"
            >
              <title>{{ faultTrend[i]?.d }} · {{ p.n }} 次</title>
            </circle>
          </svg>
          <div class="taxis">
            <span>{{ faultTrend[0]?.label }}</span>
            <span>合计 {{ faultTrend.reduce((s, x) => s + x.n, 0) }} 次</span>
            <span>{{ faultTrend[faultTrend.length - 1]?.label }}</span>
          </div>
        </section>
      </div>
    </div>

    <el-dialog v-model="detailVisible" :title="DETAIL_TITLES[detailKey]" width="840px">
      <div v-if="detailKey === 'state'">
        <table class="dtable">
          <thead>
            <tr>
              <th>机型</th><th class="r">在册</th><th class="r">在线</th><th class="r">在用</th>
              <th class="r">闲置</th><th class="r">离线</th><th class="r">使用率</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="m in modelAgg" :key="m.code">
              <td>{{ m.name }}<span class="mono sub">（{{ m.code }}）</span></td>
              <td class="r">{{ m.reg }}</td>
              <td class="r">{{ m.on }}</td>
              <td class="r">{{ m.busy }}</td>
              <td class="r">{{ m.idle }}</td>
              <td class="r">{{ m.off }}</td>
              <td class="r">{{ pct(m.rate) }}</td>
            </tr>
            <tr v-if="!modelAgg.length"><td colspan="7" class="empty">暂无机器人</td></tr>
          </tbody>
        </table>
      </div>

      <div v-else-if="detailKey === 'usage'">
        <div class="dsec">
          区间 {{ usage?.dateFrom }} ~ {{ usage?.dateTo }}（{{ usage?.days }} 天）；使用率 = 忙 ÷（忙 + 闲），离线与异常不计入分母
        </div>
        <table class="dtable">
          <thead>
            <tr>
              <th>机型</th><th class="r">台数</th><th class="r">忙(时长)</th><th class="r">闲(时长)</th>
              <th class="r">异常</th><th class="r">离线</th><th class="r">使用率</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="m in usageModels" :key="m.modelCode">
              <td>{{ m.modelName }}</td>
              <td class="r">{{ m.robotCount }}</td>
              <td class="r">{{ hourText(m.busySec) }}</td>
              <td class="r">{{ hourText(m.idleSec) }}</td>
              <td class="r">{{ hourText(m.faultSec) }}</td>
              <td class="r">{{ hourText(m.offlineSec) }}</td>
              <td class="r">{{ pct(m.usageRate) }}</td>
            </tr>
            <tr v-if="!usageModels.length"><td colspan="7" class="empty">暂无数据</td></tr>
          </tbody>
        </table>
        <div class="dsec">机器人明细（按忙时长排序）</div>
        <table class="dtable">
          <thead>
            <tr>
              <th>机器人</th><th>机型</th><th>区域</th><th class="r">作业中</th><th class="r">调度中</th>
              <th class="r">充电</th><th class="r">空闲</th><th class="r">使用率</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in usageRobots" :key="r.robotCode">
              <td><span class="mono">{{ r.robotCode }}</span> {{ r.robotName }}</td>
              <td>{{ r.modelName || '—' }}</td>
              <td>{{ r.floorArea || '—' }}</td>
              <td class="r">{{ hourText(r.stateSec['作业中'] || 0) }}</td>
              <td class="r">{{ hourText(r.stateSec['调度中'] || 0) }}</td>
              <td class="r">{{ hourText(r.stateSec['充电'] || 0) }}</td>
              <td class="r">{{ hourText(r.stateSec['空闲'] || 0) }}</td>
              <td class="r">{{ pct(r.usageRate) }}</td>
            </tr>
            <tr v-if="!usageRobots.length"><td colspan="8" class="empty">暂无数据</td></tr>
          </tbody>
        </table>
      </div>

      <div v-else-if="detailKey === 'task'">
        <div class="dsec">{{ rangeText }} · WCS 订单 {{ orderTotal }} 条</div>
        <div class="ov3">
          <div>
            <div class="tlabel">按任务类型</div>
            <table class="dtable">
              <tbody>
                <tr v-for="x in orderByKind" :key="x.k"><td>{{ x.k }}</td><td class="r">{{ x.n }}</td></tr>
              </tbody>
            </table>
          </div>
          <div>
            <div class="tlabel">按来源</div>
            <table class="dtable">
              <tbody>
                <tr v-for="x in orderBySrc" :key="x.k"><td>{{ x.k }}</td><td class="r">{{ x.n }}</td></tr>
              </tbody>
            </table>
          </div>
          <div>
            <div class="tlabel">按回报状态</div>
            <table class="dtable">
              <tbody>
                <tr v-for="x in orderByRep" :key="x.k"><td>{{ x.k }}</td><td class="r">{{ x.n }}</td></tr>
              </tbody>
            </table>
          </div>
        </div>
      </div>

      <div v-else-if="detailKey === 'rt'">
        <div class="dsec">{{ rangeText }} · 机器人任务 {{ rtTotal }} 条</div>
        <table class="dtable">
          <thead><tr><th>状态</th><th class="r">条数</th><th class="r">占比</th></tr></thead>
          <tbody>
            <tr v-for="s in rtRows" :key="s.k">
              <td>{{ s.k }}</td>
              <td class="r">{{ s.n }}</td>
              <td class="r">{{ rtTotal ? pct((s.n / rtTotal) * 100) : '—' }}</td>
            </tr>
          </tbody>
        </table>
        <div class="dsec">按任务类型</div>
        <table class="dtable">
          <tbody>
            <tr v-for="x in rtByType" :key="x.k"><td>{{ x.k }}</td><td class="r">{{ x.n }}</td></tr>
          </tbody>
        </table>
      </div>

      <div v-else-if="detailKey === 'fault'">
        <div class="dsec">故障率 = 故障次数 ÷ 机器人任务数；区间 {{ rangeText }}</div>
        <table class="dtable">
          <thead><tr><th>机型</th><th class="r">在册</th><th class="r">故障</th><th class="r">任务</th><th class="r">故障率</th></tr></thead>
          <tbody>
            <tr v-for="m in faultByModel" :key="m.code">
              <td>{{ m.name }}<span class="mono sub">（{{ m.code }}）</span></td>
              <td class="r">{{ m.run }}</td>
              <td class="r">{{ m.faults }}</td>
              <td class="r">{{ m.tasks }}</td>
              <td class="r">{{ pct(m.rate) }}</td>
            </tr>
            <tr v-if="!faultByModel.length"><td colspan="5" class="empty">暂无数据</td></tr>
          </tbody>
        </table>
        <div class="dsec">最近异常日志（ERROR）</div>
        <ul class="errlist">
          <li v-for="e in recentErrors" :key="e.id ?? e.logTime + e.content">
            <span class="etime mono">{{ (e.logTime || '').replace('T', ' ').slice(5, 16) }}</span>
            <span class="edev mono">{{ e.deviceCode || '—' }}</span>
            <span class="econt">{{ e.content }}</span>
          </li>
          <li v-if="!recentErrors.length" class="empty">本区间无 ERROR 级日志</li>
        </ul>
      </div>

      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.hd-row {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.hd-right {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 8px;
}

.chips {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;

  .chip {
    padding: 5px 14px;
    font-size: 12px;
    background: #fff;
    border: 1px solid #e9ecf2;
    border-radius: 6px;
    cursor: pointer;
    color: #4e5969;

    &.act {
      background: var(--wcs-primary, #1e5eff);
      border-color: var(--wcs-primary, #1e5eff);
      color: #fff;
    }
  }
}

.meta {
  font-size: 12px;
  color: #86909c;

  b {
    color: #1d2129;
    font-weight: 500;
  }
}

.dash-body {
  min-height: 220px;
}

.kpis {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  margin: 12px 0;

  @media (max-width: 1100px) {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  @media (max-width: 720px) {
    grid-template-columns: minmax(0, 1fr);
  }
}

.kpi {
  position: relative;
  background: #fff;
  border: 1px solid #e9ecf2;
  border-radius: 10px;
  padding: 14px 16px 14px 18px;
  overflow: hidden;

  &::before {
    content: '';
    position: absolute;
    left: 0;
    top: 0;
    bottom: 0;
    width: 3px;
    background: var(--kc, #1e5eff);
  }

  .lb {
    display: flex;
    align-items: center;
    gap: 6px;
    font-size: 12px;
    color: #86909c;
  }

  .dot {
    width: 6px;
    height: 6px;
    border-radius: 2px;
    background: var(--kc, #1e5eff);
  }

  .vv {
    margin-top: 5px;
    font-size: 23px;
    font-weight: 600;
    color: #1d2129;
    letter-spacing: -0.4px;

    i {
      margin-left: 3px;
      font-size: 12.5px;
      font-weight: 400;
      font-style: normal;
      color: #86909c;
    }
  }

  .sb {
    margin-top: 5px;
    font-size: 11px;
    color: #86909c;
    line-height: 1.45;
  }
}

.info {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 14px;
  height: 14px;
  border-radius: 50%;
  border: 1px solid #c9cdd4;
  color: #86909c;
  font-size: 10px;
  font-style: normal;
  cursor: help;
  user-select: none;
}

.dgrid {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 12px;

  .c3 {
    grid-column: span 2;
  }

  .c2 {
    grid-column: span 3;
  }

  /* 窄屏（侧栏展开 + 小窗口）卡片会被压到 100 多像素，改为逐级降列，保证内容可读 */
  @media (max-width: 1500px) {
    grid-template-columns: repeat(4, minmax(0, 1fr));

    .c3 {
      grid-column: span 2;
    }

    .c2 {
      grid-column: span 2;
    }
  }

  @media (max-width: 1100px) {
    grid-template-columns: repeat(2, minmax(0, 1fr));

    .c3,
    .c2 {
      grid-column: span 1;
    }
  }

  @media (max-width: 720px) {
    grid-template-columns: minmax(0, 1fr);

    .c3,
    .c2 {
      grid-column: span 1;
    }
  }
}

.dcard {
  background: #fff;
  border: 1px solid #e9ecf2;
  border-radius: 10px;
  padding: 13px 15px 14px;
  cursor: pointer;
  transition: border-color 0.16s, box-shadow 0.16s;

  &:hover {
    border-color: #c3d3ff;
    box-shadow: 0 6px 20px rgba(13, 23, 38, 0.08);
  }
}

.dh {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;

  h3 {
    display: flex;
    align-items: center;
    gap: 6px;
    margin: 0;
    font-size: 13.5px;
    font-weight: 600;
    color: #1d2129;
  }

  .more {
    font-size: 12px;
    color: #1e5eff;
    cursor: pointer;
    flex: none;
  }
}

.cbar {
  width: 3px;
  height: 12px;
  border-radius: 2px;
  background: var(--cc, #1e5eff);
  flex: none;
}

.dsec {
  margin: 12px 0 8px;
  font-size: 12px;
  color: #86909c;

  .big {
    margin-left: 4px;
    font-size: 16px;
    color: #1d2129;
  }
}

/* 柱状图 */
.vchart {
  display: flex;
  align-items: flex-end;
  gap: 6px;
  height: 116px;
  padding-top: 14px;
  border-bottom: 1px solid #f2f4f8;
}

.vcol {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  height: 100%;
  position: relative;

  .vnum {
    position: absolute;
    top: -14px;
    font-size: 11px;
    color: #4e5969;
  }

  .vtrack {
    flex: 1;
    width: 100%;
    display: flex;
    align-items: flex-end;
    justify-content: center;
  }

  .vbar {
    width: 60%;
    max-width: 26px;
    border-radius: 3px 3px 0 0;
    transition: height 0.3s;
  }

  .vlab {
    margin-top: 5px;
    font-size: 11px;
    color: #86909c;
    white-space: nowrap;
  }
}

/* 电量分段 */
.battery-bar {
  display: flex;
  height: 10px;
  border-radius: 5px;
  overflow: hidden;
  background: #f2f4f8;
}

.bb-seg {
  height: 100%;
}

.legend {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 6px;
  font-size: 11px;
  color: #86909c;

  i {
    display: inline-block;
    width: 7px;
    height: 7px;
    border-radius: 2px;
    margin-right: 4px;
  }
}

/* 堆叠横向条 */
.stack {
  display: flex;
  height: 12px;
  border-radius: 6px;
  overflow: hidden;
  background: #f2f4f8;
  margin-bottom: 10px;
}

.stack-seg {
  height: 100%;
}

.hrows,
.rep-bars {
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.hrow {
  display: grid;
  grid-template-columns: minmax(0, 88px) 1fr auto;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: #4e5969;

  .hname {
    display: flex;
    align-items: center;
    gap: 5px;
    overflow: hidden;

    i {
      width: 7px;
      height: 7px;
      border-radius: 2px;
      flex: none;
    }
  }

  .htrack {
    height: 7px;
    border-radius: 4px;
    background: #f2f4f8;
    overflow: hidden;
  }

  .hfill {
    height: 100%;
    border-radius: 4px;
    transition: width 0.3s;

    &.red {
      background: #f53f3f;
    }
  }

  .hval {
    text-align: right;
    font-variant-numeric: tabular-nums;
    color: #1d2129;
    white-space: nowrap;
  }
}

/* 环形图 */
.donut-wrap {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-top: 8px;
}

.donut {
  width: 104px;
  height: 104px;
  border-radius: 50%;
  flex: none;
  display: grid;
  place-items: center;
}

.donut-hole {
  width: 66px;
  height: 66px;
  border-radius: 50%;
  background: #fff;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  line-height: 1.2;

  b {
    font-size: 17px;
    color: #1d2129;
  }

  span {
    font-size: 10px;
    color: #86909c;
  }
}

.donut-legend {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.dl-row {
  display: grid;
  grid-template-columns: 8px 1fr auto;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #4e5969;

  i {
    width: 8px;
    height: 8px;
    border-radius: 2px;
  }

  .dl-n {
    color: #1d2129;
    font-variant-numeric: tabular-nums;
  }
}

/* 曲线图 */
.linechart {
  width: 100%;
  height: 108px;
  display: block;
}

.taxis {
  display: flex;
  justify-content: space-between;
  margin-top: 4px;
  font-size: 11px;
  color: #86909c;
}

.frow {
  display: grid;
  grid-template-columns: 118px minmax(0, 1fr);
  gap: 14px;
  align-items: start;
  margin-top: 12px;
}

.fnum {
  b {
    display: block;
    font-size: 26px;
    color: #f53f3f;
    letter-spacing: -0.6px;
  }

  span {
    font-size: 11.5px;
    color: #86909c;
  }
}

.fmodels {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.progress {
  display: flex;
  height: 8px;
  border-radius: 4px;
  background: #f2f4f8;
  overflow: hidden;
  margin: 10px 0 12px;

  i {
    display: block;
    height: 100%;
  }

  .pg-done {
    background: #00b42a;
  }

  .pg-wip {
    background: #1e5eff;
  }
}

.mini {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;

  th,
  td {
    padding: 5px 6px;
    border-bottom: 1px solid #f2f4f8;
    text-align: left;
    white-space: nowrap;
  }

  th {
    color: #86909c;
    font-weight: 500;
  }

  .r {
    text-align: right;
  }

  .ell {
    max-width: 96px;
    overflow: hidden;
    text-overflow: ellipsis;
  }
}

.dtable {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;

  th,
  td {
    padding: 7px 8px;
    border-bottom: 1px solid #f2f4f8;
    text-align: left;
  }

  th {
    color: #86909c;
    font-weight: 500;
    background: #fafbfd;
  }

  .r {
    text-align: right;
  }

  .empty {
    text-align: center;
    color: #86909c;
    padding: 16px 0;
  }
}

.ov3 {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
}

.tlabel {
  margin: 10px 0 6px;
  font-size: 11.5px;
  color: #86909c;
}

.tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;

  .tag {
    /* 显式定宽高：父级 flex 换行时标签会被压成十几像素，文字只剩省略号 */
    display: inline-block;
    flex: none;
    width: max-content;
    max-width: 100%;
    height: auto;
    padding: 3px 9px;
    font-size: 11.5px;
    line-height: 1.5;
    white-space: nowrap;
    border-radius: 12px;
    border: 1px solid #e5e8ef;
    background: #f7f8fb;
    color: #4e5969;

    b {
      margin-left: 3px;
      font-weight: 600;
    }

    &.info {
      background: #eff4ff;
      color: #1d4ed8;
      border-color: #d6e2ff;
    }
  }
}

.empty {
  color: #86909c;
  font-size: 12px;
  text-align: center;
  padding: 8px 0;
}

.ell {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.mono {
  font-family: var(--wcs-mono, ui-monospace, Menlo, Consolas, monospace);
}

.sub {
  color: #86909c;
  font-size: 11.5px;
}

.errlist {
  list-style: none;
  margin: 0;
  padding: 0;

  li {
    display: flex;
    gap: 10px;
    padding: 7px 0;
    border-bottom: 1px dashed #f2f4f8;
    font-size: 12px;
    line-height: 1.5;

    &:last-child {
      border-bottom: none;
    }
  }

  .etime {
    color: #86909c;
    flex: none;
    width: 88px;
  }

  .edev {
    color: #1d4ed8;
    flex: none;
    width: 72px;
  }

  .econt {
    color: #4e5969;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .empty {
    justify-content: center;
    color: #86909c;
  }
}
</style>
