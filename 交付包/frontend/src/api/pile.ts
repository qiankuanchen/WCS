import { http } from './http'
import type { BatchDeleteResult } from '@/composables/useBatchDelete'
import type { PageResult, Pile, PileQuery, PileSaveReq } from '@/types/domain'

const BASE = '/piles'

export const pileApi = {
  page: (q: PileQuery) => http.get<PageResult<Pile>>(BASE, { ...q }),

  detail: (code: string) => http.get<Pile>(`${BASE}/${code}`),

  create: (body: PileSaveReq) => http.post<Pile>(BASE, body),

  update: (code: string, body: PileSaveReq) => http.put<Pile>(`${BASE}/${code}`, body),

  /** 人工流转：空闲（上线）/ 停用（下线）/ 故障；充电中由任务系统写入，不可人工改 */
  changeState: (code: string, state: string, remark?: string) =>
    http.put<Pile>(`${BASE}/${code}/state`, { state, remark }),

  remove: (code: string) => http.del<void>(`${BASE}/${code}`),

  batchRemove: (codes: string[]) => http.post<BatchDeleteResult>(`${BASE}/batch-delete`, { codes })
}
