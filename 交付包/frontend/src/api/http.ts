import axios, { type AxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'

/** 统一响应包体：与后端 ApiResult 一致 */
export interface ApiResult<T> {
  code: number
  msg: string
  traceId?: string
  data: T
}

/** 会话：登录成功后落盘的当前登录人（演示环境用一个本地键代替令牌） */
export interface SessionUser {
  account: string
  name: string
  roleCode?: string
  roleName?: string
  dept?: string
  visibleWarehouses?: string
  phone?: string
  lastLogin?: string
}

const SESSION_KEY = 'wcs_session'

export function getSession(): SessionUser | null {
  try {
    const raw = localStorage.getItem(SESSION_KEY)
    if (!raw) return null
    const u = JSON.parse(raw) as SessionUser
    return u && u.account ? u : null
  } catch {
    return null
  }
}

export function setSession(u: SessionUser) {
  localStorage.setItem(SESSION_KEY, JSON.stringify(u))
  // 兼容旧逻辑：X-Operator 仍从 wcs_operator 取，这里一并同步
  localStorage.setItem('wcs_operator', u.account)
}

export function clearSession() {
  localStorage.removeItem(SESSION_KEY)
  localStorage.removeItem('wcs_operator')
}

/** 操作人：取登录账号；未登录时为空字符串，由路由守卫拦到登录页 */
export function currentOperator(): string {
  return getSession()?.account || ''
}

const instance = axios.create({
  baseURL: '/api/v1',
  timeout: 15000
})

instance.interceptors.request.use((config) => {
  config.headers = config.headers || {}
  const op = currentOperator()
  if (op) {
    config.headers['X-Operator'] = encodeURIComponent(op)
  }
  return config
})

instance.interceptors.response.use(
  (resp) => resp,
  (error) => {
    const status = error?.response?.status
    ElMessage.error(status === 404 ? '接口不存在（检查后端是否启动）' : '网络异常，请稍后重试')
    return Promise.reject(error)
  }
)

/** 业务码非 0 一律抛出，调用方只需处理成功分支 */
export async function request<T>(config: AxiosRequestConfig): Promise<T> {
  const resp = await instance.request<ApiResult<T>>(config)
  const body = resp.data
  if (body.code !== 0) {
    ElMessage.error(body.msg || '操作失败')
    throw new Error(body.msg || 'business error')
  }
  return body.data
}

export const http = {
  get: <T>(url: string, params?: Record<string, unknown>) => request<T>({ method: 'GET', url, params }),
  post: <T>(url: string, data?: unknown, config?: AxiosRequestConfig) =>
    request<T>({ method: 'POST', url, data, ...config }),
  put: <T>(url: string, data?: unknown) => request<T>({ method: 'PUT', url, data }),
  patch: <T>(url: string, data?: unknown) => request<T>({ method: 'PATCH', url, data }),
  del: <T>(url: string, data?: unknown) => request<T>({ method: 'DELETE', url, data }),
  /** 文件下载：后端业务异常会以 JSON 返回，这里统一解析成提示 */
  download: async (url: string, params?: Record<string, unknown>): Promise<Blob> => {
    const resp = await instance.get(url, { params, responseType: 'blob' })
    const blob = resp.data as Blob
    const type = blob.type || ''
    if (type.includes('application/json')) {
      const text = await blob.text()
      let msg = '导出失败'
      try {
        msg = JSON.parse(text)?.msg || msg
      } catch {
        /* 保持默认提示 */
      }
      ElMessage.error(msg)
      throw new Error(msg)
    }
    const disposition = String(resp.headers['content-disposition'] || '')
    const matched = /filename="?([^";]+)"?/.exec(disposition)
    const filename = matched ? decodeURIComponent(matched[1]) : 'download.csv'
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = filename
    link.click()
    URL.revokeObjectURL(link.href)
    return blob
  }
}
