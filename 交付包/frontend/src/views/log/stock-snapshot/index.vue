<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { stockSnapshotApi } from '@/api/stockSnapshot'
import type { StockSnapshot, StockSnapshotConfig } from '@/types/domain'

const loading = ref(false)
const rows = ref<StockSnapshot[]>([])
const total = ref(0)
const range = ref<[string, string] | null>(null)
const generating = ref(false)

const query = reactive({ page: 1, size: 20 })

/** 定时配置：是否启用、每天几点生成、保留天数 */
const config = reactive<StockSnapshotConfig>({
  enabled: false,
  generateTime: '02:00',
  keepDays: 30
})
const savingConfig = ref(false)

async function load() {
  loading.value = true
  try {
    const data = await stockSnapshotApi.page({
      ...query,
      start: range.value?.[0] || undefined,
      end: range.value?.[1] || undefined
    })
    rows.value = data.records
    total.value = data.total
  } catch {
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

async function loadConfig() {
  try {
    Object.assign(config, await stockSnapshotApi.getConfig())
  } catch {
    /* 提示已弹出 */
  }
}

function search() {
  query.page = 1
  load()
}

function reset() {
  range.value = null
  query.page = 1
  load()
}

/** 立即生成一份快照（同一天覆盖） */
async function generateNow() {
  generating.value = true
  try {
    const s = await stockSnapshotApi.generate()
    ElMessage.success(`已生成 ${s.snapshotDate} 的快照，共 ${s.rowCount} 条`)
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    generating.value = false
  }
}

async function download(row: StockSnapshot) {
  try {
    await stockSnapshotApi.download(row.id, row.fileName)
  } catch {
    /* 提示已弹出 */
  }
}

async function remove(row: StockSnapshot) {
  try {
    await ElMessageBox.confirm(
      `确认删除 ${row.snapshotDate} 的快照？删除后文件不可恢复。`,
      '删除快照',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await stockSnapshotApi.remove(row.id)
    ElMessage.success('已删除')
    await load()
  } catch {
    /* 提示已弹出 */
  }
}

async function saveConfig() {
  savingConfig.value = true
  try {
    Object.assign(config, await stockSnapshotApi.saveConfig({ ...config }))
    ElMessage.success('快照配置已保存')
  } catch {
    /* 提示已弹出 */
  } finally {
    savingConfig.value = false
  }
}

const fmtSize = (n?: number) => {
  if (!n) return '—'
  if (n < 1024) return `${n} B`
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)} KB`
  return `${(n / 1024 / 1024).toFixed(2)} MB`
}

const fmtTime = (t?: string) => (t ? t.replace('T', ' ').slice(0, 19) : '—')

onMounted(async () => {
  await Promise.all([load(), loadConfig()])
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>库存快照记录
        <PageTip :width="520">
          <b>作用：</b>库存每天按配置时间自动生成一份快照，保留为 xlsx 文件，可随时下载回看当时库存明细。<br />
          <b>定时配置：</b>可设置是否启用、每天几点生成、保留天数（0 表示不清理）；到达指定时间当天只生成一份。<br />
          <b>手动生成：</b>点「立即生成」马上导出一份当天快照；同一天重复生成会覆盖旧文件。<br />
          <b>与实时导出区别：</b>库存管理页的「导出库存快照」按当前筛选条件导出实时数据，不落记录、不影响定时快照。
        </PageTip></h1>
    </div>

    <!-- 定时配置 -->
    <div class="card cfg-card">
      <div class="cfg-row">
        <span class="cfg-label">自动生成</span>
        <el-switch v-model="config.enabled" active-text="启用" inactive-text="停用" />
        <span class="cfg-label">每天生成时间</span>
        <el-time-picker
          v-model="config.generateTime"
          format="HH:mm"
          value-format="HH:mm"
          placeholder="选择时间"
          :disabled="!config.enabled"
          style="width: 130px"
        />
        <span class="cfg-label">保留天数</span>
        <el-input v-model.number="config.keepDays" maxlength="4" style="width: 90px" :disabled="!config.enabled" />
        <span class="sub">天（0 表示不清理）</span>
        <el-button v-perm="'BTN:P32:EDIT'" type="primary" :loading="savingConfig" @click="saveConfig">保存配置</el-button>
        <el-button v-perm="'BTN:P32:CREATE'" :loading="generating" @click="generateNow">立即生成</el-button>
      </div>
      <div class="cfg-tip sub">
        当前：{{ config.enabled ? `每天 ${config.generateTime} 自动生成一份` : '未启用自动生成，仅支持手动生成' }}
      </div>
    </div>

    <div class="card">
      <div class="filter-bar">
        <el-date-picker
          v-model="range"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          style="width: 260px"
        />
        <el-button @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="rows" border style="width: 100%">
        <el-table-column prop="snapshotDate" label="快照日期" width="130" />
        <el-table-column label="生成时间" width="170">
          <template #default="{ row }">{{ fmtTime(row.generatedAt) }}</template>
        </el-table-column>
        <el-table-column prop="rowCount" label="记录条数" width="110" align="right" />
        <el-table-column label="文件大小" width="110" align="right">
          <template #default="{ row }">{{ fmtSize(row.fileSize) }}</template>
        </el-table-column>
        <el-table-column label="文件名" min-width="220" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="mono">{{ row.fileName }}</span>
          </template>
        </el-table-column>
        <el-table-column label="生成方式" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="row.triggerType === '定时' ? 'primary' : 'info'">{{ row.triggerType }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="operator" label="操作人" width="110" />
        <el-table-column label="操作" width="140" fixed="right">
          <template #default="{ row }">
            <el-button v-perm="'BTN:P32:EXPORT'" link type="primary" @click="download(row)">下载</el-button>
            <span class="op-divider">|</span>
            <el-button v-perm="'BTN:P32:DELETE'" link type="danger" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <div class="pan-empty">还没有快照记录，可点上方「立即生成」导出一份</div>
        </template>
      </el-table>

      <div class="pager">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.size"
          :total="total"
          :page-sizes="[20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          @current-change="load"
          @size-change="search"
        />
      </div>
    </div>
  </div>
</template>

<style scoped>
.cfg-card { padding: 14px 16px; }
.cfg-row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}
.cfg-label { font-size: 13px; color: var(--wcs-text); }
.cfg-tip { margin-top: 8px; }
.op-divider { color: var(--wcs-border); margin: 0 4px; }
</style>
