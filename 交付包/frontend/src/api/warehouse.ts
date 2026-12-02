import { http } from './http'
import type { BatchDeleteResult } from '@/composables/useBatchDelete'
import type { PageResult, Warehouse, WarehouseQuery, WarehouseSaveReq } from '@/types/warehouse'

const BASE = '/warehouses'

export const warehouseApi = {
  page: (q: WarehouseQuery) => http.get<PageResult<Warehouse>>(BASE, { ...q }),

  detail: (code: string) => http.get<Warehouse>(`${BASE}/${code}`),

  create: (body: WarehouseSaveReq) => http.post<Warehouse>(BASE, body),

  update: (code: string, body: WarehouseSaveReq) => http.put<Warehouse>(`${BASE}/${code}`, body),

  changeStatus: (code: string, status: '启用' | '停用') =>
    http.patch<Warehouse>(`${BASE}/${code}/status`, { status }),

  remove: (code: string) => http.del<void>(`${BASE}/${code}`),

  batchRemove: (codes: string[]) => http.post<BatchDeleteResult>(`${BASE}/batch-delete`, { codes })
}
