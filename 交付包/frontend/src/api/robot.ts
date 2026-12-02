import { http } from './http'
import type { BatchDeleteResult } from '@/composables/useBatchDelete'
import type { PageResult, Robot, RobotQuery, RobotSaveReq } from '@/types/domain'

const BASE = '/robots'

export const robotApi = {
  page: (q: RobotQuery) => http.get<PageResult<Robot>>(BASE, { ...q }),

  /** 任务派发选机：仅空闲机器人 */
  options: () => http.get<Robot[]>(`${BASE}/options`),

  detail: (code: string) => http.get<Robot>(`${BASE}/${code}`),

  create: (body: RobotSaveReq) => http.post<Robot>(BASE, body),

  update: (code: string, body: RobotSaveReq) => http.put<Robot>(`${BASE}/${code}`, body),

  changeRunState: (code: string, runState: string) => http.patch<Robot>(`${BASE}/${code}/run-state`, { runState }),

  /** 本体能力指令：急停 / 恢复 / 清错 / 重试 / 结束任务 / 上线 / 下线 */
  command: (code: string, action: string) => http.post<Robot>(`${BASE}/${code}/command`, { action }),

  /** 全场急停 / 全场恢复：逐台下发，返回成功与跳过明细 */
  estopAll: (action: '急停' | '恢复') => http.post<EstopAllResult>(`${BASE}/estop-all`, { action }),

  /** 全场急停状态：在线机全部锁定时 allStopped=true */
  estopState: () => http.get<EstopState>(`${BASE}/estop-state`),

  remove: (code: string) => http.del<void>(`${BASE}/${code}`),

  batchRemove: (codes: string[]) => http.post<BatchDeleteResult>(`${BASE}/batch-delete`, { codes })
}

/** 全场急停返回体 */
export interface EstopAllResult {
  action: string
  total: number
  successCount: number
  skipCount: number
  skips: { code: string; reason: string }[]
  robotTotal?: number
  onlineCount?: number
  lockedCount?: number
  allStopped: boolean
}

/** 全场急停状态 */
export interface EstopState {
  robotTotal: number
  onlineCount: number
  lockedCount: number
  allStopped: boolean
}
