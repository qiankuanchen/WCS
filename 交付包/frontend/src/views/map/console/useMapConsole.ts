import { computed, onBeforeUnmount, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { mapConsoleApi, mapVersionApi } from '@/api/map'
import { useWarehouses } from '@/composables/useOptions'
import type {
  MapConsole,
  MapConsoleLine,
  MapConsolePoint,
  MapConsoleRobot,
  MapConsoleZone,
  MapVersion
} from '@/types/domain'

/** 中控地图的状态与交互：加载、缩放平移、编辑（放点/连线/画区/拖动/删除）、撤销、保存 */
export function useMapConsole() {
  const loading = ref(false)
  const saving = ref(false)
  const map = ref<MapConsole | null>(null)
  const versions = ref<MapVersion[]>([])
  const warehouseCode = ref('')
  const versionId = ref<number | undefined>()
  const { warehouses } = useWarehouses()

  const layout = reactive({
    zones: [] as MapConsoleZone[],
    points: [] as MapConsolePoint[],
    lines: [] as MapConsoleLine[]
  })
  const editing = ref(false)
  const dirty = ref(false)
  const mode = ref<'select' | 'point' | 'line' | 'zone' | 'delete'>('select')
  const zoom = ref(1)
  const pan = reactive({ x: 0, y: 0 })
  const layers = reactive({ zone: true, line: true, point: true, robot: true, label: true })

  // 画布尺寸：从版本带出，可在编辑态「更多 → 地图尺寸」里改，保存时随布局一起提交
  const canvasW = ref(1100)
  const canvasH = ref(780)
  const stats = computed(() => map.value?.stats)
  const pointIndex = computed(() => new Map(layout.points.map((p) => [p.code, p])))

  /* ---------------- 视图换算 ---------------- */
  const svgEl = ref<SVGSVGElement>()
  const gEl = ref<SVGGElement>()

  function clientToSvg(evt: MouseEvent) {
    const svg = svgEl.value
    const m = svg?.getScreenCTM()
    if (!svg || !m) return { x: 0, y: 0 }
    const pt = svg.createSVGPoint()
    pt.x = evt.clientX
    pt.y = evt.clientY
    const p = pt.matrixTransform(m.inverse())
    return { x: p.x, y: p.y }
  }

  function toMap(evt: MouseEvent) {
    const g = gEl.value
    const m = g?.getScreenCTM()
    if (!g || !m) return { x: 0, y: 0 }
    const pt = svgEl.value!.createSVGPoint()
    pt.x = evt.clientX
    pt.y = evt.clientY
    const p = pt.matrixTransform(m.inverse())
    return { x: p.x, y: p.y }
  }

  function resetView() {
    zoom.value = 1
    pan.x = 0
    pan.y = 0
  }

  function onWheel(evt: WheelEvent) {
    const before = clientToSvg(evt)
    const p = toMap(evt)
    const factor = evt.deltaY < 0 ? 1.12 : 1 / 1.12
    zoom.value = Math.min(2.4, Math.max(0.45, zoom.value * factor))
    pan.x = before.x - p.x * zoom.value
    pan.y = before.y - p.y * zoom.value
  }

  function zoomBy(delta: number) {
    const cx = canvasW.value / 2
    const cy = canvasH.value / 2
    const p = { x: (cx - pan.x) / zoom.value, y: (cy - pan.y) / zoom.value }
    zoom.value = Math.min(2.4, Math.max(0.45, zoom.value + delta))
    pan.x = cx - p.x * zoom.value
    pan.y = cy - p.y * zoom.value
  }

  function centerOn(x?: number | null, y?: number | null) {
    if (x == null || y == null) return
    pan.x = canvasW.value / 2 - x * zoom.value
    pan.y = canvasH.value / 2 - y * zoom.value
  }

  /* ---------------- 加载 ---------------- */
  /** 只做「地图切换」：不限仓库，列出全部地图版本，便于在同一页面预览任意历史版本 */
  async function loadVersions() {
    try {
      versions.value = await mapVersionApi.list()
    } catch {
      versions.value = []
    }
  }

  async function load() {
    loading.value = true
    try {
      const data = await mapConsoleApi.overview({
        warehouseCode: warehouseCode.value || undefined,
        versionId: versionId.value
      })
      map.value = data
      versionId.value = data.versionId
      if (!warehouseCode.value) warehouseCode.value = data.warehouseCode
      layout.zones = data.zones.map((z) => ({ ...z }))
      layout.points = data.points.map((p) => ({ ...p }))
      layout.lines = data.lines.map((l) => ({ ...l }))
      // 画布尺寸跟随版本；坐标超出时自动撑开，避免既有图元被裁到画布外
      const maxX = Math.max(0, ...data.zones.map((z) => z.x + z.w), ...data.points.map((p) => p.x))
      const maxY = Math.max(0, ...data.zones.map((z) => z.y + z.h), ...data.points.map((p) => p.y))
      canvasW.value = Math.max(data.canvasW || 1100, Math.ceil(maxX) + 40)
      canvasH.value = Math.max(data.canvasH || 780, Math.ceil(maxY) + 40)
      history.stack = []
      history.redo = []
      dirty.value = false
      editing.value = false
      mode.value = 'select'
      selection.value = null
      resetView()
      await loadVersions()
    } catch {
      map.value = null
    } finally {
      loading.value = false
    }
  }

  async function changeWarehouse() {
    versionId.value = undefined
    await load()
  }

  /** 轮询进行中标记：上一次未返回时跳过本轮，避免 1 秒周期下请求堆积 */
  let refreshing = false

  /** 静默刷新：只更新地图上的实时数据，<b>不动已打开的详情</b>
   *  —— 详情抽屉是"点开那一刻的快照"，避免边看边跳。
   *  需要让详情跟随变化时（用户主动下发指令后），显式调用 refreshSelectedRobot()。 */
  async function refreshQuiet() {
    if (!map.value) return
    if (refreshing) return
    refreshing = true
    try {
      const data = await mapConsoleApi.overview({
        warehouseCode: map.value.warehouseCode,
        versionId: map.value.versionId
      })
      map.value.robots = data.robots
      map.value.alerts = data.alerts
      map.value.stats = data.stats
    } catch {
      /* 轮询失败静默 */
    } finally {
      refreshing = false
    }
  }

  let timer: ReturnType<typeof setInterval> | undefined
  /** 实时刷新周期：1 秒刷一次数据（不是刷新页面） */
  function startPolling(intervalMs = 1000) {
    if (timer) clearInterval(timer)
    timer = setInterval(() => {
      // 编辑地图时不刷新，避免打断正在拖拽的点位
      if (!editing.value && !dirty.value) refreshQuiet()
    }, intervalMs)
  }
  onBeforeUnmount(() => {
    if (timer) clearInterval(timer)
  })

  /* ---------------- 历史 ---------------- */
  const history = reactive({ stack: [] as string[], redo: [] as string[] })
  const snapshot = () => JSON.stringify(layout)

  function pushHistory() {
    history.stack.push(snapshot())
    if (history.stack.length > 60) history.stack.shift()
    history.redo = []
  }

  function applySnapshot(s: string) {
    const o = JSON.parse(s)
    layout.zones = o.zones
    layout.points = o.points
    layout.lines = o.lines
  }

  function undo() {
    if (!history.stack.length) return
    history.redo.push(snapshot())
    applySnapshot(history.stack.pop()!)
    dirty.value = true
  }

  function redo() {
    if (!history.redo.length) return
    history.stack.push(snapshot())
    applySnapshot(history.redo.pop()!)
    dirty.value = true
  }

  /* ---------------- 选择 ---------------- */
  const selection = ref<
    | null
    | { kind: 'point'; code: string; point: MapConsolePoint }
    | { kind: 'line'; code: string; line: MapConsoleLine }
    | { kind: 'zone'; code: string; zone: MapConsoleZone }
    | { kind: 'robot'; code: string; robot: MapConsoleRobot }
  >(null)
  const drawer = ref(false)

  function selectPoint(p: MapConsolePoint) {
    selection.value = { kind: 'point', code: p.code, point: p }
    drawer.value = true
  }
  /** center=true 时才移动视图；点击图标只选中并打开抽屉，避免视角被强行拽走 */
  function selectRobot(r: MapConsoleRobot, center = false) {
    selection.value = { kind: 'robot', code: r.code, robot: r }
    drawer.value = true
    if (center) centerOn(r.x, r.y)
  }
  function selectLine(l: MapConsoleLine) {
    selection.value = { kind: 'line', code: l.lineCode, line: l }
    drawer.value = true
  }
  function selectZone(z: MapConsoleZone) {
    selection.value = { kind: 'zone', code: z.code, zone: z }
    drawer.value = true
  }

  function focusAlert(a: { deviceCode?: string; taskNo?: string }) {
    const r = map.value?.robots.find((x) => x.code === a.deviceCode)
    if (r) return selectRobot(r, true)
    const p = layout.points.find((x) => x.taskNo && x.taskNo === a.taskNo)
    if (p) {
      centerOn(p.x, p.y)
      return selectPoint(p)
    }
    ElMessage.info('该告警未关联地图对象')
  }

  return {
    loading, saving, map, versions, warehouseCode, versionId, warehouses,
    layout, editing, dirty, mode, zoom, pan, layers,
    canvasW, canvasH, stats, pointIndex,
    svgEl, gEl, toMap,
    load, changeWarehouse, refreshQuiet, startPolling, resetView, onWheel, zoomBy, centerOn,
    history, pushHistory, undo, redo,
    selection, drawer, selectPoint, selectRobot, selectLine, selectZone, focusAlert
  }
}
