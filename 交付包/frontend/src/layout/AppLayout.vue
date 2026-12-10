<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { clearSession, currentOperator, getSession } from '@/api/http'
import { connectRealtime, disconnectRealtime } from '@/api/realtime'
import { userApi } from '@/api/admin'
import { canOpen, resetPerms } from '@/perm'
import type { UserVO } from '@/types/domain'
import brandMark from '@/assets/brand-mark.png'

const route = useRoute()
const router = useRouter()
const operator = currentOperator()
const session = getSession()

/* ---------------- 顶栏个人中心 ---------------- */
const profile = ref<UserVO | null>(null)
const profileVisible = ref(false)
const pwdVisible = ref(false)
const pwdBusy = ref(false)
const pwd = reactive({ oldPassword: '', newPassword: '', repeat: '' })

const avatarText = computed(() => (profile.value?.name || session?.name || operator || '?').slice(0, 1))
/** 顶栏副标题只显示部门；数据范围看可见仓库 */
const deptText = computed(() => profile.value?.dept || session?.dept || '未分配部门')

/** 优先用登录时带回的信息，缺失字段再回查用户列表补齐 */
async function loadProfile() {
  if (session) {
    profile.value = {
      account: session.account,
      name: session.name,
      roleCode: session.roleCode,
      roleName: session.roleName,
      dept: session.dept,
      visibleWarehouses: session.visibleWarehouses,
      phone: session.phone,
      lastLogin: session.lastLogin,
      status: '启用'
    } as UserVO
    return
  }
  try {
    const list = await userApi.list()
    profile.value = list.find((u) => u.account === operator) || null
  } catch {
    profile.value = null
  }
}

function openPassword() {
  if (!profile.value) {
    ElMessage.warning('未找到当前登录人的账号，无法修改密码')
    return
  }
  pwd.oldPassword = ''
  pwd.newPassword = ''
  pwd.repeat = ''
  pwdVisible.value = true
}

async function submitPassword() {
  if (!profile.value) return
  if (!pwd.oldPassword || !pwd.newPassword) {
    ElMessage.warning('请填写当前密码与新密码')
    return
  }
  if (pwd.newPassword.length < 8) {
    ElMessage.warning('新密码至少 8 位')
    return
  }
  if (pwd.newPassword !== pwd.repeat) {
    ElMessage.warning('两次输入的新密码不一致')
    return
  }
  pwdBusy.value = true
  try {
    await userApi.changePassword(profile.value.account, pwd.oldPassword, pwd.newPassword)
    ElMessage.success('密码已修改，下次登录使用新密码')
    pwdVisible.value = false
  } catch {
    /* 提示已弹出 */
  } finally {
    pwdBusy.value = false
  }
}

async function logout() {
  try {
    await ElMessageBox.confirm('退出后需要重新登录才能操作，确认退出？', '退出登录', {
      type: 'warning',
      confirmButtonText: '退出',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  clearSession()
  resetPerms()
  disconnectRealtime()
  ElMessage.success('已退出登录')
  router.replace('/login')
}

function onUserCommand(cmd: string) {
  if (cmd === 'profile') profileVisible.value = true
  else if (cmd === 'password') openPassword()
  else if (cmd === 'logout') logout()
}

onMounted(() => {
  void loadProfile()
  // 进入系统即建立实时连接，页面订阅后即可收到增量推送
  connectRealtime()
})

interface NavLeaf {
  title: string
  path: string
}
interface NavGroup {
  title: string
  children: (NavLeaf | NavGroup)[]
}

/**
 * 菜单树与原型导航一致：一级点击展开，二级可再分组（设备管理 → 机器人 / 充电桩），三级为页面。
 * 只挂已实现的页面，避免死链。
 */
const allMenus: NavGroup[] = [
  {
    title: '仪表盘',
    children: [{ title: '运营仪表盘', path: '/dashboard' }]
  },
  {
    title: '仓库管理',
    children: [
      { title: '仓库管理', path: '/master/warehouse' },
      { title: '库区管理', path: '/master/zone' }
    ]
  },
  {
    title: '库位与货架',
    children: [
      { title: '库位管理', path: '/master/location' },
      { title: '作业点绑定', path: '/master/location-bind' },
      { title: '货架类型', path: '/master/shelf-model' },
      { title: '货架管理', path: '/master/shelf' },
      { title: '库存管理', path: '/master/stock' }
    ]
  },
  {
    title: '载具管理',
    children: [
      { title: '载具类型', path: '/master/carrier-type' },
      { title: '载具维护', path: '/master/carrier' }
    ]
  },
  {
    title: '任务管理',
    children: [
      { title: '任务池', path: '/task/pool' },
      { title: '手动建单', path: '/task/create' },
      { title: '机器人任务', path: '/task/robot' }
    ]
  },
  {
    title: '策略配置库',
    children: [
      { title: '基础策略配置', path: '/policy/dispatch' },
      { title: '智能充电配置', path: '/policy/charge' }
    ]
  },
  {
    title: '设备管理',
    children: [
      {
        title: '机器人',
        children: [
          { title: '机器人管理', path: '/device/robot' },
          { title: '机器人型号', path: '/device/robot-model' },
          { title: '自身库配置', path: '/device/self-slot' },
          { title: '机器人目标对象配置', path: '/device/robot-target' }
        ]
      },
      {
        title: '充电桩',
        children: [
          { title: '充电桩管理', path: '/device/pile' },
          { title: '充电桩类型', path: '/device/pile-type' }
        ]
      }
    ]
  },
  {
    title: '地图管理',
    children: [
      { title: '地图版本管理', path: '/map/version' },
      { title: '中控地图', path: '/map/console' }
    ]
  },
  {
    title: '日志管理',
    children: [
      { title: '绑定日志', path: '/master/bind-log' },
      { title: '作业日志查询', path: '/log/job-log' },
      { title: '机器人状态上报日志', path: '/log/robot-status' },
      { title: '接口交互记录', path: '/log/api-log' },
      { title: '库存快照记录', path: '/log/stock-snapshot' }
    ]
  },
  {
    title: '系统维护',
    children: [
      { title: '用户维护', path: '/system/user' },
      { title: '角色维护', path: '/system/role' },
      { title: '权限维护', path: '/system/permission' }
    ]
  }
]

const isGroup = (n: NavLeaf | NavGroup): n is NavGroup => 'children' in n
const subsOf = (g: NavGroup) => g.children.filter((c): c is NavGroup => isGroup(c))
const leavesOf = (g: NavGroup) => g.children.filter((c): c is NavLeaf => !isGroup(c))

/** 按菜单权限过滤：无 MENU:Pxx 的叶子隐藏，整组都无权限时连分组一起隐藏 */
const visibleMenus = computed<NavGroup[]>(() => {
  const filter = (g: NavGroup): NavGroup | null => {
    const children = g.children
      .map((c) => (isGroup(c) ? filter(c) : canOpen(c.path) ? c : null))
      .filter((c): c is NavLeaf | NavGroup => !!c)
    return children.length ? { ...g, children } : null
  }
  return allMenus.map(filter).filter((g): g is NavGroup => !!g)
})

/* 展开状态：默认只展开当前页所在分支，其余收起（不再全铺） */
const openKeys = reactive(new Set<string>())
const subKey = (g: NavGroup, s: NavGroup) => `${g.title}/${s.title}`
const toggle = (key: string) => {
  if (openKeys.has(key)) openKeys.delete(key)
  else openKeys.add(key)
}

const containsPath = (g: NavGroup, path: string): boolean =>
  g.children.some((c) => (isGroup(c) ? leavesOf(c).some((l) => l.path === path) : c.path === path))

function syncOpen(path: string) {
  for (const g of visibleMenus.value) {
    if (!containsPath(g, path)) continue
    openKeys.add(g.title)
    for (const c of g.children) {
      if (isGroup(c) && leavesOf(c).some((l) => l.path === path)) openKeys.add(subKey(g, c))
    }
  }
}
watch(() => route.path, syncOpen, { immediate: true })

const isActive = (path: string) => route.path === path

/**
 * 独立监看模式（从中控地图单独标签页打开时带 ?standalone=1）：
 * 只保留页面内容，隐藏左侧菜单与顶部工具条，让地图占满整屏。
 */
const standalone = computed(() => route.query.standalone === '1')

/* ---------------- 侧栏收起 / 展开 ---------------- */
const COLLAPSE_KEY = 'wcs-sidebar-collapsed'
const collapsed = ref(localStorage.getItem(COLLAPSE_KEY) === '1')

function toggleSidebar() {
  collapsed.value = !collapsed.value
  localStorage.setItem(COLLAPSE_KEY, collapsed.value ? '1' : '0')
}

/** 收起态只显示一级图标；鼠标悬停用 tooltip 补标题，仍可点开二级抽屉 */
function onParentClick(g: NavGroup) {
  if (!collapsed.value) {
    toggle(g.title)
    return
  }
  // 收起态：点击直接跳该分组第一页，避免"看不见点不动"
  const first = firstPath(g)
  if (first) router.push(first)
}

function firstPath(g: NavGroup): string {
  for (const c of g.children) {
    if (isGroup(c)) {
      const p = firstPath(c)
      if (p) return p
    } else {
      return c.path
    }
  }
  return ''
}

/** Logo / 系统名：中控地图单独开浏览器标签页（大屏监看常驻，standalone=1 隐藏侧栏菜单） */
function openConsole() {
  window.open(`${window.location.origin}/map/console?standalone=1`, '_blank', 'noopener')
}
</script>

<template>
  <div class="app" :class="{ collapsed, standalone }">
    <aside v-if="!standalone" class="sidebar">
      <a class="logo" href="#" title="打开中控地图（新标签页）" @click.prevent="openConsole">
        <img class="mk" :src="brandMark" alt="北京擎仓机器人科技有限公司" />
        <span class="name">WCS 调度系统</span>
      </a>

      <nav class="nav">
        <template v-for="g in visibleMenus" :key="g.title">
          <el-tooltip
            :content="g.title"
            placement="right"
            :disabled="!collapsed"
            :show-after="200"
          >
            <div
              class="nav-parent"
              :class="{ open: openKeys.has(g.title), active: containsPath(g, route.path) }"
              @click="onParentClick(g)"
            >
              <i class="ic" />
              <span class="name">{{ g.title }}</span>
              <i class="caret">▾</i>
            </div>
          </el-tooltip>

          <div v-show="!collapsed && openKeys.has(g.title)" class="nav-sub">
            <template v-for="s in subsOf(g)" :key="s.title">
              <div class="nav-parent lv2" :class="{ open: openKeys.has(subKey(g, s)) }" @click="toggle(subKey(g, s))">
                <span class="name">{{ s.title }}</span>
                <i class="caret">▾</i>
              </div>
              <div v-show="openKeys.has(subKey(g, s))" class="nav-sub lv3">
                <router-link
                  v-for="l in leavesOf(s)"
                  :key="l.path"
                  :to="l.path"
                  class="nav-leaf lv3"
                  :class="{ on: isActive(l.path) }"
                >
                  {{ l.title }}
                </router-link>
              </div>
            </template>

            <router-link
              v-for="l in leavesOf(g)"
              :key="l.path"
              :to="l.path"
              class="nav-leaf"
              :class="{ on: isActive(l.path) }"
            >
              {{ l.title }}
            </router-link>
          </div>
        </template>
      </nav>

      <div class="side-foot">
        <span class="ver">V1.0</span>
        <span class="env">生产环境</span>
      </div>
    </aside>

    <div class="main">
      <header v-if="!standalone" class="topbar">
        <div class="tb-left">
          <button
            class="collapse-btn"
            :title="collapsed ? '展开菜单' : '收起菜单'"
            @click="toggleSidebar"
          >
            <i class="bars" />
          </button>
        </div>
        <el-dropdown trigger="click" placement="bottom-end" @command="onUserCommand">
          <div class="who">
            <span class="avatar">{{ avatarText }}</span>
            <span class="uinfo">
              <span class="uname">{{ profile?.name || operator }}</span>
              <span class="uorg">{{ deptText }}</span>
            </span>
            <i class="ucaret">▾</i>
          </div>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="profile">账号信息</el-dropdown-item>
              <el-dropdown-item command="password">修改密码</el-dropdown-item>
              <el-dropdown-item command="logout" divided>退出登录</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </header>

      <main class="content">
        <router-view />
      </main>

      <footer v-if="!standalone" class="foot">
        <span>Copyright © 2026 北京擎仓机器人科技有限公司 版权所有</span>
        <em>All Rights Reserved.</em>
      </footer>
    </div>

    <!-- 账号信息：原型为只读展示，数据范围由可见仓库决定 -->
    <el-dialog v-model="profileVisible" title="账号信息" width="460px">
      <el-descriptions :column="1" border size="small">
        <el-descriptions-item label="登录账号">{{ profile?.account || '—' }}</el-descriptions-item>
        <el-descriptions-item label="姓名">{{ profile?.name || operator }}</el-descriptions-item>
        <el-descriptions-item label="角色">{{ profile?.roleName || profile?.roleCode || '—' }}</el-descriptions-item>
        <el-descriptions-item label="所属部门">{{ profile?.dept || '—' }}</el-descriptions-item>
        <el-descriptions-item label="可见仓库">{{ profile?.visibleWarehouses || '—' }}</el-descriptions-item>
        <el-descriptions-item label="联系电话">{{ profile?.phone || '—' }}</el-descriptions-item>
        <el-descriptions-item label="上次登录">{{ profile?.lastLogin || '—' }}</el-descriptions-item>
      </el-descriptions>
      <div class="pwd-tip">数据范围由「可见仓库」决定，需要调整请联系系统管理员。</div>
    </el-dialog>

    <!-- 修改密码 -->
    <el-dialog v-model="pwdVisible" title="修改密码" width="420px">
      <el-form label-width="90px">
        <el-form-item label="当前密码">
          <el-input v-model="pwd.oldPassword" type="password" show-password autocomplete="off" />
        </el-form-item>
        <el-form-item label="新密码">
          <el-input v-model="pwd.newPassword" type="password" show-password autocomplete="off" placeholder="至少 8 位" />
        </el-form-item>
        <el-form-item label="确认新密码">
          <el-input v-model="pwd.repeat" type="password" show-password autocomplete="off" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="pwdVisible = false">取消</el-button>
        <el-button type="primary" :loading="pwdBusy" @click="submitPassword">确认修改</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.app {
  display: flex;
  height: 100%;

  &.collapsed {
    --wcs-sidebar-w: 64px;

    .logo {
      padding: 0;
      justify-content: center;

      .name,
      .ext {
        display: none;
      }

      /* 收起态等比缩小，避免 34px 的标识顶到侧栏边缘 */
      .mk {
        width: 28px;
        height: 18px;
      }
    }

    .nav-parent {
      padding: 0;
      justify-content: center;
      gap: 0;

      .name,
      .caret {
        display: none;
      }
    }

    .side-foot {
      padding: 10px 0;
      text-align: center;

      .env {
        display: none;
      }
    }

    .content {
      padding: 16px 20px 0;
    }
  }
}

.sidebar {
  width: var(--wcs-sidebar-w);
  flex: none;
  background: var(--wcs-sidebar);
  color: #c5d0e0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  transition: width 0.18s ease;
}

.logo {
  flex: none;
  height: var(--wcs-header-h);
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 0 16px;
  color: #fff;
  border-bottom: 1px solid rgba(255, 255, 255, 0.07);
  text-decoration: none;
  cursor: pointer;
  transition: background 0.15s ease;

  &:hover {
    background: rgba(255, 255, 255, 0.06);

    .ext {
      opacity: 1;
    }
  }

  /* 擎仓标识：按原型 34×22 等比显示，深色侧栏直接叠加投影不加底色 */
  .mk {
    display: block;
    width: 34px;
    height: 22px;
    flex: none;
    object-fit: contain;
    filter: drop-shadow(0 1px 1px rgba(0, 0, 0, 0.28));
  }

  .name {
    font-size: 13.5px;
    font-weight: 600;
    letter-spacing: 0.2px;
    white-space: nowrap;
  }

  .ext {
    margin-left: auto;
    font-size: 11px;
    font-style: normal;
    color: #8fa2ba;
    opacity: 0.55;
    transition: opacity 0.15s;
  }
}

.collapse-btn {
  flex: none;
  width: 28px;
  height: 28px;
  display: grid;
  place-items: center;
  border: 1px solid var(--wcs-border);
  border-radius: 5px;
  background: #fff;
  cursor: pointer;
  margin-right: 12px;
  transition: background 0.14s, border-color 0.14s;

  &:hover {
    background: #f2f5ff;
    border-color: #c3d3ff;
  }

  /* 三横线图标，用渐变画出 */
  .bars {
    display: block;
    width: 14px;
    height: 10px;
    background: linear-gradient(
      to bottom,
      #4e5969 0,
      #4e5969 1.5px,
      transparent 1.5px,
      transparent 4.25px,
      #4e5969 4.25px,
      #4e5969 5.75px,
      transparent 5.75px,
      transparent 8.5px,
      #4e5969 8.5px,
      #4e5969 10px
    );
  }
}

.tb-left {
  display: flex;
  align-items: center;
  min-width: 0;
}

.nav {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 6px 0 14px;
  scrollbar-width: thin;
  scrollbar-color: #2a3b52 transparent;

  &::-webkit-scrollbar { width: 6px; }
  &::-webkit-scrollbar-thumb { background: #2a3b52; border-radius: 3px; }
}

/* 一级菜单 */
.nav-parent {
  display: flex;
  align-items: center;
  gap: 10px;
  height: 38px;
  margin: 3px 8px;
  padding: 0 12px;
  border-radius: 5px;
  color: #c5d0e0;
  font-size: 13.5px;
  font-weight: 500;
  letter-spacing: 0.2px;
  cursor: pointer;
  user-select: none;
  white-space: nowrap;
  transition: background 0.14s, color 0.14s;

  &:hover { background: rgba(255, 255, 255, 0.07); color: #e8eef8; }

  /* 当前页所在分组：保持高亮，收起态也看得到自己在哪 */
  &.active {
    color: #fff;

    .ic { background: var(--wcs-primary); }
    .ic::after {
      content: '';
      position: absolute;
      left: 4.5px;
      top: 4.5px;
      width: 6px;
      height: 6px;
      border-radius: 1px;
      background: #fff;
    }
  }

  &.open { color: #eef3fa; }

  .ic {
    width: 15px;
    height: 15px;
    border-radius: 4px;
    background: #2e3f57;
    flex: none;
    position: relative;
    transition: background 0.14s;
  }

  &.open .ic {
    background: var(--wcs-primary);

    &::after {
      content: '';
      position: absolute;
      left: 4.5px;
      top: 4.5px;
      width: 6px;
      height: 6px;
      border-radius: 1px;
      background: #fff;
    }
  }

  .caret {
    margin-left: auto;
    font-size: 10px;
    color: #7e90a8;
    font-style: normal;
    transition: transform 0.18s;
  }

  &.open .caret { transform: rotate(180deg); color: #afc0d6; }
}

/* 收起态：一级菜单只留图标，居中显示 */
.app.collapsed .nav-parent {
  margin: 3px 8px;
  height: 40px;
}

/* 子菜单：左侧层级引导线 */
.nav-sub {
  position: relative;

  &::before {
    content: '';
    position: absolute;
    left: 23px;
    top: 3px;
    bottom: 5px;
    width: 1px;
    background: rgba(255, 255, 255, 0.12);
  }
}

.nav-leaf {
  display: flex;
  align-items: center;
  height: 32px;
  margin: 2px 8px;
  padding: 0 10px 0 40px;
  border-radius: 5px;
  color: #9fb0c7;
  font-size: 13px;
  text-decoration: none;
  white-space: nowrap;
  transition: background 0.12s, color 0.12s;

  &:hover { background: rgba(255, 255, 255, 0.07); color: #fff; }
  &.on {
    background: var(--wcs-primary);
    color: #fff;
    font-weight: 500;
    box-shadow: 0 2px 10px rgba(30, 94, 255, 0.35);
  }
}

/* 二级分组 */
.nav-parent.lv2 {
  height: 32px;
  margin: 2px 8px;
  padding: 0 10px 0 36px;
  font-size: 12.5px;
  font-weight: 400;
  color: #a3b4cb;
  gap: 0;

  .caret { font-size: 9px; color: #7286a0; }
  &.open { color: #e6edf7; }
  &.open .caret { color: #bcc9db; }
}

.nav-sub.lv3::before { left: 37px; }
.nav-leaf.lv3 { padding-left: 58px; font-size: 12.5px; }

.side-foot {
  flex: none;
  margin-top: auto;
  padding: 11px 16px 14px;
  font-size: 11px;
  color: #6b7a90;
  border-top: 1px solid rgba(255, 255, 255, 0.07);
  white-space: nowrap;
  overflow: hidden;

  .ver {
    margin-right: 6px;
  }

  .env {
    color: #55637a;
  }
}

.main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  background: var(--wcs-bg);
}

.topbar {
  flex: none;
  height: var(--wcs-header-h);
  background: #fff;
  border-bottom: 1px solid var(--wcs-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 24px;
}

.who {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 38px;
  padding: 0 8px 0 4px;
  border-radius: 19px;
  cursor: pointer;
  transition: background 0.14s;

  &:hover { background: #f2f3f5; }

  .avatar {
    width: 28px;
    height: 28px;
    flex: none;
    border-radius: 50%;
    background: var(--wcs-primary);
    color: #fff;
    font-size: 11.5px;
    font-weight: 600;
    display: grid;
    place-items: center;
  }

  .uinfo {
    display: flex;
    flex-direction: column;
    line-height: 1.25;
    text-align: left;
  }

  .uname { font-size: 12.5px; color: var(--wcs-text); font-weight: 500; }
  .uorg { font-size: 11px; color: var(--wcs-sub); white-space: nowrap; }
  .ucaret { font-size: 10px; color: var(--wcs-sub); font-style: normal; }
}

.pwd-tip {
  margin-top: 10px;
  font-size: 12px;
  color: var(--wcs-sub);
  line-height: 1.7;
}

.content {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 16px 24px 0;
}

/* 独立监看：无侧栏无顶栏，内容区占满并去掉留白 */
.app.standalone {
  .content {
    padding: 0;
  }
}

.foot {
  flex: none;
  padding: 12px 24px 16px;
  text-align: center;
  font-size: 11px;
  line-height: 1.75;
  color: #a9b0bc;
  user-select: none;

  /* 与原型一致：英文版权单独一行、字号更小，且不带系统版本号 */
  em {
    display: block;
    font-style: normal;
    font-size: 10.5px;
    color: #c6cad1;
    letter-spacing: 0.2px;
  }
}
</style>
