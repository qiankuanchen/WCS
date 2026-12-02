import { http } from './http'

/** 闲忙/使用率：区间内每台机器人各状态持续时长累计 */
export interface StateDuration {
  state: string
  sec: number
  hours: number
  ratio: number
}

export interface ModelUsage {
  modelCode: string
  modelName: string
  robotCount: number
  busySec: number
  idleSec: number
  offlineSec: number
  faultSec: number
  usageRate: number
}

export interface RobotUsage {
  robotCode: string
  robotName?: string
  modelCode?: string
  modelName?: string
  floorArea?: string
  busySec: number
  idleSec: number
  offlineSec: number
  faultSec: number
  usageRate: number
  stateSec: Record<string, number>
}

export interface DashboardUsage {
  dateFrom: string
  dateTo: string
  days: number
  states: StateDuration[]
  busySec: number
  idleSec: number
  offlineSec: number
  faultSec: number
  usageRate: number
  byModel: ModelUsage[]
  byRobot: RobotUsage[]
  /** 该仓库下的机器人 / 库位编码：供前端其它面板按同一口径过滤 */
  robotCodes?: string[]
  locationCodes?: string[]
}

export const dashboardApi = {
  /** 传日期区间（yyyy-MM-dd），不传默认近 7 天 */
  usage: (params?: { dateFrom?: string; dateTo?: string; warehouseCode?: string }) =>
    http.get<DashboardUsage>('/dashboard/usage', params)
}
