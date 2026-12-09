import { http } from './http'
import type {
  PageResult,
  StockSnapshot,
  StockSnapshotConfig,
  StockSnapshotQuery
} from '@/types/domain'

/** 库存快照记录：每天定时生成 xlsx，支持手动生成、下载与删除 */
export const stockSnapshotApi = {
  page: (q: StockSnapshotQuery) => http.get<PageResult<StockSnapshot>>('/stock-snapshots', { ...q }),

  /** 下载快照文件（xlsx） */
  download: async (id: number, fileName: string) => {
    const blob = await http.download(`/stock-snapshots/${id}/download`)
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = fileName
    a.click()
    URL.revokeObjectURL(url)
  },

  /** 立即生成一份快照（同一天覆盖） */
  generate: () => http.post<StockSnapshot>('/stock-snapshots/generate'),

  remove: (id: number) => http.del<void>(`/stock-snapshots/${id}`),

  getConfig: () => http.get<StockSnapshotConfig>('/stock-snapshots/config'),

  saveConfig: (body: StockSnapshotConfig) =>
    http.put<StockSnapshotConfig>('/stock-snapshots/config', body)
}
