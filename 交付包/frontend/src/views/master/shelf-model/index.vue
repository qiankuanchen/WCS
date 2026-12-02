<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { shelfModelApi } from '@/api/model'
import { shelfApi } from '@/api/shelf'
import { SHELF_STYLES, type ShelfModel, type ShelfModelSaveReq } from '@/types/domain'
import { useBatchDelete } from '@/composables/useBatchDelete'

const loading = ref(false)
const rows = ref<ShelfModel[]>([])
const query = reactive({ keyword: '', status: '', modelStyle: '' })

/** 当前筛选后的行：结构形式在前端过滤，避免为单个下拉新增接口参数 */
const viewRows = computed(() =>
  query.modelStyle ? rows.value.filter((r) => r.modelStyle === query.modelStyle) : rows.value
)

/** 在用货架：该类型下已建货架数（删除守卫口径一致） */
const shelfCounts = ref<Record<string, number>>({})

async function loadShelfCounts() {
  try {
    const data = await shelfApi.page({ page: 1, size: 500 })
    const map: Record<string, number> = {}
    for (const s of data.records) {
      map[s.modelCode] = (map[s.modelCode] || 0) + 1
    }
    shelfCounts.value = map
  } catch {
    shelfCounts.value = {}
  }
}

async function load() {
  loading.value = true
  try {
    rows.value = await shelfModelApi.list({
      keyword: query.keyword || undefined,
      status: query.status || undefined
    })
  } catch {
    rows.value = []
  } finally {
    loading.value = false
  }
}

/* ---------------- 新增 / 编辑 ---------------- */
const dialog = reactive({ visible: false, mode: 'create' as 'create' | 'edit', code: '' })
const formRef = ref<FormInstance>()
const blank = (): ShelfModelSaveReq => ({
  code: '',
  name: '',
  modelStyle: SHELF_STYLES[0],
  layers: 4,
  columns: 12,
  firstLayerHeightMm: 350,
  layerHeightMm: 350,
  layerUsableHeightMm: 0,
  loadKg: 500,
  status: '启用'
})
const form = reactive<ShelfModelSaveReq>(blank())

/** 层高累计：第 1 层 = 距地高度，第 N 层 = 距地 + (N-1) × 每层高度 */
const layerHeights = computed(() => {
  const n = Math.min(form.layers || 0, 6)
  if (!n) return '—'
  const first = form.firstLayerHeightMm || 0
  const step = form.layerHeightMm || 0
  const parts = Array.from({ length: n }, (_, i) => `第${i + 1}层 ${first + step * i}`)
  return parts.join(' · ') + (form.layers && form.layers > n ? ' …' : '')
})

const rules: FormRules = {
  code: [
    { pattern: /^[A-Z]{2,3}-[A-Z]$/, message: '格式为 2~3 位大写字母 + 短横线 + 1 位字母，如 SH-A', trigger: 'blur' }
  ],
  name: [{ required: true, message: '请输入类型名称', trigger: 'blur' }],
  layers: [{ required: true, message: '请输入默认层数', trigger: 'blur' }],
  columns: [{ required: true, message: '请输入默认列数', trigger: 'blur' }],
  firstLayerHeightMm: [{ required: true, message: '请输入第一层距地高度', trigger: 'blur' }],
  layerHeightMm: [{ required: true, message: '请输入每层实际高度', trigger: 'blur' }]
}

function openCreate() {
  dialog.mode = 'create'
  dialog.code = ''
  Object.assign(form, blank())
  dialog.visible = true
  formRef.value?.clearValidate()
}

function openEdit(row: ShelfModel) {
  dialog.mode = 'edit'
  dialog.code = row.code
  Object.assign(form, { ...row, code: row.code })
  dialog.visible = true
  formRef.value?.clearValidate()
}

const saving = ref(false)

async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    if (dialog.mode === 'create') {
      await shelfModelApi.create({ ...form })
      ElMessage.success('货架类型已创建')
    } else {
      await shelfModelApi.update(dialog.code, { ...form })
      ElMessage.success('货架类型已更新')
    }
    dialog.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    saving.value = false
  }
}

async function remove(row: ShelfModel) {
  try {
    await ElMessageBox.confirm(
      `确认删除货架类型「${row.name}」？已有货架引用该类型时会被拒绝（后端 2032）。`,
      '删除货架类型',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await shelfModelApi.remove(row.code)
  } catch {
    return
  }
  ElMessage.success('货架类型已删除')
  await load()
}

onMounted(() => {
  load()
  loadShelfCounts()
})

/* 批量删除：被货架引用的类型逐条失败 */
const { selectedCount, onSelectionChange, batchDelete, deleting } = useBatchDelete<ShelfModel>({
  api: (codes) => shelfModelApi.batchRemove(codes),
  name: '货架类型',
  onDone: async () => {
    await Promise.all([load(), loadShelfCounts()])
  }
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>货架类型
        <PageTip :width="500">
          <b>关联链：</b>货架类型（t_shelf_model.code）← 货架（t_shelf.model_code）→ 库位（按 层 × 列 展开）。<br />
          <b>层高口径：</b>「第一层距地高度」是首层离地高度（必然最低），往上每层按「每层实际高度」累加，
          即第 N 层作业高度 = 首层距地 + (N−1) × 每层高度；建货架时按该口径生成库位高度。<br />
          <b>层数 / 列数</b>在此维护，货架与库位直接引用，不在货架表单重复填写；
          类型变更只影响后续新建货架，不影响已生成库位。删除守卫：类型被货架引用时拒绝删除（后端 2032）。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="load">
        <el-select v-model="query.modelStyle" placeholder="货架类型：全部" clearable style="width: 150px">
          <el-option v-for="t in SHELF_STYLES" :key="t" :label="t" :value="t" />
        </el-select>
        <el-select v-model="query.status" placeholder="状态：全部" clearable style="width: 110px" @change="load">
          <el-option label="启用" value="启用" />
          <el-option label="停用" value="停用" />
        </el-select>
        <el-input v-model="query.keyword" placeholder="搜索编码 / 名称" clearable style="width: 180px" @clear="load" />
        <el-button @click="load">查询</el-button>

        <div class="action-bar">
          <el-button type="primary" @click="openCreate">新增货架类型</el-button>
          <el-button type="danger" plain :disabled="!selectedCount" :loading="deleting" @click="batchDelete">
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
        <el-table-column prop="code" label="类型编码" width="110" />
        <el-table-column prop="name" label="类型名称" min-width="180" show-overflow-tooltip />
        <el-table-column prop="modelStyle" label="货架类型" width="110" />
        <el-table-column label="默认层 × 列" width="120" align="center">
          <template #default="{ row }">{{ row.layers }} × {{ row.columns }}</template>
        </el-table-column>
        <el-table-column prop="firstLayerHeightMm" label="首层距地(mm)" width="120" align="right" />
        <el-table-column prop="layerHeightMm" label="每层实际高度(mm)" width="140" align="right" />
        <el-table-column label="每层可用高度(mm)" width="140" align="right">
          <template #default="{ row }">
            {{ row.layerUsableHeightMm ? row.layerUsableHeightMm : '—' }}
          </template>
        </el-table-column>
        <el-table-column label="在用货架" width="100" align="right">
          <template #default="{ row }">{{ shelfCounts[row.code] ?? 0 }}</template>
        </el-table-column>
        <el-table-column prop="loadKg" label="单层承重(kg)" width="120" align="right" />
        <el-table-column label="单位容量" width="110" align="right">
          <template #default="{ row }">{{ row.layers * row.columns }} 库位</template>
        </el-table-column>
        <el-table-column label="状态" width="86">
          <template #default="{ row }">
            <span class="status">
              <i class="dot" :class="row.status === '启用' ? 'on' : 'off'" />
              {{ row.status }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="操作人" width="100">
          <template #default="{ row }">{{ row.operator || '—' }}</template>
        </el-table-column>
        <el-table-column label="更新时间" width="170">
          <template #default="{ row }">
            <span class="mono">{{ row.updatedAt ? row.updatedAt.replace('T', ' ').slice(0, 19) : '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="120" fixed="right">
          <template #default="{ row }">
            <span class="op-link" @click="openEdit(row)">编辑</span>
            <span class="op-divider">|</span>
            <span class="op-link" @click="remove(row)">删除</span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog
      v-model="dialog.visible"
      :title="dialog.mode === 'create' ? '新增货架类型' : '编辑货架类型'"
      width="540px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="120px">
        <el-form-item label="类型编码" prop="code">
          <el-input v-model="form.code" :disabled="dialog.mode === 'edit'" placeholder="SH-A" />
        </el-form-item>
        <el-form-item label="类型名称" prop="name">
          <el-input v-model="form.name" placeholder="如 料箱式四层货架" />
        </el-form-item>
        <el-form-item label="结构形式">
          <el-select v-model="form.modelStyle" style="width: 100%">
            <el-option v-for="s in SHELF_STYLES" :key="s" :label="s" :value="s" />
          </el-select>
        </el-form-item>
        <div class="form-grid">
          <el-form-item label="默认层数" prop="layers">
            <el-input-number v-model="form.layers" :min="1" :max="50" style="width: 100%" />
          </el-form-item>
          <el-form-item label="默认列数" prop="columns">
            <el-input-number v-model="form.columns" :min="1" :max="200" style="width: 100%" />
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="第一层距地高度(mm)" prop="firstLayerHeightMm">
            <el-input-number v-model="form.firstLayerHeightMm" :min="0" :step="50" style="width: 100%" />
          </el-form-item>
          <el-form-item label="每层实际高度(mm)" prop="layerHeightMm">
            <el-input-number v-model="form.layerHeightMm" :min="0" :step="50" style="width: 100%" />
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="每层可用高度(mm)">
            <el-input-number v-model="form.layerUsableHeightMm" :min="0" :step="50" style="width: 100%" />
          </el-form-item>
          <el-form-item label="承重(kg)">
            <el-input-number v-model="form.loadKg" :min="0" :step="50" style="width: 100%" />
          </el-form-item>
        </div>
        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio value="启用">启用</el-radio>
            <el-radio value="停用">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="层高累计预览">
          <div class="dim-box">
            <div class="dim-row">
              按本类型新建货架将自动生成
              <b>{{ (form.layers || 0) * (form.columns || 0) }}</b> 个库位（{{ form.layers || 0 }} 层 ×
              {{ form.columns || 0 }} 列）
            </div>
            <div class="dim-row">
              各层作业高度：<span class="mono">{{ layerHeights }}</span>
            </div>
            <div class="dim-row sub">
              第一层最低（距地 {{ form.firstLayerHeightMm || 0 }} mm），往上每层累加
              {{ form.layerHeightMm || 0 }} mm；可用净高 {{ form.layerUsableHeightMm || 0 }} mm（0 表示未独立配置）
            </div>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
/* 层高累计预览块：型号新增 / 编辑时直接看到各层作业高度 */
.dim-box {
  display: flex; flex-direction: column; gap: 4px;
  padding: 8px 10px; border-radius: 6px;
  background: #f7f8fa; font-size: 12px; line-height: 1.7; color: #1d2129;
}
.dim-row { display: flex; flex-wrap: wrap; align-items: baseline; gap: 8px; }
.dim-row b { font-weight: 600; }
</style>
