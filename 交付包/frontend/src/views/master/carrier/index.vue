<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { carrierApi, carrierTypeApi } from '@/api/carrier'
import { useZones } from '@/composables/useOptions'
import { CARRIER_USE_STATUS } from '@/types/domain'
import type { CarrierQuery, CarrierSaveReq, CarrierVO } from '@/types/domain'
import { useBatchDelete } from '@/composables/useBatchDelete'

const loading = ref(false)
const rows = ref<CarrierVO[]>([])
const total = ref(0)
const query = reactive<CarrierQuery>({
  keyword: '',
  typeCode: '',
  useStatus: '',
  zoneCode: '',
  enabled: '',
  page: 1,
  size: 10
})

const { zones } = useZones(computed(() => ''))
const types = ref<{ code: string; name: string }[]>([])

async function load() {
  loading.value = true
  try {
    const data = await carrierApi.page({ ...query })
    rows.value = data.records
    total.value = data.total
  } finally {
    loading.value = false
  }
}

async function loadTypes() {
  types.value = await carrierTypeApi.list({ status: '启用' })
}

function search() {
  query.page = 1
  load()
}

function reset() {
  Object.assign(query, { keyword: '', typeCode: '', useStatus: '', zoneCode: '', enabled: '', page: 1 })
  load()
}

/* ---------------- 新增 / 编辑 ---------------- */
const dialogVisible = ref(false)
const editing = ref(false)
const formRef = ref()
const form = reactive<CarrierSaveReq>({
  code: '',
  name: '',
  typeCode: '',
  zoneCode: '',
  locationCode: '',
  useStatus: '空闲',
  enabled: '启用',
  boxSpec: '',
  remark: ''
})

const rules = {
  name: [{ required: true, message: '请输入载具名称', trigger: 'blur' }],
  typeCode: [{ required: true, message: '请选择载具类型', trigger: 'change' }],
  zoneCode: [{ required: true, message: '请选择所属区域', trigger: 'change' }]
}

function openCreate() {
  editing.value = false
  Object.assign(form, {
    code: '',
    name: '',
    typeCode: types.value[0]?.code || '',
    zoneCode: '',
    locationCode: '',
    useStatus: '空闲',
    enabled: '启用',
    boxSpec: '',
    remark: ''
  })
  dialogVisible.value = true
}

function openEdit(row: CarrierVO) {
  editing.value = true
  Object.assign(form, {
    code: row.code,
    name: row.name,
    typeCode: row.typeCode,
    zoneCode: row.zoneCode,
    locationCode: row.locationCode || '',
    useStatus: row.useStatus,
    enabled: row.enabled,
    boxSpec: row.boxSpec || '',
    remark: row.remark || ''
  })
  dialogVisible.value = true
}

async function submit() {
  await formRef.value?.validate()
  if (editing.value) {
    await carrierApi.update(form.code!, { ...form })
    ElMessage.success('载具已更新')
  } else {
    const created = await carrierApi.create({ ...form })
    ElMessage.success(`载具已新增：${created.code}`)
  }
  dialogVisible.value = false
  await load()
}

async function toggleEnabled(row: CarrierVO) {
  const next = row.enabled === '启用' ? '停用' : '启用'
  await ElMessageBox.confirm(
    next === '停用'
      ? `停用后载具「${row.code}」不再参与调度派单；在车 / 在途状态会被拒绝（2062）。`
      : `确认启用载具「${row.code}」？`,
    '状态变更',
    { type: 'warning' }
  )
  await carrierApi.changeEnabled(row.code, next)
  ElMessage.success(`已${next}`)
  await load()
}

async function remove(row: CarrierVO) {
  await ElMessageBox.confirm(
    `确认删除载具「${row.code}」？在车 / 在途（2062）或仍有库存记录（2063）时会被拒绝。`,
    '删除确认',
    { type: 'warning' }
  )
  await carrierApi.remove(row.code)
  ElMessage.success('已删除')
  await load()
}

onMounted(async () => {
  await loadTypes()
  await load()
})

/* 批量删除：仍被库存占用的载具逐条失败 */
const { selectedCount, onSelectionChange, batchDelete, deleting } = useBatchDelete<CarrierVO>({
  api: (codes) => carrierApi.batchRemove(codes),
  name: '载具',
  onDone: load
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>载具维护<PageTip :width="520">
          <b>关联链：</b>载具（t_carrier.code）→ 载具类型（type_code，规格继承）→ 所属区域（zone_code）→
          当前库位（location_code，一库位一载具）。<br />
          <b>口径：</b>类型决定规格与额定载重，所属区域 + 当前库位构成「载具占库位」关系，
          库存与搬运任务按载具编号追溯。守卫：在车 / 在途不可停用（2062），有库存记录不可删除（2063）。
        </PageTip></h2>
      </div>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="search">
        <el-input v-model="query.keyword" placeholder="按编号 / 名称 / 库位检索" clearable style="width: 240px" />
        <el-select v-model="query.typeCode" placeholder="载具类型：全部" clearable style="width: 150px">
          <el-option v-for="t in types" :key="t.code" :label="t.name" :value="t.code" />
        </el-select>
        <el-select v-model="query.useStatus" placeholder="使用状态：全部" clearable style="width: 150px">
          <el-option v-for="s in CARRIER_USE_STATUS" :key="s" :label="s" :value="s" />
        </el-select>
        <el-select v-model="query.zoneCode" placeholder="所属区域：全部" clearable style="width: 170px">
          <el-option v-for="z in zones" :key="z.code" :label="`${z.code} ${z.name}`" :value="z.code" />
        </el-select>
        <el-select v-model="query.enabled" placeholder="启用状态：全部" clearable style="width: 150px">
          <el-option label="启用" value="启用" />
          <el-option label="停用" value="停用" />
        </el-select>
        <el-button @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>

        <div class="action-bar">
          <el-button type="primary" @click="openCreate">新增载具</el-button>
          <el-button type="danger" plain :disabled="!selectedCount" :loading="deleting" @click="batchDelete">
            批量删除{{ selectedCount ? `（${selectedCount}）` : '' }}
          </el-button>
        </div>
      </div>

      <el-table
        v-loading="loading"
        :data="rows"
        border
        stripe
        @selection-change="onSelectionChange"
      >
        <el-table-column type="selection" width="44" />
        <el-table-column prop="code" label="载具编号" width="110" />
        <el-table-column prop="name" label="载具名称" min-width="130" />
        <el-table-column label="载具类型" width="120">
          <template #default="{ row }">{{ row.typeName || row.typeCode }}</template>
        </el-table-column>
        <el-table-column prop="sizeMm" label="外形尺寸(mm)" width="140" />
        <el-table-column prop="ratedLoadKg" label="额定载重(kg)" width="120" align="right" />
        <el-table-column prop="zoneCode" label="所属区域" width="130" />
        <el-table-column label="当前库位" width="150">
          <template #default="{ row }">
            <span class="mono">{{ row.locationCode || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="使用状态" width="100">
          <template #default="{ row }">
            <span class="status">
              <i class="dot" :class="row.useStatus === '在库' ? 'on' : row.useStatus === '停用' ? 'off' : 'warn'" />{{
                row.useStatus
              }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="启用状态" width="100">
          <template #default="{ row }">
            <span class="status"><i class="dot" :class="row.enabled === '启用' ? 'on' : 'off'" />{{ row.enabled }}</span>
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
        <el-table-column label="操作" width="170" fixed="right">
          <template #default="{ row }">
            <a class="op-link" @click="openEdit(row)">编辑</a>
            <span class="op-divider">|</span>
            <a class="op-link" @click="toggleEnabled(row)">{{ row.enabled === '启用' ? '停用' : '启用' }}</a>
            <span class="op-divider">|</span>
            <a class="op-link danger" @click="remove(row)">删除</a>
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

    <el-dialog v-model="dialogVisible" :title="editing ? '编辑载具' : '新增载具'" width="680px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px" class="form-grid">
        <el-form-item label="载具编号">
          <el-input v-model="form.code" :disabled="editing" placeholder="留空自动生成 CR-xxxx" />
        </el-form-item>
        <el-form-item label="载具名称" prop="name">
          <el-input v-model="form.name" placeholder="如 周转箱 001" />
        </el-form-item>
        <el-form-item label="载具类型" prop="typeCode">
          <el-select v-model="form.typeCode" placeholder="请选择" style="width: 100%">
            <el-option v-for="t in types" :key="t.code" :label="`${t.code} ${t.name}`" :value="t.code" />
          </el-select>
        </el-form-item>
        <el-form-item label="所属区域" prop="zoneCode">
          <el-select v-model="form.zoneCode" placeholder="请选择库区" style="width: 100%">
            <el-option v-for="z in zones" :key="z.code" :label="`${z.code} ${z.name}`" :value="z.code" />
          </el-select>
        </el-form-item>
        <el-form-item label="当前库位">
          <el-input v-model="form.locationCode" placeholder="如 LOC-SH-A-01-01，留空表示未占库位" />
        </el-form-item>
        <el-form-item label="使用状态">
          <el-select v-model="form.useStatus" style="width: 100%">
            <el-option v-for="s in CARRIER_USE_STATUS" :key="s" :label="s" :value="s" />
          </el-select>
        </el-form-item>
        <el-form-item label="启用状态">
          <el-radio-group v-model="form.enabled">
            <el-radio value="启用">启用</el-radio>
            <el-radio value="停用">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="适用箱规">
          <el-input v-model="form.boxSpec" placeholder="留空继承载具类型" />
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
