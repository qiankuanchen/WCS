import { http } from './http'
import type { BatchDeleteResult } from '@/composables/useBatchDelete'
import type {
  PageResult,
  SelfSlot,
  SelfSlotGenResult,
  SelfSlotQuery,
  SelfSlotSaveReq
} from '@/types/domain'

const BASE = '/self-slots'

/** 自身库配置（P05）：按机器人维护本体载货位（型号只决定布局模板） */
export const selfSlotApi = {
  page: (q: SelfSlotQuery) => http.get<PageResult<SelfSlot>>(BASE, { ...q }),

  create: (body: SelfSlotSaveReq) => http.post<SelfSlot>(BASE, body),

  update: (slotCode: string, body: SelfSlotSaveReq) =>
    http.put<SelfSlot>(`${BASE}/${encodeURIComponent(slotCode)}`, body),

  /** 批量铺满：勾选机器人 × 「层数 × 每层行 × 每层列」生成，已存在跳过 */
  generate: (body: SelfSlotSaveReq) => http.post<SelfSlotGenResult>(`${BASE}/generate`, body),

  /** 清空某台机器人的全部载货位（重新规划布局时先清再铺） */
  removeByRobot: (robotCode: string) =>
    http.del<number>(`${BASE}/by-robot/${encodeURIComponent(robotCode)}`),

  /** 清空某型号下全部机器人的载货位 */
  removeByModel: (modelCode: string) =>
    http.del<number>(`${BASE}/by-model/${encodeURIComponent(modelCode)}`),

  remove: (slotCode: string) => http.del<void>(`${BASE}/${encodeURIComponent(slotCode)}`),

  batchRemove: (codes: string[]) => http.post<BatchDeleteResult>(`${BASE}/batch-delete`, { codes })
}
