import { http } from './http'
import type { BatchDeleteResult } from '@/composables/useBatchDelete'
import type {
  RobotModelSaveReq,
  RobotModelVO,
  RobotTargetSaveReq,
  RobotTargetVO
} from '@/types/domain'

/** 机器人型号（P12）：型号被机器人或目标对象引用时不可删除 */
export const robotModelApi = {
  list: (params?: { keyword?: string; status?: string; chargeMode?: string }) =>
    http.get<RobotModelVO[]>('/robot-models', params),
  create: (body: RobotModelSaveReq) => http.post<RobotModelVO>('/robot-models', body),
  update: (code: string, body: RobotModelSaveReq) => http.put<RobotModelVO>(`/robot-models/${code}`, body),
  remove: (code: string) => http.del<void>(`/robot-models/${code}`),
  batchRemove: (codes: string[]) => http.post<BatchDeleteResult>('/robot-models/batch-delete', { codes })
}

/** 目标对象配置（P27）：型号 × 载具类型 唯一 */
export const robotTargetApi = {
  list: (params?: { modelCode?: string; carrierTypeCode?: string; status?: string }) =>
    http.get<RobotTargetVO[]>('/robot-targets', params),
  create: (body: RobotTargetSaveReq) => http.post<RobotTargetVO>('/robot-targets', body),
  update: (id: number, body: RobotTargetSaveReq) => http.put<RobotTargetVO>(`/robot-targets/${id}`, body),
  changeStatus: (id: number, status: string) => http.patch<void>(`/robot-targets/${id}/status`, { status }),
  remove: (id: number) => http.del<void>(`/robot-targets/${id}`),
  batchRemove: (ids: string[]) => http.post<BatchDeleteResult>('/robot-targets/batch-delete', { codes: ids })
}
