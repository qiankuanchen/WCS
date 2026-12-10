import { reactive, ref, type Ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { mapConsoleApi } from '@/api/map'
import { MAP_LINE_DIRS } from '@/types/domain'
import type { MapConsoleLine, MapConsolePoint, MapConsoleZone } from '@/types/domain'

interface EditorCtx {
  layout: { zones: MapConsoleZone[]; points: MapConsolePoint[]; lines: MapConsoleLine[] }
  dirty: Ref<boolean>
  editing: Ref<boolean>
  mode: Ref<'select' | 'point' | 'line' | 'zone' | 'delete'>
  canvasW: Ref<number>
  canvasH: Ref<number>
  toMap: (evt: MouseEvent) => { x: number; y: number }
  pushHistory: () => void
  selectPoint: (p: MapConsolePoint) => void
  selectLine: (l: MapConsoleLine) => void
  selectZone: (z: MapConsoleZone) => void
  clearSelection: () => void
  closeDrawer: () => void
  /** 点击画布空白处时顺带收起左侧浮层（消息 / 图层 / 图标 / 机器人 / 任务） */
  closePanel?: () => void
  /** 清除图层词条高亮；返回清理前是否确实有高亮 */
  clearFocus?: () => boolean
  /** 当前是否选中了点位 / 线边 / 区域 / 机器人 */
  hasSelection?: () => boolean
}

/** 批量建线边：可抽成标准参数的都放这里，单条差异参数（如个别线边的车头）生成后再单改 */
export interface BatchLineForm {
  connect: '就近连接' | '横向串联' | '纵向串联' | '全连接'
  k: number
  dir: '顺向' | '反向' | '双向'
  heading: string
  headingBack: string
  /** 允许机型：多选，空数组 = 全部机型 */
  allowModels: string[]
  allowModelsBack: string[]
  prefix: string
  noDigits: number
}

/** 机型多选值 ↔ 库里的逗号串 */
export const modelsToText = (list?: string[] | null) => (list && list.length ? list.join(',') : '')
export const textToModels = (text?: string | null) =>
  (text || '').split(',').map((s) => s.trim()).filter(Boolean)

/** 批量改线边参数：未提供的字段保持原值 */
export interface LineAttrPatch {
  dir?: string
  heading?: string
  headingBack?: string
  allowModels?: string[]
  allowModelsBack?: string[]
}

/** 中控地图编辑态：放点、连线、拖框建区、右键框选批量建边、拖动点位、删除、整版保存 */
export function useMapEditor(ctx: EditorCtx) {
  const { layout, dirty, editing, mode, canvasW, canvasH, toMap, pushHistory } = ctx

  const pointDialog = reactive({
    visible: false, x: 0, y: 0, name: '', pointType: '路径点', zone: '', pileType: ''
  })
  /** 记住上一次落点的类型，连续放同类点位时少点一次 */
  const lastPointType = ref('路径点')
  const zoneDialog = reactive({
    visible: false, x: 0, y: 0, w: 0, h: 0, name: '', zoneType: '巷道'
  })
  /** 记住上一次画的区域类型 */
  const lastZoneType = ref('巷道')
  const linkFrom = ref<string | null>(null)
  const zoneDraft = reactive({ visible: false, x: 0, y: 0, w: 0, h: 0 })

  /* ---------------- 右键框选 ---------------- */
  const boxDraft = reactive({ visible: false, x: 0, y: 0, w: 0, h: 0 })
  /** 框选命中的点位编码：画布上高亮，作为批量建边 / 建区域的输入 */
  const multiPoints = ref<string[]>([])
  /**
   * 选区功能菜单：松手位置处的浮层（与顶部工具条同一套动作）。
   * x/y 用 clientX/clientY，浮层自身 position: fixed，不依赖画布偏移。
   */
  const ctxMenu = reactive({
    visible: false,
    x: 0,
    y: 0,
    /** 选区矩形（地图坐标），用于「按选区创建区域」 */
    rect: { x: 0, y: 0, w: 0, h: 0 },
    /** 选区内线边编码，用于「批量设置线边参数」 */
    lineCodes: [] as string[]
  })

  const batchDialog = reactive({
    visible: false,
    saving: false,
    form: {
      connect: '就近连接',
      k: 2,
      dir: '双向',
      heading: '自动',
      headingBack: '自动',
      allowModels: [] as string[],
      allowModelsBack: [] as string[],
      prefix: 'L',
      noDigits: 3
    } as BatchLineForm,
    preview: 0
  })

  /** 手动连线的默认方向：双向 / 顺向（起点→终点）/ 反向（终点→起点） */
  const linkDir = ref<(typeof MAP_LINE_DIRS)[number]>('双向')

  type Drag =
    | { kind: 'pan'; sx: number; sy: number; px: number; py: number; moved: boolean }
    | { kind: 'point'; point: MapConsolePoint; ox: number; oy: number; moved: boolean }
    | { kind: 'zone'; x0: number; y0: number }
    | { kind: 'box'; x0: number; y0: number; moved: boolean }
    | null
  let drag: Drag = null
  /** 拖动画布后会紧跟一次原生 click，需要吞掉，避免误放点 */
  let suppressClick = false
  const panRef = { x: 0, y: 0 }

  function attachPan(pan: { x: number; y: number }) {
    panRef.x = pan.x
    panRef.y = pan.y
    return pan
  }

  function setMode(m: typeof mode.value, pan: { x: number; y: number }) {
    attachPan(pan)
    if (!editing.value && m !== 'select') {
      ElMessage.info('当前为预览模式，请先点「编辑」进入编辑模式')
      return
    }
    mode.value = m
    linkFrom.value = null
    zoneDraft.visible = false
    closeCtx()
  }

  function closeCtx() {
    ctxMenu.visible = false
  }

  function onStageDown(evt: MouseEvent, pan: { x: number; y: number }) {
    attachPan(pan)
    const p = toMap(evt)
    // 右键：编辑态下拉框选，松手弹选区功能菜单
    if (evt.button === 2) {
      if (!editing.value) return
      ctxMenu.visible = false
      drag = { kind: 'box', x0: p.x, y0: p.y, moved: false }
      Object.assign(boxDraft, { visible: true, x: p.x, y: p.y, w: 0, h: 0 })
      return
    }
    if (evt.button !== 0) return
    closeCtx()
    if (mode.value === 'zone' && editing.value) {
      drag = { kind: 'zone', x0: p.x, y0: p.y }
      Object.assign(zoneDraft, { visible: true, x: p.x, y: p.y, w: 0, h: 0 })
      return
    }
    drag = { kind: 'pan', sx: evt.clientX, sy: evt.clientY, px: pan.x, py: pan.y, moved: false }
  }

  function onPointDown(evt: MouseEvent, p: MapConsolePoint) {
    // 右键落在点位上也要能起框选：点位自身的 mousedown 被 .stop 拦下，这里转发回画布逻辑
    if (evt.button === 2) {
      if (editing.value) onStageDown(evt, panRef)
      return
    }
    if (!editing.value || mode.value !== 'select') return
    const m = toMap(evt)
    drag = { kind: 'point', point: p, ox: m.x - p.x, oy: m.y - p.y, moved: false }
  }

  function onStageMove(evt: MouseEvent, pan: { x: number; y: number }, svgWidth: number) {
    if (!drag) return
    if (drag.kind === 'pan') {
      const k = svgWidth ? canvasW.value / svgWidth : 1
      pan.x = drag.px + (evt.clientX - drag.sx) * k
      pan.y = drag.py + (evt.clientY - drag.sy) * k
      if (Math.abs(evt.clientX - drag.sx) + Math.abs(evt.clientY - drag.sy) > 3) drag.moved = true
      return
    }
    const p = toMap(evt)
    if (drag.kind === 'point') {
      if (!drag.moved) pushHistory()
      drag.point.x = Math.min(canvasW.value, Math.max(0, Math.round(p.x - drag.ox)))
      drag.point.y = Math.min(canvasH.value, Math.max(0, Math.round(p.y - drag.oy)))
      drag.moved = true
      dirty.value = true
      return
    }
    if (drag.kind === 'zone') {
      zoneDraft.x = Math.round(Math.min(drag.x0, p.x))
      zoneDraft.y = Math.round(Math.min(drag.y0, p.y))
      zoneDraft.w = Math.round(Math.abs(p.x - drag.x0))
      zoneDraft.h = Math.round(Math.abs(p.y - drag.y0))
      return
    }
    if (drag.kind === 'box') {
      boxDraft.x = Math.round(Math.min(drag.x0, p.x))
      boxDraft.y = Math.round(Math.min(drag.y0, p.y))
      boxDraft.w = Math.round(Math.abs(p.x - drag.x0))
      boxDraft.h = Math.round(Math.abs(p.y - drag.y0))
      if (boxDraft.w > 3 || boxDraft.h > 3) drag.moved = true
    }
  }

  function onStageUp(evt?: MouseEvent) {
    if (!drag) return
    const state = drag
    drag = null
    if (state.kind === 'pan') {
      if (state.moved) suppressClick = true
      return
    }
    if (state.kind === 'box') {
      boxDraft.visible = false
      finishBoxSelect(evt, state.moved)
      return
    }
    zoneDraft.visible = false
    // 单击（没真的拖出矩形）只是误触，静默忽略；拖出了但太小才提示
    const dragged = zoneDraft.w > 2 || zoneDraft.h > 2
    if (!dragged) return
    if (zoneDraft.w < 24 || zoneDraft.h < 24) {
      ElMessage.info('区域太小，已取消')
      return
    }
    Object.assign(zoneDialog, {
      visible: true, x: zoneDraft.x, y: zoneDraft.y, w: zoneDraft.w, h: zoneDraft.h,
      name: '', zoneType: lastZoneType.value || '巷道'
    })
  }

  /** 松手：按选区矩形命中的点位与线边，打开选区功能菜单 */
  function finishBoxSelect(evt: MouseEvent | undefined, moved: boolean) {
    const r = { x: boxDraft.x, y: boxDraft.y, w: boxDraft.w, h: boxDraft.h }
    // 菜单贴边时向内收，避免被视口裁掉
    const mx = Math.max(8, Math.min(evt?.clientX ?? 0, window.innerWidth - 252))
    const my = Math.max(8, Math.min(evt?.clientY ?? 0, window.innerHeight - 236))
    if (!moved || r.w < 8 || r.h < 8) {
      // 只是右键单击：给一个空选区菜单，仍可按点击位置建区域（默认 120×90）
      Object.assign(ctxMenu, {
        visible: true,
        x: mx,
        y: my,
        rect: { x: r.x, y: r.y, w: 120, h: 90 },
        lineCodes: []
      })
      multiPoints.value = []
      return
    }
    const inside = (x?: number, y?: number) =>
      x != null && y != null && x >= r.x && x <= r.x + r.w && y >= r.y && y <= r.y + r.h
    multiPoints.value = layout.points.filter((p) => inside(p.x, p.y)).map((p) => p.code)
    const set = new Set(multiPoints.value)
    const lines = layout.lines
      .filter((l) => set.has(l.fromPoint) && set.has(l.toPoint))
      .map((l) => l.lineCode)
    Object.assign(ctxMenu, {
      visible: true,
      x: mx,
      y: my,
      rect: { x: r.x, y: r.y, w: r.w, h: r.h },
      lineCodes: lines
    })
  }

  function isPanning() {
    return drag?.kind === 'pan' && drag.moved
  }

  function onStageClick(evt: MouseEvent, pan: { x: number; y: number }) {
    attachPan(pan)
    if (suppressClick) {
      suppressClick = false
      return
    }
    if (isPanning()) return
    if (mode.value === 'point' && editing.value) {
      const p = toMap(evt)
      // 类型以工具条当前选择为准，弹窗只补名称等差异字段
      const type = lastPointType.value || '路径点'
      Object.assign(pointDialog, { visible: true, x: p.x, y: p.y, name: '', pointType: type, zone: '', pileType: '' })
      return
    }
    // 点击空白处按「一层一层」退：本次先清图层高亮 / 选区 / 选区菜单，
    // 已经没什么可清时才收起左侧浮层，避免一次点击把面板和高亮一起干掉。
    const hadFocus = ctx.clearFocus?.() === true
    const hadSel = ctx.hasSelection?.() === true
    const hadMulti = multiPoints.value.length > 0
    closeCtx()
    multiPoints.value = []
    ctx.clearSelection()
    if (hadFocus || hadSel || hadMulti) return
    ctx.closePanel?.()
  }

  function genPointCode() {
    const used = new Set(layout.points.map((p) => p.code))
    for (let i = 0; i < 500; i++) {
      const code = 'p' + Math.random().toString(36).slice(2, 6)
      if (!used.has(code)) return code
    }
    return 'p' + Date.now().toString(36).slice(-5)
  }

  function submitPoint() {
    // 充电桩类型是充电桩点位的必填项，其它类型不接受该字段
    const isPile = pointDialog.pointType === '充电桩'
    if (isPile && !pointDialog.pileType) {
      ElMessage.warning('请选择充电桩类型')
      return
    }
    pushHistory()
    const code = genPointCode()
    layout.points.push({
      code,
      // 名称留空时与点位编码一致，之后可在详情里自定义
      name: pointDialog.name.trim() || code,
      pointType: pointDialog.pointType,
      x: pointDialog.x,
      y: pointDialog.y,
      zone: pointDialog.zone || undefined,
      pileType: isPile ? pointDialog.pileType : undefined,
      state: '空闲',
      disabled: false,
      boundLocCount: 0
    })
    dirty.value = true
    pointDialog.visible = false
    lastPointType.value = pointDialog.pointType
    ElMessage.success('点位已添加，保存后生效')
  }

  function nextLineCode() {
    let i = layout.lines.length + 1
    const used = new Set(layout.lines.map((l) => l.lineCode))
    while (used.has(`L${String(i).padStart(3, '0')}`)) i++
    return `L${String(i).padStart(3, '0')}`
  }

  /** 有向判重：起点→终点 与 终点→起点 是两条不同线边 */
  const hasLine = (from: string, to: string) =>
    layout.lines.some((l) => l.fromPoint === from && l.toPoint === to)

  function pushLine(
    from: string,
    to: string,
    dir: '顺向' | '反向' | '双向',
    heading = '自动',
    allowModels = '',
    headingBack = '自动',
    allowModelsBack = ''
  ) {
    const f = dir === '反向' ? to : from
    const t = dir === '反向' ? from : to
    if (hasLine(f, t)) return null
    const line: MapConsoleLine = {
      lineCode: nextLineCode(),
      fromPoint: f,
      toPoint: t,
      forwardOn: true,
      backwardOn: dir === '双向',
      heading,
      allowModels: allowModels || null,
      headingBack,
      allowModelsBack: allowModelsBack || null
    }
    layout.lines.push(line)
    return line
  }

  function onPointClick(p: MapConsolePoint) {
    if (mode.value === 'line' && editing.value) {
      if (!linkFrom.value) {
        linkFrom.value = p.code
        ElMessage.info(`已选起点 ${p.code}，请点击终点点位（默认双向，可在右侧详情里改方向）`)
        return
      }
      const from = linkFrom.value
      if (from === p.code) return
      const dir = linkDir.value
      const f = dir === '反向' ? p.code : from
      const t = dir === '反向' ? from : p.code
      if (hasLine(f, t)) {
        ElMessage.warning(`线边 ${f} → ${t} 已存在，如需反方向请单独新建或在线边详情里反转`)
        return
      }
      pushHistory()
      const created = pushLine(from, p.code, dir)
      if (created) {
        dirty.value = true
        ElMessage.success(`线边已添加：${created.fromPoint} → ${created.toPoint}${created.backwardOn ? '（双向）' : ''}`)
      }
      linkFrom.value = null
      return
    }
    if (mode.value === 'delete' && editing.value) return void removePoint(p)
    ctx.selectPoint(p)
  }

  function onLineClick(l: MapConsoleLine) {
    if (mode.value === 'delete' && editing.value) return void removeLine(l)
    ctx.selectLine(l)
  }

  function onZoneClick(z: MapConsoleZone) {
    if (mode.value === 'delete' && editing.value) return void removeZone(z)
    ctx.selectZone(z)
  }

  async function removePoint(p: MapConsolePoint) {
    if ((p.boundLocCount || 0) > 0) {
      ElMessage.warning(`点位 ${p.code} 已被 ${p.boundLocCount} 个库位绑定，请先在「作业点绑定」解绑`)
      return
    }
    const refs = layout.lines.filter((l) => l.fromPoint === p.code || l.toPoint === p.code).length
    try {
      await ElMessageBox.confirm(
        `确认删除点位「${p.code}」${refs ? `？将同时删除 ${refs} 条线边` : '？'}`,
        '删除点位',
        { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
      )
    } catch {
      return
    }
    pushHistory()
    layout.points = layout.points.filter((x) => x.code !== p.code)
    layout.lines = layout.lines.filter((l) => l.fromPoint !== p.code && l.toPoint !== p.code)
    dirty.value = true
    ctx.closeDrawer()
  }

  async function removeLine(l: MapConsoleLine) {
    try {
      await ElMessageBox.confirm(`确认删除线边「${l.lineCode}」（${l.fromPoint} → ${l.toPoint}）？`, '删除线边', {
        type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消'
      })
    } catch {
      return
    }
    pushHistory()
    layout.lines = layout.lines.filter((x) => x.lineCode !== l.lineCode)
    dirty.value = true
    ctx.closeDrawer()
  }

  async function removeZone(z: MapConsoleZone) {
    if (z.fixed) {
      ElMessage.warning(`「${z.name}」为固定区域，不可删除（可显隐）`)
      return
    }
    try {
      await ElMessageBox.confirm(`确认删除区域「${z.name}」？`, '删除区域', {
        type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消'
      })
    } catch {
      return
    }
    pushHistory()
    layout.zones = layout.zones.filter((x) => x.code !== z.code)
    dirty.value = true
    ctx.closeDrawer()
  }

  async function submitZone() {
    if (!zoneDialog.name.trim()) {
      ElMessage.warning('请填写区域名称')
      return
    }
    let code = ''
    try {
      code = await mapConsoleApi.zoneCode(zoneDialog.zoneType)
    } catch {
      code = `${zoneDialog.zoneType.slice(0, 2)}-${String(layout.zones.length + 1).padStart(3, '0')}`
    }
    pushHistory()
    layout.zones.push({
      code,
      name: zoneDialog.name.trim(),
      zoneType: zoneDialog.zoneType,
      x: zoneDialog.x, y: zoneDialog.y, w: zoneDialog.w, h: zoneDialog.h,
      fixed: false
    })
    dirty.value = true
    zoneDialog.visible = false
    lastZoneType.value = zoneDialog.zoneType
    closeCtx()
    multiPoints.value = []
    ElMessage.success(`区域「${zoneDialog.name.trim()}」已添加，保存后生效`)
  }

  /* ---------------- 线边编辑（反向线边 / 反转方向） ---------------- */

  /** 一键生成反向线边（终点→起点）：与原线边独立存在，可分别设车头朝向、允许机型与通行能力 */
  function addReverseLine(l: MapConsoleLine) {
    if (hasLine(l.toPoint, l.fromPoint)) {
      ElMessage.info(`已存在 ${l.toPoint} → ${l.fromPoint} 的反向线边`)
      return
    }
    pushHistory()
    const created = pushLine(
      l.fromPoint,
      l.toPoint,
      '反向',
      l.headingBack || '自动',
      l.allowModelsBack || '',
      l.heading || '自动',
      l.allowModels || ''
    )
    if (created) {
      dirty.value = true
      ElMessage.success(`已新增反向线边 ${created.fromPoint} → ${created.toPoint}`)
    }
  }

  /** 反转方向：交换起终点，编码不变（避免已引用编码失效）；正/反向配置一并交换 */
  function reverseLine(l: MapConsoleLine) {
    if (hasLine(l.toPoint, l.fromPoint)) {
      ElMessage.warning(`已存在 ${l.toPoint} → ${l.fromPoint}，先删除那条再反转`)
      return
    }
    pushHistory()
    const from = l.fromPoint
    l.fromPoint = l.toPoint
    l.toPoint = from
    const h = l.heading
    l.heading = l.headingBack || '自动'
    l.headingBack = h || '自动'
    const am = l.allowModels
    l.allowModels = l.allowModelsBack || null
    l.allowModelsBack = am || null
    dirty.value = true
    ElMessage.success(`已反转为 ${l.fromPoint} → ${l.toPoint}`)
  }

  /* ---------------- 批量建线边 ---------------- */

  /** 打开批量建边弹窗：入参是框选命中的点位 */
  function openBatchLines(codes: string[]) {
    if (codes.length < 2) {
      ElMessage.warning('至少框选 2 个点位才能批量建线边')
      return
    }
    batchDialog.form = {
      connect: '就近连接',
      k: 2,
      dir: '双向',
      heading: '自动',
      headingBack: '自动',
      allowModels: [],
      allowModelsBack: [],
      prefix: 'L',
      noDigits: 3
    }
    batchDialog.preview = codes.length
    batchDialog.visible = true
    closeCtx()
  }

  /** 按连线方式生成「点对」集合（有向去重，双向只出一条） */
  function buildPairs(form: BatchLineForm): { from: string; to: string }[] {
    const pts = layout.points.filter((p) => multiPoints.value.includes(p.code))
    if (pts.length < 2) return []
    const key = (a: string, b: string) => (a < b ? `${a}|${b}` : `${b}|${a}`)
    const seen = new Set<string>()
    const out: { from: string; to: string }[] = []
    const add = (a: MapConsolePoint, b: MapConsolePoint) => {
      const k = key(a.code, b.code)
      if (seen.has(k) || hasLine(a.code, b.code) || hasLine(b.code, a.code)) return
      seen.add(k)
      // 顺向按「编码升序 → 坐标升序」稳定排序，反向由 dir 决定，避免每次生成方向乱跳
      const forward = a.code < b.code || (a.code === b.code && a.x <= b.x)
      out.push(forward ? { from: a.code, to: b.code } : { from: b.code, to: a.code })
    }

    if (form.connect === '全连接') {
      for (let i = 0; i < pts.length; i++) {
        for (let j = i + 1; j < pts.length; j++) add(pts[i], pts[j])
      }
      return out
    }
    if (form.connect === '横向串联' || form.connect === '纵向串联') {
      const horizontal = form.connect === '横向串联'
      // 按另一轴分组成行（容差 20px），行内按主轴排序后相邻相连
      const groups = new Map<number, MapConsolePoint[]>()
      for (const p of pts) {
        const bucket = Math.round((horizontal ? p.y : p.x) / 20) * 20
        const arr = groups.get(bucket) || []
        arr.push(p)
        groups.set(bucket, arr)
      }
      for (const arr of groups.values()) {
        arr.sort((a, b) => (horizontal ? a.x - b.x : a.y - b.y))
        for (let i = 0; i + 1 < arr.length; i++) add(arr[i], arr[i + 1])
      }
      return out
    }
    // 就近连接：每个点连最近的 k 个邻居
    const k = Math.max(1, Math.min(form.k || 1, 8))
    for (const p of pts) {
      const sorted = pts
        .filter((q) => q.code !== p.code)
        .map((q) => ({ q, d: Math.hypot(q.x - p.x, q.y - p.y) }))
        .sort((a, b) => a.d - b.d)
        .slice(0, k)
      sorted.forEach(({ q }) => add(p, q))
    }
    return out
  }

  function nextBatchCode(prefix: string, digits: number, used: Set<string>) {
    let i = 1
    const d = Math.min(Math.max(digits || 3, 1), 3)
    while (used.has(`${prefix}${String(i).padStart(d, '0')}`)) i++
    return `${prefix}${String(i).padStart(d, '0')}`
  }

  function submitBatchLines() {
    const form = batchDialog.form
    const pairs = buildPairs(form)
    if (!pairs.length) {
      ElMessage.warning('选区内没有可新建的线边（可能已存在同方向线边）')
      return
    }
    pushHistory()
    const used = new Set(layout.lines.map((l) => l.lineCode))
    const dir = form.dir as '顺向' | '反向' | '双向'
    for (const pr of pairs) {
      const code = nextBatchCode(form.prefix || 'L', form.noDigits, used)
      used.add(code)
      layout.lines.push({
        lineCode: code,
        fromPoint: dir === '反向' ? pr.to : pr.from,
        toPoint: dir === '反向' ? pr.from : pr.to,
        forwardOn: true,
        backwardOn: dir === '双向',
        heading: form.heading || '自动',
        allowModels: modelsToText(form.allowModels) || null,
        headingBack: form.headingBack || '自动',
        allowModelsBack: modelsToText(form.allowModelsBack) || null
      })
    }
    dirty.value = true
    batchDialog.visible = false
    multiPoints.value = []
    ElMessage.success(`已批量生成 ${pairs.length} 条线边，保存后生效`)
  }

  /** 批量设置选区内已有线边：通行方向 / 双向时的正反向车头朝向与允许机型（空值=不修改该字段） */
  async function applyBatchAttrs(codes: string[], patch: LineAttrPatch) {
    if (!codes.length) {
      ElMessage.warning('选区内没有线边，请重新框选')
      return
    }
    pushHistory()
    for (const code of codes) {
      const l = layout.lines.find((x) => x.lineCode === code)
      if (!l) continue
      if (patch.dir) {
        l.forwardOn = patch.dir !== '反向'
        l.backwardOn = patch.dir === '双向'
      }
      if (patch.heading) l.heading = patch.heading
      if (patch.headingBack) l.headingBack = patch.headingBack
      if (patch.allowModels !== undefined) l.allowModels = modelsToText(patch.allowModels) || null
      if (patch.allowModelsBack !== undefined) l.allowModelsBack = modelsToText(patch.allowModelsBack) || null
    }
    dirty.value = true
    ElMessage.success(`已更新 ${codes.length} 条线边参数`)
  }

  /** 删除选区内所有点位（含其线边）；有点位被库位绑定则整批中止 */
  async function removeSelectedPoints() {
    const codes = multiPoints.value
    if (!codes.length) return
    const bound = layout.points.filter((p) => codes.includes(p.code) && (p.boundLocCount || 0) > 0)
    if (bound.length) {
      ElMessage.warning(`${bound.map((b) => b.code).join('、')} 已被库位绑定，请先解绑再删除`)
      return
    }
    const refs = layout.lines.filter((l) => codes.includes(l.fromPoint) || codes.includes(l.toPoint)).length
    try {
      await ElMessageBox.confirm(
        `确认删除选区内 ${codes.length} 个点位${refs ? `，并同时删除 ${refs} 条相关线边` : ''}？`,
        '批量删除点位',
        { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
      )
    } catch {
      return
    }
    pushHistory()
    layout.points = layout.points.filter((p) => !codes.includes(p.code))
    layout.lines = layout.lines.filter((l) => !codes.includes(l.fromPoint) && !codes.includes(l.toPoint))
    dirty.value = true
    multiPoints.value = []
    closeCtx()
    ctx.closeDrawer()
  }

  /**
   * 批量复制选区内的点位：原样复制属性，整体偏移 24px 避免完全重叠。
   * 复制件不继承库位绑定与占用任务，编码重新生成。
   */
  function duplicatePoints(codes: string[]) {
    const src = layout.points.filter((p) => codes.includes(p.code))
    if (!src.length) {
      ElMessage.warning('选区内没有可复制的点位')
      return
    }
    pushHistory()
    const used = new Set(layout.points.map((p) => p.code))
    const nextCode = () => {
      let code = 'p' + Math.random().toString(36).slice(2, 6)
      while (used.has(code)) code = 'p' + Math.random().toString(36).slice(2, 6)
      used.add(code)
      return code
    }
    for (const p of src) {
      layout.points.push({
        ...p,
        id: undefined,
        code: nextCode(),
        x: Math.min(canvasW.value, p.x + 24),
        y: Math.min(canvasH.value, p.y + 24),
        boundLocCode: undefined,
        boundLocCount: 0,
        taskNo: undefined
      })
    }
    dirty.value = true
    multiPoints.value = []
    closeCtx()
    ElMessage.success(`已复制 ${src.length} 个点位，保存后生效`)
  }

  /**
   * 批量移动选区内点位：按 dX / dY 整体平移，单点位置夹在画布范围内。
   * 只改坐标，选区与线边拓扑保持不变。
   */
  function movePoints(codes: string[], dx: number, dy: number) {
    const src = layout.points.filter((p) => codes.includes(p.code))
    if (!src.length) {
      ElMessage.warning('选区内没有可移动的点位')
      return
    }
    if (!dx && !dy) {
      ElMessage.info('请输入偏移量 dX / dY')
      return
    }
    pushHistory()
    for (const p of src) {
      p.x = Math.round(Math.min(canvasW.value, Math.max(0, p.x + dx)))
      p.y = Math.round(Math.min(canvasH.value, Math.max(0, p.y + dy)))
    }
    dirty.value = true
    ElMessage.success(`已移动 ${src.length} 个点位（${dx}, ${dy}），保存后生效`)
  }

  function clearMulti() {
    multiPoints.value = []
    closeCtx()
  }

  /** 整版保存：把 attrs 对象回写成 attrsJson */
  async function save(versionId: number) {
    const points = layout.points.map((p) => ({
      ...p,
      attrsJson: p.attrs ? JSON.stringify(p.attrs) : undefined
    }))
    return mapConsoleApi.saveLayout({
      versionId,
      canvasW: canvasW.value,
      canvasH: canvasH.value,
      zones: layout.zones.map((z) => ({ ...z })),
      points,
      lines: layout.lines.map((l) => ({ ...l }))
    })
  }

  return {
    pointDialog, zoneDialog, linkFrom, zoneDraft, linkDir,
    boxDraft, multiPoints, ctxMenu, batchDialog,
    setMode, onStageDown, onPointDown, onStageMove, onStageUp, onStageClick,
    onPointClick, onLineClick, onZoneClick,
    submitPoint, submitZone, removePoint, removeLine, removeZone, save,
    addReverseLine, reverseLine, openBatchLines, submitBatchLines, applyBatchAttrs,
    removeSelectedPoints, duplicatePoints, movePoints, clearMulti, closeCtx
  }
}
