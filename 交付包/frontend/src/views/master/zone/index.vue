<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { zoneApi } from '@/api/zone'
import { useWarehouses } from '@/composables/useOptions'
import { ZONE_TYPES, type Zone, type ZoneSaveReq } from '@/types/domain'
import { useBatchDelete } from '@/composables/useBatchDelete'

/* ---------------- 列表 ---------------- */
const loading = ref(false)
const rows = ref<Zone[]>([])
const total = ref(0)
const { warehouses, currentWarehouse, currentWarehouseText } = useWarehouses()

const query = reactive({
  keyword: '',
  zoneType: '',
  status: '',
  page: 1,
  size: 10
})

async function load() {
  loading.value = true
  try {
    const data = await zoneApi.page({ ...query })
    rows.value = data.records
    total.value = data.total
  } catch {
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
  query.zoneType = ''
  query.status = ''
  query.page = 1
  load()
}

/* ---------------- 新增 / 编辑 ---------------- */
const dialog = reactive({ visible: false, mode: 'create' as 'create' | 'edit', code: '' })
const formRef = ref<FormInstance>()
const form = reactive<ZoneSaveReq>({
  code: '',
  name: '',
  warehouseCode: '',
  zoneType: ZONE_TYPES[0],
  status: '启用',
  remark: ''
})

const rules: FormRules = {
  code: [
    { pattern: /^ZONE-[A-Z0-9-]{2,11}$/, message: '格式为 ZONE-大写字母数字，如 ZONE-A01；留空自动生成', trigger: 'blur' }
  ],
  name: [{ required: true, message: '请输入库区名称', trigger: 'blur' }],
  zoneType: [{ required: true, message: '请选择库区类型', trigger: 'change' }]
}

function openCreate() {
  dialog.mode = 'create'
  dialog.code = ''
  Object.assign(form, {
    code: '',
    name: '',
    warehouseCode: currentWarehouse.value?.code || '',
    zoneType: ZONE_TYPES[0],
    status: '启用',
    remark: ''
  })
  dialog.visible = true
  formRef.value?.clearValidate()
}

function openEdit(row: Zone) {
  dialog.mode = 'edit'
  dialog.code = row.code
  Object.assign(form, {
    code: row.code,
    name: row.name,
    warehouseCode: row.warehouseCode,
    zoneType: row.zoneType,
    status: row.status,
    remark: row.remark || ''
  })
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
      await zoneApi.create({ ...form })
      ElMessage.success('库区已创建')
    } else {
      await zoneApi.update(dialog.code, { ...form })
      ElMessage.success('库区已更新')
    }
    dialog.visible = false
    await load()
  } catch {
    // 业务码提示已由拦截器弹出
  } finally {
    saving.value = false
  }
}

/* ---------------- 启停 / 删除 ---------------- */
async function toggleStatus(row: Zone) {
  const next = row.status === '启用' ? '停用' : '启用'
  try {
    await ElMessageBox.confirm(`确认${next}库区「${row.name}」？`, `${next}库区`, {
      type: 'warning',
      confirmButtonText: '确认',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await zoneApi.changeStatus(row.code, next)
    ElMessage.success(`已${next}`)
    await load()
  } catch {
    /* 提示已弹出 */
  }
}

async function remove(row: Zone) {
  if (row.shelfCount > 0 || row.locationCount > 0) {
    ElMessage.warning(
      `该库区下仍有 ${row.shelfCount} 个货架、${row.locationCount} 个库位，请先清空后再删除`
    )
    return
  }
  try {
    await ElMessageBox.confirm(`确认删除库区「${row.name}」？`, '删除库区', {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await zoneApi.remove(row.code)
  } catch {
    return
  }
  ElMessage.success('库区已删除')
  if (rows.value.length === 1 && query.page > 1) query.page -= 1
  await load()
}

onMounted(load)

/* 批量删除：仍有货架/库位的库区逐条失败 */
const { selectedCount, onSelectionChange, batchDelete, deleting } = useBatchDelete<Zone>({
  api: (codes) => zoneApi.batchRemove(codes),
  name: '库区',
  onDone: load
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>库区管理
          <PageTip :width="480">
            <b>关联链：</b>仓库（t_warehouse.code）→ 库区（t_zone.warehouse_code）→ 货架（t_shelf.warehouse_code）→ 库位。
            库区是仓库的下级分区，决定货架归属与巷道名推导；货架已改为只挂仓库，库区可空。<br />
            <b>库区类型</b>进入策略配置（拣选区 / 补货区 / 充电区等决定调度候选），停用后不参与派单。
            删除守卫：库区下存在货架或库位时拒绝删除（后端 2012 / 2013）。
          </PageTip></h1>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="search">
        <el-select v-model="query.zoneType" placeholder="库区类型：全部" clearable style="width: 130px">
          <el-option v-for="t in ZONE_TYPES" :key="t" :label="t" :value="t" />
        </el-select>
        <el-select v-model="query.status" placeholder="状态：全部" clearable style="width: 110px">
          <el-option label="启用" value="启用" />
          <el-option label="停用" value="停用" />
        </el-select>
        <el-input v-model="query.keyword" placeholder="搜索库区编码 / 名称" clearable style="width: 200px" />
        <el-button @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>

        <div class="action-bar">
          <el-button type="primary" @click="openCreate">新增库区</el-button>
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
        <el-table-column prop="code" label="库区编码" width="120" />
        <el-table-column prop="name" label="库区名称" min-width="160" show-overflow-tooltip />
        <el-table-column prop="warehouseCode" label="所属仓库" width="120" />
        <el-table-column prop="zoneType" label="库区类型" width="100" />
        <el-table-column prop="shelfCount" label="货架数" width="80" align="right" />
        <el-table-column prop="locationCount" label="库位数" width="80" align="right" />
        <el-table-column label="状态" width="86">
          <template #default="{ row }">
            <span class="status">
              <i class="dot" :class="row.status === '启用' ? 'on' : 'off'" />
              {{ row.status }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="120" show-overflow-tooltip />
        <el-table-column prop="operator" label="操作人" width="90" />
        <el-table-column prop="updatedAt" label="更新时间" width="160" />
        <el-table-column label="操作" width="180" fixed="right">
          <template #default="{ row }">
            <span class="op-link" @click="openEdit(row)">编辑</span>
            <span class="op-divider">|</span>
            <span class="op-link" @click="toggleStatus(row)">{{ row.status === '启用' ? '停用' : '启用' }}</span>
            <span class="op-divider">|</span>
            <span
              class="op-link"
              :class="{ 'is-disabled': row.shelfCount > 0 || row.locationCount > 0 }"
              @click="remove(row)"
            >
              删除
            </span>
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
      :title="dialog.mode === 'create' ? '新增库区' : '编辑库区'"
      width="540px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <el-form-item label="库区编码" prop="code">
          <el-input v-model="form.code" :disabled="dialog.mode === 'edit'" placeholder="留空按仓库自动生成" />
        </el-form-item>
        <el-form-item label="库区名称" prop="name">
          <el-input v-model="form.name" placeholder="如 A 区 · 拣选作业区" />
        </el-form-item>
        <el-form-item label="所属仓库">
          <el-input :model-value="currentWarehouseText" disabled />
        </el-form-item>
        <el-form-item label="库区类型" prop="zoneType">
          <el-select v-model="form.zoneType" style="width: 100%">
            <el-option v-for="t in ZONE_TYPES" :key="t" :label="t" :value="t" />
          </el-select>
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
