<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { importBatchApi, taskApi } from '@/api/task'
import { locationApi } from '@/api/location'
import { TASK_TYPE_OPTIONS } from '@/types/domain'
import type { ImportBatch, Location, TaskImportResult } from '@/types/domain'

/* ---------------- 建单入口弹窗 ---------------- */
/** 两种建单方式都走弹窗：主区域留给批次列表，避免两个表单把列表挤成半宽 */
const importDialog = ref(false)
const singleDialog = ref(false)

/** 打开 Excel 导入：每次重置校验态与文件，避免沿用上一次的结果 */
function openImport() {
  importFile.value = null
  importPreview.value = null
  imported.value = null
  validated.value = false
  batch.rowCount = 0
  batch.okCount = 0
  batch.failCount = 0
  batch.dupCount = 0
  batch.remark = ''
  importDialog.value = true
}

/** 打开手工建单：保留任务类型与库位，便于连续补单 */
function openSingle() {
  single.deadlineTime = ''
  single.externalNo = ''
  single.remark = ''
  singleDialog.value = true
}

/* ---------------- 新建批次 ---------------- */
/** 建单方式只有 Excel 导入；「手工逐条」直接建单，不产生批次 */
const BATCH_STATUS = ['已完成', '部分失败', '失败']

const batch = reactive({
  mode: 'Excel 导入',
  rangeText: '',
  rowCount: 0,
  okCount: 0,
  failCount: 0,
  dupCount: 0,
  remark: ''
})

const validated = ref(false)

function onBatchInput() {
  validated.value = false
}

/* ---------------- 手工逐条建单 ---------------- */
const locations = ref<Location[]>([])
const single = reactive({
  taskType: '整箱出库',
  locationCode: '',
  /** 目标库位（放货点）：移库 / 补货等需要落地时填写 */
  targetLocationCode: '',
  /** 承载单位：整箱走 K200 等箱式机型，整托需重载机型（如 K1000） */
  cargoType: '整箱',
  /** 单件重量 kg（单位随承载单位） */
  unitWeightKg: undefined as number | undefined,
  /** 规格：箱规 / 托盘尺寸 */
  spec: '',
  boxCount: 1,
  /** 人工建单默认普通优先级：现场补单按常规排位，紧急插单需显式选择 */
  priority: '普通',
  /** 截止时间：非必填，上游没给就留空，任务池对应单元格不显示 */
  deadlineTime: '',
  externalNo: '',
  remark: ''
})
const singleBusy = ref(false)

const TASK_TYPES = [...TASK_TYPE_OPTIONS]

async function loadLocations() {
  try {
    const data = await locationApi.page({ page: 1, size: 500 })
    locations.value = data.records
  } catch {
    locations.value = []
  }
}

async function createSingle() {
  if (!single.taskType) {
    ElMessage.warning('请选择任务类型')
    return
  }
  if (!single.locationCode) {
    ElMessage.warning('请选择起点库位')
    return
  }
  if (!single.targetLocationCode) {
    ElMessage.warning('请选择终点库位')
    return
  }
  if (single.targetLocationCode === single.locationCode) {
    ElMessage.warning('终点库位不能与起点库位相同')
    return
  }
  singleBusy.value = true
  try {
    const t = await taskApi.create({
      source: '人工建单',
      taskType: single.taskType,
      locationCode: single.locationCode,
      targetLocationCode: single.targetLocationCode || undefined,
      cargoType: single.cargoType,
      unitWeightKg: single.unitWeightKg,
      spec: single.spec || undefined,
      boxCount: single.boxCount,
      priority: single.priority,
      deadlineTime: single.deadlineTime || undefined,
      externalNo: single.externalNo || undefined,
      remark: single.remark || undefined
    })
    ElMessage.success(`已创建任务 ${t.taskNo}`)
    singleDialog.value = false
    single.deadlineTime = ''
    single.externalNo = ''
    single.remark = ''
    single.unitWeightKg = undefined
    single.spec = ''
    // 优先级复位到默认「普通」，避免下一单沿用上一单的紧急标记
    single.priority = '普通'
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
    const r = await taskApi.importExcel(importFile.value, false, batch.remark)
    imported.value = r
    const head = `批次 ${r.batchNo}：生成 ${r.okCount} 条任务`
    const tail = `${r.failCount ? `，失败 ${r.failCount} 行` : ''}${r.dupCount ? `，重复拦截 ${r.dupCount} 行` : ''}`
    if (r.failCount > 0 || r.dupCount > 0) {
      // 有未入库的行时用警示提示，并把首条原因直接带出来，不用再回表找
      const first = r.errors?.[0]?.message
      ElMessage.warning(`${head}${tail}${first ? `；首个原因：${first}` : ''}`)
    } else {
      ElMessage.success(head)
    }
    // 整批已落库，关掉弹窗回到批次列表看结果
    importDialog.value = false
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
          <b>两种建单方式：</b>「Excel 导入」点「Excel 导入生成任务」打开弹窗，选择本地表格文件（.xlsx / .xls / .csv）解析，可先下载导入模板；
          「手工逐条」点「手工逐条建单」打开弹窗，单笔录入，需选起点库位与终点库位。<br />
          <b>Excel 导入流程：</b>选文件 → 提交校验（只校验不落库，逐行给出错误行号与原因）→ 生成任务（落库并生成导入批次）。
          表头需含「任务类型」「作业库位」「目标库位」（分别对应起点库位、终点库位），其余列可空；单批上限 500 行，已存在的 WCS 订单号按重复拦截处理。<br />
          <b>单号规则：</b><code>WCS + 任务类型缩写 + 8 位日期 + 5 位流水</code>，如整箱出库
          <code>WCSCK2026120800001</code>；缩写 CK 整箱出库 / RK 整箱入库 / CP 整托出库 / RP 整托入库 /
          DM 单品拆码垛 / HM 混合拆码垛 / BX 整箱移库 / PX 整托移库 / TB 定向供包投线。
          单号留空由系统按当天同类型流水自动生成。<br />
          <b>口径：</b>优先级留空按「普通」；起点库位必填、终点库位必填且不能相同；每个批次都会留痕（提交 / 通过 / 失败 / 重复拦截）。<br />
          <b>整箱 / 整托：</b>承载单位决定可派机型——整箱可由 K200 等箱式机型承接，整托需 K1000 等重载机型；选整托后下面「件数」的单位变为「托」。<br />
          <b>任务类型：</b>可选 {{ TASK_TYPES.join(' / ') }}，与上游可下发范围一致；起点库位为取货点、终点库位为放货点，两者都必填。<br />
          <b>终点库位与重量：</b>终点库位默认由上游下发具体值；重量也由上游填写，非必填。
          一趟任务全部带重量时才按「重不压轻」码垛（重件在下层），缺重量则不执行该规则。<br />
          <b>结果说明与备注的区别：</b>「结果说明」由系统按导入结果自动汇总（失败 / 重复行的行号与原因，人工不可改）；
          「备注」是建单人自己填的说明（如来源单据、交接人），两者分开存储、互不覆盖。
        </PageTip></h1>
    </div>

    <!-- 建单入口：两个按钮各开一个弹窗，主区域留给批次列表 -->
    <div class="card">
      <div class="entry-bar">
        <div class="entry-left">
          <el-button v-perm="'BTN:P02:IMPORT'" type="primary" @click="openImport">Excel 导入生成任务</el-button>
          <el-button v-perm="'BTN:P02:CREATE'" @click="openSingle">手工逐条建单</el-button>
        </div>
        <span class="sub">导入会生成建单批次；手工建单直接入池，不产生批次</span>
      </div>
    </div>

    <!-- Excel 导入弹窗 -->
    <el-dialog v-model="importDialog" title="Excel 导入生成任务" width="720px" destroy-on-close>
      <el-form label-width="96px" label-position="left" size="default">
        <el-form-item label="源文件" required>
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
        <div class="form-grid">
          <el-form-item label="提交行数">
            <span v-if="importPreview" class="mono">{{ importPreview.rowCount }} 行（来自文件）</span>
            <span v-else class="sub">选择文件后点「提交校验」自动统计</span>
          </el-form-item>
          <el-form-item label="校验结果">
            <span v-if="!importPreview && !validated" class="sub">尚未校验</span>
            <span v-else class="sub">
              通过 <b class="okn">{{ batch.okCount }}</b> · 失败 {{ batch.failCount }} · 重复拦截 {{ batch.dupCount }}
            </span>
          </el-form-item>
        </div>
        <el-form-item label="备注">
          <el-input v-model="batch.remark" maxlength="255" placeholder="选填，记录来源单据或交接人" />
        </el-form-item>
      </el-form>

      <!-- 表格导入的错误明细：只列失败 / 重复行，便于按行号回表修改 -->
      <div v-if="importPreview?.errors?.length" class="err-box">
        <div class="err-hd">
          <span>校验明细（{{ importPreview.errors.length }} 行需处理）</span>
          <span class="sub">按行号回到表格修改后重新校验</span>
        </div>
        <el-table :data="importPreview.errors" border size="small" max-height="220">
          <el-table-column prop="rowNo" label="行号" width="70" align="center" />
          <el-table-column prop="message" label="原因" min-width="240" show-overflow-tooltip />
        </el-table>
      </div>

      <template #footer>
        <span class="dlg-foot-tip">
          <template v-if="imported?.batchNo">已生成批次 <span class="mono">{{ imported.batchNo }}</span></template>
        </span>
        <el-button @click="importDialog = false">取消</el-button>
        <el-button v-perm="'BTN:P02:CREATE'" :loading="checking" @click="checkImport">提交校验</el-button>
        <el-button v-perm="'BTN:P02:CREATE'" type="primary" :loading="importing" :disabled="!validated" @click="confirmImport">
          生成任务
        </el-button>
      </template>
    </el-dialog>

    <!-- 手工逐条建单弹窗 -->
    <el-dialog v-model="singleDialog" title="手工逐条建单" width="720px" destroy-on-close>
      <div class="single-head">
        <span class="sub">来源记为「人工建单」；任务类型、起点库位、终点库位必填</span>
      </div>
      <el-form label-width="96px" label-position="left">
        <el-form-item label="任务类型" required>
          <el-select v-model="single.taskType" placeholder="请选择任务类型" style="width: 100%">
            <el-option v-for="t in TASK_TYPES" :key="t" :label="t" :value="t" />
          </el-select>
        </el-form-item>
        <div class="form-grid">
          <el-form-item label="起点库位" required>
            <el-select v-model="single.locationCode" filterable placeholder="选择起点库位（取货点）" style="width: 100%">
              <el-option
                v-for="l in locations"
                :key="l.code"
                :label="`${l.code}（${l.warehouseCode || '—'} / ${l.zoneCode}）`"
                :value="l.code"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="终点库位" required>
            <el-select v-model="single.targetLocationCode" filterable placeholder="选择终点库位（放货点）" style="width: 100%">
              <el-option
                v-for="l in locations"
                :key="l.code"
                :label="`${l.code}（${l.warehouseCode || '—'} / ${l.zoneCode}）`"
                :value="l.code"
              />
            </el-select>
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="整箱/整托">
            <el-radio-group v-model="single.cargoType">
              <el-radio-button value="整箱">整箱</el-radio-button>
              <el-radio-button value="整托">整托</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="件数">
            <el-input-number v-model="single.boxCount" :min="1" :max="999" />
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="优先级">
            <el-radio-group v-model="single.priority">
              <el-radio-button value="普通">普通</el-radio-button>
              <el-radio-button value="紧急">紧急</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="单件重量">
            <el-input-number
              v-model="single.unitWeightKg"
              :min="0.01"
              :max="99999"
              :precision="2"
              :controls="false"
              placeholder="选填 kg"
              style="width: 130px"
            />
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="规格">
            <el-input
              v-model="single.spec"
              maxlength="64"
              :placeholder="single.cargoType === '整托' ? '如 1200×1000×1200' : '如 600×400×300'"
            />
          </el-form-item>
          <el-form-item label="deadline">
            <el-date-picker
              v-model="single.deadlineTime"
              type="datetime"
              placeholder="选填"
              value-format="YYYY-MM-DD HH:mm:ss"
              style="width: 100%"
            />
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="外部单号">
            <el-input v-model="single.externalNo" placeholder="选填，上游单据号" />
          </el-form-item>
          <el-form-item label="备注">
            <el-input v-model="single.remark" placeholder="选填" />
          </el-form-item>
        </div>
      </el-form>
      <div class="dlg-tip">
        整箱由 K200 等箱式机型承接，整托需 K1000 等重载机型；单件重量不填则不执行「重不压轻」码垛。
      </div>
      <template #footer>
        <el-button @click="singleDialog = false">取消</el-button>
        <el-button v-perm="'BTN:P02:CREATE'" type="primary" :loading="singleBusy" @click="createSingle">生成任务</el-button>
      </template>
    </el-dialog>

    <div class="card" style="margin-top: 12px">
        <div class="card-head">
        <h2>建单批次</h2>
        <span class="hint">共 {{ total }} 个批次</span>
      </div>
      <div class="filter-bar" @keyup.enter="search">
        <el-input v-model="query.keyword" maxlength="64" placeholder="批次号 / 范围" clearable style="width: 200px" />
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
        <el-table-column prop="rangeText" label="源文件 / 订单范围" min-width="170" show-overflow-tooltip />
        <el-table-column prop="rowCount" label="提交行数" width="90" align="right" />
        <el-table-column prop="okCount" label="通过" width="70" align="right" />
        <el-table-column prop="failCount" label="失败" width="70" align="right" />
        <el-table-column prop="dupCount" label="重复拦截" width="90" align="right" />
        <el-table-column label="批次状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="batchStatusType(row.status)">{{ row.status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="结果说明 / 失败原因" min-width="260" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.failReason" :class="{ 'rs-fail': row.failCount > 0 }">{{ row.failReason }}</span>
            <span v-else class="sub">—</span>
          </template>
        </el-table-column>
        <el-table-column label="备注" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.remark">{{ row.remark }}</span>
            <span v-else class="sub">—</span>
          </template>
        </el-table-column>
        <el-table-column label="生成时间" width="140">
          <template #default="{ row }">{{ fmt(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column prop="operator" label="操作人" width="90" />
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
.okn { color: #00b42a; }
/* 批次列表：有失败行的原因用警示色，和人工备注区分开 */
.rs-fail { color: #f53f3f; }

/* 建单入口条：两个按钮 + 一句口径说明 */
.entry-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 12px 16px;
}
.entry-left { display: flex; gap: 8px; }

/* 弹窗内：头部提示、底部左侧说明 */
.single-head { padding: 0 0 10px; font-size: 12px; }
.dlg-foot-tip { margin-right: auto; font-size: 12px; color: var(--wcs-sub); }
.dlg-tip {
  padding: 8px 0 0;
  font-size: 12px;
  line-height: 1.7;
  color: var(--wcs-sub);
}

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
