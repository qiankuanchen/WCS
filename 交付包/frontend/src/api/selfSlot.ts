import { http } from './http'
import type { BatchDeleteResult } from '@/composables/useBatchDelete'
import type { PageResult, SelfSlot, SelfSlotQuery, SelfSlotSaveReq } from '@/types/domain'

const BASE = '/self-slots'

/** 自身库配置（P05）：机器人本体载货位台账 */
export const selfSlotApi = {
  page: (q: SelfSlotQuery) => http.get<PageResult<SelfSlot>>(BASE, { ...q }),

  create: (body: SelfSlotSaveReq) => http.post<SelfSlot>(BASE, body),

  update: (slotCode: string, body: SelfSlotSaveReq) =>
    http.put<SelfSlot>(`${BASE}/${encodeURIComponent(slotCode)}`, body),

  /** 清空：移出当前载具并把库位状态置回空闲，不删除库位 */
  clear: (slotCode: string) => http.post<void>(`${BASE}/${encodeURIComponent(slotCode)}/clear`),

  remove: (slotCode: string) => http.del<void>(`${BASE}/${encodeURIComponent(slotCode)}`),

  batchRemove: (codes: string[]) => http.post<BatchDeleteResult>(`${BASE}/batch-delete`, { codes })
}
