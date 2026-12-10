<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import MapCanvas from './MapCanvas.vue'
import PointGlyph from '@/components/map/PointGlyph.vue'
import RobotGlyph from '@/components/map/RobotGlyph.vue'
import { useMapConsole } from './useMapConsole'
import { modelsToText, textToModels, useMapEditor } from './useMapEditor'
import { mapConsoleApi } from '@/api/map'
import { robotApi } from '@/api/robot'
import { robotModelApi } from '@/api/robotModel'
import { pileTypeApi } from '@/api/model'
import brandLogo from '@/assets/brand-logo.png'
import { taskStatsApi } from '@/api/task'
import { MAP_LINE_HEADINGS, MAP_POINT_TYPES, MAP_POINT_TYPE_DESC, MAP_ZONE_TYPES } from '@/types/domain'
import type { MapConsoleAlert, MapConsoleLine, MapConsolePoint, RobotModelVO, TaskStats } from '@/types/domain'

const route = useRoute()

const {
  loading, saving, map, versions, versionId,
  layout, editing, dirty, mode, zoom, pan, layers,
  canvasW, canvasH, stats, pointIndex, svgEl, gEl,
  load, refreshQuiet, startPolling, resetView, onWheel, zoomBy, centerOn,
  history, pushHistory, undo, redo,
  selection, drawer, selectPoint, selectLine, selectZone, selectRobot, focusAlert
} = useMapConsole()

const clearSelection = () => {
  selection.value = null
  drawer.value = false
}

/** 左侧浮层（消息 / 图层 / 图标 / 机器人 / 任务统计）：空表示全部收起 */
const panel = ref<'msg' | 'layer' | 'icon' | 'robot' | 'tk' | null>(null)

const {
  pointDialog, zoneDialog, linkFrom, zoneDraft, linkDir,
  boxDraft, multiPoints, ctxMenu, batchDialog,
  setMode, onStageDown, onPointDown, onStageMove, onStageUp, onStageClick,
  onPointClick, onLineClick, onZoneClick,
  submitPoint, submitZone, removePoint, removeLine, removeZone, save,
  addReverseLine, reverseLine, openBatchLines, submitBatchLines, applyBatchAttrs,
  removeSelectedPoints, duplicatePoints, movePoints, clearMulti, closeCtx
} = useMapEditor({
  layout,
  dirty,
  editing,
  mode,
  canvasW,
  canvasH,
  toMap: (evt: MouseEvent) => {
    const g = gEl.value
    const m = g?.getScreenCTM()
    if (!g || !m || !svgEl.value) return { x: 0, y: 0 }
    const pt = svgEl.value.createSVGPoint()
    pt.x = evt.clientX
    pt.y = evt.clientY
    const p = pt.matrixTransform(m.inverse())
    return { x: p.x, y: p.y }
  },
  pushHistory,
  selectPoint,
  selectLine,
  selectZone,
  clearSelection,
  closeDrawer: () => {
    drawer.value = false
  },
  closePanel: () => {
    panel.value = null
  },
  clearFocus: () => {
    const had = !!focus.value
    focus.value = null
    return had
  },
  hasSelection: () => !!selection.value
})

/* ---------------- 画布尺寸换算（父级拿原生元素） ---------------- */
function onCanvasReady(svg: SVGSVGElement, root: SVGGElement) {
  svgEl.value = svg
  gEl.value = root
}

/* ---------------- 选区右键菜单的二级弹窗 ---------------- */
/** 按选区创建区域：复用新增区域弹窗，默认落在「巷道」，类型可改 */
function createZoneFromCtx() {
  Object.assign(zoneDialog, {
    visible: true,
    x: ctxMenu.rect.x,
    y: ctxMenu.rect.y,
    w: Math.max(ctxMenu.rect.w, 80),
    h: Math.max(ctxMenu.rect.h, 60),
    name: '',
    zoneType: '巷道'
  })
  closeCtx()
}

/** 批量设置选区内线边的差异参数（通行方向 / 正反向车头朝向与允许机型） */
const attrDialog = reactive({
  visible: false,
  codes: [] as string[],
  dir: '',
  heading: '',
  headingBack: '',
  allowModels: [] as string[],
  allowModelsBack: [] as string[]
})

function openAttrDialog() {
  attrDialog.codes = [...ctxMenu.lineCodes]
  attrDialog.dir = ''
  attrDialog.heading = ''
  attrDialog.headingBack = ''
  attrDialog.allowModels = []
  attrDialog.allowModelsBack = []
  attrDialog.visible = true
  closeCtx()
}

/** 只提交用户动过的字段：留空/未选表示不改这一项，避免把已有配置清掉 */
function submitAttrs() {
  applyBatchAttrs(attrDialog.codes, {
    dir: attrDialog.dir,
    heading: attrDialog.heading,
    headingBack: attrDialog.headingBack,
    allowModels: attrDialog.allowModels.length ? attrDialog.allowModels : undefined,
    allowModelsBack: attrDialog.allowModelsBack.length ? attrDialog.allowModelsBack : undefined
  })
  attrDialog.visible = false
}

function stageMove(evt: MouseEvent) {
  onStageMove(evt, pan, svgEl.value?.getBoundingClientRect().width || canvasW.value)
}

function cancelLink() {
  linkFrom.value = null
}

/* ---------------- 允许机型下拉：取系统内全部机器人型号 ---------------- */
const robotModels = ref<RobotModelVO[]>([])
async function loadRobotModels() {
  try {
    robotModels.value = await robotModelApi.list()
  } catch {
    robotModels.value = []
  }
}

/** 机型下拉选项文案：编码 + 名称，停用的型号仍可显示（历史线边可能引用） */
const modelLabel = (m: RobotModelVO) => `${m.code} ${m.name}${m.status === '停用' ? '（停用）' : ''}`

/** 线边允许机型文案：空 = 全部机型 */
const allowModelsText = (text?: string | null) => {
  const list = textToModels(text)
  if (!list.length) return '全部机型'
  return list.map((c) => robotModels.value.find((m) => m.code === c)?.name || c).join('、')
}

/* ---------------- 顶部：版本 / 仓库 / 搜索 ---------------- */
const currentVersion = computed(() => versions.value.find((v) => v.id === versionId.value))

const keyword = ref('')
const searchOpen = ref(false)
type Hit = { kind: 'point' | 'robot'; code: string; name: string; x?: number | null; y?: number | null }
const searchHits = computed<Hit[]>(() => {
  const kw = keyword.value.trim().toLowerCase()
  if (!kw) return []
  const pts: Hit[] = layout.points
    .filter((p) => p.code.toLowerCase().includes(kw) || (p.name || '').toLowerCase().includes(kw))
    .slice(0, 8)
    .map((p) => ({ kind: 'point', code: p.code, name: p.name || p.pointType, x: p.x, y: p.y }))
  const rbs: Hit[] = (map.value?.robots ?? [])
    .filter((r) => r.code.toLowerCase().includes(kw) || (r.name || '').toLowerCase().includes(kw))
    .slice(0, 5)
    .map((r) => ({ kind: 'robot', code: r.code, name: r.name || r.runState || '', x: r.x, y: r.y }))
  return [...pts, ...rbs]
})

function pickHit(h: Hit) {
  searchOpen.value = false
  keyword.value = ''
  if (h.kind === 'point') {
    const p = layout.points.find((x) => x.code === h.code)
    if (!p) return
    centerOn(p.x, p.y)
    selectPoint(p)
    return
  }
  const r = (map.value?.robots ?? []).find((x) => x.code === h.code)
  if (r) selectRobot(r)
}

/* ---------------- 顶部工具条 ---------------- */
const modes = [
  { key: 'select', label: '选择' },
  { key: 'point', label: '放点' },
  { key: 'line', label: '连线' },
  { key: 'zone', label: '画区' },
  { key: 'delete', label: '删除' }
] as const

/** 默认预览（只读）：只有「当前生效版本」且点「编辑」才进入编辑态，避免误改历史地图 */
function enterEdit() {
  if (editing.value) return
  if (!versionId.value) {
    ElMessage.warning('请先选择地图版本')
    return
  }
  if (currentVersion.value?.status !== '生效') {
    ElMessage.warning('仅当前生效的地图版本可编辑，切换到的历史版本只支持预览')
    return
  }
  editing.value = true
  mode.value = 'select'
}

async function exitEdit() {
  if (!editing.value) return
  if (dirty.value) {
    try {
      await ElMessageBox.confirm('有未保存的改动，退出编辑后这些改动将丢弃，确认退出？', '退出编辑', {
        type: 'warning',
        confirmButtonText: '退出并丢弃',
        cancelButtonText: '继续编辑'
      })
    } catch {
      return
    }
  }
  editing.value = false
  mode.value = 'select'
}

const offset = reactive({ dx: 0, dy: 0 })
const shortcutVisible = ref(false)

/** 图层词条点击形成的高亮焦点，与「勾选是否显示」是两件事：显示照旧，高亮只做视觉强调 */
const focus = ref<{ kind: 'zone' | 'pointType' | 'lineDir'; key: string } | null>(null)
function toggleFocus(kind: 'zone' | 'pointType' | 'lineDir', key: string) {
  focus.value = focus.value?.kind === kind && focus.value.key === key ? null : { kind, key }
}
const isFocused = (kind: string, key: string) => focus.value?.kind === kind && focus.value?.key === key

/* ---------------- 充电桩类型（基础数据） ----------------
   新增 / 编辑充电桩点位时必选；数据来自 t_pile_type，不在这里维护。 */
const pileTypes = ref<{ code: string; name: string }[]>([])
async function loadPileTypes() {
  try {
    const list = await pileTypeApi.list({ status: '启用' })
    pileTypes.value = (list || []).map((p) => ({ code: p.code, name: p.name || p.code }))
  } catch {
    pileTypes.value = []
  }
}

/** 工具条只切模式：再点一次当前按钮即退出回到选择态（工具栏不放「选择」按钮，保持干净） */
function switchMode(key: (typeof modes)[number]['key']) {
  setMode(mode.value === key ? 'select' : key, pan)
}

/** 「更多」菜单：偏移 / 比例 / 快捷键，低频工具收进弹窗，工具条保持精简 */
const toolDialog = reactive({ visible: false, kind: 'offset' as 'offset' | 'scale' | 'canvas' })

/** 框选后批量移动：与单点偏移共用一套 dX / dY 输入 */
const moveDialog = reactive({ visible: false, dx: 0, dy: 0, count: 0 })

function openMoveDialog() {
  if (!multiPoints.value.length) {
    ElMessage.warning('请先框选要移动的点位')
    return
  }
  moveDialog.dx = 0
  moveDialog.dy = 0
  moveDialog.count = multiPoints.value.length
  moveDialog.visible = true
  closeCtx()
}

function submitMove() {
  const dx = Number(moveDialog.dx) || 0
  const dy = Number(moveDialog.dy) || 0
  if (!dx && !dy) {
    ElMessage.info('请输入偏移量 dX / dY')
    return
  }
  movePoints([...multiPoints.value], dx, dy)
  moveDialog.visible = false
}

function onToolCommand(cmd: string) {
  if (cmd === 'offset') {
    if (!selPoint.value) {
      ElMessage.info('请先选中一个点位')
      return
    }
    offset.dx = 0
    offset.dy = 0
    toolDialog.kind = 'offset'
    toolDialog.visible = true
    return
  }
  if (cmd === 'scale') {
    toolDialog.kind = 'scale'
    toolDialog.visible = true
    return
  }
  if (cmd === 'canvas') {
    canvasDialog.w = canvasW.value
    canvasDialog.h = canvasH.value
    toolDialog.kind = 'canvas'
    toolDialog.visible = true
    return
  }
  shortcutVisible.value = true
}

/** 画布尺寸设置：改完立刻作用于画布，点「保存」才落库 */
const canvasDialog = reactive({ w: 1100, h: 780 })

function applyCanvasSize() {
  const w = Math.round(Number(canvasDialog.w) || 0)
  const h = Math.round(Number(canvasDialog.h) || 0)
  if (w < 200 || w > 20000 || h < 200 || h > 20000) {
    ElMessage.warning('画布宽高需在 200 ~ 20000 之间')
    return
  }
  // 收窄时不能把已有图元裁到画布外：至少要容纳现有内容
  const maxX = Math.max(0, ...layout.zones.map((z) => z.x + z.w), ...layout.points.map((p) => p.x))
  const maxY = Math.max(0, ...layout.zones.map((z) => z.y + z.h), ...layout.points.map((p) => p.y))
  if (w < maxX || h < maxY) {
    ElMessage.warning(`画布不能小于现有内容范围（至少 ${Math.ceil(maxX)} × ${Math.ceil(maxY)}），请先移开超出的图元`)
    return
  }
  canvasW.value = w
  canvasH.value = h
  dirty.value = true
  toolDialog.visible = false
  ElMessage.success(`画布已调整为 ${w} × ${h}，保存后生效`)
}

/** 原型「选区 · 偏移」：对选中点位按 dX / dY 平移 */
function applyOffset() {
  const p = selPoint.value
  if (!p) {
    ElMessage.info('请先选中一个点位')
    return
  }
  const dx = Number(offset.dx) || 0
  const dy = Number(offset.dy) || 0
  if (!dx && !dy) {
    ElMessage.info('请输入偏移量 dX / dY')
    return
  }
  pushHistory()
  p.x = Math.round(Math.min(canvasW.value, Math.max(0, p.x + dx)))
  p.y = Math.round(Math.min(canvasH.value, Math.max(0, p.y + dy)))
  dirty.value = true
  offset.dx = 0
  offset.dy = 0
  ElMessage.success(`点位 ${p.code} 已偏移 ${dx}, ${dy}`)
}

/** 删除当前选中对象：用于 Delete 快捷键（工具条不再放删除按钮，批量删除走框选菜单） */
function deleteSelected() {
  if (selPoint.value) return void removePoint(selPoint.value)
  if (selLine.value) return void removeLine(selLine.value)
  if (selZone.value) return void removeZone(selZone.value)
  ElMessage.info('请先选中点位 / 线边 / 区域')
}

async function handleSave() {
  if (!versionId.value) return
  saving.value = true
  try {
    await save(versionId.value)
    ElMessage.success('地图布局已保存')
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    saving.value = false
  }
}

/* ---------------- 右侧操作条：消息 / 图层 / 图标 / 机器人 / 任务统计 ---------------- */
function togglePanel(k: 'msg' | 'layer' | 'icon' | 'robot' | 'tk') {
  panel.value = panel.value === k ? null : k
  if (k === 'tk' && panel.value === 'tk') void loadTaskStats()
}

/** 未读消息数：徽标只显示未读，读掉一条即减一（定义在 readIds 之后，见「消息分类与已读状态」） */

/* ---------------- 今日任务统计（P14 右浮层） ---------------- */
const TASK_STAT_META: Record<string, string> = {
  待分车: '#86909c',
  已分车待执行: '#ff7d00',
  执行中: '#1e5eff',
  执行完成: '#00b42a',
  异常: '#f53f3f'
}
const taskStats = ref<TaskStats | null>(null)
const taskStatsLoading = ref(false)

const taskRows = computed(() => {
  const total = taskStats.value?.total || 0
  return (taskStats.value?.rows ?? []).map((r) => ({
    ...r,
    color: TASK_STAT_META[r.key] ?? '#86909c',
    pct: total ? Math.round((r.value / total) * 1000) / 10 : 0
  }))
})

async function loadTaskStats() {
  taskStatsLoading.value = true
  try {
    taskStats.value = await taskStatsApi.today()
  } catch {
    taskStats.value = null
  } finally {
    taskStatsLoading.value = false
  }
}

/** 机器人状态统计：离线按心跳判断，其余按运行态 */
const robotStats = computed(() => {
  const list = map.value?.robots ?? []
  const byState = (s: string) => list.filter((r) => (r.online === false ? '离线' : r.runState || '空闲') === s).length
  return [
    { key: '作业中', n: byState('作业中'), cls: 'info' },
    { key: '调度中', n: byState('调度中'), cls: 'info' },
    { key: '充电', n: byState('充电'), cls: 'on' },
    { key: '空闲', n: byState('空闲'), cls: '' },
    { key: '异常', n: byState('异常'), cls: 'err' },
    { key: '离线', n: byState('离线'), cls: 'off' }
  ]
})
/** 图层分组展开态：区域 / 点位两组默认收起，进图层先看汇总数 */
const groupOpen = reactive({ zone: false, point: false, line: false })
const zoneGroupOpen = reactive<Record<string, boolean>>({})
const hiddenZones = ref<string[]>([])
const hiddenPointTypes = ref<string[]>([])
/** 线边按方向筛掉的类别：双向 / 单向 / 禁行 */
const hiddenLineDirs = ref<string[]>([])

const zoneTree = computed(() =>
  MAP_ZONE_TYPES.map((t) => ({ type: t as string, items: layout.zones.filter((z) => z.zoneType === t) })).filter(
    (g) => g.items.length
  )
)

const pointTree = computed(() =>
  MAP_POINT_TYPES.map((t) => ({ type: t as string, items: layout.points.filter((p) => p.pointType === t) })).filter(
    (g) => g.items.length
  )
)

const zoneVisible = computed(() => layout.zones.filter((z) => !hiddenZones.value.includes(z.code)).length)
const pointVisible = computed(() => layout.points.filter((p) => !hiddenPointTypes.value.includes(p.pointType)).length)

const isZoneOn = (code: string) => !hiddenZones.value.includes(code)
const isTypeOn = (type: string) => !hiddenPointTypes.value.includes(type)
const zoneGroupState = (type: string) => {
  const items = zoneTree.value.find((g) => g.type === type)?.items ?? []
  const on = items.filter((z) => isZoneOn(z.code)).length
  return { on, total: items.length, all: on === items.length, none: on === 0 }
}

function toggleZone(code: string) {
  hiddenZones.value = isZoneOn(code)
    ? [...hiddenZones.value, code]
    : hiddenZones.value.filter((c) => c !== code)
}

function toggleZoneGroup(type: string) {
  const items = zoneTree.value.find((g) => g.type === type)?.items ?? []
  const { all } = zoneGroupState(type)
  const codes = items.map((z) => z.code)
  hiddenZones.value = all
    ? [...new Set([...hiddenZones.value, ...codes])]
    : hiddenZones.value.filter((c) => !codes.includes(c))
}

function togglePointType(type: string) {
  hiddenPointTypes.value = isTypeOn(type)
    ? [...hiddenPointTypes.value, type]
    : hiddenPointTypes.value.filter((t) => t !== type)
}

/* ---------------- 线边按方向筛选 ----------------
   双向 = forwardOn 且 backwardOn；单向 = 只通一个方向；禁行 = 两个方向都关。
   与图层其它项一致：勾选控制显示，点词条只看该类的高亮。 */
const lineDirRows = computed(() => {
  const lines = layout.lines
  const both = lines.filter((l) => l.forwardOn && l.backwardOn).length
  const single = lines.filter((l) => !!l.forwardOn !== !!l.backwardOn).length
  const blocked = lines.filter((l) => !l.forwardOn && !l.backwardOn).length
  return [
    { key: '双向', n: both, cls: 'lg-double' },
    { key: '单向', n: single, cls: 'lg-single' },
    { key: '禁行', n: blocked, cls: 'lg-blocked' }
  ].filter((r) => r.n > 0)
})
const isDirOn = (dir: string) => !hiddenLineDirs.value.includes(dir)
function toggleLineDir(dir: string) {
  hiddenLineDirs.value = isDirOn(dir)
    ? [...hiddenLineDirs.value, dir]
    : hiddenLineDirs.value.filter((d) => d !== dir)
}

/* 分组总开关：直接读原生 checkbox 的选中态 */
const onZoneAll = (ev: Event) => {
  layers.zone = (ev.target as HTMLInputElement).checked
}
const onPointAll = (ev: Event) => {
  layers.point = (ev.target as HTMLInputElement).checked
}
const onLineAll = (ev: Event) => {
  layers.line = (ev.target as HTMLInputElement).checked
}
const onRobotAll = (ev: Event) => {
  layers.robot = (ev.target as HTMLInputElement).checked
}
const onLabelAll = (ev: Event) => {
  layers.label = (ev.target as HTMLInputElement).checked
}

/* 图标对照：与原型 P14「图标对照」一致 */
const POINT_ICONS = MAP_POINT_TYPES.map((t) => ({ type: t, desc: MAP_POINT_TYPE_DESC[t] }))
const POINT_STATE_ICONS = [
  { label: '空闲', state: '空闲', type: '库位点', desc: '无角标' },
  { label: '占用', state: '占用', type: '库位点', desc: '有载具 / 被任务占用' },
  { label: '锁定', state: '锁定', type: '库位点', desc: '盘点 / 人工锁定' }
]
const ROBOT_ICONS = [
  { label: '作业中', state: '作业中', online: true, desc: '取放箱中' },
  { label: '调度中', state: '调度中', online: true, desc: '已派单、前往目标点' },
  { label: '充电', state: '充电', online: true, desc: '回充中' },
  { label: '空闲', state: '空闲', online: true, desc: '待派' },
  { label: '异常', state: '异常', online: true, desc: '需人工处理' },
  { label: '离线', state: '空闲', online: false, desc: '无心跳' }
]

/* ---------------- 选中对象 ---------------- */
const selPoint = computed(() => (selection.value?.kind === 'point' ? selection.value.point : null))
const selRobot = computed(() => (selection.value?.kind === 'robot' ? selection.value.robot : null))
const selLine = computed(() => (selection.value?.kind === 'line' ? selection.value.line : null))
const selZone = computed(() => (selection.value?.kind === 'zone' ? selection.value.zone : null))

const drawerTitle = computed(() => {
  if (selPoint.value) return `点位 ${selPoint.value.code}`
  if (selRobot.value) return `机器人 ${selRobot.value.code}`
  if (selLine.value) return `线边 ${selLine.value.lineCode}`
  if (selZone.value) return `区域 ${selZone.value.code}`
  return '详情'
})

/* ---------------- 详情抽屉：多 tab（原型 P14 dw-tabs） ---------------- */
const activeTab = ref('base')

/** 选中对象变化时回到第一个页签，避免残留上一个对象的页签 */
watch(selection, () => {
  activeTab.value = 'base'
  pickTarget.value = false
})

/** 线边图例：与图层面板的方向统计同源，只列出当前布局中实际存在的通行类型 */
const lineLegend = computed(() =>
  lineDirRows.value.map((r) => ({
    key: r.key,
    label: r.key,
    n: r.n,
    cls: r.cls === 'lg-double' ? 'lg-double' : r.cls === 'lg-single' ? 'lg-single' : 'lg-blocked'
  }))
)

/** 线边通行方向文案（有向边，用真实点位编码标注方向） */
function lineDirText(l: MapConsoleLine) {
  if (l.forwardOn && l.backwardOn) return '双向'
  if (l.forwardOn) return `单向 ${l.fromPoint}→${l.toPoint}`
  if (l.backwardOn) return `单向 ${l.toPoint}→${l.fromPoint}`
  return '禁行'
}

/** 地图比例（px/m）：线边实际长度 = 像素距离 ÷ 该值 */
const mapScale = computed(() => Number(map.value?.pxPerMeter) || 20)

/** 编辑工具条里的比例输入：加载 / 切换版本后回填当前值 */
const scaleInput = ref<number>(mapScale.value)
const scaleSaving = ref(false)
watch(mapScale, (v) => {
  scaleInput.value = v
})
async function saveScale() {
  const v = Number(scaleInput.value)
  if (!v || v <= 0) {
    ElMessage.warning('地图比例必须大于 0')
    return
  }
  scaleSaving.value = true
  try {
    await mapConsoleApi.updateScale(v, map.value?.versionId)
    if (map.value) map.value.pxPerMeter = v
    ElMessage.success(`地图比例已更新为 ${v} px/m，线边长度按此换算`)
  } catch {
    /* 提示已弹出 */
  } finally {
    scaleSaving.value = false
  }
}

/** 线边像素距离（画布坐标，用于内部计算） */
function linePixels(l: MapConsoleLine) {
  const a = pointIndex.value.get(l.fromPoint)
  const b = pointIndex.value.get(l.toPoint)
  return a && b ? Math.hypot(b.x - a.x, b.y - a.y) : 0
}

/** 线边实际长度（米）：像素距离 ÷ 地图比例（px/m），保留 1 位小数 */
function lineLength(l: MapConsoleLine) {
  const px = linePixels(l)
  const scale = Number(map.value?.pxPerMeter) || 20
  return px ? Math.round((px / scale) * 10) / 10 : 0
}

/** 点位编码 → 点位名称（线边详情里在 ID 后面补名称，便于辨认） */
function pointName(code: string) {
  return pointIndex.value.get(code)?.name || ''
}

/** 点位关联线边（作起点或终点），供「线边关系」tab 使用 */
const pointLines = computed(() => {
  const p = selPoint.value
  if (!p) return []
  return layout.lines
    .filter((l) => l.fromPoint === p.code || l.toPoint === p.code)
    .map((l) => ({
      l,
      len: lineLength(l),
      dir: lineDirText(l),
      out: l.fromPoint === p.code,
      peer: l.fromPoint === p.code ? l.toPoint : l.fromPoint
    }))
})

/** 机器人关联告警（按机器人编码过滤消息流） */
const robotAlerts = computed(() => {
  const r = selRobot.value
  if (!r) return []
  return (map.value?.alerts ?? []).filter((a) => a.deviceCode === r.code)
})

const dwTabs = computed<{ key: string; text: string }[]>(() => {
  if (selPoint.value) {
    return [
      { key: 'base', text: '点位详情' },
      { key: 'rel', text: `线边关系（${pointLines.value.length}）` }
    ]
  }
  if (selRobot.value) {
    return [
      { key: 'base', text: '基础数据' },
      { key: 'task', text: `任务（${(selRobot.value.tasks ?? []).length}）` },
      { key: 'alert', text: `告警（${robotAlerts.value.length}）` },
      { key: 'dispatch', text: '手动调度' }
    ]
  }
  return []
})

/** 抽屉头部：类型 + 编码 + 类型属性 */
const dwHead = computed(() => {
  if (selPoint.value) {
    return { kind: '点位', code: selPoint.value.code, extra: selPoint.value.pointType, tone: 'pt' }
  }
  if (selRobot.value) {
    return { kind: '机器人', code: selRobot.value.code, extra: selRobot.value.modelCode || '—', tone: 'rb' }
  }
  if (selLine.value) {
    return { kind: '线边', code: selLine.value.lineCode, extra: lineDirText(selLine.value), tone: 'ln' }
  }
  if (selZone.value) {
    return { kind: '区域', code: selZone.value.code, extra: selZone.value.zoneType, tone: 'zn' }
  }
  return null
})

/** 机器人「基础数据」补充展示 */
const robotStateNote = computed(() => {
  const r = selRobot.value
  if (!r) return ''
  if (!r.online) return '无心跳，已按离线处理'
  if (r.pausedTaskNo) return `任务 ${r.pausedTaskNo} 已挂起，需人工确认`
  if (r.runState === '异常') return '运行态异常，需人工处理'
  if (r.runState === '充电') return '正在充电桩回充'
  if (r.taskNo) return `${r.runState === '调度中' ? '调度中' : '作业中'}：${r.taskNo}`
  return '在线空闲，可接受派单'
})

/* ---------------- 手动调度（点位下发 / 充电下发） ---------------- */
const mdForm = reactive({
  mode: 'move' as 'move' | 'charge',
  pointCode: '',
  jobType: '空驶',
  way: 'now' as 'now' | 'after',
  chargeRule: '就近空闲桩优先',
  targetSoc: 90
})
const mdSubmitting = ref(false)
/** 画布选点模式：点了「地图选点」后下一次点击点位即回填目标 */
const pickTarget = ref(false)

const mdPointOptions = computed(() =>
  layout.points
    .filter((p) => !p.disabled && ['路径点', '等待点', '充电桩', '库位点', '交接点'].includes(p.pointType))
    .map((p) => ({ code: p.code, label: `${p.code}　${p.name || ''}` }))
)

function pickPointOnMap() {
  pickTarget.value = true
  drawer.value = false
  ElMessage.info('请在画布上点击目标点位')
}

/** 画布点位点击：选点模式下回填目标点位，否则走默认选中逻辑 */
function handlePointClick(p: MapConsolePoint) {
  if (pickTarget.value) {
    pickTarget.value = false
    mdForm.pointCode = p.code
    drawer.value = true
    activeTab.value = 'dispatch'
    ElMessage.success(`已选目标点位 ${p.code}`)
    return
  }
  onPointClick(p)
}

function fillRobotCurPoint() {
  const r = selRobot.value
  if (!r?.pointCode) {
    ElMessage.info('机器人未上报所在点位')
    return
  }
  mdForm.pointCode = r.pointCode
}

/* ---------------- 机器人抽屉底部：本体能力指令 ---------------- */
/** 与后端 RobotService.command 的可用条件保持一致，避免"能点但必失败" */
const robotOps = computed(() => {
  const r = selRobot.value
  if (!r) return []
  const online = r.online !== false
  const runState = r.runState || ''
  const jobState = r.jobState || ''
  const hasTask = !!r.taskNo
  const estopLocked = runState === '异常' && jobState === '急停锁定'
  const abnormal = runState === '异常' || jobState === '作业异常'
  return [
    { key: '急停', label: '急停', danger: true, disabled: !online || runState === '异常', tip: '本体全部动作立即停止，任务与点位占用保持不释放' },
    { key: '恢复', label: '恢复', disabled: !abnormal, tip: '解除急停，有未结束任务则回到作业中，否则回到空闲' },
    { key: '清错', label: '清错', disabled: runState !== '异常' || estopLocked, tip: estopLocked ? '急停锁定需先「恢复」解除，不能直接清错' : '清除故障码，运行态置为空闲待派' },
    { key: '重试', label: '重试', disabled: !abnormal || !hasTask, tip: '对当前任务重新执行取放动作' },
    { key: '结束任务', label: '结束任务', danger: true, disabled: !hasTask, tip: '结束当前任务并释放本体；任务终态在「机器人任务」中处理' },
    { key: '上线', label: '上线', disabled: online || runState === '作业中', tip: '接入调度，可参与派单' },
    { key: '下线', label: '下线', danger: true, disabled: !online || runState === '作业中' || runState === '调度中', tip: '退出调度；执行中的机器人需先结束任务' }
  ]
})

/** 说明信息统一收进悬浮提示，不再占抽屉底部一整块 */
const ROBOT_OP_NOTE =
  '急停 / 恢复 / 清错 / 重试 / 结束任务 / 上线 / 下线 均经上位机能力接口下发，' +
  'WCS 只发起调度指令，不直接控制本体动作；急停在急停回路之外仍保留现场按钮。'

/* ---------------- 全场一键急停（左侧 rail 红色 S 按钮） ---------------- */
/** 是否处于「全场急停」：在线机器人全部急停锁定时为真 */
const globalEstop = ref(false)
const estopBusy = ref(false)

/** 回显急停状态：页面加载与每轮轮询后调用，保证刷新后按钮态不丢 */
async function refreshEstopState() {
  try {
    const s = await robotApi.estopState()
    globalEstop.value = !!s.allStopped
  } catch {
    /* 状态查询失败不影响地图主体 */
  }
}

/** 一键急停 / 全场恢复：二次确认后逐台下发，返回成功与跳过明细 */
async function toggleGlobalEstop() {
  const toStop = !globalEstop.value
  try {
    await ElMessageBox.confirm(
      toStop
        ? '确认对全场机器人下发急停？所有在线机器人将立即停止动作与移动，任务与点位占用保持不释放。'
        : '确认解除全场急停？机器人将恢复为急停前的运行态，按原任务与顺序续接。',
      toStop ? '全场急停确认' : '全场恢复确认',
      {
        type: 'warning',
        confirmButtonText: toStop ? '确认急停' : '确认恢复',
        cancelButtonText: '取消'
      }
    )
  } catch {
    return
  }
  estopBusy.value = true
  try {
    const r = await robotApi.estopAll(toStop ? '急停' : '恢复')
    globalEstop.value = !!r.allStopped
    if (r.skipCount > 0) {
      const first = r.skips[0]
      ElMessage.warning(
        `${r.action}成功 ${r.successCount} 台，跳过 ${r.skipCount} 台；首个跳过：${first?.code} ${first?.reason}`
      )
    } else {
      ElMessage.success(`全场${r.action}已下发：${r.successCount} 台`)
    }
    // 急停 / 恢复都会改运行态，刷新地图上的机器人图形与抽屉
    await load()
    refreshSelectedRobot()
  } catch {
    /* 提示已弹出 */
  } finally {
    estopBusy.value = false
  }
}

/** 急停后刷新当前抽屉里的机器人（选中对象被 load 重建，需按编码重新绑定） */
function refreshSelectedRobot() {
  const cur = selRobot.value
  if (!cur) return
  const hit = map.value?.robots.find((x) => x.code === cur.code)
  if (hit) selection.value = { kind: 'robot', code: hit.code, robot: hit }
}

const robotCmdBusy = ref('')

async function runRobotCmd(action: string, label: string) {
  const r = selRobot.value
  if (!r) return
  if (action === '急停') {
    try {
      await ElMessageBox.confirm(
        `确认对 ${r.code} 下发急停？本体全部动作立即停止，任务与点位占用保持不释放。`,
        '急停确认',
        { type: 'warning', confirmButtonText: '确认急停', cancelButtonText: '取消' }
      )
    } catch {
      return
    }
  }
  if (action === '结束任务') {
    try {
      await ElMessageBox.confirm(
        `确认结束 ${r.code} 的当前任务并释放本体？任务终态（完成 / 取消）请到「机器人任务」中处理。`,
        '结束任务',
        { type: 'warning', confirmButtonText: '确认结束', cancelButtonText: '取消' }
      )
    } catch {
      return
    }
  }
  robotCmdBusy.value = action
  try {
    const updated = await robotApi.command(r.code, action)
    // 局部回写，避免整版重载导致选中丢失
    if (map.value) {
      const hit = map.value.robots.find((x) => x.code === updated.code)
      if (hit) Object.assign(hit, updated)
      if (selRobot.value?.code === updated.code) {
        selection.value = { kind: 'robot', code: updated.code, robot: hit || selRobot.value }
      }
    }
    ElMessage.success(`${label}已下发：${r.code}`)
    void loadTaskStats()
  } catch {
    /* 提示已弹出 */
  } finally {
    robotCmdBusy.value = ''
  }
}

async function submitDispatch() {
  const r = selRobot.value
  if (!r) return
  if (mdForm.mode === 'move' && !mdForm.pointCode) {
    ElMessage.warning('请先选择目标点位')
    return
  }
  mdSubmitting.value = true
  try {
    const res = await mapConsoleApi.dispatchRobot(
      r.code,
      {
        mode: mdForm.mode,
        pointCode: mdForm.mode === 'move' ? mdForm.pointCode : undefined,
        jobType: mdForm.jobType,
        way: mdForm.way,
        chargeRule: mdForm.chargeRule,
        targetSoc: mdForm.targetSoc
      },
      versionId.value
    )
    ElMessage.success(`已下发 ${res.taskNo}：${r.code} → ${res.toPointName || res.toPoint}`)
    mdForm.pointCode = ''
    await refreshQuiet()
    // 主动下发后让详情跟上最新状态（轮询本身不改详情，保持点开时的快照）
    refreshSelectedRobot()
  } catch {
    /* 提示已弹出 */
  } finally {
    mdSubmitting.value = false
  }
}

/** 编辑工具条右侧操作提示，随模式变化 */
const editHint = computed(() => {
  if (mode.value === 'point') return '点击地图空白处落点'
  if (mode.value === 'line') return linkFrom.value ? `起点 ${linkFrom.value}，点击终点点位` : '依次点击两个点位连成线边'
  if (mode.value === 'zone') return '按住左键拖出矩形建区'
  if (mode.value === 'delete') return '点击点位 / 线边 / 区域即可删除'
  return '拖动点位可改坐标，拖动空白处平移'
})

function markDirty() {
  dirty.value = true
}

/** 线边允许机型多选回写：back=true 写反向配置，false 写顺向配置；空数组写回 null（=全部机型） */
function setLineAllowModels(models: string[], back = false) {
  const l = selLine.value
  if (!l) return
  const text = modelsToText(models) || null
  if (back) l.allowModelsBack = text
  else l.allowModels = text
  markDirty()
}

async function onDisabledChange(v: string | number | boolean) {
  const p = selPoint.value
  if (!p) return
  try {
    await mapConsoleApi.togglePoint(p.code, Boolean(v), versionId.value)
    p.disabled = Boolean(v)
    ElMessage.success(Boolean(v) ? `点位 ${p.code} 已禁用` : `点位 ${p.code} 已启用`)
  } catch {
    /* 提示已弹出 */
  }
}

function pointStateClass(state?: string) {
  if (state === '占用') return 'warn'
  if (state === '锁定' || state === '离线') return 'err'
  return 'on'
}

/** 充电桩在线 / 离线：与充电桩基础数据 status 联动，下线后退出充电选桩 */
const pileSwitching = ref(false)
async function onPileOnlineChange(v: string | number | boolean) {
  const p = selPoint.value
  if (!p) return
  const online = Boolean(v)
  pileSwitching.value = true
  try {
    await mapConsoleApi.setPileOnline(p.code, online, versionId.value)
    p.offline = !online
    p.state = online ? '空闲' : '离线'
    ElMessage.success(online ? `充电桩 ${p.code} 已上线，恢复参与充电选桩` : `充电桩 ${p.code} 已下线，退出充电选桩`)
  } catch {
    /* 提示已弹出 */
  } finally {
    pileSwitching.value = false
  }
}

/** 充电桩类型：编辑态下直接改，跟其它布局字段一样需要保存布局才落库 */
function setPointPileType(p: MapConsolePoint, code: string) {
  if (!editing.value) {
    ElMessage.info('进入编辑态后才能修改充电桩类型')
    return
  }
  pushHistory()
  p.pileType = code
  const hit = pileTypes.value.find((t) => t.code === code)
  p.pileTypeName = hit?.name
  dirty.value = true
}

/** 点位名称：编辑态可直接改；留空则回落到点位编码（编码由系统生成，名称可自定义） */
function setPointName(p: MapConsolePoint, name: string) {
  if (!editing.value) {
    ElMessage.info('进入编辑态后才能修改点位名称')
    return
  }
  p.name = name.trim() ? name.trim() : p.code
  dirty.value = true
}

/** 点位类型：编辑态可切换；改成非充电桩时清掉充电桩类型，避免留下不适用的值 */
function setPointType(p: MapConsolePoint, type: string) {
  if (!editing.value) {
    ElMessage.info('进入编辑态后才能修改点位类型')
    return
  }
  if (p.pointType === type) return
  p.pointType = type
  if (type !== '充电桩') {
    p.pileType = undefined
    p.pileTypeName = undefined
  }
  dirty.value = true
}

/** 机器人任务状态配色：完成=绿，执行/搬运=蓝，异常/挂起=红，其余=灰 */
function taskStatusClass(status?: string) {
  const s = status || ''
  if (s.includes('异常') || s.includes('失败') || s.includes('挂起') || s.includes('取消')) return 'bad'
  if (s.includes('完成')) return 'ok'
  if (s.includes('执行') || s.includes('搬运') || s.includes('前往') || s.includes('取货')) return 'run'
  return 'idle'
}

/** 点位「线边关系」里跳到线边详情：定位中点并选中该线边 */
function gotoLine(l: MapConsoleLine) {
  const a = pointIndex.value.get(l.fromPoint)
  const b = pointIndex.value.get(l.toPoint)
  if (a && b) centerOn((a.x + b.x) / 2, (a.y + b.y) / 2)
  selectLine(l)
}

function alertClass(level: string) {
  if (level === 'ERROR') return 'lv-err'
  if (level === 'WARN') return 'lv-warn'
  return 'lv-info'
}

function robotPos(r?: { x?: number | null; y?: number | null }) {
  if (!r || r.x == null || r.y == null) return '未定位'
  return `${r.x}, ${r.y}`
}

function alertTime(t?: string) {
  return t ? t.replace('T', ' ').slice(5, 16) : ''
}

/** 抽屉「所在点位」：按机器人上报的 pointCode 定位并选中对应点位 */
function focusRobotPoint(r: { pointCode?: string }) {
  const p = layout.points.find((x) => x.code === r.pointCode)
  if (!p) {
    ElMessage.info('该机器人当前不在已映射点位上')
    return
  }
  centerOn(p.x, p.y)
  selectPoint(p)
}

/* 消息面板：定位上一条 / 下一条告警（在当前分类筛选结果内轮转） */
const alertIdx = ref(-1)
function stepAlert(dir: 1 | -1) {
  const list = filteredAlerts.value
  if (!list.length) return
  alertIdx.value = (alertIdx.value + dir + list.length) % list.length
  focusAlert(list[alertIdx.value])
}

/* ---------------- 消息分类与已读状态 ---------------- */
const ALERT_CATEGORIES = ['任务异常', '设备故障', '电量告警', '路径交通', '人工操作', '其他'] as const
const alertCategory = ref<string>('全部')

/** 已读消息 id 集合：按浏览器本地留存，刷新后仍保持已读 */
const READ_KEY = 'wcs_map_msg_read'
const readIds = ref<Set<number>>(new Set())
try {
  const raw = localStorage.getItem(READ_KEY)
  if (raw) readIds.value = new Set(JSON.parse(raw) as number[])
} catch {
  readIds.value = new Set()
}

function persistRead() {
  localStorage.setItem(READ_KEY, JSON.stringify([...readIds.value]))
}

const isRead = (a: { id: number }) => readIds.value.has(a.id)

/** 分类计数与未读数：徽标只统计未读，读一条即减一 */
const categoryStats = computed(() => {
  const list = map.value?.alerts ?? []
  const unreadOf = (arr: { id: number }[]) => arr.filter((a) => !readIds.value.has(a.id)).length
  return [
    { key: '全部', label: '全部', total: list.length, unread: unreadOf(list) },
    ...ALERT_CATEGORIES.map((c) => {
      const items = list.filter((a) => (a.category || '其他') === c)
      return { key: c, label: c, total: items.length, unread: unreadOf(items) }
    })
  ]
})

const filteredAlerts = computed(() => {
  const list = map.value?.alerts ?? []
  if (alertCategory.value === '全部') return list
  return list.filter((a) => (a.category || '其他') === alertCategory.value)
})

/** 徽标数 = 全部消息里的未读数 */
const alertCount = computed(
  () => (map.value?.alerts ?? []).filter((a) => !readIds.value.has(a.id)).length
)

function markRead(a: { id: number }) {
  if (readIds.value.has(a.id)) return
  // 换新 Set 触发响应式，再落盘
  const next = new Set(readIds.value)
  next.add(a.id)
  readIds.value = next
  persistRead()
}

/** 点消息：标记已读 + 定位对象（未读角标随之下减） */
function openAlert(a: MapConsoleAlert) {
  markRead(a)
  focusAlert(a)
}

function markAllRead() {
  const next = new Set(readIds.value)
  filteredAlerts.value.forEach((a) => next.add(a.id))
  readIds.value = next
  persistRead()
  ElMessage.success('已全部标记为已读')
}

/* ---------------- 画布外框：全屏 / 快捷键 ---------------- */
const wrapEl = ref<HTMLElement>()

/** 独立监看模式（从侧栏 Logo 新开的标签页）：无菜单/顶栏，画布撑满整屏 */
const standalone = computed(() => route.query.standalone === '1')

function toggleFullscreen() {
  const el = wrapEl.value
  if (!el) return
  if (document.fullscreenElement) {
    void document.exitFullscreen()
    return
  }
  void el.requestFullscreen?.()
}

function onKeydown(ev: KeyboardEvent) {
  const tag = (ev.target as HTMLElement | null)?.tagName
  if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT') return

  if (ev.key === 'Escape') {
    // Esc 逐层退：先退出放点 / 连线 / 画区模式，再清高亮与选区，最后收面板
    if (mode.value !== 'select') {
      setMode('select', pan)
      return
    }
    const hadFocus = !!focus.value
    focus.value = null
    searchOpen.value = false
    cancelLink()
    closeCtx()
    const hadMulti = multiPoints.value.length > 0
    multiPoints.value = []
    const hadSel = !!selection.value
    clearSelection()
    if (hadFocus || hadMulti || hadSel) return
    panel.value = null
    return
  }
  if ((ev.ctrlKey || ev.metaKey) && ev.key.toLowerCase() === 'z') {
    ev.preventDefault()
    if (ev.shiftKey) redo()
    else undo()
    return
  }
  if ((ev.ctrlKey || ev.metaKey) && ev.key.toLowerCase() === 's') {
    ev.preventDefault()
    if (editing.value && dirty.value) void handleSave()
    return
  }
  if ((ev.key === 'Delete' || ev.key === 'Backspace') && editing.value) {
    ev.preventDefault()
    deleteSelected()
  }
}

/**
 * 支持从「地图版本管理」的「编辑」带参进入：?edit=1&map=MAP-V12
 * 顺序上先按版本号定位版本，再进入编辑态（load 内部会重置编辑开关）；
 * 只有当前生效版本允许直接进编辑，历史版本降级为预览。
 */
onMounted(async () => {
  const qMap = route.query.map

  loadPileTypes()
  await load()

  if (qMap) {
    const target = versions.value.find((v) => v.versionNo === String(qMap))
    if (target) {
      versionId.value = target.id
      await load()
    } else {
      ElMessage.warning(`未找到地图版本 ${String(qMap)}，已展示当前有效版本`)
    }
  }

  if (route.query.edit === '1') {
    if (currentVersion.value?.status === '生效') {
      editing.value = true
    } else {
      ElMessage.info('该地图版本已失效，仅支持预览')
    }
  }

  void loadTaskStats()
  void loadRobotModels()
  void refreshEstopState()
  startPolling()
  window.addEventListener('keydown', onKeydown)
})

onUnmounted(() => {
  window.removeEventListener('keydown', onKeydown)
})
</script>

<template>
  <div class="page mp-page" :class="{ standalone }">
    <div class="map-hd">
      <div class="hd-left">
        <h1>中控地图</h1>
        <div class="map-meta">
          <span class="map-ver">
            <em>地图版本</em>
            <select v-model="versionId" @change="load()">
              <option v-for="v in versions" :key="v.id" :value="v.id">
                {{ v.versionNo }} · {{ v.fileName }}{{ v.status === '生效' ? '（当前生效）' : '（仅预览）' }}
              </option>
            </select>
            <i v-if="currentVersion?.status === '生效'" class="vtag">当前生效</i>
            <i v-else class="vtag preview">仅预览</i>
          </span>
        </div>
      </div>
      <img class="hd-brand" :src="brandLogo" alt="北京擎仓机器人科技有限公司" />
      <div class="map-tools">
        <div class="msearch">
          <svg viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="1.8">
            <circle cx="11" cy="11" r="6.4" />
            <path d="m16 16 4.2 4.2" stroke-linecap="round" />
          </svg>
          <input v-model="keyword" placeholder="搜索点位编码 / 点位名称 / 机器人编码" @focus="searchOpen = true" />
          <div v-if="searchOpen && keyword.trim()" class="sres">
            <div v-if="!searchHits.length" class="sres-empty">无匹配结果</div>
            <div v-for="h in searchHits" :key="h.kind + h.code" class="sres-row" @click="pickHit(h)">
              <span class="sres-kind" :class="h.kind">{{ h.kind === 'point' ? '点' : '机' }}</span>
              <span class="mono">{{ h.code }}</span>
              <span class="sres-name">{{ h.name }}</span>
            </div>
          </div>
        </div>
      </div>
    </div>

    <div class="card mc-card">
      <!-- 编辑工具条：默认不出现，点右侧「编辑」后才展示。
           只保留功能按钮，类型等参数一律在弹窗里选，工具栏保持干净；
           复制、移动、删除、连线、建区域等批量动作统一走右键框选菜单。 -->
      <div v-if="editing" class="edtbar">
        <span class="eg">
          <button class="eb" :class="{ on: mode === 'point' }" @click="switchMode('point')">＋ 点位</button>
          <button class="eb" :class="{ on: mode === 'line' }" @click="switchMode('line')">＋ 线边</button>
          <button class="eb" :class="{ on: mode === 'zone' }" @click="switchMode('zone')">＋ 区域</button>
        </span>

        <span class="esep" />

        <span class="eg">
          <button class="eb" :disabled="!history.stack.length" @click="undo">撤销</button>
          <button class="eb" :disabled="!history.redo.length" @click="redo">重做</button>
          <el-dropdown trigger="click" @command="onToolCommand">
            <button class="eb">更多 ▾</button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item v-perm="'BTN:P14:EDIT'" command="canvas">地图尺寸（{{ canvasW }} × {{ canvasH }}）…</el-dropdown-item>
                <el-dropdown-item v-perm="'BTN:P14:EDIT'" command="scale">地图比例（px/m）…</el-dropdown-item>
                <el-dropdown-item v-perm="'BTN:P14:EDIT'" command="offset">偏移选中点位…</el-dropdown-item>
                <el-dropdown-item command="shortcut" divided>快捷键说明</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </span>

        <span class="egrow" />

        <span class="ehint">
          <template v-if="mode === 'select'">右键拖拽框选点位 → 就地弹出批量操作</template>
          <template v-else>{{ editHint }}</template>
        </span>
        <span v-if="dirty" class="ehint warn">有未保存改动</span>
        <button class="eb primary" :disabled="!dirty || saving" @click="handleSave">保存</button>
      </div>

      <!-- 地图工作台 -->
      <div
        ref="wrapEl"
        class="canvas-wrap"
        :class="{ editing, standalone }"
        v-loading="loading"
      >
          <MapCanvas
            :zones="layout.zones"
            :points="layout.points"
            :lines="layout.lines"
            :robots="map?.robots ?? []"
            :layers="layers"
            :hidden-zones="hiddenZones"
            :hidden-point-types="hiddenPointTypes"
            :hidden-line-dirs="hiddenLineDirs"
            :focus="focus"
            :selection="selection"
            :multi-points="multiPoints"
            :zoom="zoom"
            :pan="pan"
            :canvas-w="canvasW"
            :canvas-h="canvasH"
            :editing="editing"
            :mode="mode"
            :zone-draft="zoneDraft"
            :box-draft="boxDraft"
            @ready="onCanvasReady"
            @wheel="onWheel"
            @stage-down="onStageDown($event, pan)"
            @stage-move="stageMove"
            @stage-up="onStageUp($event)"
            @stage-click="onStageClick($event, pan)"
            @point-down="onPointDown"
            @point-click="onPointClick"
            @line-click="onLineClick"
            @zone-click="onZoneClick"
            @robot-click="selectRobot"
          />

          <div v-if="linkFrom" class="mc-tip">
            连线起点 <b class="mono">{{ linkFrom }}</b>，请点击终点点位
            <span class="mc-tip-x" @click="cancelLink">取消</span>
          </div>

          <!-- 线边图例：只显示当前数据里真实存在的通行类型，避免出现永远用不上的说明 -->
          <div v-if="layers.line && lineLegend.length" class="edge-legend">
            <div v-for="g in lineLegend" :key="g.key" class="lg-row">
              <svg viewBox="0 0 34 8" width="34" height="8">
                <line x1="1" y1="4" x2="33" y2="4" :class="g.cls" />
              </svg>
              <span>{{ g.label }}</span>
              <em class="lg-n">{{ g.n }}</em>
            </div>
          </div>

          <!-- 编辑中浮条 -->
          <div v-if="editing" class="editbadge">
            <i class="dot" />
            <span>编辑中 · {{ currentVersion?.versionNo }}</span>
            <span v-if="dirty" class="unsaved">未保存</span>
            <button class="ea" @click="exitEdit">退出</button>
          </div>

          <!-- 右键框选后的选区功能菜单：与顶部工具条同一套动作，就近弹出 -->
          <div
            v-if="ctxMenu.visible"
            class="ctx-menu"
            :style="{ left: ctxMenu.x + 'px', top: ctxMenu.y + 'px' }"
            @mousedown.stop
            @contextmenu.prevent
          >
            <div class="ctx-hd">
              已选 <b>{{ multiPoints.length }}</b> 个点位 · <b>{{ ctxMenu.lineCodes.length }}</b> 条线边
            </div>
            <button class="ctx-i" @click="createZoneFromCtx">
              <span class="ci-ico">▭</span>
              创建区域（按选区）
              <em>{{ Math.round(ctxMenu.rect.w) }} × {{ Math.round(ctxMenu.rect.h) }}</em>
            </button>
            <button class="ctx-i" :disabled="multiPoints.length < 2" @click="openBatchLines(multiPoints)">
              <span class="ci-ico">⤳</span>
              批量创建线边
              <em>{{ multiPoints.length < 2 ? '至少 2 个点位' : `${multiPoints.length} 个点位` }}</em>
            </button>
            <button class="ctx-i" :disabled="!ctxMenu.lineCodes.length" @click="openAttrDialog">
              <span class="ci-ico">⚙</span>
              批量设置线边参数
              <em>{{ ctxMenu.lineCodes.length ? `${ctxMenu.lineCodes.length} 条` : '无线边' }}</em>
            </button>
            <button class="ctx-i" :disabled="!multiPoints.length" @click="duplicatePoints(multiPoints)">
              <span class="ci-ico">⧉</span>
              复制选区内点位
              <em>{{ multiPoints.length ? `${multiPoints.length} 个` : '未选中' }}</em>
            </button>
            <button class="ctx-i" :disabled="!multiPoints.length" @click="openMoveDialog">
              <span class="ci-ico">✥</span>
              移动选区内点位
              <em>{{ multiPoints.length ? `${multiPoints.length} 个` : '未选中' }}</em>
            </button>
            <i class="ctx-sep" />
            <button class="ctx-i danger" :disabled="!multiPoints.length" @click="removeSelectedPoints">
              <span class="ci-ico">✕</span>
              删除选区内点位
            </button>
            <button class="ctx-i" @click="clearMulti">
              <span class="ci-ico">◌</span>
              取消选择
            </button>
          </div>

          <!-- 缩放条 -->
          <div class="zoombar">
            <button class="zb" title="缩小" @click="zoomBy(-0.15)">−</button>
            <span class="zl mono">{{ Math.round(zoom * 100) }}%</span>
            <button class="zb" title="放大" @click="zoomBy(0.15)">＋</button>
            <i class="zsep" />
            <button class="zb wide" title="适应视图" @click="resetView">适应</button>
            <button class="zb" title="全屏" @click="toggleFullscreen">
              <svg viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round">
                <path d="M4 9V4h5M20 15v5h-5M15 4h5v5M9 20H4v-5" />
              </svg>
            </button>
          </div>

          <!-- 右侧操作条：消息 / 图层 / 图标对照 / 机器人状态 + 编辑 -->
          <div class="mrail">
            <button class="rb" :class="{ on: panel === 'msg' }" title="消息" @click="togglePanel('msg')">
              <svg viewBox="0 0 24 24" width="17" height="17" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linejoin="round">
                <path d="M4 5h16v11H9l-5 4V5Z" />
              </svg>
              <i v-if="alertCount" class="rbadge">{{ alertCount }}</i>
            </button>
            <button class="rb" :class="{ on: panel === 'layer' }" title="图层" @click="togglePanel('layer')">
              <svg viewBox="0 0 24 24" width="17" height="17" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linejoin="round">
                <path d="M12 3 3 8l9 5 9-5-9-5Z" />
                <path d="m3 13 9 5 9-5" />
              </svg>
            </button>
            <button class="rb" :class="{ on: panel === 'icon' }" title="图标对照" @click="togglePanel('icon')">
              <svg viewBox="0 0 24 24" width="17" height="17" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round">
                <circle cx="8" cy="8" r="3.2" />
                <rect x="13" y="13" width="7" height="7" rx="1.6" />
                <path d="M14.6 6.4h6M17.6 3.4v6" />
              </svg>
            </button>
            <button class="rb" :class="{ on: panel === 'robot' }" title="机器人状态统计" @click="togglePanel('robot')">
              <svg viewBox="0 0 24 24" width="17" height="17" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round">
                <rect x="4" y="8" width="16" height="10" rx="3" />
                <path d="M12 8V5M9 13h.01M15 13h.01" />
              </svg>
            </button>
            <button class="rb" :class="{ on: panel === 'tk' }" title="今日任务统计" @click="togglePanel('tk')">
              <svg viewBox="0 0 24 24" width="17" height="17" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round">
                <path d="M4 3v18h17" />
                <path d="M8 17v-5M12.5 17V7M17 17v-3.5" />
              </svg>
            </button>
            <i class="rsep" />
            <!-- 一键急停：全场机器人立即停止动作，再点一次全场恢复（原型 P14 红色 S 按钮） -->
            <button
              class="rb estop"
              :class="{ on: globalEstop }"
              :title="globalEstop ? '全场恢复 · 解除急停，机器人按原任务续接' : '全场急停 · 所有机器人立即停止动作，再点一次恢复'"
              :disabled="estopBusy"
              @click="toggleGlobalEstop"
            >
              <svg viewBox="0 0 20 20" width="19" height="19">
                <circle cx="10" cy="10" r="8.6" fill="#F53F3F" />
                <circle cx="10" cy="10" r="8.6" fill="none" stroke="#fff" stroke-opacity=".55" stroke-width="1.1" />
                <text x="10" y="14.2" text-anchor="middle" font-size="11.5" font-weight="700" font-family="Arial,Helvetica,sans-serif" fill="#fff">S</text>
              </svg>
            </button>
            <button
              class="rb edit"
              :class="{ on: editing, off: !editing && currentVersion?.status !== '生效' }"
              :title="
                editing
                  ? '退出编辑'
                  : currentVersion?.status === '生效'
                    ? '编辑地图 · 仅当前生效版本可用'
                    : '历史版本仅支持预览，请在地图版本管理中生效后再编辑'
              "
              @click="editing ? exitEdit() : enterEdit()"
            >
              <svg viewBox="0 0 24 24" width="17" height="17" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linejoin="round">
                <path d="M4 20h4L19 9l-4-4L4 16v4Z" />
                <path d="m13.5 6.5 4 4" />
              </svg>
            </button>
          </div>

          <!-- 消息面板：分类筛选 + 已读未读 -->
          <div v-if="panel === 'msg'" class="mc-panel mc-panel-msg">
            <div class="mp-hd">
              <span>消息 · 实时告警<em v-if="alertCount" class="hd-unread">{{ alertCount }} 条未读</em></span>
              <span class="mp-x" @click="panel = null">×</span>
            </div>
            <div class="msg-cats">
              <button
                v-for="c in categoryStats"
                :key="c.key"
                class="mcat"
                :class="{ on: alertCategory === c.key, zero: !c.total }"
                @click="alertCategory = c.key"
              >
                {{ c.label }}
                <b v-if="c.total">{{ c.total }}</b>
                <i v-if="c.unread" class="mcat-unread">{{ c.unread }}</i>
              </button>
            </div>
            <div class="mp-bd">
              <div v-if="!filteredAlerts.length" class="pan-empty">
                {{ alertCategory === '全部' ? '当前无告警' : `「${alertCategory}」暂无消息` }}
              </div>
              <div
                v-for="a in filteredAlerts"
                :key="a.id"
                class="msg"
                :class="[alertClass(a.level), { read: isRead(a) }]"
                @click="openAlert(a)"
              >
                <div class="msg-top">
                  <i class="dot" />
                  <span class="lv">{{ a.level }}</span>
                  <span class="cat">{{ a.category || '其他' }}</span>
                  <span class="tm mono">{{ alertTime(a.time) }}</span>
                </div>
                <div class="msg-tx">{{ a.title }}</div>
                <div class="msg-sub">{{ a.detail }}</div>
                <div v-if="a.deviceCode" class="msg-sub mono">{{ a.deviceCode }}</div>
                <span v-if="!isRead(a)" class="unread-flag">未读</span>
              </div>
            </div>
            <div class="mp-ft">
              <button class="eb" :disabled="!filteredAlerts.length" @click="markAllRead">全部已读</button>
              <button class="eb" :disabled="!filteredAlerts.length" @click="stepAlert(-1)">上一条</button>
              <button class="eb" :disabled="!filteredAlerts.length" @click="stepAlert(1)">下一条</button>
            </div>
          </div>

          <!-- 机器人状态统计 -->
          <div v-if="panel === 'robot'" class="mc-panel">
            <div class="mp-hd">
              <span>机器人状态统计</span>
              <span class="mp-x" @click="panel = null">×</span>
            </div>
            <div class="mp-bd">
              <div class="rstats">
                <div v-for="s in robotStats" :key="s.key" class="stat">
                  <b :class="s.cls">{{ s.n }}</b>
                  <span>{{ s.key }}</span>
                </div>
              </div>
              <label v-for="r in map?.robots" :key="r.code" class="rrow" @click="selectRobot(r)">
                <RobotGlyph :state="r.runState" :online="r.online" :size="20" />
                <span class="mono">{{ r.code }}</span>
                <span class="st">{{ r.online === false ? '离线' : r.runState || '空闲' }}</span>
                <span class="bt mono">{{ r.battery ?? '-' }}%</span>
              </label>
            </div>
          </div>

          <!-- 今日任务统计 -->
          <div v-if="panel === 'tk'" v-loading="taskStatsLoading" class="mc-panel mc-panel-tk">
            <div class="mp-hd">
              <span>今日任务统计</span>
              <span class="mp-x" @click="panel = null">×</span>
            </div>
            <div class="mp-bd">
              <div class="tk-sum">
                当日订单任务 <b>{{ taskStats?.total ?? 0 }}</b> 单　·　{{ taskStats?.date ?? '—' }} 00:00 至当前
              </div>
              <div
                v-for="r in taskRows"
                :key="r.key"
                class="tk-row"
                :title="r.taskNos.length ? r.taskNos.join('、') : '无任务'"
              >
                <span class="nm"><i class="d" :style="{ background: r.color }" />{{ r.key }}</span>
                <span class="bar"><em :style="{ width: `${r.pct}%`, background: r.color }" /></span>
                <span class="val">{{ r.value }}</span>
              </div>
              <div v-if="!taskRows.length" class="pan-empty">暂无任务统计</div>
            </div>
            <div class="mp-ft tk-ft">
              口径：按订单任务（OTK）入池时间统计当日任务；「已取消 / 已挂起」计入异常，不计入完成。
              <template v-if="taskStats?.fallback">
                <br />当日暂无任务，展示 {{ taskStats.date }} 的数据。
              </template>
            </div>
          </div>

          <!-- 图层面板 -->
          <div v-if="panel === 'layer'" class="mc-panel">
            <div class="mp-hd">
              <span>图层</span>
              <span class="mp-x" @click="panel = null">×</span>
            </div>
            <div class="mp-bd">
              <div v-if="focus" class="lg-hint">
                已高亮：<b>{{ focus.key }}</b>
                <span class="lg-hint-tip">点击画布空白处恢复</span>
              </div>
              <div class="lg">
                <div class="lg-hd" @click="groupOpen.zone = !groupOpen.zone">
                  <i class="cv" :class="{ open: groupOpen.zone }" />
                  <input type="checkbox" :checked="layers.zone" @change="onZoneAll" @click.stop />
                  <span class="nm">区域</span>
                  <span class="cn">{{ zoneVisible }}/{{ layout.zones.length }}</span>
                </div>

                <div v-show="groupOpen.zone" class="lg-bd">
                  <div v-for="g in zoneTree" :key="g.type" class="lg">
                    <div class="lg-hd lv2" @click="zoneGroupOpen[g.type] = !zoneGroupOpen[g.type]">
                      <i class="cv" :class="{ open: zoneGroupOpen[g.type] === true }" />
                      <input
                        type="checkbox"
                        :class="{ partial: zoneGroupState(g.type).on > 0 && !zoneGroupState(g.type).all }"
                        :checked="zoneGroupState(g.type).on > 0"
                        @change="toggleZoneGroup(g.type)"
                        @click.stop
                      />
                      <span class="nm">{{ g.type }}</span>
                      <span class="cn">{{ zoneGroupState(g.type).on }}/{{ g.items.length }}</span>
                    </div>
                    <div v-show="zoneGroupOpen[g.type] === true" class="lg-bd">
                      <label
                        v-for="z in g.items" :key="z.code"
                        class="li li-focus"
                        :class="{ on: isFocused('zone', z.code) }"
                      >
                        <input type="checkbox" :checked="!hiddenZones.includes(z.code)" @change="toggleZone(z.code)" />
                        <span class="nm" @click.prevent="toggleFocus('zone', z.code)">{{ z.code }} · {{ z.name }}</span>
                      </label>
                    </div>
                  </div>
                </div>
              </div>

              <div class="lg">
                <div class="lg-hd" @click="groupOpen.line = !groupOpen.line">
                  <i class="cv" :class="{ open: groupOpen.line }" />
                  <input type="checkbox" :checked="layers.line" @change="onLineAll" @click.stop />
                  <span class="nm">线边 / 巷道中心线</span>
                  <span class="cn">{{ layout.lines.length }}</span>
                </div>
                <div v-show="groupOpen.line" class="lg-bd">
                  <div v-for="d in lineDirRows" :key="d.key" class="li li-focus" :class="{ on: isFocused('lineDir', d.key) }">
                    <input
                      type="checkbox"
                      :checked="isDirOn(d.key)"
                      :disabled="!layers.line"
                      @change="toggleLineDir(d.key)"
                      @click.stop
                    />
                    <svg viewBox="0 0 34 8" width="26" height="8" class="li-ic">
                      <line x1="1" y1="4" x2="33" y2="4" :class="d.cls" />
                    </svg>
                    <span class="nm" @click.prevent="toggleFocus('lineDir', d.key)">{{ d.key }}</span>
                    <span class="cn">{{ d.n }}</span>
                  </div>
                </div>
              </div>

              <div class="lg">
                <div class="lg-hd" @click="groupOpen.point = !groupOpen.point">
                  <i class="cv" :class="{ open: groupOpen.point }" />
                  <input type="checkbox" :checked="layers.point" @change="onPointAll" @click.stop />
                  <span class="nm">点位</span>
                  <span class="cn">{{ pointVisible }}/{{ layout.points.length }}</span>
                </div>
                <div v-show="groupOpen.point" class="lg-bd">
                  <label
                    v-for="g in pointTree" :key="g.type"
                    class="li li-focus"
                    :class="{ on: isFocused('pointType', g.type) }"
                  >
                    <input
                      type="checkbox"
                      :checked="!hiddenPointTypes.includes(g.type)"
                      :disabled="!layers.point"
                      @change="togglePointType(g.type)"
                    />
                    <svg width="14" height="14" viewBox="-11 -11 22 22" class="li-ic">
                      <PointGlyph :type="g.type" />
                    </svg>
                    <span class="nm" @click.prevent="toggleFocus('pointType', g.type)">{{ g.type }}</span>
                    <span class="cn">{{ g.items.length }}</span>
                  </label>
                </div>
              </div>

              <label class="lg-hd">
                <span class="cv placeholder" />
                <input type="checkbox" :checked="layers.robot" @change="onRobotAll" />
                <span class="nm">机器人</span>
                <span class="cn">{{ (map?.robots ?? []).length }}</span>
              </label>

              <label class="lg-hd">
                <span class="cv placeholder" />
                <input type="checkbox" :checked="layers.label" @change="onLabelAll" />
                <span class="nm">编码标签</span>
                <span class="cn">悬浮/选中显示</span>
              </label>
            </div>
          </div>

          <!-- 图标对照面板 -->
          <div v-if="panel === 'icon'" class="mc-panel mc-panel-icon">
            <div class="mp-hd">
              <span>图标对照</span>
              <span class="mp-x" @click="panel = null">×</span>
            </div>
            <div class="mp-bd">
              <div class="ic-sec">点位 · 形状区分类型</div>
              <div v-for="it in POINT_ICONS" :key="it.type" class="ic-row">
                <svg width="18" height="18" viewBox="-11 -11 22 22" class="ic-svg">
                  <PointGlyph :type="it.type" />
                </svg>
                <span class="nm">{{ it.type }}</span>
                <span class="dsc">{{ it.desc }}</span>
              </div>

              <div class="ic-sec">点位 · 角标区分状态</div>
              <div v-for="it in POINT_STATE_ICONS" :key="it.label" class="ic-row">
                <svg width="18" height="18" viewBox="-11 -11 22 22" class="ic-svg">
                  <PointGlyph :type="it.type" :state="it.state" />
                </svg>
                <span class="nm">{{ it.label }}</span>
                <span class="dsc">{{ it.desc }}</span>
              </div>

              <div class="ic-sec">机器人 · 底色与符号区分运行态</div>
              <div v-for="it in ROBOT_ICONS" :key="it.label" class="ic-row">
                <svg width="18" height="18" viewBox="-11 -11 22 22" class="ic-svg">
                  <RobotGlyph :state="it.state" :online="it.online" :size="18" />
                </svg>
                <span class="nm">{{ it.label }}</span>
                <span class="dsc">{{ it.desc }}</span>
              </div>
            </div>
          </div>
        </div>
      </div>

    <!-- 详情抽屉 -->
    <!-- 无遮罩：抽屉打开时仍可直接操作画布；lock-scroll 关掉避免滚动条消失引起画布跳动 -->
    <el-drawer
      v-model="drawer"
      :with-header="false"
      size="384px"
      :lock-scroll="false"
      :modal="false"
      modal-class="mc-drawer-mask"
      :close-on-press-escape="true"
    >
      <div v-if="dwHead" class="dw-hd">
        <div class="dw-tt">
          <span class="mono dw-code">{{ dwHead.code }}</span>
          <span class="sub dw-extra">{{ dwHead.extra }}</span>
          <i class="dw-x" @click="drawer = false">✕</i>
        </div>
        <div v-if="dwTabs.length" class="dw-tabs">
          <button
            v-for="t in dwTabs"
            :key="t.key"
            class="dw-tab"
            :class="{ on: activeTab === t.key }"
            @click="activeTab = t.key"
          >
            {{ t.text }}
          </button>
        </div>
      </div>

      <div class="dw-bd">
        <template v-if="selPoint && activeTab === 'base'">
          <el-descriptions :column="1" border size="small">
            <el-descriptions-item label="点位编码">
              <span class="mono">{{ selPoint.code }}</span>
              <span class="sub" style="margin-left: 6px">系统生成</span>
            </el-descriptions-item>
            <el-descriptions-item label="名称">
              <!-- 名称默认与编码一致，可直接改；清空即回落到编码 -->
              <el-input
                v-if="editing"
                :model-value="selPoint.name"
                size="small"
                maxlength="64"
                placeholder="留空则与点位编码一致"
                @update:model-value="(v: string) => setPointName(selPoint!, v)"
              />
              <span v-else>{{ selPoint.name || selPoint.code }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="类型">
              <!-- 类型可在编辑态切换；切到非充电桩会清空充电桩类型 -->
              <el-select
                v-if="editing"
                :model-value="selPoint.pointType"
                size="small"
                style="width: 100%"
                @update:model-value="(v: string) => setPointType(selPoint!, v)"
              >
                <el-option v-for="t in MAP_POINT_TYPES" :key="t" :label="t" :value="t" />
              </el-select>
              <span v-else>{{ selPoint.pointType }}</span>
            </el-descriptions-item>
            <el-descriptions-item v-if="selPoint.pointType === '充电桩'" label="充电桩类型">
              <el-select
                v-if="editing"
                :model-value="selPoint.pileType || ''"
                placeholder="请选择"
                size="small"
                style="width: 100%"
                @update:model-value="(v: string) => setPointPileType(selPoint!, v)"
              >
                <el-option v-for="p in pileTypes" :key="p.code" :label="`${p.name}（${p.code}）`" :value="p.code" />
              </el-select>
              <span v-else>{{ selPoint.pileTypeName || selPoint.pileType || '未设置' }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="坐标">{{ selPoint.x }} , {{ selPoint.y }}</el-descriptions-item>
            <el-descriptions-item label="所属区域">{{ selPoint.zone || '—' }}</el-descriptions-item>
            <el-descriptions-item label="占用状态">
              <span class="status">
                <i class="dot" :class="pointStateClass(selPoint.state)" />{{ selPoint.state || '空闲' }}
              </span>
            </el-descriptions-item>
            <el-descriptions-item label="绑定库位">
              <template v-if="selPoint.boundLocCount">
                <span class="mono">{{ selPoint.boundLocCode }}</span>
                <span class="sub"> 等 {{ selPoint.boundLocCount }} 个</span>
              </template>
              <span v-else class="sub">未绑定</span>
            </el-descriptions-item>
            <el-descriptions-item label="当前任务">
              <span v-if="selPoint.taskNo" class="mono">{{ selPoint.taskNo }}</span>
              <span v-else class="sub">无</span>
            </el-descriptions-item>
            <el-descriptions-item v-if="selPoint.pointType === '充电桩'" label="充电桩在线">
              <el-switch
                :model-value="!selPoint.offline"
                :loading="pileSwitching"
                active-text="在线"
                inactive-text="离线"
                @change="onPileOnlineChange"
              />
              <span class="sub" style="margin-left: 8px">
                {{ selPoint.offline ? '已退出充电选桩' : '参与充电选桩' }}
              </span>
            </el-descriptions-item>
            <el-descriptions-item label="调度状态">
              <span class="status">
                <i class="dot" :class="selPoint.disabled ? 'err' : 'on'" />
                {{ selPoint.disabled ? '已禁用（不参与放行）' : '正常放行' }}
              </span>
            </el-descriptions-item>
            <el-descriptions-item label="关联线边">{{ pointLines.length }} 条</el-descriptions-item>
          </el-descriptions>

          <p class="dr-tip">
            点位被库位绑定时不可删除，请先在「作业点绑定」解绑；禁用只影响调度放行，不改变拓扑。
            充电桩点位的「在线 / 离线」与充电桩管理的基础数据联动，下线后退出充电选桩；充电中的桩需先结束充电才能下线。
          </p>
        </template>

        <template v-else-if="selPoint && activeTab === 'rel'">
          <div v-if="!pointLines.length" class="dw-empty">该点位没有关联线边</div>
          <div v-for="it in pointLines" :key="it.l.lineCode" class="rel-row">
            <div class="rel-hd">
              <span class="mono">{{ it.l.lineCode }}</span>
              <span class="rel-mark">{{ it.out ? '起点' : '终点' }}</span>
              <span class="rel-dir" :class="{ block: it.dir === '禁行' }">{{ it.dir }}</span>
              <span class="rel-len">{{ it.len }} m</span>
            </div>
            <div class="rel-bd">
              <span class="sub">对端</span>
              <span class="mono">{{ it.peer }}</span>
              <span class="rel-peer-name">{{ pointIndex.get(it.peer)?.name || '—' }}</span>
              <span class="op-link" @click="gotoLine(it.l)">查看线边</span>
            </div>
          </div>
          <p class="dr-tip">线边两端点位共用同一条通行规则；改通行方向需进入编辑态，保存布局后生效。</p>
        </template>

        <template v-else-if="selRobot && activeTab === 'base'">
          <el-descriptions :column="1" border size="small">
            <el-descriptions-item label="机器人编码">
              <span class="mono">{{ selRobot.code }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="名称">{{ selRobot.name }}</el-descriptions-item>
            <el-descriptions-item label="所属仓库">{{ map?.warehouseCode || '—' }}</el-descriptions-item>
            <el-descriptions-item label="机型">{{ selRobot.modelCode || '—' }}</el-descriptions-item>
            <el-descriptions-item label="运行状态">
              <span class="status">
                <i class="dot" :class="selRobot.online ? 'on' : 'err'" />
                {{ selRobot.online ? selRobot.runState || '在线' : '离线' }}
              </span>
            </el-descriptions-item>
            <el-descriptions-item label="作业状态">{{ selRobot.jobState || '—' }}</el-descriptions-item>
            <el-descriptions-item label="电量">
              <el-progress
                :percentage="selRobot.battery ?? 0"
                :stroke-width="8"
                :color="(selRobot.battery ?? 0) < 20 ? '#F53F3F' : '#00B42A'"
              />
            </el-descriptions-item>
            <el-descriptions-item label="本体载荷">{{ selRobot.slots ?? '—' }} 位货位</el-descriptions-item>
            <el-descriptions-item label="实时速度">
              <span class="sub">—（WCS 未接入实时速度）</span>
            </el-descriptions-item>
            <el-descriptions-item label="累计里程">
              <span class="sub">—（WCS 未接入里程统计）</span>
            </el-descriptions-item>
            <el-descriptions-item label="今日完成">{{ selRobot.todayDone ?? 0 }} 单</el-descriptions-item>
            <el-descriptions-item label="所在点位">
              {{ selRobot.pointCode || '—' }}
              <span class="sub">{{ selRobot.pointName }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="地图坐标">
              {{ robotPos(selRobot) }} · 朝向 {{ selRobot.heading ?? 0 }}°
            </el-descriptions-item>
            <el-descriptions-item label="停靠约束">路径点 / 等待点 / 充电桩，按机型尺寸校验</el-descriptions-item>
            <el-descriptions-item label="状态备注">{{ robotStateNote }}</el-descriptions-item>
          </el-descriptions>

          <!-- 基础操作与设备控制都收在「基础数据」栏：中间一条分割线区分 -->
          <div class="dr-ops dr-ops-base">
            <el-button size="small" @click="centerOn(selRobot.x ?? 0, selRobot.y ?? 0)">画布定位</el-button>
            <el-button size="small" :disabled="!selRobot.pointCode" @click="focusRobotPoint(selRobot)">
              所在点位
            </el-button>
            <el-button v-perm="'BTN:P14:EDIT'" size="small" type="primary" plain @click="activeTab = 'dispatch'">手动调度</el-button>
          </div>

          <div class="dr-ops dr-ops-cmd">
            <el-button
              v-for="op in robotOps"
              :key="op.key"
              size="small"
              :type="op.danger ? 'danger' : undefined"
              :plain="op.danger"
              :disabled="op.disabled"
              :loading="robotCmdBusy === op.key"
              :title="op.disabled ? `${op.label}当前不可用：${op.tip}` : op.tip"
              @click="runRobotCmd(op.key, op.label)"
            >
              {{ op.label }}
            </el-button>
            <el-tooltip :content="ROBOT_OP_NOTE" placement="top" effect="dark">
              <span class="dr-info">i</span>
            </el-tooltip>
          </div>
        </template>

        <template v-else-if="selRobot && activeTab === 'task'">
          <div class="mt-now">
            <div class="mt-now-hd">
              <span class="sub">当前任务</span>
              <span v-if="selRobot.taskNo" class="mono">{{ selRobot.taskNo }}</span>
              <span v-else class="sub">无</span>
            </div>
            <div class="mt-now-bd">
              <span>{{ selRobot.jobState || '空闲' }}</span>
              <span class="mt-sep">·</span>
              <span>{{ selRobot.pointName || selRobot.pointCode || '—' }}</span>
            </div>
          </div>

          <div v-if="!selRobot.tasks?.length" class="dw-empty">该机器人没有未结束的机器人任务</div>
          <div v-for="t in selRobot.tasks" :key="t.taskNo + t.status" class="mt-row">
            <div class="mt-hd">
              <span class="mono">{{ t.taskNo }}</span>
              <span class="mt-st" :class="taskStatusClass(t.status)">{{ t.status }}</span>
            </div>
            <div class="mt-bd">
              <span class="sub">{{ t.taskType || '—' }}</span>
              <span class="mt-sep">·</span>
              <span class="mono">{{ t.fromPoint || '—' }} → {{ t.toPoint || '—' }}</span>
            </div>
            <div v-if="t.remark" class="mt-ft">{{ t.remark }}</div>
          </div>
          <p class="dr-tip">点开「任务管理 → 机器人任务」可查看完整下发记录与挂起操作。</p>
        </template>

        <template v-else-if="selRobot && activeTab === 'alert'">
          <div v-if="!robotAlerts.length" class="dw-empty">该机器人暂无告警</div>
          <div v-for="a in robotAlerts" :key="a.id" class="al-row" :class="a.level">
            <div class="al-hd">
              <span class="al-lv">{{ a.level }}</span>
              <span class="al-title">{{ a.title }}</span>
              <span class="sub al-time">{{ a.time }}</span>
            </div>
            <div v-if="a.detail" class="al-bd">{{ a.detail }}</div>
          </div>
          <p class="dr-tip">告警来自中控消息流，处置后自动从列表移除。</p>
        </template>

        <template v-else-if="selRobot && activeTab === 'dispatch'">
          <div class="md-seg">
            <button class="md-seg-i" :class="{ on: mdForm.mode === 'move' }" @click="mdForm.mode = 'move'">
              点位下发
            </button>
            <button class="md-seg-i" :class="{ on: mdForm.mode === 'charge' }" @click="mdForm.mode = 'charge'">
              充电下发
            </button>
          </div>

          <template v-if="mdForm.mode === 'move'">
            <div class="md-fld">
              <label>任务类型</label>
              <el-select v-model="mdForm.jobType" size="small" style="width: 100%">
                <el-option label="空驶（仅移动）" value="空驶" />
                <el-option label="取箱" value="取箱" />
                <el-option label="放箱" value="放箱" />
                <el-option label="交接" value="交接" />
              </el-select>
            </div>
            <div class="md-fld">
              <label>目标点位</label>
              <el-select v-model="mdForm.pointCode" size="small" filterable clearable placeholder="选择或地图选点" style="width: 100%">
                <el-option v-for="p in mdPointOptions" :key="p.code" :label="p.label" :value="p.code" />
              </el-select>
              <div class="md-acts">
                <el-button link size="small" :type="pickTarget ? 'warning' : 'primary'" @click="pickPointOnMap">
                  {{ pickTarget ? '请在画布点击点位…' : '地图选点' }}
                </el-button>
                <el-button link size="small" @click="fillRobotCurPoint">取当前点位</el-button>
              </div>
            </div>
          </template>

          <template v-else>
            <div class="md-fld">
              <label>充电策略</label>
              <el-select v-model="mdForm.chargeRule" size="small" style="width: 100%">
                <el-option label="就近空闲桩优先" value="就近空闲桩优先" />
                <el-option label="同库区空闲桩优先" value="同库区空闲桩优先" />
                <el-option label="排队最短的桩优先" value="排队最短的桩优先" />
              </el-select>
            </div>
            <div class="md-fld">
              <label>目标电量</label>
              <el-input-number v-model="mdForm.targetSoc" :min="20" :max="100" :step="5" size="small" style="width: 100%" />
            </div>
            <p class="md-hint">充电下发不指定桩位，由系统按策略从「未禁用 / 未下线 / 未故障 / 未占用」的充电桩中选择。</p>
          </template>

          <div class="md-fld">
            <label>下发方式</label>
            <el-radio-group v-model="mdForm.way" size="small">
              <el-radio value="now">立即下发</el-radio>
              <el-radio value="after">当前任务完成后下发</el-radio>
            </el-radio-group>
          </div>

          <el-button
            v-perm="'BTN:P14:EDIT'"
            type="primary"
            size="small"
            style="width: 100%; margin-top: 8px"
            :loading="mdSubmitting"
            :disabled="!selRobot.online"
            @click="submitDispatch"
          >
            {{ selRobot.online ? '下发任务' : '机器人离线，无法下发' }}
          </el-button>
          <p class="dr-tip">下发后生成一条机器人任务（来源记为手动调度），可在「机器人任务」中追踪执行结果。</p>
        </template>

        <template v-else-if="selLine">
          <el-descriptions :column="1" border size="small">
            <el-descriptions-item label="线边编码">
              <span class="mono">{{ selLine.lineCode }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="起点">
              <span class="mono">{{ selLine.fromPoint }}</span>
              <span class="dr-pid">{{ pointName(selLine.fromPoint) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="终点">
              <span class="mono">{{ selLine.toPoint }}</span>
              <span class="dr-pid">{{ pointName(selLine.toPoint) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="长度">
              <span>{{ lineLength(selLine) }} m</span>
              <span class="dr-pid">{{ Math.round(linePixels(selLine)) }} px ÷ {{ mapScale }} px/m</span>
            </el-descriptions-item>
          </el-descriptions>

          <div class="dr-opt">
            <span class="dr-opt-k">通行方向</span>
            <el-switch
              v-model="selLine.forwardOn"
              :active-text="`${selLine.fromPoint} → ${selLine.toPoint}`"
              :disabled="!editing"
              @change="markDirty"
            />
            <el-switch
              v-model="selLine.backwardOn"
              :active-text="`${selLine.toPoint} → ${selLine.fromPoint}`"
              :disabled="!editing"
              @change="markDirty"
            />
          </div>

          <!-- 正向配置：起点 → 终点 -->
          <div class="dr-dir">
            <div class="dr-dir-hd">
              <i class="dr-dir-tag on">顺向</i>
              <span class="mono">{{ selLine.fromPoint }} → {{ selLine.toPoint }}</span>
            </div>
            <div class="dr-opt">
              <span class="dr-opt-k">车头朝向</span>
              <el-select v-model="selLine.heading" size="small" style="width: 132px" :disabled="!editing" @change="markDirty">
                <el-option v-for="h in MAP_LINE_HEADINGS" :key="h" :label="h === '自动' ? '自动（沿线路）' : h" :value="h" />
              </el-select>
            </div>
            <div class="dr-opt">
              <span class="dr-opt-k">允许机型</span>
              <el-select
                :model-value="textToModels(selLine.allowModels)"
                multiple
                collapse-tags
                collapse-tags-tooltip
                size="small"
                placeholder="全部机型"
                style="width: 100%"
                :disabled="!editing"
                @update:model-value="(v: string[]) => setLineAllowModels(v)"
              >
                <el-option v-for="m in robotModels" :key="m.code" :label="modelLabel(m)" :value="m.code" />
              </el-select>
            </div>
          </div>

          <!-- 反向配置：终点 → 起点（仅双向时生效） -->
          <div class="dr-dir" :class="{ off: !selLine.backwardOn }">
            <div class="dr-dir-hd">
              <i class="dr-dir-tag">反向</i>
              <span class="mono">{{ selLine.toPoint }} → {{ selLine.fromPoint }}</span>
              <em v-if="!selLine.backwardOn">未开启反向通行，以下配置不生效</em>
            </div>
            <div class="dr-opt">
              <span class="dr-opt-k">车头朝向</span>
              <el-select v-model="selLine.headingBack" size="small" style="width: 132px" :disabled="!editing" @change="markDirty">
                <el-option v-for="h in MAP_LINE_HEADINGS" :key="h" :label="h === '自动' ? '自动（沿线路）' : h" :value="h" />
              </el-select>
            </div>
            <div class="dr-opt">
              <span class="dr-opt-k">允许机型</span>
              <el-select
                :model-value="textToModels(selLine.allowModelsBack)"
                multiple
                collapse-tags
                collapse-tags-tooltip
                size="small"
                placeholder="全部机型"
                style="width: 100%"
                :disabled="!editing"
                @update:model-value="(v: string[]) => setLineAllowModels(v, true)"
              >
                <el-option v-for="m in robotModels" :key="m.code" :label="modelLabel(m)" :value="m.code" />
              </el-select>
            </div>
          </div>

          <div class="dr-opt">
            <span class="dr-opt-k">反方向</span>
            <el-button v-perm="'BTN:P14:EDIT'" size="small" :disabled="!editing" @click="reverseLine(selLine)">反转方向</el-button>
            <el-button v-perm="'BTN:P14:EDIT'" size="small" :disabled="!editing" @click="addReverseLine(selLine)">生成反向线边</el-button>
          </div>
          <p class="dr-tip">
            线边编码与起点/终点由建边时确定，不可在此修改；其余参数（通行方向、正/反向车头朝向、正/反向允许机型）均可改，
            保存布局后生效。允许机型留空即全部机型。「生成反向线边」会按反向配置另建一条独立线边。
          </p>
        </template>

        <template v-else-if="selZone">
          <el-descriptions :column="1" border size="small">
            <el-descriptions-item label="区域编码">
              <span class="mono">{{ selZone.code }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="名称">{{ selZone.name }}</el-descriptions-item>
            <el-descriptions-item label="类型">{{ selZone.zoneType }}</el-descriptions-item>
            <el-descriptions-item label="位置">{{ selZone.x }} , {{ selZone.y }}</el-descriptions-item>
            <el-descriptions-item label="尺寸">{{ selZone.w }} × {{ selZone.h }}</el-descriptions-item>
            <el-descriptions-item label="固定区域">{{ selZone.fixed ? '是（不可删除）' : '否' }}</el-descriptions-item>
          </el-descriptions>
          <p class="dr-tip">固定区域由系统预置，不可删除；自定义区域可在编辑态移除。</p>
        </template>

        <div v-else class="dw-empty">在画布上选择点位 / 机器人 / 线边 / 区域查看详情</div>
      </div>

      <!-- 动作区：固定在抽屉底部，始终可见，不随内容滚动 -->
      <template #footer>
        <div class="dr-foot">
          <template v-if="selPoint">
            <el-button size="small" @click="centerOn(selPoint.x, selPoint.y)">定位</el-button>
            <span class="dr-foot-gap" />
            <el-switch
              :model-value="!!selPoint.disabled"
              active-text="禁用"
              inactive-text="正常"
              @change="onDisabledChange"
            />
            <el-button v-perm="'BTN:P14:EDIT'" type="danger" plain size="small" :disabled="!editing" @click="removePoint(selPoint)">
              删除点位
            </el-button>
          </template>

          <template v-else-if="selLine">
            <span class="dr-foot-tip">通行方向在编辑态可改</span>
            <span class="dr-foot-gap" />
            <el-button v-perm="'BTN:P14:EDIT'" type="danger" plain size="small" :disabled="!editing" @click="removeLine(selLine)">
              删除线边
            </el-button>
          </template>

          <template v-else-if="selZone">
            <el-button size="small" @click="centerOn(selZone.x + selZone.w / 2, selZone.y + selZone.h / 2)">
              定位
            </el-button>
            <span class="dr-foot-gap" />
            <el-button
              v-perm="'BTN:P14:EDIT'"
              type="danger"
              plain
              size="small"
              :disabled="!editing || selZone.fixed"
              @click="removeZone(selZone)"
            >
              删除区域
            </el-button>
          </template>
        </div>
      </template>
    </el-drawer>

    <!-- 新增点位：类型在弹窗里选，工具条只负责进入放点模式 -->
    <el-dialog v-model="pointDialog.visible" title="新增点位" width="420px" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="类型" required>
          <el-select v-model="pointDialog.pointType" style="width: 100%">
            <el-option v-for="t in MAP_POINT_TYPES" :key="t" :label="t" :value="t" />
          </el-select>
        </el-form-item>
        <el-form-item label="名称">
          <el-input v-model="pointDialog.name" placeholder="留空则与点位编码一致，之后可改" maxlength="64" />
        </el-form-item>
        <!-- 充电桩类型：仅「充电桩」点位需要，取值来自基础数据，这里只做选择 -->
        <el-form-item v-if="pointDialog.pointType === '充电桩'" label="充电桩类型" required>
          <el-select v-model="pointDialog.pileType" placeholder="请选择充电桩类型" style="width: 100%">
            <el-option v-for="p in pileTypes" :key="p.code" :label="`${p.name}（${p.code}）`" :value="p.code" />
          </el-select>
          <div class="dlg-hint">取自「基础数据 → 充电桩类型」，需新增类型请到该页面维护。</div>
        </el-form-item>
        <el-form-item label="所属区域">
          <el-input v-model="pointDialog.zone" placeholder="可留空" />
        </el-form-item>
        <el-form-item label="坐标">
          <span class="mono">{{ pointDialog.x }} , {{ pointDialog.y }}</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="pointDialog.visible = false">取消</el-button>
        <el-button v-perm="'BTN:P14:EDIT'" type="primary" @click="submitPoint">添加</el-button>
      </template>
    </el-dialog>

    <!-- 新增区域 -->
    <el-dialog v-model="zoneDialog.visible" title="新增区域" width="440px" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="名称" required>
          <el-input v-model="zoneDialog.name" placeholder="如 A 区巷道 / 临时缓存区" />
        </el-form-item>
        <el-form-item label="区域类型">
          <el-select v-model="zoneDialog.zoneType" style="width: 100%">
            <el-option v-for="t in MAP_ZONE_TYPES" :key="t" :label="t" :value="t" />
          </el-select>
          <div class="dlg-hint">
            「巷道」用于交通管控与同巷道任务合单；作业 / 交接 / 充电 / 缓存 / 归巢用于调度候选与统计。
          </div>
        </el-form-item>
        <el-form-item label="位置尺寸">
          <span class="mono">
            {{ zoneDialog.x }} , {{ zoneDialog.y }} · {{ zoneDialog.w }} × {{ zoneDialog.h }}
          </span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="zoneDialog.visible = false">取消</el-button>
        <el-button v-perm="'BTN:P14:EDIT'" type="primary" @click="submitZone">添加</el-button>
      </template>
    </el-dialog>

    <!-- 批量创建线边：先定标准参数，个别差异生成后单改 -->
    <el-dialog v-model="batchDialog.visible" title="批量创建线边" width="560px" destroy-on-close>
      <el-form label-width="110px">
        <el-form-item label="选中点位">
          <span class="mono">{{ multiPoints.length }} 个</span>
          <span class="dlg-hint">来自画布右键框选，可在框选范围内继续调整后再打开本弹窗</span>
        </el-form-item>
        <el-form-item label="连线方式">
          <el-select v-model="batchDialog.form.connect" style="width: 100%">
            <el-option label="就近连接（每点连最近 K 个）" value="就近连接" />
            <el-option label="横向串联（同一行相邻相连）" value="横向串联" />
            <el-option label="纵向串联（同一列相邻相连）" value="纵向串联" />
            <el-option label="全连接（两两相连，慎用）" value="全连接" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="batchDialog.form.connect === '就近连接'" label="每点连接数 K">
          <el-input-number v-model="batchDialog.form.k" :min="1" :max="8" />
        </el-form-item>
        <el-form-item label="通行方向">
          <el-radio-group v-model="batchDialog.form.dir">
            <el-radio-button value="顺向">顺向（起点→终点）</el-radio-button>
            <el-radio-button value="反向">反向（终点→起点）</el-radio-button>
            <el-radio-button value="双向">双向</el-radio-button>
          </el-radio-group>
        </el-form-item>

        <div class="dlg-hint block">
          下表的「顺向」指起点 → 终点，「反向」指终点 → 起点；双向线边的两个方向可分别配置。
        </div>

        <el-form-item label="顺向车头朝向">
          <el-select v-model="batchDialog.form.heading" style="width: 100%">
            <el-option v-for="h in MAP_LINE_HEADINGS" :key="h" :label="h === '自动' ? '自动（沿线路方向）' : h" :value="h" />
          </el-select>
        </el-form-item>
        <el-form-item label="顺向允许机型">
          <el-select
            v-model="batchDialog.form.allowModels"
            multiple
            collapse-tags
            collapse-tags-tooltip
            clearable
            placeholder="全部机型"
            style="width: 100%"
          >
            <el-option v-for="m in robotModels" :key="m.code" :label="modelLabel(m)" :value="m.code" />
          </el-select>
        </el-form-item>

        <template v-if="batchDialog.form.dir === '双向'">
          <el-form-item label="反向车头朝向">
            <el-select v-model="batchDialog.form.headingBack" style="width: 100%">
              <el-option v-for="h in MAP_LINE_HEADINGS" :key="h" :label="h === '自动' ? '自动（沿线路方向）' : h" :value="h" />
            </el-select>
          </el-form-item>
          <el-form-item label="反向允许机型">
            <el-select
              v-model="batchDialog.form.allowModelsBack"
              multiple
              collapse-tags
              collapse-tags-tooltip
              clearable
              placeholder="全部机型"
              style="width: 100%"
            >
              <el-option v-for="m in robotModels" :key="m.code" :label="modelLabel(m)" :value="m.code" />
            </el-select>
          </el-form-item>
        </template>

        <div class="form-grid">
          <el-form-item label="线边编码前缀">
            <el-input v-model="batchDialog.form.prefix" placeholder="如 L" />
          </el-form-item>
          <el-form-item label="流水位数">
            <el-input-number v-model="batchDialog.form.noDigits" :min="1" :max="3" />
          </el-form-item>
        </div>
        <div class="dlg-hint block">
          以上为标准参数，会批量套用到新生成的线边；个别线边若不同（车头朝向、单向/双向、允许机型），
          保存后单独点选该线边在右侧详情里改即可。允许机型留空 = 全部机型。
        </div>
      </el-form>
      <template #footer>
        <el-button @click="batchDialog.visible = false">取消</el-button>
        <el-button v-perm="'BTN:P14:EDIT'" type="primary" @click="submitBatchLines">生成线边</el-button>
      </template>
    </el-dialog>

    <!-- 批量设置选区内线边 -->
    <el-dialog v-model="attrDialog.visible" title="批量设置线边参数" width="520px" destroy-on-close>
      <el-form label-width="108px">
        <el-form-item label="适用线边">
          <span class="mono">{{ attrDialog.codes.length }} 条（选区内首尾都在选区内的线边）</span>
        </el-form-item>
        <el-form-item label="通行方向">
          <el-select v-model="attrDialog.dir" clearable placeholder="不修改" style="width: 100%">
            <el-option label="顺向单向（起点→终点）" value="顺向" />
            <el-option label="反向单向（终点→起点）" value="反向" />
            <el-option label="双向" value="双向" />
          </el-select>
        </el-form-item>

        <div class="dlg-hint block">
          下面按方向分别设置，留空或未选 = 该字段保持不变。双向线边两个方向可配不同值。
        </div>

        <div class="form-grid">
          <el-form-item label="顺向车头朝向">
            <el-select v-model="attrDialog.heading" clearable placeholder="不修改" style="width: 100%">
              <el-option v-for="h in MAP_LINE_HEADINGS" :key="h" :label="h === '自动' ? '自动（沿线路）' : h" :value="h" />
            </el-select>
          </el-form-item>
          <el-form-item label="反向车头朝向">
            <el-select v-model="attrDialog.headingBack" clearable placeholder="不修改" style="width: 100%">
              <el-option v-for="h in MAP_LINE_HEADINGS" :key="h" :label="h === '自动' ? '自动（沿线路）' : h" :value="h" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="顺向允许机型">
          <el-select
            v-model="attrDialog.allowModels"
            multiple
            collapse-tags
            collapse-tags-tooltip
            clearable
            placeholder="不修改（留空即不改）"
            style="width: 100%"
          >
            <el-option v-for="m in robotModels" :key="m.code" :label="modelLabel(m)" :value="m.code" />
          </el-select>
        </el-form-item>
        <el-form-item label="反向允许机型">
          <el-select
            v-model="attrDialog.allowModelsBack"
            multiple
            collapse-tags
            collapse-tags-tooltip
            clearable
            placeholder="不修改（留空即不改）"
            style="width: 100%"
          >
            <el-option v-for="m in robotModels" :key="m.code" :label="modelLabel(m)" :value="m.code" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="attrDialog.visible = false">取消</el-button>
        <el-button v-perm="'BTN:P14:EDIT'" type="primary" @click="submitAttrs">应用</el-button>
      </template>
    </el-dialog>

    <!-- 工具条「更多」：地图尺寸 / 比例 / 偏移，低频参数收进弹窗 -->
    <el-dialog
      v-model="toolDialog.visible"
      :title="
        toolDialog.kind === 'offset' ? '偏移选中点位' : toolDialog.kind === 'canvas' ? '地图尺寸' : '地图比例'
      "
      width="380px"
      destroy-on-close
    >
      <el-form v-if="toolDialog.kind === 'canvas'" label-width="80px">
        <el-form-item label="画布宽">
          <div class="num-row">
            <el-input v-model.number="canvasDialog.w" placeholder="宽" />
            <span class="unit">px</span>
          </div>
        </el-form-item>
        <el-form-item label="画布高">
          <div class="num-row">
            <el-input v-model.number="canvasDialog.h" placeholder="高" />
            <span class="unit">px</span>
          </div>
        </el-form-item>
        <div class="dlg-hint" style="padding-left: 80px">
          当前 {{ canvasW }} × {{ canvasH }}。点位坐标超过画布就会跑到可视范围外，可按需放大；
          不能小于现有图元范围（宽高需 200 ~ 20000）。
        </div>
      </el-form>
      <el-form v-else-if="toolDialog.kind === 'offset'" label-width="80px">
        <el-form-item label="偏移量">
          <div class="num-row">
            <el-input v-model.number="offset.dx" placeholder="dX" />
            <span class="unit">px</span>
            <el-input v-model.number="offset.dy" placeholder="dY" />
            <span class="unit">px</span>
          </div>
        </el-form-item>
        <div class="dlg-hint" style="padding-left: 80px">
          当前点位 <span class="mono">{{ selPoint?.code || '—' }}</span>，正数向右 / 向下。
        </div>
      </el-form>
      <el-form v-else label-width="80px">
        <el-form-item label="比例">
          <div class="num-row">
            <el-input v-model.number="scaleInput" placeholder="px/m" />
            <span class="unit">px/m</span>
          </div>
        </el-form-item>
        <div class="dlg-hint" style="padding-left: 80px">地图画布上 1 米对应的像素数，影响距离与路径长度的换算。</div>
      </el-form>
      <template #footer>
        <el-button @click="toolDialog.visible = false">取消</el-button>
        <el-button
          v-perm="'BTN:P14:EDIT'"
          type="primary"
          :loading="toolDialog.kind === 'scale' && scaleSaving"
          :disabled="
            toolDialog.kind === 'canvas'
              ? !canvasDialog.w || !canvasDialog.h
              : toolDialog.kind === 'scale'
                ? scaleSaving || !scaleInput
                : !selPoint
          "
          @click="
            toolDialog.kind === 'canvas'
              ? applyCanvasSize()
              : toolDialog.kind === 'offset'
                ? applyOffset()
                : saveScale()
          "
        >
          应用
        </el-button>
      </template>
    </el-dialog>

    <!-- 批量移动选区内点位 -->
    <el-dialog v-model="moveDialog.visible" title="移动选区内点位" width="380px" destroy-on-close>
      <el-form label-width="80px">
        <el-form-item label="偏移量">
          <div class="num-row">
            <el-input v-model.number="moveDialog.dx" placeholder="dX" />
            <span class="unit">px</span>
            <el-input v-model.number="moveDialog.dy" placeholder="dY" />
            <span class="unit">px</span>
          </div>
        </el-form-item>
        <div class="dlg-hint" style="padding-left: 80px">
          本次将移动 <b>{{ moveDialog.count }}</b> 个点位，正数向右 / 向下；超界会自动夹在画布内。
        </div>
      </el-form>
      <template #footer>
        <el-button @click="moveDialog.visible = false">取消</el-button>
        <el-button v-perm="'BTN:P14:EDIT'" type="primary" @click="submitMove">应用</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="shortcutVisible" title="快捷键" width="380px">
      <div class="ks">
        <div class="ks-row"><span>选择点位 / 线边 / 区域</span><kbd>左键</kbd></div>
        <div class="ks-row"><span>框选点位并弹出功能菜单</span><kbd>右键拖</kbd></div>
        <div class="ks-row"><span>拖动点位调整坐标</span><kbd>按住拖</kbd></div>
        <div class="ks-row"><span>平移地图</span><kbd>拖空白</kbd></div>
        <div class="ks-row"><span>缩放</span><kbd>滚轮</kbd></div>
        <div class="ks-row"><span>删除选中</span><kbd>Delete</kbd></div>
        <div class="ks-row"><span>撤销 / 重做</span><kbd>Ctrl+Z / Ctrl+Shift+Z</kbd></div>
        <div class="ks-row"><span>保存布局</span><kbd>Ctrl+S</kbd></div>
        <div class="ks-row"><span>关闭面板 / 取消连线</span><kbd>Esc</kbd></div>
      </div>
    </el-dialog>
  </div>
</template>

<style scoped>
.mc-card { padding: 0; overflow: hidden; }

.mc-toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  padding: 10px 16px;
  border-bottom: 1px solid var(--wcs-border);
  background: #fbfcfe;
}
.mc-sep { width: 1px; height: 18px; background: var(--wcs-border); margin: 0 2px; }
.mc-grow { flex: 1; }
.mc-zoom { font-size: 12px; color: var(--wcs-sub); min-width: 42px; text-align: center; }
.mc-dirty { font-size: 12px; color: #ff7d00; }

/* 模式徽标：预览为默认，编辑态高亮 */
.mc-mode-tag {
  height: 22px;
  display: inline-flex;
  align-items: center;
  padding: 0 8px;
  border-radius: 11px;
  font-size: 11.5px;
  color: #4e5969;
  background: #f2f3f5;
  white-space: nowrap;
}
.mc-mode-tag.is-edit {
  color: #1e5eff;
  background: #e8f0ff;
}

.mc-stats {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 10px;
  padding: 12px 16px 0;
}
.mc-stat {
  border: 1px solid var(--wcs-border);
  border-radius: 6px;
  padding: 8px 10px;
  display: flex;
  flex-direction: column;
  gap: 2px;
  background: #fff;
}
.mc-stat .k { font-size: 12px; color: var(--wcs-sub); }
.mc-stat .v { font-size: 20px; font-weight: 500; line-height: 1.2; }
.mc-stat .v.info { color: var(--wcs-primary); }
.mc-stat .v.warn { color: #f53f3f; }
.mc-stat .x { font-size: 11px; color: #a9b0bc; }

.mc-board {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 300px;
  gap: 12px;
  padding: 12px 16px 16px;
}

.mc-view {
  position: relative;
  height: calc(100vh - 336px);
  min-height: 460px;
  border: 1px solid var(--wcs-border);
  border-radius: 6px;
  overflow: hidden;
  background: #fff;
}

.mc-tip {
  position: absolute;
  top: 10px;
  left: 50%;
  transform: translateX(-50%);
  padding: 5px 12px;
  font-size: 12px;
  color: #1d4ed8;
  background: #eff4ff;
  border: 1px solid #d6e4ff;
  border-radius: 999px;
}
.mc-tip-x { margin-left: 6px; color: #1e5eff; cursor: pointer; }

/* 右键框选后的选区功能菜单：fixed 定位，跟随松手位置 */
.ctx-menu {
  position: fixed;
  z-index: 3000;
  min-width: 236px;
  padding: 6px;
  background: #fff;
  border: 1px solid #e5e8ef;
  border-radius: 8px;
  box-shadow: 0 10px 28px rgba(13, 23, 38, 0.16);
}

/* 线边图例：左下角小卡，颜色与线型跟画布完全一致 */
.edge-legend {
  position: absolute;
  left: 12px;
  bottom: 12px;
  z-index: 5;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 6px 10px;
  background: rgba(255, 255, 255, 0.92);
  border: 1px solid #e9ecf2;
  border-radius: 8px;
  backdrop-filter: blur(6px);
  box-shadow: 0 2px 10px rgba(13, 23, 38, 0.08);
  pointer-events: none;

  .lg-row {
    display: flex;
    align-items: center;
    gap: 5px;
    font-size: 11.5px;
    color: #4e5969;
  }
  /* 图例条数：弱化显示，避免抢主文案 */
  .lg-n {
    font-style: normal;
    font-size: 10.5px;
    color: #a9b0bc;
  }
  line {
    stroke-width: 2;
    stroke-linecap: round;
  }
  .lg-double {
    stroke: #3b82f6;
  }
  .lg-single {
    stroke: #f59e0b;
    stroke-dasharray: 7 4;
  }
  .lg-blocked {
    stroke: #b6c2d1;
    stroke-dasharray: 2 4;
  }
}
.ctx-hd {
  padding: 5px 8px 7px;
  font-size: 11.5px;
  color: #86909c;
  border-bottom: 1px solid #f0f2f6;
  margin-bottom: 4px;
}
.ctx-hd b { color: #1d2129; }
.ctx-i {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 7px 8px;
  border: 0;
  border-radius: 5px;
  background: transparent;
  font-size: 12.5px;
  color: #1d2129;
  text-align: left;
  cursor: pointer;
}
.ctx-i:hover:not(:disabled) { background: #f2f6ff; }
.ctx-i:disabled { color: #c0c6cf; cursor: not-allowed; }
.ctx-i.danger:hover:not(:disabled) { background: #fff1f0; color: #d4380d; }
.ctx-i em {
  margin-left: auto;
  font-style: normal;
  font-size: 11px;
  color: #a3adba;
}
.ci-ico { width: 14px; text-align: center; color: #1e5eff; }
.ctx-i.danger .ci-ico { color: #d4380d; }
.ctx-sep { display: block; height: 1px; margin: 4px 6px; background: #f0f2f6; }

.dlg-hint {
  font-size: 11.5px;
  line-height: 1.6;
  color: #86909c;
  margin-top: 4px;
}
.dlg-hint.block { margin: 0 0 4px 0; padding: 8px 10px; background: #f7f9fc; border-radius: 6px; }
.dr-opt-note { font-size: 11px; color: #a3adba; }

/* 左侧 rail（原型 P14：消息 / 图层 / 图标 / 机器人） */
.mc-rail {
  position: absolute;
  left: 10px;
  top: 10px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 5px;
  background: rgba(255, 255, 255, 0.96);
  border: 1px solid var(--wcs-border);
  border-radius: 8px;
  box-shadow: 0 2px 8px rgba(15, 30, 60, 0.06);
}
.mc-rail-btn {
  width: 30px;
  height: 30px;
  display: grid;
  place-items: center;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: #64748b;
  cursor: pointer;
  transition: background 0.12s, color 0.12s;
}
.mc-rail-btn:hover { background: #f2f6ff; color: #1e5eff; }
.mc-rail-btn.on { background: #e8f0ff; color: #1e5eff; }

/* 汇总浮层：底部预留缩放条的高度，展开较多分组时自身滚动，不压到左下角功能栏 */
.mc-panel {
  position: absolute;
  left: 54px;
  top: 10px;
  width: 246px;
  max-height: calc(100% - 72px);
  display: flex;
  flex-direction: column;
  background: #fff;
  border: 1px solid var(--wcs-border);
  border-radius: 8px;
  box-shadow: 0 6px 20px rgba(15, 30, 60, 0.12);
  z-index: 5;
  overflow: hidden;
}
.mp-hd {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 9px 12px;
  font-size: 13px;
  font-weight: 600;
  border-bottom: 1px solid var(--wcs-border);
}
.mp-x { color: #a9b0bc; cursor: pointer; font-size: 15px; line-height: 1; }
.mp-x:hover { color: var(--wcs-text); }
.mp-bd {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 6px 8px 10px;
}

/* 分组行 */
.lg-hd {
  display: flex;
  align-items: center;
  gap: 7px;
  height: 28px;
  padding: 0 4px;
  border-radius: 4px;
  font-size: 12.5px;
  color: var(--wcs-text);
  cursor: pointer;
  user-select: none;
}
.lg-hd:hover { background: #f6f8fc; }
.lg-hd .nm { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.lg-hd .cn { font-size: 11px; color: #a9b0bc; font-variant-numeric: tabular-nums; }
.lg-hd.lv2 { padding-left: 12px; font-size: 12px; color: #4e5969; }

.cv {
  width: 0;
  height: 0;
  flex: none;
  border-left: 4px solid #86909c;
  border-top: 3.5px solid transparent;
  border-bottom: 3.5px solid transparent;
  transition: transform 0.16s;
  transform: rotate(0deg);
}
.cv.open { transform: rotate(90deg); }
.cv.placeholder { border: 0; }

.mp-bd input[type='checkbox'] {
  appearance: none;
  width: 13px;
  height: 13px;
  flex: none;
  margin: 0;
  border: 1px solid #c9cdd4;
  border-radius: 3px;
  background: #fff;
  position: relative;
  cursor: pointer;
}
.mp-bd input[type='checkbox']:checked,
.mp-bd input[type='checkbox'].partial {
  background: var(--wcs-primary);
  border-color: var(--wcs-primary);
}
.mp-bd input[type='checkbox']:checked::after {
  content: '';
  position: absolute;
  left: 3.6px;
  top: 1px;
  width: 4px;
  height: 7px;
  border: solid #fff;
  border-width: 0 1.6px 1.6px 0;
  transform: rotate(45deg);
}
.mp-bd input[type='checkbox'].partial::after {
  content: '';
  position: absolute;
  left: 3px;
  top: 5.4px;
  width: 5px;
  height: 1.6px;
  background: #fff;
}
.mp-bd input[type='checkbox']:disabled { opacity: 0.45; cursor: not-allowed; }

.li {
  display: flex;
  align-items: center;
  gap: 7px;
  height: 26px;
  padding: 0 4px 0 30px;
  border-radius: 4px;
  font-size: 12px;
  color: #4e5969;
  cursor: pointer;
}
.li:hover { background: #f6f8fc; }
.li .nm { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.li .cn { font-size: 11px; color: #a9b0bc; }
.li-ic { flex: none; }
/* 词条高亮态：与「勾选显示」互不影响，点词条只做视觉聚焦 */
.li-focus.on { background: #fff7e8; }
.li-focus.on .nm { color: #d25f00; font-weight: 600; }
.li-focus .nm:hover { color: #1e5eff; text-decoration: underline; }
.lg-hint {
  display: flex;
  align-items: center;
  gap: 4px;
  margin: 0 0 8px;
  padding: 6px 8px;
  border-radius: 4px;
  background: #fff7e8;
  font-size: 11.5px;
  color: #b25c00;
}
.lg-hint-tip {
  margin-left: auto;
  font-size: 11px;
  color: #c78b4a;
}

/* 图标对照 */
.mc-panel-icon { width: 262px; }
.ic-sec {
  margin: 8px 4px 4px;
  font-size: 11px;
  color: #86909c;
  font-weight: 500;
}
.ic-row {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 26px;
  padding: 0 6px;
  border-radius: 4px;
  font-size: 12px;
}
.ic-row:hover { background: #f6f8fc; }
.ic-row .nm { width: 62px; flex: none; color: var(--wcs-text); }
.ic-row .dsc { flex: 1; min-width: 0; font-size: 11px; color: #86909c; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.ic-svg { flex: none; }

.mc-side {
  height: calc(100vh - 336px);
  min-height: 460px;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.side-block {
  border: 1px solid var(--wcs-border);
  border-radius: 6px;
  background: #fff;
  padding: 8px 10px;
}
.side-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 12px;
  font-weight: 500;
  padding-bottom: 6px;
  border-bottom: 1px solid var(--wcs-border);
}
.side-empty { padding: 10px 0; font-size: 12px; color: var(--wcs-sub); text-align: center; }

.alert-item {
  padding: 7px 8px;
  border-left: 3px solid transparent;
  border-radius: 4px;
  cursor: pointer;
  margin-top: 6px;
  background: #fafbfd;
}
.alert-item:hover { background: #f2f6ff; }
.alert-item.lv-err { border-left-color: #f53f3f; }
.alert-item.lv-warn { border-left-color: #ff7d00; }
.alert-item.lv-info { border-left-color: #1e5eff; }
.al-top { display: flex; justify-content: space-between; gap: 8px; }
.al-title { font-size: 12px; color: var(--wcs-text); }
.al-time { font-size: 11px; color: #a9b0bc; flex: none; }
.al-detail { font-size: 11px; color: var(--wcs-sub); margin-top: 2px; line-height: 1.5; }

.robot-item {
  padding: 7px 8px;
  border-radius: 4px;
  cursor: pointer;
  margin-top: 6px;
  background: #fafbfd;
}
.robot-item:hover { background: #f2f6ff; }
.robot-item .rb-top { display: flex; justify-content: space-between; font-size: 12px; }
.robot-item .rb-state { font-size: 11px; color: var(--wcs-sub); }
.robot-item.on .rb-state { color: #00b42a; }
.robot-item.fault .rb-state { color: #f53f3f; }
.rb-sub { display: flex; justify-content: space-between; font-size: 11px; color: #a9b0bc; margin-top: 2px; }

.dr-act {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 14px;
}
.dr-act.column { flex-direction: column; align-items: flex-start; }
.dr-tip { margin-top: 10px; font-size: 12px; color: var(--wcs-sub); line-height: 1.7; }

/* ================= 地图工作台（对齐原型 P14） ================= */
/* 页面占满内容区高度，画布吃掉剩余空间：普通监看与独立监看表现一致，底部不留白。
   链路上每一层都要能收缩，否则 SVG 会按 viewBox 比例把容器撑高。 */
.mp-page {
  display: flex;
  flex-direction: column;
  gap: 10px;
  height: 100%;
  /* 全局 .page 有 padding-bottom:8px，地图页要去掉，否则画布下方留一条白 */
  padding-bottom: 0;
}

.mp-page > .mc-card {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

/* 独立监看：无侧栏无顶栏，卡片与画布四边不描边、直角贴边 */
.mp-page.standalone {
  gap: 8px;

  .mc-card {
    border-radius: 0;
    border-left: none;
    border-right: none;
    border-bottom: none;
  }

  .canvas-wrap {
    min-height: 0;
    border-radius: 0;
    border-left: none;
    border-right: none;
    border-bottom: none;
  }

  :deep(.mc-stage) {
    min-height: 0;
  }
}

.map-hd { display: flex; align-items: center; gap: 16px; flex-wrap: wrap; }
/* 左区与右区等宽伸展，中间的公司标志正好落在顶栏正中 */
.hd-left { flex: 1 1 0; min-width: 0; display: flex; align-items: center; gap: 16px; }
/* 横版 logo（含中文名与英文名），高度 36px 时字样仍清晰 */
.hd-brand { flex: none; height: 36px; width: auto; opacity: 0.95; }
/* 窄屏（如分屏/小窗口）隐藏标志，优先保证标题与搜索不被挤压 */
@media (max-width: 960px) { .hd-brand { display: none; } }
.map-hd h1 { margin: 0; font-size: 17px; font-weight: 600; color: #1d2129; }
.map-meta { display: flex; align-items: center; gap: 14px; }
.map-ver { display: inline-flex; align-items: center; gap: 6px; font-size: 12px; color: #4e5969; }
.map-ver em { font-style: normal; color: #86909c; }
.map-ver select {
  height: 28px; max-width: 230px; padding: 0 6px;
  border: 1px solid #dcdfe6; border-radius: 4px; background: #fff;
  font-size: 12px; color: #1d2129; outline: none;
}
/* 地图版本标签：生效=绿，历史版本=灰（仅预览） */
.vtag { font-style: normal; font-size: 11px; color: #00b42a; background: #e8ffea; border-radius: 9px; padding: 1px 7px; }
.vtag.preview { color: #86909c; background: #f2f3f5; }
.map-tools { flex: 1 1 0; display: flex; justify-content: flex-end; }

.msearch {
  position: relative; display: flex; align-items: center; gap: 6px;
  width: 290px; height: 30px; padding: 0 10px;
  border: 1px solid #dcdfe6; border-radius: 15px; background: #fff; color: #86909c;
}
.msearch input { flex: 1; border: none; outline: none; background: transparent; font-size: 12px; color: #1d2129; }
.sres {
  position: absolute; left: 0; right: 0; top: 34px; z-index: 30;
  background: #fff; border: 1px solid #e5e6eb; border-radius: 8px;
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.12); max-height: 320px; overflow-y: auto;
}
.sres-empty { padding: 12px; text-align: center; font-size: 12px; color: #86909c; }
.sres-row { display: flex; align-items: center; gap: 6px; padding: 7px 10px; font-size: 12px; cursor: pointer; }
.sres-row:hover { background: #f2f3f5; }
.sres-kind { width: 16px; height: 16px; border-radius: 4px; color: #fff; font-size: 10px; line-height: 16px; text-align: center; }
.sres-kind.point { background: #1e5eff; }
.sres-kind.robot { background: #00b42a; }
.sres-name { margin-left: auto; color: #86909c; }

/* 编辑工具条 */
.edtbar {
  display: flex; align-items: center; gap: 8px; flex-wrap: wrap;
  padding: 7px 12px; margin-bottom: 10px;
  background: #f7f8fa; border: 1px solid #e5e6eb; border-radius: 8px;
}
.eg { display: inline-flex; align-items: center; gap: 5px; }
.elab { font-size: 11.5px; color: #86909c; }
.eb {
  height: 26px; padding: 0 9px;
  border: 1px solid #dcdfe6; border-radius: 4px; background: #fff;
  font-size: 12px; color: #1d2129; cursor: pointer;
}
.eb:hover:not(:disabled) { border-color: #1e5eff; color: #1e5eff; }
.eb.on { background: #e8f0ff; border-color: #1e5eff; color: #1e5eff; }
.eb.primary { background: #1e5eff; border-color: #1e5eff; color: #fff; }
.eb.primary:hover:not(:disabled) { background: #1650d8; color: #fff; }
.eb.danger:hover:not(:disabled) { border-color: #f53f3f; color: #f53f3f; }
.eb.help { width: 22px; padding: 0; border-radius: 11px; color: #86909c; }
.eb:disabled { opacity: 0.45; cursor: not-allowed; }
.ein { width: 46px; height: 26px; padding: 0 6px; border: 1px solid #dcdfe6; border-radius: 4px; font-size: 12px; outline: none; }
.ein:focus { border-color: #1e5eff; }
.ein-sel { height: 26px; padding: 0 4px; border: 1px solid #dcdfe6; border-radius: 4px; background: #fff; font-size: 12px; }
.esep { width: 1px; height: 16px; background: #e5e6eb; }
.egrow { flex: 1; }
.ehint { font-size: 11.5px; color: #86909c; }
.ehint.sel { color: #1d2129; }
.ehint.warn { color: #ff7d00; }
/* 工具条「更多」：按钮贴着下拉触发器，保持与其它工具按钮同一尺寸口径 */
.eg :deep(.el-dropdown) { line-height: 1; }
/* 弹窗内「数值 + 单位」一行 */
.num-row { display: flex; align-items: center; gap: 6px; width: 100%; }
.num-row :deep(.el-input) { flex: 1; min-width: 0; }
.unit { flex: none; font-size: 12px; color: #86909c; white-space: nowrap; }

/* 画布容器：吃掉卡片剩余高度，不再用视口高度硬算 */
.canvas-wrap {
  position: relative; flex: 1; min-height: 260px;
  border: 1px solid #e5e6eb; border-radius: 8px; overflow: hidden; background: #f7f8fa;
}

.canvas-wrap.editing { border-color: #1e5eff; box-shadow: inset 0 0 0 1px rgba(30, 94, 255, 0.18); }

/* 右侧操作条 */
.mrail { position: absolute; left: 12px; top: 12px; z-index: 14; display: flex; flex-direction: column; gap: 6px; }
/* 编辑态左上被「编辑中」浮条占用，操作条与面板整体下移 */
.canvas-wrap.editing .mrail { top: 52px; }
.canvas-wrap.editing .mc-panel { top: 52px; max-height: calc(100% - 114px); }
.rb {
  position: relative; width: 34px; height: 34px;
  display: flex; align-items: center; justify-content: center;
  border: 1px solid #e5e6eb; border-radius: 8px; background: #fff; color: #4e5969;
  cursor: pointer; box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}
.rb:hover { color: #1e5eff; border-color: #1e5eff; }
.rb.on { background: #1e5eff; border-color: #1e5eff; color: #fff; }
.rb.edit.on { background: #ff7d00; border-color: #ff7d00; }
/* 一键急停：常态白底红 S，急停中整钮转红底 + 红晕呼吸（原型 P14 样式） */
.rb.estop { border-color: #f53f3f; }
.rb.estop:hover { border-color: #f53f3f; background: #fff1f0; }
.rb.estop.on {
  background: #fff1f0;
  border-color: #f53f3f;
  box-shadow: 0 0 0 3px rgba(245, 63, 63, 0.12), 0 2px 8px rgba(0, 0, 0, 0.06);
  animation: estop-beat 1.6s ease-in-out infinite;
}
.rb.estop:disabled { opacity: 0.6; cursor: default; }
@keyframes estop-beat {
  0%, 100% { opacity: 1; }
  50% { opacity: 0.82; }
}
/* 非生效版本：编辑按钮视觉上标为不可用（点击会给出提示） */
.rb.edit.off { color: #c9cdd4; border-color: #e5e6eb; background: #fafbfd; cursor: not-allowed; }
.rb.edit.off:hover { color: #c9cdd4; border-color: #e5e6eb; }
.rbadge {
  position: absolute; top: -6px; right: -6px; min-width: 15px; height: 15px; padding: 0 3px;
  border-radius: 8px; background: #f53f3f; color: #fff;
  font-size: 10px; line-height: 15px; text-align: center; font-style: normal;
}
.rsep { height: 6px; }

/* 右浮层面板统一靠右，给操作条留位 */
.mc-panel { left: 56px; right: auto; top: 12px; }

/* 消息面板 */
.mc-panel-msg { width: 286px; }
.mp-hd .hd-unread {
  margin-left: 6px; padding: 0 6px; height: 16px; line-height: 16px;
  border-radius: 8px; background: #ffece8; color: #cb2634;
  font-size: 10.5px; font-style: normal;
}

/* 分类筛选：一行可横向滚动，带总数与未读数角标 */
.msg-cats {
  flex: none; display: flex; gap: 4px; padding: 6px 8px;
  overflow-x: auto; border-bottom: 1px solid #f2f3f5;
  scrollbar-width: none;
}
.msg-cats::-webkit-scrollbar { display: none; }
.mcat {
  position: relative; flex: none; height: 24px; padding: 0 8px;
  border: 1px solid #e5e6eb; border-radius: 12px; background: #fff;
  font-size: 11.5px; color: #4e5969; cursor: pointer; white-space: nowrap;
}
.mcat:hover { border-color: #1e5eff; color: #1e5eff; }
.mcat.on { background: #1e5eff; border-color: #1e5eff; color: #fff; }
.mcat.zero { color: #c0c4cc; }
.mcat b { margin-left: 3px; font-weight: 600; }
.mcat-unread {
  position: absolute; top: -5px; right: -4px; min-width: 13px; height: 13px; padding: 0 3px;
  border-radius: 7px; background: #f53f3f; color: #fff;
  font-size: 9.5px; line-height: 13px; text-align: center; font-style: normal;
}
.mcat.on .mcat-unread { background: #fff; color: #1e5eff; }

.msg { position: relative; padding: 8px 10px; border-bottom: 1px solid #f2f3f5; cursor: pointer; }
.msg:hover { background: #f7f8fa; }
/* 已读：整体降饱和，未读保留强调色与左侧标记 */
.msg.read { background: #fcfcfd; }
.msg.read .msg-tx { color: #86909c; font-weight: 400; }
.msg.read .msg-sub { color: #b5b9c0; }
.msg.read .msg-top .dot { opacity: 0.35; }
.msg:not(.read) { box-shadow: inset 2px 0 0 #1e5eff; }
.msg:not(.read) .msg-tx { font-weight: 500; }
.unread-flag {
  position: absolute; right: 8px; bottom: 8px;
  padding: 0 5px; height: 15px; line-height: 15px; border-radius: 8px;
  background: #eff4ff; color: #1d4ed8; font-size: 9.5px;
}
.msg-top { display: flex; align-items: center; gap: 6px; font-size: 11px; }
.msg-top .dot { width: 6px; height: 6px; border-radius: 50%; background: #00b42a; }
.msg.lv-err .dot { background: #f53f3f; }
.msg.lv-warn .dot { background: #ff7d00; }
.msg-top .lv { color: #4e5969; }
.msg-top .cat {
  padding: 0 5px; height: 15px; line-height: 15px; border-radius: 3px;
  background: #f2f3f5; color: #4e5969; font-size: 10px;
}
.msg-top .tm { margin-left: auto; color: #a9b0bc; }
.msg-tx { margin-top: 3px; font-size: 12px; color: #1d2129; }
.msg-sub { margin-top: 2px; font-size: 11.5px; color: #86909c; padding-right: 34px; }
.pan-empty { padding: 22px 0; text-align: center; font-size: 12px; color: #a9b0bc; }

/* 机器人统计面板 */
.rstats { display: flex; gap: 6px; padding: 8px 10px; border-bottom: 1px solid #f2f3f5; }
.rstats .stat { flex: 1; text-align: center; }
.rstats .stat b { display: block; font-size: 15px; font-weight: 600; color: #1d2129; }
.rstats .stat b.info { color: #1e5eff; }
.rstats .stat b.on { color: #00b42a; }
.rstats .stat b.err { color: #f53f3f; }
.rstats .stat b.off { color: #a9b0bc; }
.rstats .stat span { font-size: 11px; color: #86909c; }
.rrow { display: flex; align-items: center; gap: 6px; padding: 6px 10px; font-size: 12px; cursor: pointer; }
.rrow:hover { background: #f7f8fa; }
.rrow .st { margin-left: auto; color: #4e5969; }
.rrow .bt { width: 38px; text-align: right; color: #86909c; }

/* 今日任务统计面板 */
.mc-panel-tk { width: 268px; }
.tk-sum { padding: 8px 6px 6px; font-size: 12px; color: #4e5969; }
.tk-sum b { font-size: 15px; color: #1d2129; font-weight: 600; }
.tk-row {
  display: flex; align-items: center; gap: 8px;
  height: 28px; padding: 0 6px; border-radius: 4px; font-size: 12px; color: #4e5969;
}
.tk-row:hover { background: #f7f8fa; }
.tk-row .nm { display: flex; align-items: center; gap: 6px; width: 88px; flex: none; }
.tk-row .nm .d { width: 7px; height: 7px; border-radius: 2px; flex: none; }
.tk-row .bar { flex: 1; height: 6px; border-radius: 3px; background: #f2f3f5; overflow: hidden; }
.tk-row .bar em { display: block; height: 100%; border-radius: 3px; transition: width 0.3s; }
.tk-row .val { width: 26px; text-align: right; font-weight: 600; color: #1d2129; }
.tk-ft {
  padding: 8px 12px; border-top: 1px solid #f2f3f5;
  font-size: 11px; line-height: 1.6; color: #86909c;
}

/* 编辑中浮条 */
.editbadge {
  position: absolute; left: 12px; top: 12px; z-index: 13;
  display: flex; align-items: center; gap: 8px; height: 28px; padding: 0 6px 0 10px;
  border-radius: 6px; background: rgba(30, 94, 255, 0.95); color: #fff; font-size: 12px;
  box-shadow: 0 2px 10px rgba(30, 94, 255, 0.3);
}
.editbadge .dot { width: 6px; height: 6px; border-radius: 50%; background: #7cf29b; }
.editbadge .unsaved { color: #ffd591; }
.editbadge .ea {
  height: 20px; padding: 0 8px; border: none; border-radius: 4px;
  background: rgba(255, 255, 255, 0.22); color: #fff; font-size: 11.5px; cursor: pointer;
}
.editbadge .ea:hover { background: rgba(255, 255, 255, 0.35); }

/* 缩放条：层级高于左侧浮层，任何情况下都不会被图层 / 消息面板盖住 */
.zoombar {
  position: absolute; left: 12px; bottom: 12px; z-index: 20;
  display: flex; align-items: center; gap: 2px; padding: 2px;
  border: 1px solid #e5e6eb; border-radius: 6px; background: #fff;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}
.zb {
  min-width: 26px; height: 24px; padding: 0 4px;
  border: none; border-radius: 4px; background: transparent;
  color: #4e5969; font-size: 13px; cursor: pointer;
  display: flex; align-items: center; justify-content: center;
}
.zb:hover { background: #f2f3f5; color: #1e5eff; }
.zb.wide { font-size: 11.5px; }
.zl { min-width: 40px; text-align: center; font-size: 11.5px; color: #4e5969; }
.zsep { width: 1px; height: 14px; background: #e5e6eb; }

/* 抽屉底部动作区 */
.dr-foot { display: flex; align-items: center; gap: 8px; }
.dr-foot-gap { flex: 1; }
.dr-foot-tip { font-size: 12px; color: var(--wcs-sub, #86909c); }
/* 机器人抽屉底部：能力按钮不分组建，一行按需换行，说明收进悬浮提示 */
.dr-ops { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.dr-ops :deep(.el-button) { margin-left: 0; }
/* 基础数据栏内：基础操作在上，设备控制在下方，中间一条分割线 */
.dr-ops-base { margin-top: 12px; padding-top: 12px; border-top: 1px dashed #e5e6eb; }
.dr-ops-cmd { margin-top: 10px; padding-top: 10px; border-top: 1px solid #e5e6eb; }
.dr-info {
  flex: none; width: 16px; height: 16px; margin-left: auto;
  display: inline-flex; align-items: center; justify-content: center;
  border: 1px solid #c9cdd4; border-radius: 50%;
  font-size: 10.5px; color: #86909c; cursor: help; user-select: none;
}
.dr-info:hover { border-color: #1e5eff; color: #1e5eff; }
.dr-opt { display: flex; align-items: center; gap: 12px; margin-top: 12px; }
.dr-opt-k { font-size: 12px; color: var(--wcs-sub, #86909c); }

/* 线边详情：编码/端点只读标记 + 正反向分块配置 */
.dr-lock {
  margin-left: 6px;
  padding: 0 5px;
  font-size: 10.5px;
  color: #a3adba;
  border: 1px solid #e5e8ef;
  border-radius: 3px;
}
.dr-pid {
  margin-left: 8px;
  font-size: 11.5px;
  color: #86909c;
}
.dr-dir {
  margin-top: 10px;
  padding: 8px 10px 10px;
  border: 1px solid #e9ecf2;
  border-radius: 8px;
  background: #fafbfd;
}
.dr-dir.off {
  opacity: 0.62;
  background: #f7f8fa;
}
.dr-dir-hd {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
  font-size: 11.5px;
  color: #4e5969;

  em {
    font-style: normal;
    font-size: 11px;
    color: #a3adba;
  }
}
.dr-dir-tag {
  flex: none;
  padding: 1px 6px;
  font-size: 10.5px;
  font-style: normal;
  border-radius: 3px;
  color: #86909c;
  background: #eef0f4;
}
.dr-dir-tag.on {
  color: #0f7b6c;
  background: #e3f8f2;
}
.dr-dir .dr-opt {
  margin-top: 6px;
}
.dr-dir .dr-opt-k {
  flex: none;
  width: 60px;
}

/* 快捷键 */
.ks { display: flex; flex-direction: column; gap: 8px; }
.ks-row { display: flex; align-items: center; justify-content: space-between; font-size: 12px; color: #4e5969; }
.ks-row kbd {
  padding: 1px 6px; border: 1px solid #dcdfe6; border-bottom-width: 2px;
  border-radius: 4px; background: #f7f8fa; font-family: ui-monospace, Menlo, monospace; font-size: 11px;
}

/* ================= 详情抽屉（P14 dw-*） ================= */
/* 无遮罩抽屉：本体贴右，靠阴影与画布分层。
   注：Element Plus 即便 modal=false 仍渲染铺满视口的 fixed 包装层，
   其 pointer-events 由文件末尾的全局样式放开，这里只负责外观。 */
:deep(.el-drawer) {
  box-shadow: -6px 0 20px rgba(29, 33, 41, 0.1);
  border-left: 1px solid #e5e6eb;
}
:deep(.el-drawer__body) {
  display: flex;
  flex-direction: column;
  padding: 0;
  overflow: hidden;
}
:deep(.el-drawer__footer) {
  padding: 8px 12px;
  border-top: 1px solid #e5e6eb;
  background: #fff;
}

.dw-hd { flex: none; padding: 10px 12px 0; border-bottom: 1px solid #f2f3f5; }
.dw-tt { display: flex; align-items: center; gap: 6px; min-height: 24px; }
.dw-code { font-size: 13px; font-weight: 600; color: #1d2129; }
.dw-extra { font-size: 12px; }
.dw-x {
  margin-left: auto; width: 22px; height: 22px; line-height: 22px; text-align: center;
  border-radius: 4px; font-style: normal; font-size: 12px; color: #86909c; cursor: pointer;
}
.dw-x:hover { background: #f2f3f5; color: #1d2129; }

.dw-tabs { display: flex; gap: 2px; margin-top: 8px; }
.dw-tab {
  position: relative; padding: 6px 8px 7px; border: none; background: none;
  font-size: 12px; color: #4e5969; cursor: pointer;
}
.dw-tab:hover { color: #1e5eff; }
.dw-tab.on { color: #1e5eff; font-weight: 600; }
.dw-tab.on::after {
  content: ''; position: absolute; left: 8px; right: 8px; bottom: 0; height: 2px;
  border-radius: 1px; background: #1e5eff;
}

.dw-bd { flex: 1; min-height: 0; overflow-y: auto; padding: 10px 12px 12px; }
.dw-empty {
  padding: 24px 0; text-align: center; font-size: 12px; color: #a9b0bc;
  border: 1px dashed #e5e6eb; border-radius: 6px;
}

/* 点位 → 线边关系 */
.rel-row { padding: 8px; border-radius: 6px; background: #f7f8fa; }
.rel-row + .rel-row { margin-top: 6px; }
.rel-hd { display: flex; align-items: center; gap: 6px; }
.rel-hd .mono { font-size: 12px; font-weight: 600; color: #1d2129; }
.rel-mark {
  flex: none; padding: 0 4px; height: 16px; line-height: 16px; border-radius: 3px;
  font-size: 10.5px; color: #1e5eff; background: rgba(30, 94, 255, 0.1);
}
.rel-dir { font-size: 11px; color: #00b42a; }
.rel-dir.block { color: #f53f3f; }
.rel-len { margin-left: auto; font-size: 11px; color: #86909c; }
.rel-bd { display: flex; align-items: center; gap: 6px; margin-top: 4px; font-size: 12px; }
.rel-bd .mono { color: #4e5969; }
.rel-peer-name {
  flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
  font-size: 11.5px; color: #86909c;
}
.rel-bd .op-link { flex: none; font-size: 11.5px; }

/* 机器人 → 当前任务 / 任务卡 */
.mt-now { padding: 8px 10px; border-radius: 6px; background: #f7f8fa; }
.mt-now-hd { display: flex; align-items: center; gap: 6px; font-size: 12px; }
.mt-now-hd .mono { color: #1d2129; font-weight: 600; }
.mt-now-bd { margin-top: 4px; font-size: 11.5px; color: #4e5969; }

.mt-sep { color: #c9cdd4; }
.mt-row {
  margin-top: 6px; padding: 8px; border: 1px solid #f2f3f5; border-radius: 6px;
}
.mt-row:hover { border-color: #e5e6eb; background: #fafbfc; }
.mt-hd { display: flex; align-items: center; gap: 6px; }
.mt-hd .mono { font-size: 12px; font-weight: 600; color: #1d2129; }
.mt-st {
  margin-left: auto; flex: none; padding: 0 5px; height: 16px; line-height: 16px;
  border-radius: 3px; font-size: 10.5px; background: #f2f3f5; color: #86909c;
}
.mt-st.ok { background: rgba(0, 180, 42, 0.12); color: #00b42a; }
.mt-st.run { background: rgba(30, 94, 255, 0.12); color: #1e5eff; }
.mt-st.bad { background: rgba(245, 63, 63, 0.12); color: #f53f3f; }
.mt-bd { margin-top: 4px; font-size: 11.5px; color: #4e5969; }
.mt-bd .mono { color: #4e5969; }
.mt-ft {
  margin-top: 4px; padding-top: 4px; border-top: 1px dashed #f2f3f5;
  font-size: 11px; color: #86909c;
}

/* 机器人 → 告警 */
.al-row {
  padding: 8px 10px; border-left: 3px solid #c9cdd4; border-radius: 4px;
  background: #f7f8fa;
}
.al-row + .al-row { margin-top: 6px; }
.al-row.ERROR, .al-row.error { border-left-color: #f53f3f; background: rgba(245, 63, 63, 0.04); }
.al-row.WARN, .al-row.warn { border-left-color: #ff7d00; background: rgba(255, 125, 0, 0.04); }
.al-row.INFO, .al-row.info { border-left-color: #1e5eff; background: rgba(30, 94, 255, 0.04); }
.al-hd { display: flex; align-items: center; gap: 6px; }
.al-lv {
  flex: none; padding: 0 5px; height: 16px; line-height: 16px; border-radius: 3px;
  font-size: 10.5px; font-weight: 600; color: #fff; background: #86909c;
}
.al-row.ERROR .al-lv, .al-row.error .al-lv { background: #f53f3f; }
.al-row.WARN .al-lv, .al-row.warn .al-lv { background: #ff7d00; }
.al-row.INFO .al-lv, .al-row.info .al-lv { background: #1e5eff; }
.al-bd { margin-top: 4px; font-size: 11.5px; line-height: 1.6; color: #4e5969; }

/* 机器人 → 手动调度 */
.md-seg {
  display: flex; gap: 2px; padding: 2px; margin-bottom: 10px;
  border-radius: 6px; background: #f2f3f5;
}
.md-seg-i {
  flex: 1; height: 26px; border: none; border-radius: 4px; background: transparent;
  font-size: 12px; color: #4e5969; cursor: pointer;
}
.md-seg-i.on { background: #fff; color: #1e5eff; font-weight: 600; box-shadow: 0 1px 3px rgba(0, 0, 0, 0.08); }
.md-fld { margin-top: 10px; }
.md-fld > label { display: block; margin-bottom: 4px; font-size: 12px; color: #4e5969; }
.md-acts { display: flex; align-items: center; gap: 4px; margin-top: 2px; }
.md-hint {
  margin-top: 6px; padding: 6px 8px; border-radius: 4px;
  background: rgba(30, 94, 255, 0.06); font-size: 11.5px; line-height: 1.6; color: #4e5969;
}
</style>

<!-- 抽屉的包装层被 teleport 到 body 之外的作用域，需用非 scoped 样式放开点击穿透 -->
<style>
.mc-drawer-mask {
  pointer-events: none !important;
  background: transparent !important;
}
/* 只有抽屉本体接收点击，其余区域（画布、左侧操作条）保持可交互 */
.mc-drawer-mask > .el-drawer {
  pointer-events: auto;
}
</style>
