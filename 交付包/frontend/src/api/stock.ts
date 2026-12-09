import { http } from './http'
import type { PageResult, StockAdjustReq, StockQuery, StockVO } from '@/types/domain'

/** 库存：支持按库位/载具/物料检索、快照导出与人工调整 */
export const stockApi = {
  page: (params: StockQuery) => http.get<PageResult<StockVO>>('/stocks', { ...params }),
  exportCsv: (params: StockQuery) => http.download('/stocks/export', { ...params }),
  /** 人工调整：盘盈增加箱数 / 盘亏减少箱数 */
  adjust: (body: StockAdjustReq) => http.post<StockVO>('/stocks/adjust', body)
}
