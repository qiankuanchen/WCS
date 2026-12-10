<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { mapVersionApi } from '@/api/map'
import { robotApi } from '@/api/robot'
import { useWarehouses } from '@/composables/useOptions'
import type { MapVersion, Robot } from '@/types/domain'
import { useBatchDelete } from '@/composables/useBatchDelete'

const router = useRouter()
const loading = ref(false)
const rows = ref<MapVersion[]>([])
const query = reactive({ status: '' })
const keyword = ref('')
const { warehouses, currentWarehouse, currentWarehouseText } = useWarehouses()

/** 状态展示口径与原型一致：库里「生效 / 失效」，界面显示「有效 / 失效」 */
const statusText = (s?: string) => (s === '生效' ? '有效' : '失效')
const activeRow = computed(() => rows.value.find((r) => r.status === '生效'))

/** 列表搜索：按地图文件名 / 版本号过滤（原型顶部搜索框） */
const viewRows = computed(() => {
  const k = keyword.value.trim().toLowerCase()
  if (!k) return rows.value
  return rows.value.filter(
    (r) => (r.fileName || '').toLowerCase().includes(k) || (r.versionNo || '').toLowerCase().includes(k)
  )
})

async function load() {
  loading.value = true
  try {
    rows.value = await mapVersionApi.list({
      status: query.status || undefined
    })
  } catch {
    rows.value = []
  } finally {
    loading.value = false
  }
}

/* ---------------- 导入地图文件（拖拽 / 选择本地文件） ---------------- */
const FLOORS = ['1F 全场', '2F 全场', 'A 区', 'B 区', 'C 区']
const MAX_SIZE = 50 * 1024 * 1024

const dialog = reactive({ visible: false })
const formRef = ref<FormInstance>()
const robots = ref<Robot[]>([])
const picked = ref<File | null>(null)
const dragging = ref(false)
const importing = ref(false)
const fileInput = ref<HTMLInputElement>()

const form = reactive<{
  warehouseCode: string
  versionNo: string
  scanDevice: string
  floor: string
  pointCount?: number
  lineCount?: number
}>({
  warehouseCode: '',
  versionNo: '',
  scanDevice: '',
  floor: FLOORS[0],
  pointCount: undefined,
  lineCount: undefined
})

const rules: FormRules = {
  scanDevice: [{ required: true, message: '请选择扫描设备', trigger: 'change' }],
  floor: [{ required: true, message: '请选择楼层 / 区域', trigger: 'change' }]
}

function formatSize(bytes: number) {
  if (bytes < 1024) return `${bytes} B`
  const kb = bytes / 1024
  return kb < 1024 ? `${kb.toFixed(1)} KB` : `${(kb / 1024).toFixed(1)} MB`
}

const fileSizeText = computed(() => (picked.value ? formatSize(picked.value.size) : ''))

function pickFile(f?: File | null) {
  if (!f) return
  const lower = f.name.toLowerCase()
  if (!lower.endsWith('.map') && !lower.endsWith('.json')) {
    ElMessage.error('仅支持 .map / .json 格式的地图文件')
    return
  }
  if (f.size > MAX_SIZE) {
    ElMessage.error('单个地图文件不能超过 50 MB')
    return
  }
  picked.value = f
  void previewCounts(f)
}

/** .json 地图若带 points / lines 数组，预填点位数与路径数 */
async function previewCounts(f: File) {
  if (!f.name.toLowerCase().endsWith('.json')) return
  try {
    const obj = JSON.parse(await f.text()) as { points?: unknown; lines?: unknown; paths?: unknown }
    if (Array.isArray(obj.points)) form.pointCount = obj.points.length
    const lines = Array.isArray(obj.lines) ? obj.lines : Array.isArray(obj.paths) ? obj.paths : null
    if (lines) form.lineCount = lines.length
  } catch {
    /* 非标准 JSON，仅保存文件 */
  }
}

function onInputChange(ev: Event) {
  const input = ev.target as HTMLInputElement
  pickFile(input.files?.[0])
  input.value = ''
}

function onDrop(ev: DragEvent) {
  dragging.value = false
  pickFile(ev.dataTransfer?.files?.[0])
}

async function openImport() {
  picked.value = null
  dragging.value = false
  Object.assign(form, {
    warehouseCode: currentWarehouse.value?.code || '',
    versionNo: '',
    scanDevice: robots.value[0]?.code || '',
    floor: FLOORS[0],
    pointCount: undefined,
    lineCount: undefined
  })
  dialog.visible = true
  formRef.value?.clearValidate()
  try {
    form.versionNo = await mapVersionApi.nextVersionNo()
  } catch {
    form.versionNo = ''
  }
}

async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  if (!picked.value) {
    ElMessage.error('请拖入或选择要导入的地图文件')
    return
  }
  importing.value = true
  try {
    const fd = new FormData()
    fd.append('file', picked.value)
    fd.append('warehouseCode', form.warehouseCode)
    if (form.scanDevice) fd.append('scanDevice', form.scanDevice)
    if (form.floor) fd.append('floor', form.floor)
    if (form.pointCount != null) fd.append('pointCount', String(form.pointCount))
    if (form.lineCount != null) fd.append('lineCount', String(form.lineCount))
    await mapVersionApi.upload(fd)
    ElMessage.success('地图文件已导入并置为失效，点「启用」后生效')
    dialog.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    importing.value = false
  }
}

/* ---------------- 启用 / 失效 / 删除 ---------------- */
async function activate(row: MapVersion) {
  try {
    await ElMessageBox.confirm(
      `确认将「${row.fileName}（${row.versionNo}）」启用为有效版本？同一时刻仅允许 1 个有效版本；若已存在有效版本，系统会阻断并提示先把对方置为失效。`,
      '启用为有效版本',
      { type: 'warning', confirmButtonText: '确认启用', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await mapVersionApi.activate(row.id)
    ElMessage.success('已启用为当前有效地图')
    await load()
  } catch {
    /* 4006 单一有效约束等提示已由拦截器弹出 */
  }
}

async function deactivate(row: MapVersion) {
  try {
    await ElMessageBox.confirm(
      `确认将「${row.fileName}（${row.versionNo}）」置为失效？失效后不再作为当前地图，仍可查看与删除。`,
      '失效确认',
      { type: 'warning', confirmButtonText: '确认失效', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await mapVersionApi.deactivate(row.id)
    ElMessage.success('已置为失效')
    await load()
  } catch {
    /* 提示已弹出 */
  }
}

async function remove(row: MapVersion) {
  if (row.status === '生效') {
    ElMessage.warning('有效版本不可删除，请先点「失效」')
    return
  }
  try {
    await ElMessageBox.confirm(
      `确认删除失效版本「${row.fileName}（${row.versionNo}）」？版本下的点位 / 线边 / 区域一并删除；若点位仍被库位绑定，需先在「作业点绑定」解绑。`,
      '删除地图版本',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await mapVersionApi.remove(row.id)
  } catch {
    return
  }
  ElMessage.success('地图版本已删除')
  await load()
}

/** 编辑：带版本进中控地图编辑态（与原型「编辑」一致） */
function openMap(row: MapVersion) {
  router.push({
    path: '/map/console',
    query: { edit: '1', map: row.versionNo, wh: row.warehouseCode }
  })
}

async function loadRobots() {
  try {
    const data = await robotApi.page({ page: 1, size: 200 })
    robots.value = data.records
  } catch {
    robots.value = []
  }
}

onMounted(() => {
  void load()
  void loadRobots()
})

/* 批量删除：生效版本或仍被引用的逐条失败 */
const { selectedCount, onSelectionChange, batchDelete, deleting } = useBatchDelete<MapVersion>({
  api: (ids) => mapVersionApi.batchRemove(ids),
  keyOf: (row) => String(row.id),
  labelOf: (row) => `${row.fileName}（${row.versionNo}）`,
  name: '地图版本',
  onDone: load
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>地图版本管理
        <PageTip :width="520">
          <b>当前有效地图：</b>{{ activeRow ? `${activeRow.fileName}（${activeRow.versionNo}）` : '暂无，请导入后点「启用」' }}<br />
          <b>导入规则：</b>地图为机器人本体在业务场地 SLAM 扫描生成的地图文件，支持拖拽或选择本地文件；
          版本号按现有最大版本自动 +1（只读，不可手改），新导入文件一律以「失效」保存，点「启用」才生效。<br />
          <b>单一有效约束：</b>同一时刻全局仅允许 1 个有效文件；对失效文件点「启用」时，若已存在有效文件，
          系统阻断并提示先把旧的置为失效。<br />
          <b>数据范围：</b>单仓部署，地图归属当前仓库，无需选择仓库。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="load">
        <el-select v-model="query.status" placeholder="文件状态：全部" clearable style="width: 140px" @change="load">
          <el-option label="有效" value="生效" />
          <el-option label="失效" value="失效" />
        </el-select>
        <el-input v-model="keyword" placeholder="搜索地图文件名称 / 版本号" clearable style="width: 210px" />
        <el-button @click="keyword = ''; query.status = ''; load()">重置</el-button>

        <div class="action-bar">
          <el-button v-perm="'BTN:P09:IMPORT'" type="primary" @click="openImport">导入地图文件</el-button>
          <el-button v-perm="'BTN:P09:DELETE'" type="danger" plain :disabled="!selectedCount" :loading="deleting" @click="batchDelete">
            批量删除{{ selectedCount ? `（${selectedCount}）` : '' }}
          </el-button>
        </div>
      </div>

      <el-table
        v-loading="loading"
        :data="viewRows"
        border
        style="width: 100%"
        @selection-change="onSelectionChange"
      >
        <el-table-column type="selection" width="44" />
        <el-table-column prop="fileName" label="地图文件名称" min-width="210" show-overflow-tooltip />
        <el-table-column prop="versionNo" label="版本号" width="100" />
        <el-table-column prop="warehouseCode" label="仓库" width="100" />
        <el-table-column prop="scanDevice" label="扫描设备" width="120" show-overflow-tooltip />
        <el-table-column prop="floor" label="楼层 / 区域" width="110" />
        <el-table-column prop="pointCount" label="点位数" width="86" align="right" />
        <el-table-column prop="lineCount" label="路径数" width="86" align="right" />
        <el-table-column prop="fileSize" label="文件大小" width="100" align="right" />
        <el-table-column prop="scannedAt" label="扫描时间" width="170" />
        <el-table-column label="文件状态" width="100">
          <template #default="{ row }">
            <span class="status">
              <i class="dot" :class="row.status === '生效' ? 'on' : 'off'" />
              {{ statusText(row.status) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="190" fixed="right">
          <template #default="{ row }">
            <span class="op-link" v-perm="'BTN:P09:EDIT'" @click="openMap(row)">编辑</span>
            <span class="op-divider">|</span>
            <span v-if="row.status === '生效'" class="op-link" v-perm="'BTN:P09:TOGGLE'" @click="deactivate(row)">失效</span>
            <span v-else class="op-link" v-perm="'BTN:P09:TOGGLE'" @click="activate(row)">启用</span>
            <span class="op-divider">|</span>
            <span
              class="op-link"
              v-perm="'BTN:P09:DELETE'"
              :class="{ 'is-disabled': row.status === '生效' }"
              :title="row.status === '生效' ? '有效版本不可删除，请先「失效」' : '删除该失效版本'"
              @click="remove(row)"
            >
              删除
            </span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog v-model="dialog.visible" title="导入地图文件" width="600px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px">
        <el-form-item label="地图文件" required>
          <div
            class="upzone"
            :class="{ drag: dragging }"
            role="button"
            tabindex="0"
            @click="fileInput?.click()"
            @dragover.prevent="dragging = true"
            @dragleave.prevent="dragging = false"
            @drop.prevent="onDrop"
          >
            <input ref="fileInput" type="file" accept=".map,.json" hidden @change="onInputChange" />
            <template v-if="!picked">
              <div class="up-ic">
                <svg viewBox="0 0 24 24" width="26" height="26" fill="none" stroke="#1E5EFF" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">
                  <path d="M4 15v4a1 1 0 0 0 1 1h14a1 1 0 0 0 1-1v-4" />
                  <path d="M12 16V4m0 0L8 8m4-4 4 4" />
                </svg>
              </div>
              <div class="up-txt">将文件拖到此处，或 <b>点击选择本地文件</b></div>
              <div class="up-sub">.map / .json，单文件不超过 50 MB</div>
            </template>
            <div v-else class="up-file" @click.stop>
              <span class="up-fn">{{ picked.name }}</span>
              <span class="up-fs">{{ fileSizeText }}</span>
              <button type="button" class="up-x" title="移除文件" @click="picked = null">×</button>
            </div>
          </div>
        </el-form-item>

        <el-form-item label="版本号">
          <el-input v-model="form.versionNo" readonly placeholder="自动生成" />
          <div class="fld-hint">按现有最大版本自动 +1（只读）</div>
        </el-form-item>

        <el-form-item label="所属仓库">
          <el-input :model-value="currentWarehouseText" disabled />
          <div class="fld-hint">单仓部署，地图归属当前仓库，无需选择</div>
        </el-form-item>

        <div class="form-grid">
          <el-form-item label="扫描设备" prop="scanDevice">
            <el-select v-model="form.scanDevice" filterable allow-create style="width: 100%" placeholder="选择扫描机器人">
              <el-option v-for="r in robots" :key="r.code" :label="r.code" :value="r.code" />
            </el-select>
          </el-form-item>
          <el-form-item label="楼层 / 区域" prop="floor">
            <el-select v-model="form.floor" style="width: 100%">
              <el-option v-for="f in FLOORS" :key="f" :label="f" :value="f" />
            </el-select>
          </el-form-item>
        </div>

        <div class="form-grid">
          <el-form-item label="点位数">
            <el-input-number v-model="form.pointCount" :min="0" :controls="false" placeholder=".json 自动识别" style="width: 100%" />
          </el-form-item>
          <el-form-item label="路径数">
            <el-input-number v-model="form.lineCount" :min="0" :controls="false" placeholder=".json 自动识别" style="width: 100%" />
          </el-form-item>
        </div>

        <el-form-item label="文件大小">
          <el-input :model-value="fileSizeText || '—'" readonly />
        </el-form-item>
      </el-form>

      <template #footer>
        <div class="dlg-foot">
          <span class="dlg-hint">导入后一律以「失效」保存，需在列表点「启用」才生效</span>
          <div>
            <el-button @click="dialog.visible = false">取消</el-button>
            <el-button v-perm="'BTN:P09:IMPORT'" type="primary" :loading="importing" @click="submit">导入并置失效</el-button>
          </div>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.upzone {
  width: 100%;
  padding: 16px 12px;
  border: 1px dashed #c9cdd4;
  border-radius: 6px;
  background: #fafbfd;
  text-align: center;
  cursor: pointer;
  transition: border-color 0.15s, background 0.15s;
}
.upzone:hover,
.upzone.drag {
  border-color: #1e5eff;
  background: #f2f7ff;
}
.up-ic {
  display: flex;
  justify-content: center;
  margin-bottom: 6px;
}
.up-txt {
  font-size: 12.5px;
  color: #4e5969;
}
.up-txt b {
  color: #1e5eff;
  font-weight: 500;
}
.up-sub {
  margin-top: 4px;
  font-size: 11px;
  color: #a9b0bc;
}
.up-file {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 2px 4px;
  text-align: left;
}
.up-fn {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12.5px;
  color: #1d2129;
}
.up-fs {
  flex: none;
  font-size: 11px;
  color: #86909c;
}
.up-x {
  flex: none;
  width: 20px;
  height: 20px;
  border: 0;
  border-radius: 4px;
  background: transparent;
  color: #86909c;
  font-size: 15px;
  line-height: 1;
  cursor: pointer;
}
.up-x:hover {
  background: #ffece8;
  color: #f53f3f;
}

.fld-hint {
  margin-top: 3px;
  font-size: 11px;
  line-height: 1.4;
  color: #a9b0bc;
}

.dlg-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.dlg-hint {
  font-size: 11.5px;
  color: #86909c;
  text-align: left;
}
</style>
