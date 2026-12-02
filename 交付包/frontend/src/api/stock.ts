import { http } from './http'
import type { PageResult, StockQuery, StockVO } from '@/types/domain'

/** 库存：只读域，支持按库位/载具/物料检索与快照导出 */
export const stockApi = {
  page: (params: StockQuery) => http.get<PageResult<StockVO>>('/stocks', { ...params }),
  exportCsv: (params: StockQuery) => http.download('/stocks/export', { ...params })
}
