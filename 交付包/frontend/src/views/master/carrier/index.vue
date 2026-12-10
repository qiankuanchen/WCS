<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { carrierApi, carrierTypeApi } from '@/api/carrier'
import { useZones } from '@/composables/useOptions'
import type {
  CarrierBatchGenReq,
  CarrierQuery,
  CarrierSaveReq,
  CarrierVO
} from '@/types/domain'
import { useBatchDelete } from '@/composables/useBatchDelete'

const loading = ref(false)
const rows = ref<CarrierVO[]>([])
const total = ref(0)
const query = reactive<CarrierQuery>({
  keyword: '',
  typeCode: '',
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
  Object.assign(query, { keyword: '', typeCode: '', zoneCode: '', enabled: '', page: 1 })
  load()
}

/* ---------------- 批量生成 ---------------- */
const genDialog = reactive({ visible: false })
const genFormRef = ref()
const genForm = reactive<CarrierBatchGenReq>({
  codePrefix: 'CR-',
  startSeq: 1,
  digits: 4,
  count: 10,
  typeCode: '',
  zoneCode: '',
  namePrefix: '',
  remark: ''
})
const genSaving = ref(false)

/** 位数上限：10^digits - 1，超出时前端直接拦住 */
const maxSeq = computed(() => Math.pow(10, genForm.digits || 1) - 1)
const seqOverflow = computed(() => {
  const end = (genForm.startSeq || 0) + (genForm.count || 0) - 1
  return end > maxSeq.value
})

/** 编号预览：取前 3 个和后 1 个，避免撑爆弹窗 */
const codePreview = computed(() => {
  const digits = genForm.digits || 1
  const prefix = genForm.codePrefix || ''
  const start = genForm.startSeq || 1
  const n = genForm.count || 0
  if (n <= 0) return ''
  const fmt = (s: number) => prefix + String(s).padStart(digits, '0')
  if (n <= 4) {
    return Array.from({ length: n }, (_, i) => fmt(start + i)).join('、')
  }
  return `${fmt(start)}、${fmt(start + 1)}、${fmt(start + 2)} … ${fmt(start + n - 1)}（共 ${n} 个）`
})

const genRules = {
  startSeq: [{ required: true, message: '请填写起始序号', trigger: 'blur' }],
  digits: [{ required: true, message: '请填写数字位数', trigger: 'blur' }],
  count: [{ required: true, message: '请填写生成数量', trigger: 'blur' }],
  typeCode: [{ required: true, message: '请选择载具类型', trigger: 'change' }],
  zoneCode: [{ required: true, message: '请选择所属库区', trigger: 'change' }]
}

function openGenerate() {
  Object.assign(genForm, {
    codePrefix: 'CR-',
    startSeq: 1,
    digits: 4,
    count: 10,
    typeCode: types.value[0]?.code || '',
    zoneCode: zones.value[0]?.code || '',
    namePrefix: '',
    remark: ''
  })
  genDialog.visible = true
  genFormRef.value?.clearValidate()
}

async function submitGenerate() {
  const valid = await genFormRef.value?.validate().catch(() => false)
  if (!valid) return
  if (seqOverflow.value) {
    ElMessage.warning(
      `按「${genForm.digits} 位数字」编号最大到 ${maxSeq.value}，当前将累计到 ` +
        `${(genForm.startSeq || 0) + (genForm.count || 0) - 1}，请调大位数或减小数量`
    )
    return
  }
  genSaving.value = true
  try {
    const r = await carrierApi.batchGenerate({ ...genForm })
    ElMessage.success(`已生成 ${r.created} 个载具：${r.firstCode} ~ ${r.lastCode}`)
    genDialog.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    genSaving.value = false
  }
}

/* ---------------- 编辑 ---------------- */
const dialogVisible = ref(false)
const editingCode = ref('')
const formRef = ref()
const form = reactive<CarrierSaveReq>({
  code: '',
  name: '',
  typeCode: '',
  zoneCode: '',
  enabled: '启用',
  remark: ''
})

const rules = {
  name: [{ required: true, message: '请输入载具名称', trigger: 'blur' }],
  typeCode: [{ required: true, message: '请选择载具类型', trigger: 'change' }],
  zoneCode: [{ required: true, message: '请选择所属库区', trigger: 'change' }]
}

function openEdit(row: CarrierVO) {
  editingCode.value = row.code
  Object.assign(form, {
    code: row.code,
    name: row.name,
    typeCode: row.typeCode,
    zoneCode: row.zoneCode,
    enabled: row.enabled,
    remark: row.remark || ''
  })
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  await carrierApi.update(editingCode.value, { ...form })
  ElMessage.success('载具已更新')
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
        <h2>载具维护<PageTip :width="540">
          <b>关联链：</b>载具（t_carrier.code）→ 载具类型（type_code，规格继承）→ 所属库区（zone_code）。<br />
          <b>编号规则：</b><code>前缀（选填）+ 起始序号按位数补零</code>，依次累计。例：前缀 CR-、起始 1、位数 4、数量 10
          → <code>CR-0001 ~ CR-0010</code>。<b>位数决定上限</b>：4 位最大 9999，起始 + 数量超出位数上限会被拒绝。<br />
          <b>口径：</b>类型决定规格与额定载重；使用状态与占库位由库存 / 搬运任务驱动，不在此人工维护。
          守卫：在车 / 在途不可停用（2062），有库存记录不可删除（2063）。
        </PageTip></h2>
      </div>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="search">
        <el-input v-model="query.keyword" placeholder="按编号 / 名称检索" clearable style="width: 220px" />
        <el-select v-model="query.typeCode" placeholder="载具类型：全部" clearable style="width: 150px">
          <el-option v-for="t in types" :key="t.code" :label="t.name" :value="t.code" />
        </el-select>
        <el-select v-model="query.zoneCode" placeholder="所属库区：全部" clearable style="width: 170px">
          <el-option v-for="z in zones" :key="z.code" :label="`${z.code} ${z.name}`" :value="z.code" />
        </el-select>
        <el-select v-model="query.enabled" placeholder="启用状态：全部" clearable style="width: 150px">
          <el-option label="启用" value="启用" />
          <el-option label="停用" value="停用" />
        </el-select>
        <el-button @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>

        <div class="action-bar">
          <el-button v-perm="'BTN:P07:CREATE'" type="primary" @click="openGenerate">批量生成载具</el-button>
          <el-button v-perm="'BTN:P07:DELETE'" type="danger" plain :disabled="!selectedCount" :loading="deleting" @click="batchDelete">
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
        <el-table-column prop="code" label="载具编号" width="130" />
        <el-table-column prop="name" label="载具名称" min-width="150" />
        <el-table-column label="载具类型" width="140">
          <template #default="{ row }">{{ row.typeName || row.typeCode }}</template>
        </el-table-column>
        <el-table-column prop="sizeMm" label="外形尺寸(mm)" width="150" />
        <el-table-column prop="ratedLoadKg" label="额定载重(kg)" width="130" align="right" />
        <el-table-column label="所属库区" width="150">
          <template #default="{ row }">{{ row.zoneCode }}<span v-if="row.zoneName"> · {{ row.zoneName }}</span></template>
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
            <a class="op-link" v-perm="'BTN:P07:EDIT'" @click="openEdit(row)">编辑</a>
            <span class="op-divider">|</span>
            <a class="op-link" v-perm="'BTN:P07:TOGGLE'" @click="toggleEnabled(row)">{{ row.enabled === '启用' ? '停用' : '启用' }}</a>
            <span class="op-divider">|</span>
            <a class="op-link danger" v-perm="'BTN:P07:DELETE'" @click="remove(row)">删除</a>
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

    <!-- 批量生成 -->
    <el-dialog v-model="genDialog.visible" title="批量生成载具" width="620px" destroy-on-close>
      <el-form ref="genFormRef" :model="genForm" :rules="genRules" label-width="110px" class="form-grid">
        <el-form-item label="载具前缀">
          <el-input v-model="genForm.codePrefix" placeholder="选填，如 CR-（留空则纯序号）" maxlength="12" />
        </el-form-item>
        <el-form-item label="数字位数" prop="digits">
          <el-input-number v-model="genForm.digits" :min="1" :max="8" style="width: 100%" />
        </el-form-item>
        <el-form-item label="起始序号" prop="startSeq">
          <el-input-number v-model="genForm.startSeq" :min="1" :max="maxSeq" style="width: 100%" />
        </el-form-item>
        <el-form-item label="生成数量" prop="count">
          <el-input-number v-model="genForm.count" :min="1" :max="500" style="width: 100%" />
        </el-form-item>
        <el-form-item label="载具类型" prop="typeCode">
          <el-select v-model="genForm.typeCode" placeholder="请选择" style="width: 100%">
            <el-option v-for="t in types" :key="t.code" :label="`${t.code} ${t.name}`" :value="t.code" />
          </el-select>
        </el-form-item>
        <el-form-item label="所属库区" prop="zoneCode">
          <el-select v-model="genForm.zoneCode" placeholder="请选择库区" filterable style="width: 100%">
            <el-option v-for="z in zones" :key="z.code" :label="`${z.code} ${z.name}`" :value="z.code" />
          </el-select>
        </el-form-item>
        <el-form-item label="名称前缀" class="span-2">
          <el-input v-model="genForm.namePrefix" placeholder="选填，留空用载具类型名称；实际名称 = 前缀 + 补零序号" maxlength="32" />
        </el-form-item>
        <el-form-item label="备注" class="span-2">
          <el-input v-model="genForm.remark" type="textarea" :rows="2" maxlength="200" show-word-limit />
        </el-form-item>
      </el-form>

      <div class="gen-box" :class="{ bad: seqOverflow }">
        <div class="gen-line">
          编号预览：<span class="mono">{{ codePreview || '—' }}</span>
        </div>
        <div class="gen-line sub">
          位数上限 {{ maxSeq }}，本次累计到
          {{ (genForm.startSeq || 0) + (genForm.count || 0) - 1 }}
          <template v-if="seqOverflow">　·　<span class="bad-txt">已超出位数上限</span></template>
        </div>
      </div>

      <template #footer>
        <el-button @click="genDialog.visible = false">取消</el-button>
        <el-button v-perm="'BTN:P07:CREATE'" type="primary" :loading="genSaving" :disabled="seqOverflow" @click="submitGenerate">
          开始生成
        </el-button>
      </template>
    </el-dialog>

    <!-- 编辑 -->
    <el-dialog v-model="dialogVisible" title="编辑载具" width="620px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px" class="form-grid">
        <el-form-item label="载具编号">
          <el-input :model-value="form.code" disabled />
        </el-form-item>
        <el-form-item label="载具名称" prop="name">
          <el-input v-model="form.name" placeholder="如 周转箱 0001" />
        </el-form-item>
        <el-form-item label="载具类型" prop="typeCode">
          <el-select v-model="form.typeCode" placeholder="请选择" style="width: 100%">
            <el-option v-for="t in types" :key="t.code" :label="`${t.code} ${t.name}`" :value="t.code" />
          </el-select>
        </el-form-item>
        <el-form-item label="所属库区" prop="zoneCode">
          <el-select v-model="form.zoneCode" placeholder="请选择库区" filterable style="width: 100%">
            <el-option v-for="z in zones" :key="z.code" :label="`${z.code} ${z.name}`" :value="z.code" />
          </el-select>
        </el-form-item>
        <el-form-item label="启用状态">
          <el-radio-group v-model="form.enabled">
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

<style scoped>
.gen-box {
  margin: 4px 0 0;
  padding: 10px 12px;
  background: #f7f9fc;
  border-radius: 6px;
  font-size: 13px;
  line-height: 1.8;
}
.gen-box.bad {
  background: #fff1f0;
}
.bad-txt {
  color: #f53f3f;
}
.sub {
  color: var(--wcs-sub);
  font-size: 12px;
}
.pager {
  display: flex;
  justify-content: flex-end;
  padding: 12px 4px 4px;
}
</style>
