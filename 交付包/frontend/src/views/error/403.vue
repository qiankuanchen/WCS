<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { clearSession } from '@/api/http'
import { disconnectRealtime } from '@/api/realtime'
import { firstAllowedPath, resetPerms } from '@/perm'
import brandMark from '@/assets/brand-mark.png'

const router = useRouter()
const home = computed(() => firstAllowedPath())

function goHome() {
  if (home.value === '/403') {
    ElMessage.warning('当前账号没有任何页面权限，请联系管理员分配')
    return
  }
  router.replace(home.value)
}

function logout() {
  clearSession()
  resetPerms()
  disconnectRealtime()
  router.replace('/login')
}
</script>

<template>
  <div class="deny">
    <div class="card">
      <img class="logo" :src="brandMark" alt="WCS" />
      <h1>没有访问权限</h1>
      <p>当前账号未被授予该页面的菜单权限。如需使用，请联系管理员在「系统维护 → 权限维护」中勾选。</p>
      <div class="actions">
        <el-button type="primary" @click="goHome">返回可用页面</el-button>
        <el-button @click="logout">退出登录</el-button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.deny {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #f4f6fa;
}
.card {
  width: 420px;
  padding: 36px 32px;
  background: #fff;
  border-radius: 12px;
  box-shadow: 0 12px 32px rgba(20, 40, 80, 0.12);
  text-align: center;
}
.logo {
  width: 44px;
  height: 44px;
  object-fit: contain;
  margin-bottom: 12px;
}
h1 {
  margin: 0 0 10px;
  font-size: 20px;
  color: #1f2d3d;
}
p {
  margin: 0 0 22px;
  font-size: 13px;
  line-height: 1.8;
  color: #6b7a90;
}
.actions {
  display: flex;
  justify-content: center;
  gap: 10px;
}
</style>
