<script setup lang="ts">
import { useRoute } from 'vue-router'
const route = useRoute()
</script>

<template>
  <div class="card dev">
    <h2>{{ route.meta.title }}</h2>
    <p>该页面尚未开发。当前迭代范围：<b>仓库管理</b>（含前后端联调）。</p>
    <p class="hint">其余页面按「交付包」顺序推进：库区 → 库位管理 → 作业点绑定 → 机器人 / 充电桩。</p>
  </div>
</template>

<style scoped>
.dev {
  padding: 32px;
  max-width: 720px;
}
h2 { margin: 0 0 12px; font-size: 16px; }
p { color: #4E5969; line-height: 1.9; margin: 4px 0; }
.hint { color: #86909C; font-size: 12px; }
</style>
