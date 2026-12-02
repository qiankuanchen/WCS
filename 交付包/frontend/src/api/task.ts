import { http } from './http'
import type {
  ImportBatch,
  ImportBatchQuery,
  ImportBatchSaveReq,
  JobLogQuery,
  JobLogRow,
  PageResult,
  RobotTaskActionReq,
  RobotTaskQuery,
  RobotTaskVO,
  TaskQuery,
  TaskImportResult,
  TaskSaveReq,
  TaskStats,
  TaskVO
} from '@/types/domain'

/** 批量取消返回体：与后端 BatchDeleteReq.Result 对齐 */
export interface BatchCancelResult {
  total: number
  successCount: number
  failCount: number
  failures: { code: string; reason: string }[]
}

/** 任务池（P01）：WCS 订单维度，含上游回报状态与拆分出的机器人任务数 */
export const taskApi = {
  page: (q: TaskQuery) => http.get<PageResult<TaskVO>>('/tasks', { ...q }),

  create: (body: TaskSaveReq) => http.post<TaskVO>('/tasks', body),

  /** 重新回报上游：回报失败时可重试，成功也允许重发以对齐状态 */
  report: (taskNo: string) => http.post<TaskVO>(`/tasks/${encodeURIComponent(taskNo)}/report`),

  /** 取消任务：存在未结束的机器人任务时后端会拒绝 */
  cancel: (taskNo: string) => http.post<void>(`/tasks/${encodeURIComponent(taskNo)}/cancel`),

  /** 批量取消：逐条执行单条取消规则，返回成功/失败明细 */
  cancelBatch: (taskNos: string[]) => http.post<BatchCancelResult>('/tasks/cancel-batch', { codes: taskNos }),

  /** 表格导入：dryRun=true 只校验不落库 */
  importExcel: (file: File, dryRun: boolean) => {
    const form = new FormData()
    form.append('file', file)
    return http.post<TaskImportResult>('/tasks/import', form, {
      params: { dryRun },
      headers: { 'Content-Type': 'multipart/form-data' }
    })
  },

  /** 导入模板下载（xlsx） */
  downloadImportTemplate: () =>
    http.download('/tasks/import/template').then(() => undefined)
}

/** 中控地图「今日任务统计」（P14 右侧面板） */
export const taskStatsApi = {
  today: () => http.get<TaskStats>('/tasks/stats/today')
}

/** 手动建单批次（P02） */
export const importBatchApi = {
  page: (q: ImportBatchQuery) => http.get<PageResult<ImportBatch>>('/tasks/batches', { ...q }),

  create: (body: ImportBatchSaveReq) => http.post<ImportBatch>('/tasks/batches', body)
}

/** 机器人任务（P15） */
export const robotTaskApi = {
  page: (q: RobotTaskQuery) => http.get<PageResult<RobotTaskVO>>('/robot-tasks', { ...q }),

  /** 状态动作：挂起 / 恢复 / 重派（带 robotCode）/ 人工完成 / 取消 / 异常 */
  act: (id: number, body: RobotTaskActionReq) => http.patch<void>(`/robot-tasks/${id}`, body)
}

/** 作业日志（P03） */
export const jobLogApi = {
  page: (q: JobLogQuery) => http.get<PageResult<JobLogRow>>('/job-logs', { ...q })
}
