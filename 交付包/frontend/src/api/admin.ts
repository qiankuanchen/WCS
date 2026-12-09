import { http } from './http'
import type { BatchDeleteResult } from '@/composables/useBatchDelete'
import type { RoleSaveReq, RoleVO, UserSaveReq, UserVO } from '@/types/domain'

/** 登录返回：JWT 令牌 + 登录人信息 */
export interface LoginResult {
  token: string
  expiresIn: number
  user: UserVO
}

/** 登录：账号 + 口令换取 JWT 访问令牌 */
export const authApi = {
  login: (account: string, password: string) =>
    http.post<LoginResult>('/auth/login', { account, password })
}

/** 用户维护（P18）：账号不可改，角色被封禁时不可指派由后端守卫 */
export const userApi = {
  list: (params?: { keyword?: string; roleCode?: string; dept?: string; status?: string }) =>
    http.get<UserVO[]>('/users', params),
  create: (body: UserSaveReq) => http.post<UserVO>('/users', body),
  update: (account: string, body: UserSaveReq) => http.put<UserVO>(`/users/${account}`, body),
  changeStatus: (account: string, status: string) =>
    http.patch<UserVO>(`/users/${account}/status`, { status }),
  resetPassword: (account: string) =>
    http.post<{ account: string; tempPassword: string }>(`/users/${account}/reset-password`),
  changePassword: (account: string, oldPassword: string, newPassword: string) =>
    http.post<void>(`/users/${account}/password`, { oldPassword, newPassword }),
  remove: (account: string) => http.del<void>(`/users/${account}`),
  batchRemove: (codes: string[]) => http.post<BatchDeleteResult>('/users/batch-delete', { codes })
}

/** 角色维护（P19）：角色下有用户时拒绝删除 */
export const roleApi = {
  list: (params?: { keyword?: string; status?: string }) => http.get<RoleVO[]>('/roles', params),
  create: (body: RoleSaveReq) => http.post<RoleVO>('/roles', body),
  update: (code: string, body: RoleSaveReq) => http.put<RoleVO>(`/roles/${code}`, body),
  remove: (code: string) => http.del<void>(`/roles/${code}`),
  batchRemove: (codes: string[]) => http.post<BatchDeleteResult>('/roles/batch-delete', { codes })
}
