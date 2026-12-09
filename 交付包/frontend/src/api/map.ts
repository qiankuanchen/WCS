import { http } from './http'
import type { BatchDeleteResult } from '@/composables/useBatchDelete'
import type {
  MapConsole,
  MapConsoleDispatchReq,
  MapConsoleDispatchResult,
  MapConsolePoint,
  MapLayoutSaveReq,
  MapPoint,
  MapPointQuery,
  MapPointSaveReq,
  MapVersion,
  MapVersionSaveReq,
  PageResult
} from '@/types/domain'

export const mapVersionApi = {
  list: (params?: { warehouseCode?: string; status?: string }) => http.get<MapVersion[]>('/map-versions', params),

  /** 导入弹窗只读展示：按现有最大版本 +1 */
  nextVersionNo: () => http.get<string>('/map-versions/next-version-no'),

  /** 导入地图文件（拖拽 / 选择本地文件）：后端落盘并一律以「失效」入档 */
  upload: (form: FormData) => http.post<MapVersion>('/map-versions/upload', form),

  create: (body: MapVersionSaveReq) => http.post<MapVersion>('/map-versions', body),

  /** 全系统仅一个有效版本：已存在有效版本时后端阻断，提示先失效 */
  activate: (id: number) => http.post<MapVersion>(`/map-versions/${id}:activate`),

  /** 置为失效（失效后才允许删除） */
  deactivate: (id: number) => http.post<MapVersion>(`/map-versions/${id}:deactivate`),

  remove: (id: number) => http.del<void>(`/map-versions/${id}`),

  batchRemove: (ids: string[]) => http.post<BatchDeleteResult>('/map-versions/batch-delete', { codes: ids })
}

export const mapPointApi = {
  /** 管理视角全量分页（/map-points 已被「可绑定点位搜索」占用） */
  page: (q: MapPointQuery) => http.get<PageResult<MapPoint>>('/map-points/all', { ...q }),

  detail: (id: number) => http.get<MapPoint>(`/map-points/${id}`),

  create: (body: MapPointSaveReq) => http.post<MapPoint>('/map-points', body),

  update: (id: number, body: MapPointSaveReq) => http.put<MapPoint>(`/map-points/${id}`, body),

  changeState: (id: number, state: string) => http.patch<MapPoint>(`/map-points/${id}/state`, { state }),

  remove: (id: number) => http.del<void>(`/map-points/${id}`)
}

/** 中控地图：整版布局 + 机器人实时位姿 + 告警 */
export const mapConsoleApi = {
  overview: (params?: { versionId?: number; warehouseCode?: string }) =>
    http.get<MapConsole>('/map-console', params),

  saveLayout: (body: MapLayoutSaveReq) => http.put<MapConsole>('/map-console/layout', body),

  /** 点位禁用标记（地图上灰化 + 红斜杠） */
  togglePoint: (code: string, disabled: boolean, versionId?: number) =>
    http.post<MapConsolePoint>(`/map-console/points/${code}/toggle`, undefined, { params: { disabled, versionId } }),

  /** 充电桩点位在线 / 离线：与充电桩基础数据 status 联动 */
  setPileOnline: (code: string, online: boolean, versionId?: number) =>
    http.post<MapConsolePoint>(`/map-console/piles/${code}/online`, undefined, { params: { online, versionId } }),

  /** 机器人抽屉「手动调度」：点位下发 / 充电下发 */
  dispatchRobot: (code: string, body: MapConsoleDispatchReq, versionId?: number) =>
    http.post<MapConsoleDispatchResult>(`/map-console/robots/${code}/dispatch`, body, { params: { versionId } }),

  zoneCode: (zoneType: string) => http.get<string>('/map-console/zone-code', { zoneType }),

  /** 地图比例（1 米 = 多少画布像素）：线边长度据此换算为实际米数 */
  updateScale: (pxPerMeter: number, versionId?: number) =>
    http.put<number>(
      `/map-console/scale?pxPerMeter=${pxPerMeter}${versionId ? `&versionId=${versionId}` : ''}`
    )
}
