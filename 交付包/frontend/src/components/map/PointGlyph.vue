<script setup lang="ts">
import { computed } from 'vue'

/**
 * 点位图标（原型 P14「图标对照」同款）：形状区分类型，角标区分状态。
 * 统一 22×22 坐标系，父级用 transform="translate(x y)" 定位。
 */
const props = withDefaults(
  defineProps<{
    type?: string
    state?: string
    disabled?: boolean
    size?: number
  }>(),
  { type: '路径点', state: '空闲', disabled: false, size: 22 }
)

/** 与原型一致的取色 */
const POINT_COLORS: Record<string, string> = {
  路径点: '#4E5969',
  库位点: '#1E5EFF',
  充电桩: '#00B42A',
  等待点: '#FF7D00',
  交接点: '#7C4DFF',
  工作站: '#00A3A3',
  电梯口: '#4E5969',
  禁行点: '#F53F3F'
}

const color = computed(() => POINT_COLORS[props.type] || '#4E5969')
const scale = computed(() => props.size / 22)
</script>

<template>
  <g class="ptg" :style="{ color }" :transform="scale === 1 ? undefined : `scale(${scale})`">
    <!-- 命中区，保证小图标也好点 -->
    <circle class="hit" r="11" fill="transparent" />

    <template v-if="type === '路径点'">
      <circle r="7.4" fill="#fff" :stroke="color" stroke-width="1.6" />
      <circle r="3.2" :fill="color" />
    </template>

    <template v-else-if="type === '库位点'">
      <rect x="-9" y="-9" width="18" height="18" rx="4" fill="#fff" :stroke="color" stroke-width="1.5" />
      <path d="M-5.2 -4h10.4M-5.2 0h10.4M-5.2 4h10.4" :stroke="color" stroke-width="1.4" stroke-linecap="round" />
    </template>

    <template v-else-if="type === '充电桩'">
      <rect x="-9" y="-9" width="18" height="18" rx="4" fill="#fff" :stroke="color" stroke-width="1.5" />
      <path d="M1.4 -6 L-3.8 0.7 H-0.3 L-1.4 6 L3.8 -0.9 H0.3 Z" :fill="color" />
    </template>

    <template v-else-if="type === '等待点'">
      <circle r="8.4" fill="#fff" :stroke="color" stroke-width="1.5" stroke-dasharray="2.8 2.4" />
      <path d="M-2.7 -3.4v6.8M2.7 -3.4v6.8" :stroke="color" stroke-width="2.1" stroke-linecap="round" />
    </template>

    <template v-else-if="type === '交接点'">
      <path d="M0 -9.6 L9.6 0 L0 9.6 L-9.6 0 Z" fill="#fff" :stroke="color" stroke-width="1.5" stroke-linejoin="round" />
      <path
        d="M-4.4 -2.2 H2.6 M0.6 -4.2 L2.8 -2.2 L0.6 -0.2"
        fill="none" :stroke="color" stroke-width="1.3" stroke-linecap="round" stroke-linejoin="round"
      />
      <path
        d="M4.4 2.2 H-2.6 M-0.6 0.2 L-2.8 2.2 L-0.6 4.2"
        fill="none" :stroke="color" stroke-width="1.3" stroke-linecap="round" stroke-linejoin="round"
      />
    </template>

    <template v-else-if="type === '工作站'">
      <path d="M0 -9.6 L8.3 -4.8 V4.8 L0 9.6 L-8.3 4.8 V-4.8 Z" fill="#fff" :stroke="color" stroke-width="1.5" stroke-linejoin="round" />
      <circle cy="-2.6" r="2" :fill="color" />
      <path d="M-3.5 4.6a3.5 3.5 0 0 1 7 0" fill="none" :stroke="color" stroke-width="1.5" stroke-linecap="round" />
    </template>

    <template v-else-if="type === '电梯口'">
      <rect x="-9" y="-9" width="18" height="18" rx="4" fill="#fff" :stroke="color" stroke-width="1.5" />
      <path d="M-3.2 4.2V-4.2 M-5 -2.2 L-3.2 -4.4 L-1.4 -2.2" fill="none" :stroke="color" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round" />
      <path d="M3.2 -4.2V4.2 M1.4 2.2 L3.2 4.4 L5 2.2" fill="none" :stroke="color" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round" />
    </template>

    <template v-else-if="type === '禁行点'">
      <path
        d="M-3.6 -9 H3.6 L9 -3.6 V3.6 L3.6 9 H-3.6 L-9 3.6 V-3.6 Z"
        fill="#fff" :stroke="color" stroke-width="1.5" stroke-linejoin="round"
      />
      <path d="M-3.3 -3.3 L3.3 3.3 M3.3 -3.3 L-3.3 3.3" :stroke="color" stroke-width="1.9" stroke-linecap="round" />
    </template>

    <template v-else>
      <circle r="7.4" fill="#fff" :stroke="color" stroke-width="1.6" />
      <circle r="3.2" :fill="color" />
    </template>

    <!-- 状态角标：占用 / 锁定 -->
    <circle v-if="state === '占用'" cx="7.4" cy="-7.4" r="3.3" fill="#FF7D00" stroke="#fff" stroke-width="1.2" />
    <circle v-else-if="state === '锁定'" cx="7.4" cy="-7.4" r="3.3" fill="#F53F3F" stroke="#fff" stroke-width="1.2" />

    <!-- 禁用：斜杠 -->
    <line v-if="disabled" x1="-7.2" y1="7.2" x2="7.2" y2="-7.2" stroke="#86909C" stroke-width="2" stroke-linecap="round" />
  </g>
</template>

<style scoped>
.ptg { cursor: pointer; }
.ptg :deep(*) { pointer-events: none; }
.ptg :deep(.hit) { pointer-events: all; }
</style>
