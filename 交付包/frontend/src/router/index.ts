import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import AppLayout from '@/layout/AppLayout.vue'
import { getSession, getToken } from '@/api/http'
import { PAGE_CODES, firstAllowedPath, hasMenu, loadPerms } from '@/perm'

/**
 * 路由骨架：菜单分组与原型一致（仓库 / 库位 / 设备 / 地图 / 系统）。
 * 每一页都对应后端一组 REST 接口，权限码见「系统维护 → 权限点」。
 */
const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/login/index.vue'),
    meta: { title: '登录', public: true }
  },
  {
    path: '/',
    component: AppLayout,
    redirect: '/dashboard',
    children: [
      /* ---------- 运营监控 ---------- */
      {
        path: 'dashboard',
        name: 'Dashboard',
        component: () => import('@/views/dashboard/index.vue'),
        meta: { title: '运营仪表盘', group: '仪表盘' }
      },
      /* ---------- 仓库管理 ---------- */
      {
        path: 'master/warehouse',
        name: 'Warehouse',
        component: () => import('@/views/master/warehouse/index.vue'),
        meta: { title: '仓库管理', group: '仓库管理' }
      },
      {
        path: 'master/zone',
        name: 'Zone',
        component: () => import('@/views/master/zone/index.vue'),
        meta: { title: '库区管理', group: '仓库管理' }
      },
      /* ---------- 库位管理 ---------- */
      {
        path: 'master/location',
        name: 'Location',
        component: () => import('@/views/master/location/index.vue'),
        meta: { title: '库位管理', group: '库位与货架' }
      },
      {
        path: 'master/location-bind',
        name: 'LocationBind',
        component: () => import('@/views/master/location-bind/index.vue'),
        meta: { title: '作业点绑定', group: '库位与货架' }
      },
      {
        path: 'master/shelf-model',
        name: 'ShelfModel',
        component: () => import('@/views/master/shelf-model/index.vue'),
        meta: { title: '货架类型', group: '库位与货架' }
      },
      {
        path: 'master/shelf',
        name: 'Shelf',
        component: () => import('@/views/master/shelf/index.vue'),
        meta: { title: '货架管理', group: '库位与货架' }
      },
      {
        path: 'master/stock',
        name: 'Stock',
        component: () => import('@/views/master/stock/index.vue'),
        meta: { title: '库存管理', group: '库位与货架' }
      },
      /* ---------- 载具管理 ---------- */
      {
        path: 'master/carrier-type',
        name: 'CarrierType',
        component: () => import('@/views/master/carrier-type/index.vue'),
        meta: { title: '载具类型', group: '载具管理' }
      },
      {
        path: 'master/carrier',
        name: 'Carrier',
        component: () => import('@/views/master/carrier/index.vue'),
        meta: { title: '载具维护', group: '载具管理' }
      },
      /* ---------- 任务管理 ---------- */
      {
        path: 'task/pool',
        name: 'TaskPool',
        component: () => import('@/views/task/pool/index.vue'),
        meta: { title: '任务池', group: '任务管理' }
      },
      {
        path: 'task/create',
        name: 'TaskCreate',
        component: () => import('@/views/task/create/index.vue'),
        meta: { title: '手动建单', group: '任务管理' }
      },
      {
        path: 'task/robot',
        name: 'RobotTask',
        component: () => import('@/views/task/robot/index.vue'),
        meta: { title: '机器人任务', group: '任务管理' }
      },
      /* ---------- 策略配置库 ---------- */
      {
        path: 'policy/dispatch',
        name: 'DispatchPolicy',
        component: () => import('@/views/policy/dispatch/index.vue'),
        meta: { title: '基础策略配置', group: '策略配置库' }
      },
      {
        path: 'policy/charge',
        name: 'ChargeRule',
        component: () => import('@/views/policy/charge/index.vue'),
        meta: { title: '智能充电配置', group: '策略配置库' }
      },
      /* ---------- 日志管理 ---------- */
      {
        path: 'master/bind-log',
        name: 'BindLog',
        component: () => import('@/views/master/bind-log/index.vue'),
        meta: { title: '绑定日志', group: '日志管理' }
      },
      {
        path: 'log/job-log',
        name: 'JobLog',
        component: () => import('@/views/log/job-log/index.vue'),
        meta: { title: '作业日志查询', group: '日志管理' }
      },
      {
        path: 'log/robot-status',
        name: 'RobotStatusLog',
        component: () => import('@/views/log/robot-status/index.vue'),
        meta: { title: '机器人状态上报日志', group: '日志管理' }
      },
      {
        path: 'log/api-log',
        name: 'ApiLog',
        component: () => import('@/views/log/api-log/index.vue'),
        meta: { title: '接口交互记录', group: '日志管理' }
      },
      {
        path: 'log/stock-snapshot',
        name: 'StockSnapshot',
        component: () => import('@/views/log/stock-snapshot/index.vue'),
        meta: { title: '库存快照记录', group: '日志管理' }
      },
      /* ---------- 设备管理 ---------- */
      {
        path: 'device/robot',
        name: 'Robot',
        component: () => import('@/views/device/robot/index.vue'),
        meta: { title: '机器人管理', group: '设备管理' }
      },
      {
        path: 'device/robot-model',
        name: 'RobotModel',
        component: () => import('@/views/device/robot-model/index.vue'),
        meta: { title: '机器人型号', group: '设备管理' }
      },
      {
        path: 'device/self-slot',
        name: 'SelfSlot',
        component: () => import('@/views/device/self-slot/index.vue'),
        meta: { title: '自身库配置', group: '设备管理' }
      },
      {
        path: 'device/robot-target',
        name: 'RobotTarget',
        component: () => import('@/views/device/robot-target/index.vue'),
        meta: { title: '机器人目标对象配置', group: '设备管理' }
      },
      {
        path: 'device/pile-type',
        name: 'PileType',
        component: () => import('@/views/device/pile-type/index.vue'),
        meta: { title: '充电桩类型', group: '设备管理' }
      },
      {
        path: 'device/pile',
        name: 'Pile',
        component: () => import('@/views/device/pile/index.vue'),
        meta: { title: '充电桩管理', group: '设备管理' }
      },
      /* ---------- 地图管理 ---------- */
      {
        path: 'map/console',
        name: 'MapConsole',
        component: () => import('@/views/map/console/index.vue'),
        meta: { title: '中控地图', group: '地图管理' }
      },
      {
        path: 'map/version',
        name: 'MapVersion',
        component: () => import('@/views/map/version/index.vue'),
        meta: { title: '地图版本', group: '地图管理' }
      },
      /* ---------- 系统维护 ---------- */
      {
        path: 'system/user',
        name: 'User',
        component: () => import('@/views/system/user/index.vue'),
        meta: { title: '用户维护', group: '系统维护' }
      },
      {
        path: 'system/role',
        name: 'Role',
        component: () => import('@/views/system/role/index.vue'),
        meta: { title: '角色维护', group: '系统维护' }
      },
      {
        path: 'system/permission',
        name: 'Permission',
        component: () => import('@/views/system/permission/index.vue'),
        meta: { title: '权限维护', group: '系统维护' }
      }
    ]
  },
  { path: '/403', name: 'NoPermission', component: () => import('@/views/error/403.vue'),
    meta: { title: '无权限', public: true } },
  { path: '/:pathMatch(.*)*', redirect: '/master/warehouse' }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

/** 未登录或令牌过期一律回到登录页，并带上原路径便于登录后跳回 */
router.beforeEach(async (to) => {
  if (to.meta.public) return true
  // 会话与令牌都要在：令牌过期时 getToken() 会清会话，这里直接跳登录
  if (!(getSession() && getToken())) {
    return { path: '/login', query: to.fullPath === '/' ? {} : { redirect: to.fullPath } }
  }
  // 菜单权限：没有该页 MENU:Pxx 的授权时跳到第一个可用页面（全无权限则 403）
  await loadPerms()
  const pageCode = PAGE_CODES[to.path]
  if (pageCode && !hasMenu(pageCode)) {
    const fallback = firstAllowedPath()
    if (fallback !== to.path && fallback !== to.fullPath) {
      return { path: fallback }
    }
    return { path: '/403' }
  }
  return true
})

export default router
