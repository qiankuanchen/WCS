import { http } from './http'
import type { ApiLog, ApiLogQuery, PageResult } from '@/types/domain'

/** 接口交互记录：与上游的每次接口交互留痕，失败可人工重试 */
export const apiLogApi = {
  page: (q: ApiLogQuery) => http.get<PageResult<ApiLog>>('/api-logs', { ...q }),
  retry: (id: number) => http.post<ApiLog>(`/api-logs/${id}/retry`)
}
