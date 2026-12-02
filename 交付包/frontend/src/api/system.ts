import { http } from './http'
import type { Permission } from '@/types/domain'

/** 权限矩阵（P20）：页面 + 动作 + 各角色已勾选 */
export interface PermAction {
  key: string
  label: string
}

export interface PermPage {
  code: string
  name: string
  group: string
  actions: PermAction[]
}

export interface PermRoleRow {
  code: string
  name: string
  dataScope: string
  remark?: string
  status?: string
  builtin: boolean
  userCount: number
  menus: string[]
  buttons: Record<string, string[]>
}

export interface PermTreeNode {
  name: string
  code?: string
  children?: PermTreeNode[]
}

export interface PermMatrix {
  pages: PermPage[]
  actions: PermAction[]
  menuTree: PermTreeNode[]
  roles: PermRoleRow[]
}

export const permissionApi = {
  list: (module?: string) => http.get<Permission[]>('/permissions', { module }),

  /** 当前操作人权限码 */
  mine: () => http.get<string[]>('/permissions/mine'),

  /** 权限矩阵：角色 + 菜单树 + 按钮矩阵 */
  matrix: () => http.get<PermMatrix>('/permissions/matrix'),

  /** 保存某角色的菜单 / 按钮授权 */
  saveRole: (roleCode: string, permCodes: string[]) =>
    http.put<number>(`/permissions/roles/${encodeURIComponent(roleCode)}`, { permCodes }),

  codesOf: (roleCode: string) => http.get<string[]>(`/permissions/roles/${encodeURIComponent(roleCode)}`)
}
