import { http } from './http'
import type { BatchDeleteResult } from '@/composables/useBatchDelete'
import type {
  ChargeRule,
  ChargeRuleQuery,
  ChargeRuleSaveReq,
  DispatchPolicy,
  PageResult
} from '@/types/domain'

/** 调度策略设置（P10）：参数键值整份读写 */
export const dispatchPolicyApi = {
  get: () => http.get<DispatchPolicy>('/policy/dispatch'),

  /** 保存并下发：WCS 参数落库，下一调度周期生效 */
  save: (items: Record<string, string>) => http.put<DispatchPolicy>('/policy/dispatch', { items }),

  /** 仅下发上位机策略：WCS 侧参数不改动 */
  pushUpper: (items: Record<string, string>) =>
    http.post<DispatchPolicy>('/policy/dispatch/push-upper', { items }),

  /** 恢复基线值：清空本仓自定义参数 */
  reset: () => http.post<DispatchPolicy>('/policy/dispatch/reset')
}

/** 智能充电配置（P13）：按机型维护的充电策略规则 */
export const chargeRuleApi = {
  page: (q: ChargeRuleQuery) => http.get<PageResult<ChargeRule>>('/charge-rules', { ...q }),

  detail: (ruleCode: string) => http.get<ChargeRule>(`/charge-rules/${encodeURIComponent(ruleCode)}`),

  create: (body: ChargeRuleSaveReq) => http.post<ChargeRule>('/charge-rules', body),

  update: (ruleCode: string, body: ChargeRuleSaveReq) =>
    http.put<ChargeRule>(`/charge-rules/${encodeURIComponent(ruleCode)}`, body),

  /** 启用 / 停用 */
  changeStatus: (ruleCode: string, status: string) =>
    http.patch<ChargeRule>(`/charge-rules/${encodeURIComponent(ruleCode)}/status`, { status }),

  remove: (ruleCode: string) => http.del<void>(`/charge-rules/${encodeURIComponent(ruleCode)}`),

  batchRemove: (codes: string[]) => http.post<BatchDeleteResult>('/charge-rules/batch-delete', { codes })
}
