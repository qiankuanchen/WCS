import { http } from './http'
import type { BatchDeleteResult } from '@/composables/useBatchDelete'
import type { PileType, PileTypeSaveReq, ShelfModel, ShelfModelSaveReq } from '@/types/domain'

/** 型号配置：货架型号是货架层/列/层高的默认值来源；充电桩型号是桩规格的来源 */
export const shelfModelApi = {
  list: (params?: { keyword?: string; status?: string }) => http.get<ShelfModel[]>('/shelf-models', params),
  create: (body: ShelfModelSaveReq) => http.post<ShelfModel>('/shelf-models', body),
  update: (code: string, body: ShelfModelSaveReq) => http.put<ShelfModel>(`/shelf-models/${code}`, body),
  remove: (code: string) => http.del<void>(`/shelf-models/${code}`),
  batchRemove: (codes: string[]) => http.post<BatchDeleteResult>('/shelf-models/batch-delete', { codes })
}

export const pileTypeApi = {
  list: (params?: { keyword?: string; status?: string }) => http.get<PileType[]>('/pile-types', params),
  create: (body: PileTypeSaveReq) => http.post<PileType>('/pile-types', body),
  update: (code: string, body: PileTypeSaveReq) => http.put<PileType>(`/pile-types/${code}`, body),
  remove: (code: string) => http.del<void>(`/pile-types/${code}`),
  batchRemove: (codes: string[]) => http.post<BatchDeleteResult>('/pile-types/batch-delete', { codes })
}
