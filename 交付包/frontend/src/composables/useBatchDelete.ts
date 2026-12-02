import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'

/** 批量删除返回体：与后端 BatchDeleteReq.Result 对齐 */
export interface BatchDeleteFail {
  code: string
  reason: string
}

export interface BatchDeleteResult {
  total: number
  successCount: number
  failCount: number
  failures: BatchDeleteFail[]
}

/**
 * 批量删除通用逻辑：勾选 → 二次确认 → 调用接口 → 回显成功/失败明细。
 * - keyOf：从行对象取删除主键（默认取 code，id 主键的页面传 (r) => String(r.id)）
 * - labelOf：确认框里展示的名称（默认取 code）
 */
export function useBatchDelete<T>(options: {
  api: (codes: string[]) => Promise<BatchDeleteResult>
  keyOf?: (row: T) => string
  labelOf?: (row: T) => string
  name: string
  onDone?: () => void | Promise<void>
}) {
  const selection = ref<T[]>([]) as { value: T[] }
  const deleting = ref(false)
  const lastResult = ref<BatchDeleteResult | null>(null)

  const keyOf = options.keyOf ?? ((row: T) => (row as unknown as { code: string }).code)
  const labelOf = options.labelOf ?? keyOf

  const selectedCount = computed(() => selection.value.length)

  function onSelectionChange(rows: T[]) {
    selection.value = rows
  }

  async function batchDelete() {
    if (!selection.value.length) {
      ElMessage.warning(`请先勾选要删除的${options.name}`)
      return
    }
    const labels = selection.value.map(labelOf)
    const preview = labels.slice(0, 3).join('、')
    const more = labels.length > 3 ? ` 等 ${labels.length} 条` : ''
    try {
      await ElMessageBox.confirm(
        `确认删除 ${labels.length} 条${options.name}（${preview}${more}）？被引用的记录会逐条失败并提示原因，其余照常删除。`,
        `批量删除${options.name}`,
        { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
      )
    } catch {
      return
    }
    deleting.value = true
    try {
      const res = await options.api(selection.value.map(keyOf))
      lastResult.value = res
      if (res.failCount > 0) {
        const first = res.failures[0]
        ElMessage.warning(
          `成功 ${res.successCount} 条，失败 ${res.failCount} 条；首个失败：${first?.code} ${first?.reason}`
        )
      } else {
        ElMessage.success(`已删除 ${res.successCount} 条${options.name}`)
      }
      selection.value = []
      await options.onDone?.()
    } catch {
      /* 提示已弹出 */
    } finally {
      deleting.value = false
    }
  }

  return { selection, selectedCount, onSelectionChange, batchDelete, deleting, lastResult }
}
