<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { importBatchApi, taskApi } from '@/api/task'
import { locationApi } from '@/api/location'
import type { ImportBatch, Location, TaskImportResult } from '@/types/domain'

/* ---------------- 新建批次 ---------------- */
/** 批次方式只有两种（与后端校验一致）；「手工逐条」直接建单，不产生批次 */
const MODES = ['订单生成', 'Excel 导入']
const BATCH_STATUS = ['已完成', '部分失败', '失败']

const batch = reactive({
  mode: '订单生成',
  rangeText: '',
  rowCount: 0,
  okCount: 0,
  failCount: 0,
  dupCount: 0,
  remark: ''
})

const validated = ref(false)
const submitting = ref(false)

/** 批次校验（订单生成）：单批上限 500 行，必须写订单范围；Excel 导入走文件校验，不走这里 */
function validateBatch() {
  if (!batch.rangeText.trim()) {
    ElMessage.warning('请填写订单范围')
    return
  }
  if (!batch.rowCount || batch.rowCount < 1) {
    ElMessage.warning('提交行数至少 1 行')
    return
  }
  if (batch.rowCount > 500) {
    ElMessage.warning('单批上限 500 行，请拆分后重新导入')
    return
  }
  batch.okCount = batch.rowCount
  batch.failCount = 0
  batch.dupCount = 0
  validated.value = true
  ElMessage.success(`校验通过 ${batch.rowCount} 行，可提交生成`)
}

async function saveBatch() {
  if (!validated.value) {
    ElMessage.warning('请先提交校验')
    return
  }
  submitting.value = true
  try {
    const b = await importBatchApi.create({
      mode: batch.mode,
      rangeText: batch.rangeText.trim(),
      rowCount: batch.rowCount,
      okCount: batch.okCount,
      failCount: batch.failCount,
      dupCount: batch.dupCount,
      remark: batch.remark || undefined
    })
    ElMessage.success(`批次 ${b.batchNo} 已生成`)
    batch.rangeText = ''
    batch.rowCount = 0
    batch.remark = ''
    validated.value = false
    await loadBatches()
  } catch {
    /* 提示已弹出 */
  } finally {
    submitting.value = false
  }
}

function onBatchInput() {
  validated.value = false
}

/* ---------------- 手工逐条建单 ---------------- */
const locations = ref<Location[]>([])
const single = reactive({
  taskType: '拣货出库',
  locationCode: '',
  boxCount: 1,
  priority: '中',
  /** 截止时间：非必填，上游没给就留空，任务池对应单元格不显示 */
  deadlineTime: '',
  externalNo: '',
  remark: ''
})
const singleBusy = ref(false)

const TASK_TYPES = ['拣货出库', '补货入库', '空箱回收']

async function loadLocations() {
  try {
    const data = await locationApi.page({ page: 1, size: 500 })
    locations.value = data.records
  } catch {
    locations.value = []
  }
}

async function createSingle() {
  if (!single.locationCode) {
    ElMessage.warning('请选择作业库位')
    return
  }
  singleBusy.value = true
  try {
    const t = await taskApi.create({
      source: '人工建单',
      taskType: single.taskType,
      locationCode: single.locationCode,
      boxCount: single.boxCount,
      priority: single.priority,
      deadlineTime: single.deadlineTime || undefined,
      externalNo: single.externalNo || undefined,
      remark: single.remark || undefined
    })
    ElMessage.success(`已创建任务 ${t.taskNo}`)
    single.deadlineTime = ''
    single.externalNo = ''
    single.remark = ''
  } catch {
    /* 提示已弹出 */
  } finally {
    singleBusy.value = false
  }
}

/* ---------------- 表格导入（Excel 导入模式） ---------------- */
const importFile = ref<File | null>(null)
const uploadEmpty = ref(true)
/** 校验结果：dryRun 返回的统计与逐行错误 */
const importPreview = ref<TaskImportResult | null>(null)
const imported = ref<TaskImportResult | null>(null)
const checking = ref(false)
const importing = ref(false)

function onFileChange(file: { raw?: File; name: string }) {
  importFile.value = file.raw ?? null
  uploadEmpty.value = false
  batch.rangeText = file.name
  batch.rowCount = 0
  importPreview.value = null
  imported.value = null
  validated.value = false
  onBatchInput()
}

function onFileRemove() {
  importFile.value = null
  uploadEmpty.value = true
  batch.rangeText = ''
  batch.rowCount = 0
  importPreview.value = null
  imported.value = null
  validated.value = false
  onBatchInput()
}

/** 下载导入模板：表头 + 示例行 + 填写说明 */
async function downloadTemplate() {
  try {
    await taskApi.downloadImportTemplate()
    ElMessage.success('模板已开始下载')
  } catch {
    /* 提示已弹出 */
  }
}

/** 提交校验：dryRun 解析并逐行校验，不落库 */
async function checkImport() {
  if (!importFile.value) {
    ElMessage.warning('请先选择要导入的表格文件')
    return
  }
  checking.value = true
  try {
    const r = await taskApi.importExcel(importFile.value, true)
    importPreview.value = r
    batch.rowCount = r.rowCount
    batch.okCount = r.okCount
    batch.failCount = r.failCount
    batch.dupCount = r.dupCount
    validated.value = r.rowCount > 0
    if (r.rowCount === 0) {
      ElMessage.warning('表格没有数据行，请按模板填写后重试')
    } else if (r.failCount === 0 && r.dupCount === 0) {
      ElMessage.success(`校验通过 ${r.okCount} 行，可生成任务`)
    } else {
      ElMessage.warning(`通过 ${r.okCount} 行，失败 ${r.failCount} 行，重复拦截 ${r.dupCount} 行`)
    }
  } catch {
    importPreview.value = null
    validated.value = false
  } finally {
    checking.value = false
  }
}

/** 正式导入：写入任务池并生成批次 */
async function confirmImport() {
  if (!importFile.value) {
    ElMessage.warning('请先选择要导入的表格文件')
    return
  }
  if (!validated.value) {
    ElMessage.warning('请先提交校验')
    return
  }
  importing.value = true
  try {
    const r = await taskApi.importExcel(importFile.value, false)
    imported.value = r
    ElMessage.success(
      `批次 ${r.batchNo}：生成 ${r.okCount} 条任务${r.failCount ? `，失败 ${r.failCount} 行` : ''}${
        r.dupCount ? `，重复拦截 ${r.dupCount} 行` : ''
      }`
    )
    await loadBatches()
  } catch {
    /* 提示已弹出 */
  } finally {
    importing.value = false
  }
}

/* ---------------- 批次列表 ---------------- */
const loading = ref(false)
const batches = ref<ImportBatch[]>([])
const total = ref(0)
const query = reactive({ keyword: '', mode: '', status: '', page: 1, size: 20 })

async function loadBatches() {
  loading.value = true
  try {
    const data = await importBatchApi.page({ ...query })
    batches.value = data.records
    total.value = data.total
  } catch {
    batches.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  loadBatches()
}

const fmt = (t?: string) => (t ? t.replace('T', ' ').slice(0, 16) : '—')

function batchStatusType(s: string) {
  if (s === '已完成') return 'success'
  if (s === '部分失败') return 'warning'
  if (s === '失败') return 'danger'
  return 'info'
}

onMounted(async () => {
  await Promise.all([loadBatches(), loadLocations()])
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>手动建单
        <PageTip :width="560">
          <b>三种建单方式：</b>「订单生成」按订单范围批量生成；「Excel 导入」选择本地表格文件（.xlsx / .xls / .csv）解析，
          可先下载导入模板；「手工逐条」单笔录入。<br />
          <b>Excel 导入流程：</b>选文件 → 提交校验（只校验不落库，逐行给出错误行号与原因）→ 生成任务（落库并生成导入批次）。
          表头需含「任务类型」「作业库位」，其余列可空；单批上限 500 行，已存在的 WCS 订单号按重复拦截处理。<br />
          <b>口径：</b>截止时间非必填，留空表示上游未指定；每个批次都会留痕（提交 / 通过 / 失败 / 重复拦截）。
        </PageTip></h1>
    </div>

    <div class="grid2">
      <div class="card">
        <div class="card-head">
          <h2>新建批次</h2>
          <span class="hint">单批上限 500 行</span>
        </div>
        <div style="padding: 0 16px 16px">
          <el-form label-width="96px" label-position="left" size="default">
            <el-form-item label="建单方式">
              <el-radio-group v-model="batch.mode" @change="onBatchInput">
                <el-radio-button v-for="m in MODES" :key="m" :value="m">{{ m }}</el-radio-button>
              </el-radio-group>
            </el-form-item>
            <template v-if="batch.mode === '订单生成'">
              <el-form-item label="订单范围">
                <el-input
                  v-model="batch.rangeText"
                  placeholder="如 WCS-0028 ~ WCS-0040"
                  @input="onBatchInput"
                />
              </el-form-item>
              <el-form-item label="提交行数">
                <el-input-number v-model="batch.rowCount" :min="0" :max="500" @change="onBatchInput" />
                <span class="sub" style="margin-left: 10px">按订单范围生成的订单条数</span>
              </el-form-item>
            </template>

            <template v-else>
              <el-form-item label="源文件">
                <div class="up">
                  <el-upload
                    :auto-upload="false"
                    :show-file-list="false"
                    accept=".xlsx,.xls,.csv"
                    :on-change="onFileChange"
                  >
                    <el-button>选择本地文件</el-button>
                  </el-upload>
                  <el-button link type="primary" @click="downloadTemplate">下载导入模板</el-button>
                </div>
                <div class="up-tip">
                  <span v-if="importFile" class="fname">
                    <span class="mono">{{ importFile.name }}</span>
                    <span class="sub"> · {{ (importFile.size / 1024).toFixed(1) }} KB</span>
                    <el-button link type="danger" @click="onFileRemove">移除</el-button>
                  </span>
                  <span v-else class="sub">支持 .xlsx / .xls / .csv，按模板每行一条任务，单批上限 500 行</span>
                </div>
              </el-form-item>
              <el-form-item label="提交行数">
                <span v-if="importPreview" class="mono">{{ importPreview.rowCount }} 行（来自文件）</span>
                <span v-else class="sub">选择文件后点「提交校验」自动统计</span>
              </el-form-item>
            </template>

            <el-form-item label="备注">
              <el-input v-model="batch.remark" placeholder="选填，记录来源单据或交接人" />
            </el-form-item>
            <el-form-item label="校验结果">
              <span v-if="!importPreview && !validated" class="sub">尚未校验</span>
              <span v-else-if="batch.mode === '订单生成'" class="sub">
                通过 <b class="okn">{{ batch.okCount }}</b> · 失败 {{ batch.failCount }} · 重复拦截 {{ batch.dupCount }}
              </span>
              <span v-else class="sub">
                通过 <b class="okn">{{ batch.okCount }}</b> · 失败 {{ batch.failCount }} · 重复拦截 {{ batch.dupCount }}
                <template v-if="imported?.batchNo"> · 已生成批次 {{ imported.batchNo }}</template>
              </span>
            </el-form-item>
            <el-form-item>
              <template v-if="batch.mode === '订单生成'">
                <el-button @click="validateBatch">提交校验</el-button>
                <el-button type="primary" :loading="submitting" :disabled="!validated" @click="saveBatch">
                  保存批次
                </el-button>
              </template>
              <template v-else>
                <el-button :loading="checking" @click="checkImport">提交校验</el-button>
                <el-button type="primary" :loading="importing" :disabled="!validated" @click="confirmImport">
                  生成任务
                </el-button>
              </template>
            </el-form-item>
          </el-form>

          <!-- 表格导入的错误明细：只列失败 / 重复行，便于按行号回表修改 -->
          <div v-if="batch.mode === 'Excel 导入' && importPreview?.errors?.length" class="err-box">
            <div class="err-hd">
              <span>校验明细（{{ importPreview.errors.length }} 行需处理）</span>
              <span class="sub">按行号回到表格修改后重新校验</span>
            </div>
            <el-table :data="importPreview.errors" border size="small" max-height="220">
              <el-table-column prop="rowNo" label="行号" width="70" align="center" />
              <el-table-column prop="message" label="原因" min-width="240" show-overflow-tooltip />
            </el-table>
          </div>
        </div>
      </div>

      <div class="card">
        <div class="card-head">
          <h2>手工逐条建单</h2>
          <span class="hint">来源记为「人工建单」</span>
        </div>
        <div style="padding: 0 16px 16px">
          <el-form label-width="96px" label-position="left">
            <el-form-item label="任务类型">
              <el-select v-model="single.taskType" style="width: 100%">
                <el-option v-for="t in TASK_TYPES" :key="t" :label="t" :value="t" />
              </el-select>
            </el-form-item>
            <el-form-item label="作业库位">
              <el-select v-model="single.locationCode" filterable placeholder="选择作业库位" style="width: 100%">
                <el-option
                  v-for="l in locations"
                  :key="l.code"
                  :label="`${l.code}（${l.warehouseCode || '—'} / ${l.zoneCode}）`"
                  :value="l.code"
                />
              </el-select>
            </el-form-item>
            <el-form-item label="箱数">
              <el-input-number v-model="single.boxCount" :min="1" :max="999" />
              <el-radio-group v-model="single.priority" style="margin-left: 14px">
                <el-radio-button value="高">高</el-radio-button>
                <el-radio-button value="中">中</el-radio-button>
                <el-radio-button value="低">低</el-radio-button>
              </el-radio-group>
            </el-form-item>
            <el-form-item label="截止时间">
              <el-date-picker
                v-model="single.deadlineTime"
                type="datetime"
                placeholder="选填，上游未指定可留空"
                value-format="YYYY-MM-DD HH:mm:ss"
                style="width: 100%"
              />
            </el-form-item>
            <el-form-item label="外部单号">
              <el-input v-model="single.externalNo" placeholder="选填，上游单据号" />
            </el-form-item>
            <el-form-item label="备注">
              <el-input v-model="single.remark" placeholder="选填" />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" :loading="singleBusy" @click="createSingle">生成任务</el-button>
            </el-form-item>
          </el-form>
        </div>
      </div>
    </div>

    <div class="card" style="margin-top: 12px">
        <div class="card-head">
        <h2>建单批次</h2>
        <span class="hint">共 {{ total }} 个批次</span>
      </div>
      <div class="filter-bar" @keyup.enter="search">
        <el-input v-model="query.keyword" placeholder="批次号 / 范围" clearable style="width: 200px" />
        <el-select v-model="query.mode" placeholder="建单方式：全部" clearable style="width: 140px">
          <el-option v-for="m in MODES" :key="m" :label="m" :value="m" />
        </el-select>
        <el-select v-model="query.status" placeholder="批次状态：全部" clearable style="width: 140px">
          <el-option v-for="s in BATCH_STATUS" :key="s" :label="s" :value="s" />
        </el-select>
        <el-button @click="search">查询</el-button>
      </div>

      <el-table v-loading="loading" :data="batches" border>
        <el-table-column label="批次号" width="150">
          <template #default="{ row }"><span class="mono">{{ row.batchNo }}</span></template>
        </el-table-column>
        <el-table-column prop="mode" label="建单方式" width="110" />
        <el-table-column prop="rangeText" label="源文件 / 订单范围" min-width="200" show-overflow-tooltip />
        <el-table-column prop="rowCount" label="提交行数" width="90" align="right" />
        <el-table-column prop="okCount" label="通过" width="80" align="right" />
        <el-table-column prop="failCount" label="失败" width="80" align="right" />
        <el-table-column prop="dupCount" label="重复拦截" width="90" align="right" />
        <el-table-column label="生成时间" width="140">
          <template #default="{ row }">{{ fmt(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column prop="operator" label="操作人" width="90" />
        <el-table-column label="批次状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="batchStatusType(row.status)">{{ row.status }}</el-tag>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.size"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          small
          @current-change="loadBatches"
          @size-change="search"
        />
      </div>
    </div>
  </div>
</template>

<style scoped>
.grid2 {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 12px;
  align-items: start;
}
@media (max-width: 1200px) {
  .grid2 { grid-template-columns: 1fr; }
}
.okn { color: #00b42a; }

/* 表格导入：选择文件 + 模板下载同一行，文件名独立一行显示 */
.up { display: flex; align-items: center; gap: 12px; }
.up :deep(.el-upload) { display: inline-flex; }
.up-tip { margin-top: 6px; font-size: 12px; line-height: 1.6; }
.fname { display: inline-flex; align-items: center; gap: 4px; }
.fname .el-button { margin-left: 6px; }
.err-box { margin-top: 4px; }
.err-hd {
  display: flex; align-items: baseline; justify-content: space-between;
  padding: 6px 2px; font-size: 12px; color: #4e5969;
}
</style>
