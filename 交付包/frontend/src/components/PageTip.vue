<script setup lang="ts">
/**
 * 页面说明气泡：替代原先占一整块的说明文字，收进标题右侧的问号里。
 * 用法：<h1>仓库管理<PageTip>…说明…</PageTip></h1>
 */
defineProps<{ width?: number }>()
</script>

<template>
  <span class="page-tip">
    <el-popover placement="bottom-start" :width="width || 460" trigger="hover" :show-after="120">
      <template #reference>
        <button class="pt-btn" type="button" aria-label="查看页面说明">?</button>
      </template>
      <div class="pt-body"><slot /></div>
    </el-popover>
  </span>
</template>

<style scoped>
.page-tip {
  display: inline-flex;
  align-items: center;
  margin-left: 8px;
  vertical-align: middle;
}
.pt-btn {
  width: 17px;
  height: 17px;
  padding: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: 1px solid #c9cdd4;
  border-radius: 50%;
  background: #fff;
  font-size: 11px;
  line-height: 1;
  color: #86909c;
  cursor: help;
  transition: all 0.15s;
}
.pt-btn:hover {
  border-color: #1e5eff;
  color: #1e5eff;
}
.pt-body {
  font-size: 12px;
  line-height: 1.85;
  color: #4e5969;
}
.pt-body :deep(b) {
  color: #1d2129;
  font-weight: 600;
}
.pt-body :deep(code) {
  padding: 1px 4px;
  border-radius: 3px;
  background: rgba(0, 0, 0, 0.06);
  font-family: ui-monospace, Menlo, monospace;
  font-size: 11px;
}
</style>
