<script setup lang="ts">
import { computed } from 'vue'

/**
 * 机器人图标（原型 P14「机器人 · 底色与图形区分运行态」同款）。
 * 车体 14.8×19.4，机头朝 -Y；父级用 translate 定位，heading 控制转向。
 */
const props = withDefaults(
  defineProps<{
    state?: string
    online?: boolean
    heading?: number
    size?: number
  }>(),
  { state: '空闲', online: true, heading: 0, size: 19 }
)

type Tone = 'run' | 'dispatch' | 'charge' | 'idle' | 'offline' | 'fault'

const tone = computed<Tone>(() => {
  if (props.online === false) return 'offline'
  const s = props.state || ''
  if (s.includes('故障') || s.includes('异常')) return 'fault'
  if (s.includes('充电')) return 'charge'
  if (s.includes('执行') || s.includes('作业')) return 'run'
  if (s.includes('调度') || s.includes('搬运')) return 'dispatch'
  return 'idle'
})

const BODY: Record<Tone, string> = {
  run: '#1E5EFF',
  dispatch: '#7C4DFF',
  charge: '#FF7D00',
  idle: '#00B42A',
  offline: '#86909C',
  fault: '#F53F3F'
}

const bodyColor = computed(() => BODY[tone.value])
const scale = computed(() => props.size / 19)
const rotate = computed(() => props.heading || 0)
</script>

<template>
  <g class="rbt" :transform="`scale(${scale})`">
    <circle class="hit" r="16" fill="transparent" />

    <g class="rbg" :transform="`rotate(${rotate})`">
      <!-- 四轮 -->
      <rect x="-11.9" y="-7" width="4" height="5.6" rx="1.5" fill="#4E5969" />
      <rect x="7.9" y="-7" width="4" height="5.6" rx="1.5" fill="#4E5969" />
      <rect x="-11.9" y="1.4" width="4" height="5.6" rx="1.5" fill="#4E5969" />
      <rect x="7.9" y="1.4" width="4" height="5.6" rx="1.5" fill="#4E5969" />
      <!-- 车体 -->
      <rect class="rbody" x="-7.4" y="-9.7" width="14.8" height="19.4" rx="4.2" :fill="bodyColor" stroke="#fff" stroke-width="1.5" />
      <!-- 机头 -->
      <path class="rnose" d="M0 -9.2 L3 -6.2 H-3 Z" fill="#fff" fill-opacity=".92" />
    </g>

    <!-- 载荷 / 状态符号 -->
    <g class="rg" transform="translate(0 1.6) scale(.94)" fill="none" stroke="#fff" stroke-width="1.5">
      <template v-if="tone === 'run'">
        <rect x="-4.2" y="-4.2" width="8.4" height="8.4" rx="1.4" />
        <path d="M-4.2 -0.6h8.4" stroke-width="1.3" />
      </template>

      <template v-else-if="tone === 'dispatch'">
        <path d="M-4.4 0H3 M0.6 -3.2 L3.8 0 L0.6 3.2" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" />
      </template>

      <template v-else-if="tone === 'charge'">
        <path d="M1.2 -5 L-2.8 0.6 H-0.2 L-1.2 5 L2.8 -0.7 H0.2 Z" fill="#fff" stroke="none" />
      </template>

      <template v-else-if="tone === 'idle'">
        <circle r="2.8" stroke-width="1.9" />
      </template>

      <template v-else-if="tone === 'offline'">
        <path d="M-3.4 -3.4 L3.4 3.4" stroke-width="1.9" stroke-linecap="round" />
      </template>

      <template v-else>
        <path d="M-3.2 -3.2 L3.2 3.2 M3.2 -3.2 L-3.2 3.2" stroke-width="1.9" stroke-linecap="round" />
      </template>
    </g>
  </g>
</template>

<style scoped>
.rbt { cursor: pointer; }
.rbt :deep(*) { pointer-events: none; }
.rbt :deep(.hit) { pointer-events: all; }
</style>
