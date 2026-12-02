import { http } from './http'
import type { PageResult, RobotStatusLog, RobotStatusLogQuery } from '@/types/domain'

const BASE = '/robot-status-logs'

/** 机器人状态上报日志（P29）：只读流水 */
export const robotStatusLogApi = {
  page: (q: RobotStatusLogQuery) => http.get<PageResult<RobotStatusLog>>(BASE, { ...q }),

  detail: (id: number) => http.get<RobotStatusLog>(`${BASE}/${id}`)
}
