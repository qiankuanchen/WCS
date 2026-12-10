import { reactive, type Directive } from 'vue'
import { permissionApi } from '@/api/system'

/**
 * 前端权限：登录后拉取一次当前账号的权限码（后端 /permissions/mine）。
 * 菜单用 MENU:Pxx 控制，按钮用 BTN:Pxx:ACTION 控制（v-perm 指令）。
 */
const state = reactive({
  codes: new Set<string>(),
  loaded: false
})
let pending: Promise<void> | null = null

/** 路由路径 → 权限页编号，顺序即「无首页权限时的兜底顺序」（与侧边栏一致） */
export const PAGE_CODES: Record<string, string> = {
  '/dashboard': 'P26',
  '/master/warehouse': 'P21',
  '/master/zone': 'P22',
  '/master/location': 'P06',
  '/master/location-bind': 'P28',
  '/master/shelf-model': 'P23',
  '/master/shelf': 'P24',
  '/master/stock': 'P08',
  '/master/carrier-type': 'P17',
  '/master/carrier': 'P07',
  '/task/pool': 'P01',
  '/task/create': 'P02',
  '/task/robot': 'P15',
  '/policy/dispatch': 'P10',
  '/policy/charge': 'P13',
  '/device/robot': 'P04',
  '/device/robot-model': 'P12',
  '/device/self-slot': 'P05',
  '/device/robot-target': 'P27',
  '/device/pile-type': 'P25',
  '/device/pile': 'P11',
  '/map/version': 'P09',
  '/map/console': 'P14',
  '/master/bind-log': 'P30',
  '/log/job-log': 'P03',
  '/log/robot-status': 'P29',
  '/log/api-log': 'P31',
  '/log/stock-snapshot': 'P32',
  '/system/user': 'P18',
  '/system/role': 'P19',
  '/system/permission': 'P20'
}

export async function loadPerms(force = false): Promise<void> {
  if (state.loaded && !force) return
  if (pending) return pending
  pending = (async () => {
    try {
      const codes = await permissionApi.mine()
      state.codes = new Set(codes)
    } catch {
      state.codes = new Set()
    } finally {
      state.loaded = true
      pending = null
    }
  })()
  return pending
}

/** 退出登录时清空，避免下一个账号沿用上一个账号的权限 */
export function resetPerms() {
  state.codes = new Set()
  state.loaded = false
  pending = null
}

export function hasPerm(code?: string | null): boolean {
  if (!code) return true
  return state.codes.has(code)
}

export function hasMenu(pageCode?: string | null): boolean {
  if (!pageCode) return true
  return state.codes.has(`MENU:${pageCode}`)
}

/** 路由是否可见 */
export function canOpen(path: string): boolean {
  const code = PAGE_CODES[path]
  return hasMenu(code)
}

/** 第一个有权限的页面；全都没有时回 403 */
export function firstAllowedPath(): string {
  for (const path of Object.keys(PAGE_CODES)) {
    if (canOpen(path)) return path
  }
  return '/403'
}

/**
 * v-perm 指令：`v-perm="'BTN:P21:CREATE'"`，也可传数组表示「任一满足」。
 * 无权限时隐藏（保留节点，避免 v-for 行内节点被移除后 Vue 复用出错）。
 */
export const vPerm: Directive<HTMLElement, string | string[]> = {
  mounted(el, binding) {
    const codes = Array.isArray(binding.value) ? binding.value : [binding.value]
    const ok = codes.some((c) => !c || hasPerm(c))
    if (!ok) {
      el.style.display = 'none'
      el.setAttribute('data-perm-hidden', '1')
    }
  }
}
