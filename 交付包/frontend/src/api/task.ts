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
  TaskPoolStats,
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

  /** 取消任务：存在未结束的机器人任务时后端会拒绝 */
  cancel: (taskNo: string) => http.post<void>(`/tasks/${encodeURIComponent(taskNo)}/cancel`),

  /** 批量取消：逐条执行单条取消规则，返回成功/失败明细 */
  cancelBatch: (taskNos: string[]) => http.post<BatchCancelResult>('/tasks/cancel-batch', { codes: taskNos }),

  /** 表格导入：dryRun=true 只校验不落库；remark 会写入建单批次 */
  importExcel: (file: File, dryRun: boolean, remark?: string) => {
    const form = new FormData()
    form.append('file', file)
    return http.post<TaskImportResult>('/tasks/import', form, {
      params: { dryRun, remark: remark || undefined },
      headers: { 'Content-Type': 'multipart/form-data' }
    })
  },

  /** 导入模板下载（xlsx） */
  downloadImportTemplate: () =>
    http.download('/tasks/import/template').then(() => undefined)
}

/** 中控地图「今日任务统计」（P14 右侧面板） */
export const taskStatsApi = {
  today: () => http.get<TaskStats>('/tasks/stats/today'),
  /** 任务池顶部统计：只统计今日入池，不跟随筛选条件 */
  pool: () => http.get<TaskPoolStats>('/tasks/stats/pool')
}

/** 手动建单批次（P02） */
export const importBatchApi = {
  page: (q: ImportBatchQuery) => http.get<PageResult<ImportBatch>>('/tasks/batches', { ...q }),

  create: (body: ImportBatchSaveReq) => http.post<ImportBatch>('/tasks/batches', body)
}

/** 机器人任务（P15） */
export const robotTaskApi = {
  page: (q: RobotTaskQuery) => http.get<PageResult<RobotTaskVO>>('/robot-tasks', { ...q }),

  /** 状态动作：挂起 / 恢复 / 重派（带 robotCode）/ 人工完成 / 人工取消 / 异常；人工收尾需先挂起 */
  act: (id: number, body: RobotTaskActionReq) => http.patch<void>(`/robot-tasks/${id}`, body),

  /** 批量动作：挂起 / 恢复 / 人工完成 / 人工取消（两者仅对已挂起生效），逐条独立处理 */
  batchAct: (body: { ids: number[]; status: string; remark?: string }) =>
    http.post<{
      total: number
      successCount: number
      failCount: number
      failures: { id: number; taskNo?: string; reason: string }[]
    }>('/robot-tasks/batch-action', body)
}

/** 作业日志（P03） */
export const jobLogApi = {
  page: (q: JobLogQuery) => http.get<PageResult<JobLogRow>>('/job-logs', { ...q })
}
