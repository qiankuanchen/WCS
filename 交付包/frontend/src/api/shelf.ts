import { http } from './http'
import type { BatchDeleteResult } from '@/composables/useBatchDelete'
import type {
  PageResult,
  Shelf,
  ShelfBatchResult,
  ShelfBatchSaveReq,
  ShelfOption,
  ShelfQuery,
  ShelfSaveReq
} from '@/types/domain'

const BASE = '/shelves'

export const shelfApi = {
  page: (q: ShelfQuery) => http.get<PageResult<Shelf>>(BASE, { ...q }),

  /** 库区 → 货架 联动下拉 */
  options: (zoneCode?: string) => http.get<ShelfOption[]>(`${BASE}/options`, { zoneCode }),

  detail: (code: string) => http.get<Shelf>(`${BASE}/${code}`),

  /** 新建货架：层数列数取货架类型，后端按「层 × 列」自动铺库位 */
  create: (body: ShelfSaveReq) => http.post<Shelf>(BASE, body),

  /** 批量建货架：前缀 + 流水 */
  createBatch: (body: ShelfBatchSaveReq) => http.post<ShelfBatchResult>(`${BASE}/batch`, body),

  update: (code: string, body: ShelfSaveReq) => http.put<Shelf>(`${BASE}/${code}`, body),

  changeStatus: (code: string, status: '启用' | '停用') => http.patch<Shelf>(`${BASE}/${code}/status`, { status }),

  /** 补生成库位（幂等），返回新增条数 */
  generateLocations: (code: string) => http.post<number>(`${BASE}/${code}/generate-locations`),

  remove: (code: string) => http.del<void>(`${BASE}/${code}`),

  batchRemove: (codes: string[]) => http.post<BatchDeleteResult>(`${BASE}/batch-delete`, { codes })
}
