<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import PointGlyph from '@/components/map/PointGlyph.vue'
import RobotGlyph from '@/components/map/RobotGlyph.vue'
import type {
  MapConsoleLine,
  MapConsolePoint,
  MapConsoleRobot,
  MapConsoleZone
} from '@/types/domain'

const props = defineProps<{
  zones: MapConsoleZone[]
  points: MapConsolePoint[]
  lines: MapConsoleLine[]
  robots: MapConsoleRobot[]
  layers: { zone: boolean; line: boolean; point: boolean; robot: boolean; label: boolean }
  /** 图层面板里被单独关掉的区域编码 / 点位类型 */
  hiddenZones: string[]
  hiddenPointTypes: string[]
  /** 图层面板里被关掉的线边方向：双向 / 单向 / 禁行 */
  hiddenLineDirs?: string[]
  /** 图层面板点击词条形成的高亮焦点（与显隐勾选互相独立） */
  focus?: { kind: 'zone' | 'pointType' | 'lineDir'; key: string } | null
  selection: { kind: string; code: string } | null
  /** 框选中的点位编码：批量建线边 / 建区域前高亮 */
  multiPoints: string[]
  zoom: number
  pan: { x: number; y: number }
  canvasW: number
  canvasH: number
  editing: boolean
  mode: string
  zoneDraft: { visible: boolean; x: number; y: number; w: number; h: number }
  /** 框选矩形（右键拖拽） */
  boxDraft: { visible: boolean; x: number; y: number; w: number; h: number }
}>()

const emit = defineEmits<{
  (e: 'stageDown', ev: MouseEvent): void
  (e: 'stageMove', ev: MouseEvent): void
  (e: 'stageUp', ev: MouseEvent): void
  (e: 'stageClick', ev: MouseEvent): void
  (e: 'pointDown', ev: MouseEvent, p: MapConsolePoint): void
  (e: 'pointClick', p: MapConsolePoint): void
  (e: 'lineClick', l: MapConsoleLine): void
  (e: 'zoneClick', z: MapConsoleZone): void
  (e: 'robotClick', r: MapConsoleRobot): void
  (e: 'wheel', ev: WheelEvent): void
  (e: 'ready', svg: SVGSVGElement, root: SVGGElement): void
}>()

/* 供父级换算「屏幕坐标 → 地图坐标」，父级拿到的是原生元素 */
const svgRef = ref<SVGSVGElement>()
const rootRef = ref<SVGGElement>()
onMounted(() => {
  if (svgRef.value && rootRef.value) emit('ready', svgRef.value, rootRef.value)
})

const pointMap = computed(() => new Map(props.points.map((p) => [p.code, p])))
const placedRobots = computed(() => props.robots.filter((r) => r.x != null && r.y != null))

const visibleZones = computed(() =>
  props.layers.zone ? props.zones.filter((z) => !props.hiddenZones.includes(z.code)) : []
)
const visiblePoints = computed(() =>
  props.layers.point
    ? props.points.filter((p) => !props.hiddenPointTypes.includes(p.pointType))
    : []
)

const isSel = (kind: string, code: string) =>
  props.selection?.kind === kind && props.selection?.code === code

/** 图层高亮：命中的元素加粗描边，其余元素整体压暗，方便在一堆图形里定位某一类 */
const hasFocus = computed(() => !!props.focus)
const isFocus = (kind: 'zone' | 'pointType' | 'lineDir', key: string) =>
  !!props.focus && props.focus.kind === kind && props.focus.key === key
/** 有焦点但本条不命中 → 压暗 */
const isDim = (kind: 'zone' | 'pointType' | 'lineDir', key: string) =>
  hasFocus.value && !isFocus(kind, key)

const ZONE_CLASS_ORDER = ['巷道', '作业区', '交接区', '充电区', '缓存区', '归巢区']
const zoneClass = (z: MapConsoleZone) => `z-${ZONE_CLASS_ORDER.indexOf(z.zoneType)}`

const lineCoord = (l: MapConsoleLine) => {
  const a = pointMap.value.get(l.fromPoint)
  const b = pointMap.value.get(l.toPoint)
  if (!a || !b) return null
  return { x1: a.x, y1: a.y, x2: b.x, y2: b.y }
}

/** 屏幕上恒定的尺寸换算成地图坐标：缩放时箭头 / 车头标记不跟着变大变小 */
const screenUnit = computed(() => 1 / Math.max(props.zoom || 1, 0.2))

/**
 * 方向箭头几何。
 * 不用 SVG marker：marker 的 refX/refY 与 non-scaling-stroke 混用时长线短线箭头大小不一致，
 * 直接用屏幕恒定尺寸的多边形，位置与朝向都完全可控。
 */
function arrowPoly(x: number, y: number, ux: number, uy: number, dir: number, size: number) {
  const nx = -uy
  const ny = ux
  const tipX = x + ux * dir * size * 0.62
  const tipY = y + uy * dir * size * 0.62
  const backX = x - ux * dir * size * 0.5
  const backY = y - uy * dir * size * 0.5
  const halfW = size * 0.42
  return `${tipX.toFixed(2)},${tipY.toFixed(2)} ` +
    `${(backX + nx * halfW).toFixed(2)},${(backY + ny * halfW).toFixed(2)} ` +
    `${(backX - nx * halfW).toFixed(2)},${(backY - ny * halfW).toFixed(2)}`
}

const HEADING_GLYPH: Record<string, string> = { 上: '↑', 下: '↓', 左: '←', 右: '→' }

/**
 * 线边视图：
 * - 预览模式不画箭头，选中该线才显示；编辑模式所有线都显示朝向，便于整体核对路网
 * - 单向线只画一个箭头（顺向指向 B、反向指向 A），双向线两端各一个
 * - 禁行线不画箭头；车头朝向非「自动」时在中点标出 ↑↓←→
 */
const lineViews = computed(() => {
  const size = 8 * screenUnit.value
  const hiddenDirs = props.hiddenLineDirs ?? []
  return props.lines.flatMap((l) => {
    const c = lineCoord(l)
    if (!c) return []
    const len = Math.hypot(c.x2 - c.x1, c.y2 - c.y1)
    if (len < 0.01) return []
    const ux = (c.x2 - c.x1) / len
    const uy = (c.y2 - c.y1) / len
    const blocked = !l.forwardOn && !l.backwardOn
    const single = !blocked && l.forwardOn !== l.backwardOn
    // 图层面板按方向筛掉整类线边
    const dirKey = blocked ? '禁行' : single ? '单向' : '双向'
    if (hiddenDirs.includes(dirKey)) return []
    const selected = isSel('line', l.lineCode)
    // 箭头显示规则：编辑态全显示；预览态仅选中显示；短线（<18）不画以免两端重叠
    const showArrow = (props.editing || selected) && !blocked && len >= 18
    const arrows: { points: string; dir: number }[] = []
    if (showArrow) {
      if (l.forwardOn && l.backwardOn) {
        arrows.push(
          { points: arrowPoly(c.x1 + (c.x2 - c.x1) * 0.34, c.y1 + (c.y2 - c.y1) * 0.34, ux, uy, 1, size), dir: 1 },
          { points: arrowPoly(c.x1 + (c.x2 - c.x1) * 0.66, c.y1 + (c.y2 - c.y1) * 0.66, ux, uy, -1, size), dir: -1 }
        )
      } else if (l.forwardOn) {
        arrows.push({
          points: arrowPoly(c.x1 + (c.x2 - c.x1) * 0.62, c.y1 + (c.y2 - c.y1) * 0.62, ux, uy, 1, size),
          dir: 1
        })
      } else {
        arrows.push({
          points: arrowPoly(c.x1 + (c.x2 - c.x1) * 0.38, c.y1 + (c.y2 - c.y1) * 0.38, ux, uy, -1, size),
          dir: -1
        })
      }
    }
    const heading = l.heading && l.heading !== '自动' ? l.heading : ''
    return [{
      l,
      ...c,
      ux,
      uy,
      blocked,
      single,
      dirKey,
      selected,
      focused: isFocus('lineDir', dirKey),
      dimmed: isDim('lineDir', dirKey),
      arrows,
      heading,
      headingGlyph: heading ? HEADING_GLYPH[heading] || '' : '',
      // 车头朝向标记放在中点法线方向偏移，避开通行的方向箭头
      hx: (c.x1 + c.x2) / 2 + -uy * 15 * screenUnit.value,
      hy: (c.y1 + c.y2) / 2 + ux * 15 * screenUnit.value,
      showHeading: !!heading && (props.editing || selected)
    }]
  })
})

/**
 * 线边配色：线身与箭头同色，靠「颜色 + 线型」双重区分，避免颜色打架。
 * 双向 = 蓝实线（两端箭头）／单向 = 橙虚线（单箭头）／禁行 = 灰点线（无箭头）／选中 = 主蓝加粗。
 */
const EDGE_COLOR = {
  single: '#f59e0b',
  double: '#3b82f6',
  selected: '#1e5eff',
  blocked: '#b6c2d1'
}

const arrowColor = (v: { blocked: boolean; single: boolean; selected: boolean }) =>
  v.blocked
    ? EDGE_COLOR.blocked
    : v.selected
      ? EDGE_COLOR.selected
      : v.single
        ? EDGE_COLOR.single
        : EDGE_COLOR.double

/** 机器人标签：编码 + 电量，与原型「RBT-001 · 82%」一致 */
const robotLabel = (r: MapConsoleRobot) =>
  r.battery == null ? r.code : `${r.code} · ${r.battery}%`

/* ---------------- 点位悬浮提示（自绘，避免浏览器原生 title 延迟与灰白样式） ---------------- */
const stageRef = ref<HTMLElement>()
const ptTip = ref<{ x: number; y: number; boxW: number; boxH: number; code: string; type: string; xy: string } | null>(null)

function showPtTip(ev: MouseEvent, p: MapConsolePoint) {
  const box = stageRef.value?.getBoundingClientRect()
  if (!box) return
  ptTip.value = {
    x: ev.clientX - box.left,
    y: ev.clientY - box.top,
    boxW: box.width,
    boxH: box.height,
    code: p.code,
    type: p.pointType || '—',
    xy: `X ${Math.round(p.x)}　Y ${Math.round(p.y)}`
  }
}

function movePtTip(ev: MouseEvent) {
  if (!ptTip.value) return
  const box = stageRef.value?.getBoundingClientRect()
  if (!box) return
  ptTip.value = { ...ptTip.value, x: ev.clientX - box.left, y: ev.clientY - box.top }
}

const hidePtTip = () => {
  ptTip.value = null
}
</script>

<template>
  <div ref="stageRef" class="mc-stage" @wheel.prevent="emit('wheel', $event)">
    <svg
      ref="svgRef"
      class="mc-svg"
      :class="{ editing, 'show-label': layers.label }"
      :viewBox="`0 0 ${canvasW} ${canvasH}`"
      preserveAspectRatio="xMidYMid meet"
      @mousedown="emit('stageDown', $event)"
      @mousemove="emit('stageMove', $event)"
      @mouseup="emit('stageUp', $event)"
      @mouseleave="emit('stageUp', $event)"
      @click="emit('stageClick', $event)"
      @contextmenu.prevent
    >
      <defs>
        <pattern id="mc-grid" width="40" height="40" patternUnits="userSpaceOnUse">
          <path d="M 40 0 L 0 0 0 40" fill="none" stroke="#e9eef5" stroke-width="1" />
        </pattern>
      </defs>

      <rect :width="canvasW" :height="canvasH" fill="url(#mc-grid)" />

      <g ref="rootRef" :transform="`translate(${pan.x} ${pan.y}) scale(${zoom})`">
        <!-- 区域 -->
        <g v-if="layers.zone">
          <g
            v-for="z in visibleZones" :key="'z-' + z.code"
            :class="{ 'mc-dim': isDim('zone', z.code) }"
          >
            <rect
              :x="z.x" :y="z.y" :width="z.w" :height="z.h" rx="8"
              :class="[
                'zone',
                zoneClass(z),
                isSel('zone', z.code) ? 'is-sel' : '',
                isFocus('zone', z.code) ? 'is-hl' : ''
              ]"
              @click.stop="emit('zoneClick', z)"
            />
            <text :x="z.x + 10" :y="z.y + 18" class="zone-label">{{ z.name }}</text>
            <text v-if="z.fixed" :x="z.x + z.w - 10" :y="z.y + 18" class="zone-fixed" text-anchor="end">固定</text>
          </g>
        </g>

        <!-- 线边：颜色区分通行能力，方向箭头按「编辑态全显 / 预览态选中才显」 -->
        <g v-if="layers.line">
          <g v-for="v in lineViews" :key="'l-' + v.l.lineCode" :class="{ 'mc-dim': v.dimmed }">
            <!-- 加宽的透明命中线：1.7px 的线太难点中 -->
            <line
              :x1="v.x1" :y1="v.y1" :x2="v.x2" :y2="v.y2"
              class="edge-hit"
              @click.stop="emit('lineClick', v.l)"
            />
            <line
              :x1="v.x1" :y1="v.y1" :x2="v.x2" :y2="v.y2"
              :class="[
                'edge',
                v.blocked ? 'is-blocked' : v.single ? 'dir-single' : 'dir-double',
                v.selected ? 'is-sel' : '',
                v.focused ? 'is-hl' : ''
              ]"
              pointer-events="none"
            >
              <title>
                {{ v.l.lineCode }} · {{ v.l.fromPoint }}→{{ v.l.toPoint }} ·
                {{ v.blocked ? '禁行' : v.single ? (v.l.forwardOn ? '单向' : `单向反向 ${v.l.toPoint}→${v.l.fromPoint}`) : '双向' }}
                {{ v.heading ? `· 车头 ${v.heading}` : '' }}
                {{ v.l.allowModels ? `· 机型 ${v.l.allowModels}` : '' }}
              </title>
            </line>
            <polygon
              v-for="(a, ai) in v.arrows" :key="'a-' + ai"
              :points="a.points"
              :fill="arrowColor(v)"
              class="edge-arrow"
              pointer-events="none"
            />
            <template v-if="v.showHeading">
              <circle :cx="v.hx" :cy="v.hy" :r="8 * screenUnit" class="head-badge" pointer-events="none" />
              <text
                :x="v.hx" :y="v.hy + 3.4 * screenUnit"
                :font-size="10 * screenUnit"
                class="head-glyph" text-anchor="middle" pointer-events="none"
              >{{ v.headingGlyph }}</text>
            </template>
          </g>
        </g>

        <!-- 点位：默认不显示编码，悬浮或选中才出标签 -->
        <g v-if="layers.point">
          <g
            v-for="p in visiblePoints" :key="'p-' + p.code"
            :transform="`translate(${p.x} ${p.y})`"
            :class="[
              'pt',
              p.disabled ? 'is-disabled' : '',
              isSel('point', p.code) ? 'is-sel' : '',
              multiPoints.includes(p.code) ? 'is-multi' : '',
              isFocus('pointType', p.pointType) ? 'is-hl' : '',
              isDim('pointType', p.pointType) ? 'mc-dim' : ''
            ]"
            @mousedown.stop="emit('pointDown', $event, p)"
            @click.stop="emit('pointClick', p)"
            @mouseenter="showPtTip($event, p)"
            @mousemove="movePtTip"
            @mouseleave="hidePtTip"
          >
            <PointGlyph :type="p.pointType" :state="p.state" :disabled="p.disabled" />
            <circle v-if="isSel('point', p.code)" r="13" class="pt-sel" />
            <circle v-else-if="multiPoints.includes(p.code)" r="11" class="pt-multi" />
            <text v-if="layers.label" y="-14" class="pt-label">{{ p.code }}</text>
          </g>
        </g>

        <!-- 机器人：默认不显示编码，悬浮或选中才出标签；选中带高亮环 -->
        <g v-if="layers.robot">
          <g
            v-for="r in placedRobots" :key="'r-' + r.code"
            :style="{ transform: `translate(${r.x}px, ${r.y}px)`, transition: 'transform .8s linear' }"
            :class="['robot', isSel('robot', r.code) ? 'is-sel' : '']"
            @mousedown.stop
            @click.stop="emit('robotClick', r)"
          >
            <title>{{ robotLabel(r) }} · {{ r.runState || '空闲' }}</title>
            <circle class="robot-hover" r="17" />
            <circle v-if="isSel('robot', r.code)" class="robot-sel" r="16" />
            <RobotGlyph :state="r.runState" :online="r.online" :heading="r.heading" />
            <text v-if="layers.label" y="24" class="robot-label">{{ robotLabel(r) }}</text>
          </g>
        </g>

        <!-- 拖框新建区域 -->
        <rect
          v-if="zoneDraft.visible"
          :x="zoneDraft.x" :y="zoneDraft.y" :width="zoneDraft.w" :height="zoneDraft.h"
          class="zone-draft"
        />

        <!-- 右键框选：选中区域内点位，松手后弹功能菜单 -->
        <rect
          v-if="boxDraft.visible"
          :x="boxDraft.x" :y="boxDraft.y" :width="boxDraft.w" :height="boxDraft.h"
          class="box-draft"
          pointer-events="none"
        />
      </g>
    </svg>

    <!-- 点位悬浮提示：ID / 类型 / XY，跟随鼠标但避开右边缘 -->
    <div
      v-if="ptTip"
      class="pt-tip"
      :style="{
        left: Math.max(8, Math.min(ptTip.x + 14, ptTip.boxW - 190)) + 'px',
        top: Math.max(8, Math.min(ptTip.y - 14, ptTip.boxH - 78)) + 'px'
      }"
    >
      <div class="pt-tip-id mono">{{ ptTip.code }}</div>
      <div class="pt-tip-row">
        <span class="k">类型</span><span>{{ ptTip.type }}</span>
      </div>
      <div class="pt-tip-row">
        <span class="k">坐标</span><span class="mono">{{ ptTip.xy }}</span>
      </div>
    </div>
  </div>
</template>

<style scoped>
.mc-stage { position: relative; height: 100%; min-height: 0; cursor: grab; overflow: hidden; }
.mc-svg { width: 100%; height: 100%; display: block; }

/* 点位悬浮提示：深色小卡，ID 主行 + 类型/坐标两行 */
.pt-tip {
  position: absolute;
  z-index: 20;
  min-width: 152px;
  padding: 7px 10px 8px;
  border-radius: 6px;
  background: rgba(29, 33, 41, 0.94);
  color: #fff;
  font-size: 11.5px;
  line-height: 1.6;
  pointer-events: none;
  box-shadow: 0 6px 18px rgba(0, 0, 0, 0.18);
}
.pt-tip-id {
  font-size: 12.5px;
  font-weight: 600;
  letter-spacing: 0.3px;
  margin-bottom: 3px;
}
.pt-tip-row {
  display: flex;
  gap: 8px;
  color: #d6dbe3;
}
.pt-tip-row .k {
  flex: none;
  width: 28px;
  color: #86909c;
}
.mono { font-family: 'SFMono-Regular', Consolas, 'Liberation Mono', monospace; }

.zone { stroke-width: 1.2; }
.z-0 { fill: #eef4fb; stroke: #b9c8da; }
.z-1 { fill: #e8f2ff; stroke: #b9d4f2; }
.z-2 { fill: #eaf7ef; stroke: #b7dfc6; }
.z-3 { fill: #fff6e6; stroke: #f0d9a8; }
.z-4 { fill: #f3eefc; stroke: #d5c7ee; }
.z-5 { fill: #eef2f6; stroke: #c9d3de; }
.zone.is-sel { stroke: #2f6fed; stroke-width: 2; stroke-dasharray: 6 4; }
/* 图层点词条高亮：加粗描边 + 微提亮，与「选中」的虚线区分开 */
.zone.is-hl { stroke: #ff7d00; stroke-width: 2.6; }
.zone-label { font-size: 11px; fill: #64748b; pointer-events: none; }
.zone-fixed { font-size: 10px; fill: #94a3b8; pointer-events: none; }

/* 图层高亮时，未命中的元素整体压暗 */
.mc-dim { opacity: .18; }

/* 线边：双向=蓝实线（两端箭头）、单向=橙虚线（单箭头）、禁行=灰点线（无箭头） */
.edge { stroke-width: 1.8; vector-effect: non-scaling-stroke; fill: none; }
.edge.dir-double { stroke: #3b82f6; }
.edge.dir-single { stroke: #f59e0b; stroke-dasharray: 7 4; }
.edge.is-blocked { stroke: #b6c2d1; stroke-dasharray: 2 4; }
.edge.is-sel { stroke: #1e5eff; stroke-width: 3.2; stroke-dasharray: none; }
/* 图层点词条高亮：整类线边加粗，配合未命中项压暗 */
.edge.is-hl { stroke-width: 3.2; }
.edge-hit { stroke: transparent; stroke-width: 12; vector-effect: non-scaling-stroke; cursor: pointer; }
.edge-hit:hover + .edge { stroke-width: 3; }
.edge-arrow { stroke: none; }

/* 车头朝向徽标：白底圆 + 箭头字符 */
.head-badge { fill: #ffffff; stroke: #00a870; stroke-width: 1.1; vector-effect: non-scaling-stroke; }
.head-glyph { fill: #00875a; font-weight: 700; }

.pt { cursor: pointer; }
.pt.is-disabled { opacity: .45; }
/* 图层点类型词条高亮：给点位加一圈橙色虚环 */
.pt.is-hl > :first-child { filter: drop-shadow(0 0 3px rgba(255, 125, 0, .9)); }
.pt-sel { fill: none; stroke: #1e5eff; stroke-width: 1.6; stroke-dasharray: 3 3; }
.pt-multi { fill: rgba(0, 168, 112, .12); stroke: #00a870; stroke-width: 1.6; stroke-dasharray: 3 2; }

/* 标签默认隐藏：悬浮该元素或选中时才显示 */
.pt-label,
.robot-label {
  opacity: 0;
  transition: opacity .12s;
  font-size: 9.5px;
  fill: #475569;
  text-anchor: middle;
  pointer-events: none;
  paint-order: stroke;
  stroke: #fff;
  stroke-width: 3.5;
  stroke-linejoin: round;
}
.pt-label { font-size: 9px; }
.pt:hover .pt-label,
.pt.is-sel .pt-label,
.pt.is-multi .pt-label,
.robot:hover .robot-label,
.robot.is-sel .robot-label {
  opacity: 1;
}

.robot { cursor: pointer; }
.robot-hover { fill: #1e5eff; fill-opacity: 0; stroke: #1e5eff; stroke-opacity: 0; stroke-width: 1.4; pointer-events: none; transition: fill-opacity .12s, stroke-opacity .12s; }
.robot:hover .robot-hover { fill-opacity: .06; stroke-opacity: .45; }

/* 选中机器人：蓝色高亮环 + 外扩光晕，和未选中一眼可分 */
.robot-sel {
  fill: #1e5eff;
  fill-opacity: .08;
  stroke: #1e5eff;
  stroke-width: 2;
  stroke-dasharray: 4 3;
  pointer-events: none;
  animation: selbreath 1.6s ease-in-out infinite;
}
@keyframes selbreath {
  0%, 100% { stroke-opacity: 1; fill-opacity: .08; }
  50% { stroke-opacity: .45; fill-opacity: .02; }
}

.zone-draft { fill: rgba(47, 111, 237, .1); stroke: #2f6fed; stroke-dasharray: 5 4; }
.box-draft { fill: rgba(0, 168, 112, .10); stroke: #00a870; stroke-width: 1.4; stroke-dasharray: 6 4; vector-effect: non-scaling-stroke; }
</style>
