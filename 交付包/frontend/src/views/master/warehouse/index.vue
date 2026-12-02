<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { warehouseApi } from '@/api/warehouse'
import { WAREHOUSE_TYPES, type Warehouse, type WarehouseSaveReq } from '@/types/warehouse'
import { useBatchDelete } from '@/composables/useBatchDelete'

/* ---------------- 列表 ---------------- */
const loading = ref(false)
const rows = ref<Warehouse[]>([])
const total = ref(0)

const query = reactive({
  keyword: '',
  status: '',
  warehouseType: '',
  page: 1,
  size: 10
})

async function load() {
  loading.value = true
  try {
    const data = await warehouseApi.page({ ...query })
    rows.value = data.records
    total.value = data.total
  } catch {
    // 错误提示已由 http 拦截器统一弹出，这里只保证表格不残留脏数据
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  load()
}

function reset() {
  query.keyword = ''
  query.status = ''
  query.warehouseType = ''
  query.page = 1
  load()
}

/* ---------------- 新增 / 编辑 ---------------- */
const dialog = reactive({
  visible: false,
  mode: 'create' as 'create' | 'edit',
  code: ''
})
const formRef = ref<FormInstance>()
const form = reactive<WarehouseSaveReq>({
  code: '',
  name: '',
  city: '',
  address: '',
  warehouseType: '',
  status: '启用',
  remark: ''
})

const rules: FormRules = {
  code: [
    { required: true, message: '请输入仓库编码', trigger: 'blur' },
    { pattern: /^WH-\d{2}$/, message: '格式为 WH-两位数字，如 WH-01', trigger: 'blur' }
  ],
  name: [{ required: true, message: '请输入仓库名称', trigger: 'blur' }]
}

function openCreate() {
  dialog.mode = 'create'
  dialog.code = ''
  Object.assign(form, {
    code: '',
    name: '',
    city: '河南 · 平顶山',
    address: '',
    warehouseType: '',
    status: '启用',
    remark: ''
  })
  dialog.visible = true
  formRef.value?.clearValidate()
}

function openEdit(row: Warehouse) {
  dialog.mode = 'edit'
  dialog.code = row.code
  Object.assign(form, {
    code: row.code,
    name: row.name,
    city: row.city || '',
    address: row.address || '',
    warehouseType: row.warehouseType,
    status: row.status,
    remark: row.remark || ''
  })
  dialog.visible = true
  formRef.value?.clearValidate()
}

const saving = ref(false)

async function submit() {
  // validate() 校验失败会 reject，这里统一转成布尔值，避免未捕获的 Promise 异常
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    if (dialog.mode === 'create') {
      await warehouseApi.create({ ...form })
      ElMessage.success('仓库已创建')
    } else {
      await warehouseApi.update(dialog.code, { ...form })
      ElMessage.success('仓库已更新')
    }
    dialog.visible = false
    await load()
  } finally {
    saving.value = false
  }
}

/* ---------------- 启停 / 删除 ---------------- */
async function toggleStatus(row: Warehouse) {
  const next = row.status === '启用' ? '停用' : '启用'
  if (next === '停用' && (row.activeZoneCount ?? 0) > 0) {
    ElMessage.warning(`该仓库下仍有 ${row.activeZoneCount} 个启用中的库区，请先停用全部库区`)
    return
  }
  try {
    await ElMessageBox.confirm(
      `确认${next}仓库「${row.name}」？${next === '停用' ? '停用后该仓不再参与调度。' : ''}`,
      `${next}仓库`,
      { type: 'warning', confirmButtonText: '确认', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await warehouseApi.changeStatus(row.code, next)
    ElMessage.success(`已${next}`)
    await load()
  } catch {
    // 失败提示已由 http 拦截器统一弹出（如仍有启用库区时后端返回 2006）
  }
}

async function remove(row: Warehouse) {
  try {
    await ElMessageBox.confirm(
      `确认删除仓库「${row.name}」？存在库区的仓库不允许删除。`,
      '删除仓库',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await warehouseApi.remove(row.code)
  } catch {
    // 存在库区时后端返回 2007，提示已由拦截器弹出，这里保持列表不变
    return
  }
  ElMessage.success('仓库已删除')
  // 删掉当前页最后一条时回退一页，避免停留在空白页
  if (rows.value.length === 1 && query.page > 1) query.page -= 1
  await load()
}

onMounted(load)

/* 批量删除：仍有库区/库位的仓库逐条失败 */
const { selectedCount, onSelectionChange, batchDelete, deleting } = useBatchDelete<Warehouse>({
  api: (codes) => warehouseApi.batchRemove(codes),
  name: '仓库',
  onDone: load
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>仓库管理<PageTip :width="440">
          <b>关联链：</b>仓库（t_warehouse.code）→ 库区（t_zone.warehouse_code）→ 货架（t_shelf.warehouse_code）→
          库位（t_location.warehouse_code）。列表的「库区数 / 货架数 / 库位数」即该链路的下挂统计。<br />
          <b>停用守卫：</b>仓库下仍有启用库区时不允许停用；删除守卫：仍有库区时拒绝删除。<br />
          <b>所属组织已取消</b>：数据范围统一由用户维护里的「可见仓库」决定，本页只显示登录人可见的仓库。
        </PageTip>
      </h1>

    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="search">
        <el-select v-model="query.status" placeholder="状态：全部" clearable style="width: 118px">
          <el-option label="启用" value="启用" />
          <el-option label="停用" value="停用" />
        </el-select>
        <el-select v-model="query.warehouseType" placeholder="仓库类型：全部" clearable style="width: 170px">
          <el-option v-for="t in WAREHOUSE_TYPES" :key="t" :label="t" :value="t" />
        </el-select>
        <el-input v-model="query.keyword" placeholder="搜索仓库编码 / 名称 / 地址" clearable style="width: 220px" />
        <el-button @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>

        <div class="action-bar">
          <el-button type="primary" @click="openCreate">新增仓库</el-button>
          <el-button type="danger" plain :disabled="!selectedCount" :loading="deleting" @click="batchDelete">
            批量删除{{ selectedCount ? `（${selectedCount}）` : '' }}
          </el-button>
        </div>
      </div>

      <el-table
        v-loading="loading"
        :data="rows"
        border
        style="width: 100%"
        @selection-change="onSelectionChange"
      >
        <el-table-column type="selection" width="44" />
        <el-table-column prop="code" label="仓库编码" width="100" />
        <el-table-column prop="name" label="仓库名称" width="140" />
        <el-table-column prop="city" label="所在城市" width="110" />
        <el-table-column prop="address" label="详细地址" min-width="150" show-overflow-tooltip />
        <el-table-column label="仓库类型" width="130">
          <template #default="{ row }">
            <span v-if="row.warehouseType">{{ row.warehouseType }}</span>
            <span v-else class="sub">—</span>
          </template>
        </el-table-column>
        <el-table-column label="库区数" width="86" align="right">
          <template #default="{ row }">{{ row.zoneCount ?? '—' }}</template>
        </el-table-column>
        <el-table-column label="货架数" width="86" align="right">
          <template #default="{ row }">{{ row.shelfCount ?? '—' }}</template>
        </el-table-column>
        <el-table-column label="库位数" width="90" align="right">
          <template #default="{ row }">{{ row.locationCount ?? '—' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="86">
          <template #default="{ row }">
            <span class="status">
              <i class="dot" :class="row.status === '启用' ? 'on' : 'off'" />
              {{ row.status }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="operator" label="操作人" width="96" />
        <el-table-column prop="updatedAt" label="更新时间" width="160" />
        <el-table-column label="操作" width="180">
          <template #default="{ row }">
            <span class="op-link" @click="openEdit(row)">编辑</span>
            <span class="op-divider">|</span>
            <span class="op-link" @click="toggleStatus(row)">{{ row.status === '启用' ? '停用' : '启用' }}</span>
            <span class="op-divider">|</span>
            <span class="op-link" @click="remove(row)">删除</span>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.size"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next, jumper"
          @current-change="load"
          @size-change="search"
        />
      </div>
    </div>

    <el-dialog
      v-model="dialog.visible"
      :title="dialog.mode === 'create' ? '新增仓库' : '编辑仓库'"
      width="560px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <el-form-item label="仓库编码" prop="code">
          <el-input v-model="form.code" :disabled="dialog.mode === 'edit'" placeholder="WH-01" />
        </el-form-item>
        <el-form-item label="仓库名称" prop="name">
          <el-input v-model="form.name" placeholder="如 平顶山主仓" />
        </el-form-item>
        <el-form-item label="所在城市">
          <el-input v-model="form.city" placeholder="如 河南 · 平顶山" />
        </el-form-item>
        <el-form-item label="详细地址">
          <el-input v-model="form.address" placeholder="如 示范区沙河一路 16 号" />
        </el-form-item>
        <el-form-item label="仓库类型">
          <el-select v-model="form.warehouseType" clearable placeholder="选填，仅作记录" style="width: 100%">
            <el-option v-for="t in WAREHOUSE_TYPES" :key="t" :label="t" :value="t" />
          </el-select>
          <div class="form-tip">仅作数据记录，不参与调度与数据范围判断，可留空。</div>
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio value="启用">启用</el-radio>
            <el-radio value="停用">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" placeholder="选填" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.page { padding-bottom: 8px; }

.page-head h1 {
  margin: 0 0 6px;
  font-size: 18px;
  font-weight: 500;
}

.page-head .desc {
  margin: 0 0 14px;
  font-size: 12px;
  color: var(--wcs-sub);
  line-height: 1.7;
}

.card { padding: 0 0 12px; }

.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 14px 16px;
  flex-wrap: wrap;

  h2 {
    margin: 0;
    font-size: 14px;
    font-weight: 500;
  }
}

.tools {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;

  .dot {
    width: 6px;
    height: 6px;
    border-radius: 50%;
    display: inline-block;
  }

  .dot.on { background: #00B42A; }
  .dot.off { background: #86909C; }
}

.pager {
  display: flex;
  justify-content: flex-end;
  padding: 12px 16px 4px;
}
</style>
