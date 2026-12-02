<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { carrierApi, carrierTypeApi } from '@/api/carrier'
import type { CarrierType, CarrierTypeSaveReq } from '@/types/domain'
import { useBatchDelete } from '@/composables/useBatchDelete'

const loading = ref(false)
const rows = ref<CarrierType[]>([])
const query = reactive({ keyword: '', status: '' })

/** 在用载具数：类型 → 载具引用计数，用于删除守卫预判 */
const carrierCountMap = ref<Record<string, number>>({})

const filtered = computed(() =>
  rows.value.filter((r) => {
    const kw = query.keyword.trim()
    const hitKw = !kw || r.code.includes(kw) || r.name.includes(kw)
    const hitStatus = !query.status || r.status === query.status
    return hitKw && hitStatus
  })
)

async function load() {
  loading.value = true
  try {
    const [types, carriers] = await Promise.all([carrierTypeApi.list(), carrierApi.page({ page: 1, size: 500 })])
    rows.value = types
    const map: Record<string, number> = {}
    for (const c of carriers.records) {
      map[c.typeCode] = (map[c.typeCode] || 0) + 1
    }
    carrierCountMap.value = map
  } finally {
    loading.value = false
  }
}

/* ---------------- 新增 / 编辑 ---------------- */
const dialogVisible = ref(false)
const editing = ref(false)
const formRef = ref()
const form = reactive<CarrierTypeSaveReq>({
  code: '',
  name: '',
  sizeMm: '',
  selfWeightKg: undefined,
  ratedLoadKg: undefined,
  fitLocationSlots: undefined,
  boxSpecs: '',
  status: '启用',
  remark: ''
})

const rules = {
  code: [{ required: true, message: '请输入类型编码', trigger: 'blur' }],
  name: [{ required: true, message: '请输入类型名称', trigger: 'blur' }],
  sizeMm: [{ required: true, message: '请输入外形尺寸，如 600×400×280', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }]
}

function openCreate() {
  editing.value = false
  Object.assign(form, {
    code: '',
    name: '',
    sizeMm: '',
    selfWeightKg: undefined,
    ratedLoadKg: undefined,
    fitLocationSlots: undefined,
    boxSpecs: '',
    status: '启用',
    remark: ''
  })
  dialogVisible.value = true
}

function openEdit(row: CarrierType) {
  editing.value = true
  Object.assign(form, {
    code: row.code,
    name: row.name,
    sizeMm: row.sizeMm || '',
    selfWeightKg: row.selfWeightKg,
    ratedLoadKg: row.ratedLoadKg,
    fitLocationSlots: row.fitLocationSlots,
    boxSpecs: row.boxSpecs || '',
    status: row.status,
    remark: row.remark || ''
  })
  dialogVisible.value = true
}

async function submit() {
  await formRef.value?.validate()
  if (editing.value) {
    await carrierTypeApi.update(form.code, { ...form })
    ElMessage.success('载具类型已更新')
  } else {
    await carrierTypeApi.create({ ...form })
    ElMessage.success('载具类型已新增')
  }
  dialogVisible.value = false
  await load()
}

async function remove(row: CarrierType) {
  const used = carrierCountMap.value[row.code] || 0
  await ElMessageBox.confirm(
    used > 0
      ? `「${row.name}」已被 ${used} 个载具引用，删除会被拒绝（后端 2052）。请先调整这些载具的类型。`
      : `确认删除载具类型「${row.name}」？删除后不可恢复。`,
    '删除确认',
    { type: 'warning' }
  )
  await carrierTypeApi.remove(row.code)
  ElMessage.success('已删除')
  await load()
}

onMounted(load)

/* 批量删除：被载具引用的类型逐条失败 */
const { selectedCount, onSelectionChange, batchDelete, deleting } = useBatchDelete<CarrierType>({
  api: (codes) => carrierTypeApi.batchRemove(codes),
  name: '载具类型',
  onDone: load
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>载具类型<PageTip :width="480">
          <b>关联链：</b>载具类型（t_carrier_type.code）→ 载具（t_carrier.type_code）→ 库位 / 库存。<br />
          <b>口径：</b>外形尺寸、自重、额定载重与适配库位数决定载具能否进入某类库位；
          类型被载具台账引用后不可删除（后端 2052），停用只影响新增载具的可选范围。
        </PageTip></h2>
      </div>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="load">
        <el-input v-model="query.keyword" placeholder="按编码 / 名称检索" clearable style="width: 220px" />
        <el-select v-model="query.status" placeholder="状态：全部" clearable style="width: 140px">
          <el-option label="启用" value="启用" />
          <el-option label="停用" value="停用" />
        </el-select>
        <el-button @click="load">查询</el-button>

        <div class="action-bar">
          <el-button type="primary" @click="openCreate">新增类型</el-button>
          <el-button type="danger" plain :disabled="!selectedCount" :loading="deleting" @click="batchDelete">
            批量删除{{ selectedCount ? `（${selectedCount}）` : '' }}
          </el-button>
        </div>
      </div>

      <el-table
        v-loading="loading"
        :data="filtered"
        border
        stripe
        @selection-change="onSelectionChange"
      >
        <el-table-column type="selection" width="44" />
        <el-table-column prop="code" label="类型编码" width="120" />
        <el-table-column prop="name" label="类型名称" min-width="120" />
        <el-table-column prop="sizeMm" label="外形尺寸(mm)" width="150" />
        <el-table-column prop="selfWeightKg" label="自重(kg)" width="100" align="right" />
        <el-table-column prop="ratedLoadKg" label="额定载重(kg)" width="120" align="right" />
        <el-table-column prop="fitLocationSlots" label="适配库位数" width="110" align="right" />
        <el-table-column label="在用载具数" width="110" align="right">
          <template #default="{ row }">
            <span class="mono">{{ carrierCountMap[row.code] || 0 }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="boxSpecs" label="适用箱规" min-width="200" show-overflow-tooltip />
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <span class="status"><i class="dot" :class="row.status === '启用' ? 'on' : 'off'" />{{ row.status }}</span>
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
        <el-table-column label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <a class="op-link" @click="openEdit(row)">编辑</a>
            <span class="op-divider">|</span>
            <a class="op-link danger" @click="remove(row)">删除</a>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog v-model="dialogVisible" :title="editing ? '编辑载具类型' : '新增载具类型'" width="640px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px" class="form-grid">
        <el-form-item label="类型编码" prop="code">
          <el-input v-model="form.code" :disabled="editing" placeholder="如 CT-TURN" />
        </el-form-item>
        <el-form-item label="类型名称" prop="name">
          <el-input v-model="form.name" placeholder="如 周转箱" />
        </el-form-item>
        <el-form-item label="外形尺寸" prop="sizeMm">
          <el-input v-model="form.sizeMm" placeholder="600×400×280" />
        </el-form-item>
        <el-form-item label="自重(kg)">
          <el-input-number v-model="form.selfWeightKg" :min="0" :step="0.5" controls-position="right" />
        </el-form-item>
        <el-form-item label="额定载重(kg)">
          <el-input-number v-model="form.ratedLoadKg" :min="0" :step="1" controls-position="right" />
        </el-form-item>
        <el-form-item label="适配库位数">
          <el-input-number v-model="form.fitLocationSlots" :min="0" :step="1" controls-position="right" />
        </el-form-item>
        <el-form-item label="适用箱规" class="span-2">
          <el-input v-model="form.boxSpecs" placeholder="多个用 / 分隔，如 600×400×280 / 500×400×300" />
        </el-form-item>
        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="form.status">
            <el-radio value="启用">启用</el-radio>
            <el-radio value="停用">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注" class="span-2">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="200" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>
