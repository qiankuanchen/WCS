import { http } from './http'
import type { BatchDeleteResult } from '@/composables/useBatchDelete'
import type {
  CarrierBatchGenReq,
  CarrierBatchGenResult,
  CarrierQuery,
  CarrierSaveReq,
  CarrierType,
  CarrierTypeSaveReq,
  CarrierVO,
  PageResult
} from '@/types/domain'

/** 载具类型：箱体规格底座，被载具引用 */
export const carrierTypeApi = {
  list: (params?: { keyword?: string; status?: string }) => http.get<CarrierType[]>('/carrier-types', params),
  create: (body: CarrierTypeSaveReq) => http.post<CarrierType>('/carrier-types', body),
  update: (code: string, body: CarrierTypeSaveReq) => http.put<CarrierType>(`/carrier-types/${code}`, body),
  remove: (code: string) => http.del<void>(`/carrier-types/${code}`),
  batchRemove: (codes: string[]) => http.post<BatchDeleteResult>('/carrier-types/batch-delete', { codes })
}

/** 载具台账 */
export const carrierApi = {
  page: (params: CarrierQuery) => http.get<PageResult<CarrierVO>>('/carriers', { ...params }),
  options: (zoneCode?: string) => http.get<CarrierVO[]>('/carriers/options', { zoneCode }),
  create: (body: CarrierSaveReq) => http.post<CarrierVO>('/carriers', body),
  /** 批量生成：前缀（选填）+ 起始序号 + 数字位数 + 数量，依次累计 */
  batchGenerate: (body: CarrierBatchGenReq) =>
    http.post<CarrierBatchGenResult>('/carriers/batch-generate', body),
  update: (code: string, body: CarrierSaveReq) => http.put<CarrierVO>(`/carriers/${code}`, body),
  changeEnabled: (code: string, enabled: string) => http.patch<CarrierVO>(`/carriers/${code}/enabled`, { enabled }),
  remove: (code: string) => http.del<void>(`/carriers/${code}`),
  batchRemove: (codes: string[]) => http.post<BatchDeleteResult>('/carriers/batch-delete', { codes })
}
