import { http } from './http'
import type { BatchDeleteResult } from '@/composables/useBatchDelete'
import type { PageResult, Zone, ZoneQuery, ZoneSaveReq } from '@/types/domain'

const BASE = '/zones'

export const zoneApi = {
  page: (q: ZoneQuery) => http.get<PageResult<Zone>>(BASE, { ...q }),

  /** 仓库 → 库区 联动下拉 */
  options: (warehouseCode?: string) => http.get<Zone[]>(`${BASE}/options`, { warehouseCode }),

  detail: (code: string) => http.get<Zone>(`${BASE}/${code}`),

  create: (body: ZoneSaveReq) => http.post<Zone>(BASE, body),

  update: (code: string, body: ZoneSaveReq) => http.put<Zone>(`${BASE}/${code}`, body),

  changeStatus: (code: string, status: '启用' | '停用') => http.patch<Zone>(`${BASE}/${code}/status`, { status }),

  remove: (code: string) => http.del<void>(`${BASE}/${code}`),

  batchRemove: (codes: string[]) => http.post<BatchDeleteResult>(`${BASE}/batch-delete`, { codes })
}
