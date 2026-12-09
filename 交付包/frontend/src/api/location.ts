import { http } from './http'
import type { BatchDeleteResult } from '@/composables/useBatchDelete'
import type {
  AisleBindGenReq,
  AisleBindGenResult,
  BatchBindReq,
  BatchBindResp,
  BindLog,
  BindLogQuery,
  Location,
  LocationBindQuery,
  LocationBindRow,
  LocationGenReq,
  LocationQuery,
  LocationSaveReq,
  MapPointBrief,
  PageResult
} from '@/types/domain'

export const locationApi = {
  page: (q: LocationQuery) => http.get<PageResult<Location>>('/locations', { ...q }),

  detail: (code: string) => http.get<Location>(`/locations/${code}`),

  create: (body: LocationSaveReq) => http.post<Location>('/locations', body),

  update: (code: string, body: LocationSaveReq) => http.put<Location>(`/locations/${code}`, body),

  remove: (code: string) => http.del<void>(`/locations/${code}`),

  batchRemove: (codes: string[]) => http.post<BatchDeleteResult>('/locations/batch-delete', { codes }),

  /** 手动新增库位：库位类型 + 前缀 + 排 / 位（位数可配），返回新增条数 */
  generate: (body: LocationGenReq) => http.post<number>('/locations/generate', body)
}

/** 作业点绑定（库位 ↔ 地图点位） */
export const pointBindApi = {
  /** 仅返回当前生效地图中的「可绑定」点位 */
  bindablePoints: (params?: { warehouseCode?: string; keyword?: string }) =>
    http.get<MapPointBrief[]>('/map-points', params),

  /** 全部可绑定点位编码（跨所有生效地图），模板导入预校验用，无需仓库 */
  allPointCodes: () => http.get<string[]>('/map-points/codes'),

  bindOne: (locCode: string, pointCode: string) =>
    http.put<Location>(`/locations/${locCode}/point`, { pointCode }),

  unbindOne: (locCode: string) => http.del<void>(`/locations/${locCode}/point`),

  batchBind: (body: BatchBindReq) => http.post<BatchBindResp>('/locations/points:batch-bind', body),

  /** 表格导入绑定：库位编码 + 点位ID，逐行校验、不校验点位唯一性 */
  importBind: (body: { rows: { locCode: string; pointCode: string; rowNo?: number }[] }) =>
    http.post<ImportBindResult>('/locations/points:import', body),

  batchUnbind: (locCodes: string[]) => http.post<number>('/locations/points:batch-unbind', { locCodes }),

  /** 绑定列表：一行 = 一个库位 + 一个作业点 + 一个作业面，左右不合并 */
  bindList: (q: LocationBindQuery) => http.get<PageResult<LocationBindRow>>('/loc-point-binds', { ...q }),

  /** 手动配置：按点位 + 左右地堆库位编码绑定 */
  generateByAisle: (body: AisleBindGenReq) =>
    http.post<AisleBindGenResult>('/loc-point-binds:generate', body),

  /** 模板导入：不传类型与仓库，逐行按编码自动判定货架 / 地堆 */
  importBinds: (body: AisleBindGenReq) =>
    http.post<AisleBindGenResult>('/loc-point-binds:import', body)
}

export interface ImportBindFail {
  rowNo: number
  locCode?: string
  pointCode?: string
  reason: string
}

export interface ImportBindResult {
  total: number
  successCount: number
  failCount: number
  failures: ImportBindFail[]
}

export const bindLogApi = {
  page: (q: BindLogQuery) => http.get<PageResult<BindLog>>('/bind-logs', { ...q })
}
