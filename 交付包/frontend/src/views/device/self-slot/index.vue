<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { robotApi } from '@/api/robot'
import { selfSlotApi } from '@/api/selfSlot'
import {
  SELF_SLOT_LOCK_RULES,
  SELF_SLOT_STATUS,
  type Robot,
  type SelfSlot,
  type SelfSlotSaveReq
} from '@/types/domain'
import { useBatchDelete } from '@/composables/useBatchDelete'

const loading = ref(false)
const rows = ref<SelfSlot[]>([])
const total = ref(0)
const robots = ref<Robot[]>([])

const query = reactive({
  robotCode: '',
  slotStatus: '',
  keyword: '',
  page: 1,
  size: 20
})

async function loadRobots() {
  try {
    const data = await robotApi.page({ page: 1, size: 500 })
    robots.value = data.records
  } catch {
    robots.value = []
  }
}

async function load() {
  loading.value = true
  try {
    const data = await selfSlotApi.page({
      robotCode: query.robotCode || undefined,
      slotStatus: query.slotStatus || undefined,
      keyword: query.keyword || undefined,
      page: query.page,
      size: query.size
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

function search() {
  query.page = 1
  load()
}

function reset() {
  query.robotCode = ''
  query.slotStatus = ''
  query.keyword = ''
  query.page = 1
  load()
}

const fmt = (t?: string | null) => (t ? t.replace('T', ' ').slice(0, 19) : '—')

function statusType(s: string) {
  if (s === '占用') return 'primary'
  if (s === '锁定') return 'warning'
  return 'success'
}

const robotOptions = computed(() =>
  robots.value.map((r) => ({ value: r.code, label: `${r.code} · ${r.name}` }))
)

const dialog = reactive({ visible: false, mode: 'create' as 'create' | 'edit', slotCode: '' })
const formRef = ref<FormInstance>()
const blank = (): SelfSlotSaveReq => ({
  robotCode: '',
  layer: 1,
  col: 1,
  lockRule: SELF_SLOT_LOCK_RULES[1],
  remark: ''
})
const form = reactive<SelfSlotSaveReq>(blank())

/** 编码预览：与后端 buildCode 一致 */
const codePreview = computed(() => {
  if (!form.robotCode) return '选择机器人后自动生成'
  return `SLF-${form.robotCode.replace(/-/g, '')}-${form.layer || 1}-${form.col || 1}`
})

/** 机型由机器人带出，不可选 */
const modelText = computed(() => {
  const robot = robots.value.find((r) => r.code === form.robotCode)
  if (!robot) return '—'
  return `${robot.modelCode}${robot.slots ? ` · ${robot.slots} 个载货位` : ''}`
})

const rules: FormRules = {
  robotCode: [{ required: true, message: '请选择所属机器人', trigger: 'change' }],
  layer: [{ required: true, message: '请输入层', trigger: 'blur' }],
  col: [{ required: true, message: '请输入列', trigger: 'blur' }],
  lockRule: [{ required: true, message: '请选择锁定规则', trigger: 'change' }]
}

function openCreate() {
  dialog.mode = 'create'
  dialog.slotCode = ''
  Object.assign(form, blank())
  dialog.visible = true
  formRef.value?.clearValidate()
}

function openEdit(row: SelfSlot) {
  dialog.mode = 'edit'
  dialog.slotCode = row.slotCode
  Object.assign(form, {
    robotCode: row.robotCode,
    modelCode: row.modelCode,
    layer: row.layer,
    col: row.col,
    carrierCode: row.carrierCode,
    slotStatus: row.slotStatus,
    lockRule: row.lockRule,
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
      await selfSlotApi.create({ ...form })
      ElMessage.success('自身库位已创建')
    } else {
      await selfSlotApi.update(dialog.slotCode, { ...form })
      ElMessage.success('自身库位已更新')
    }
    dialog.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    saving.value = false
  }
}

async function clearSlot(row: SelfSlot) {
  if (row.slotStatus !== '占用') {
    ElMessage.warning('只有「占用」的库位需要清空载具')
    return
  }
  try {
    await ElMessageBox.confirm(
      `确认清空「${row.slotCode}」上的载具 ${row.carrierCode || ''}？清空后库位状态置回空闲，库位本身保留。`,
      '清空自身库位',
      { type: 'warning', confirmButtonText: '确认清空', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await selfSlotApi.clear(row.slotCode)
  } catch {
    return
  }
  ElMessage.success('载具已清空')
  await load()
}

async function remove(row: SelfSlot) {
  try {
    await ElMessageBox.confirm(
      `确认删除自身库位「${row.slotCode}」？库位上有载具时需先清空。`,
      '删除自身库位',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await selfSlotApi.remove(row.slotCode)
  } catch {
    return
  }
  ElMessage.success('自身库位已删除')
  await load()
}

onMounted(async () => {
  await loadRobots()
  await load()
})

/* 批量删除：仍占用载具的库位逐条失败，需先清空 */
const { selectedCount, onSelectionChange, batchDelete, deleting } = useBatchDelete<SelfSlot>({
  api: (codes) => selfSlotApi.batchRemove(codes),
  keyOf: (row) => row.slotCode,
  labelOf: (row) => row.slotCode,
  name: '自身库位',
  onDone: load
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>自身库配置
        <PageTip>
          <b>关联链：</b>机器人（t_robot.code）→ 自身库位（t_self_slot.robot_code）→ 当前载具（t_self_slot.carrier_code）。
          库位「占用」时有载具，需先清空才能删除；锁定的库位不参与自动分配。

          自身库位是<b>机器人本体上的载货位</b>：编码按「SLF-机器人编码-层-列」自动生成，同一机器人的层 + 列唯一。
        载具随取放箱进出自身库位，锁定规则决定调度过程中该库位是否可被占用。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="search">
        <el-select v-model="query.robotCode" placeholder="所属机器人：全部" clearable filterable style="width: 190px" @change="search">
          <el-option v-for="r in robotOptions" :key="r.value" :label="r.label" :value="r.value" />
        </el-select>
        <el-select v-model="query.slotStatus" placeholder="库位状态：全部" clearable style="width: 150px" @change="search">
          <el-option v-for="s in SELF_SLOT_STATUS" :key="s" :label="s" :value="s" />
        </el-select>
        <el-input v-model="query.keyword" placeholder="搜索库位编码 / 载具编号" clearable style="width: 210px" @clear="search" />
        <el-button @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>

        <div class="action-bar">
          <el-button type="primary" @click="openCreate">新增自身库位</el-button>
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
        <el-table-column prop="slotCode" label="自身库位编码" width="160" />
        <el-table-column label="所属机器人" min-width="170">
          <template #default="{ row }">
            <span class="k">{{ row.robotCode }}</span>
            <span v-if="row.robotName" class="sub"> · {{ row.robotName }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="modelCode" label="机型" width="130" />
        <el-table-column prop="layer" label="层" width="70" align="center" />
        <el-table-column prop="col" label="列" width="70" align="center" />
        <el-table-column label="当前载具" min-width="150">
          <template #default="{ row }">
            <template v-if="row.carrierCode">
              <span class="k">{{ row.carrierCode }}</span>
              <span v-if="row.carrierTypeName" class="sub"> · {{ row.carrierTypeName }}</span>
            </template>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>
        <el-table-column label="库位状态" width="100">
          <template #default="{ row }">
            <el-tag :type="statusType(row.slotStatus)" effect="light" size="small">{{ row.slotStatus }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="lockRule" label="锁定规则" width="130" />
        <el-table-column label="操作人" width="100">
          <template #default="{ row }">{{ row.operator || '—' }}</template>
        </el-table-column>
        <el-table-column label="更新时间" width="170">
          <template #default="{ row }">{{ fmt(row.updatedAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="160" fixed="right">
          <template #default="{ row }">
            <span class="op-link" @click="openEdit(row)">编辑</span>
            <span class="op-divider">|</span>
            <span class="op-link" :class="{ disabled: row.slotStatus !== '占用' }" @click="clearSlot(row)">清空</span>
            <span class="op-divider">|</span>
            <span class="op-link danger" @click="remove(row)">删除</span>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.size"
          :total="total"
          :page-sizes="[20, 50, 100, 200]"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @current-change="load"
          @size-change="search"
        />
      </div>
    </div>

    <el-dialog
      v-model="dialog.visible"
      :title="dialog.mode === 'create' ? '新增自身库位' : '编辑自身库位'"
      width="560px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px">
        <el-form-item label="所属机器人" prop="robotCode">
          <el-select
            v-model="form.robotCode"
            placeholder="请选择机器人"
            filterable
            :disabled="dialog.mode === 'edit'"
            style="width: 100%"
          >
            <el-option v-for="r in robotOptions" :key="r.value" :label="r.label" :value="r.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="机型">
          <el-input :model-value="modelText" disabled />
        </el-form-item>
        <div class="form-grid">
          <el-form-item label="层" prop="layer">
            <el-input-number v-model="form.layer" :min="1" :max="20" :disabled="dialog.mode === 'edit'" style="width: 100%" />
          </el-form-item>
          <el-form-item label="列" prop="col">
            <el-input-number v-model="form.col" :min="1" :max="50" :disabled="dialog.mode === 'edit'" style="width: 100%" />
          </el-form-item>
        </div>
        <el-form-item label="库位编码">
          <el-input :model-value="codePreview" disabled />
        </el-form-item>
        <el-form-item label="锁定规则" prop="lockRule">
          <el-radio-group v-model="form.lockRule">
            <el-radio v-for="r in SELF_SLOT_LOCK_RULES" :key="r" :value="r">{{ r }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="255" show-word-limit />
        </el-form-item>
      </el-form>
      <div class="dlg-tip">
        层 / 列确定后编码不可修改；同一机器人的层 + 列组合唯一。锁定规则为「常驻锁定」的库位不参与自动分配。
      </div>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.sub {
  color: var(--wcs-sub);
  font-size: 12px;
}

.muted {
  color: var(--wcs-sub);
}

.op-link.disabled {
  color: #c0c4cc;
  cursor: not-allowed;
}

.op-link.danger {
  color: var(--el-color-danger);
}

.dlg-tip {
  margin-top: -4px;
  padding: 0 10px 4px 120px;
  font-size: 12px;
  color: var(--wcs-sub);
  line-height: 1.7;
}

.pager {
  display: flex;
  justify-content: flex-end;
  padding: 12px 4px 4px;
}
</style>
