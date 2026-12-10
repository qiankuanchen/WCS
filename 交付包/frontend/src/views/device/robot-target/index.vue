<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { robotModelApi, robotTargetApi } from '@/api/robotModel'
import { carrierTypeApi } from '@/api/carrier'
import type {
  CarrierType,
  RobotModelVO,
  RobotTargetSaveReq,
  RobotTargetVO
} from '@/types/domain'
import { useBatchDelete } from '@/composables/useBatchDelete'

const loading = ref(false)
const rows = ref<RobotTargetVO[]>([])
const models = ref<RobotModelVO[]>([])
const carrierTypes = ref<CarrierType[]>([])
const query = reactive({ modelCode: '', carrierTypeCode: '', status: '' })

async function load() {
  loading.value = true
  try {
    rows.value = await robotTargetApi.list({
      modelCode: query.modelCode || undefined,
      carrierTypeCode: query.carrierTypeCode || undefined,
      status: query.status || undefined
    })
  } catch {
    rows.value = []
  } finally {
    loading.value = false
  }
}

function reset() {
  query.modelCode = ''
  query.carrierTypeCode = ''
  query.status = ''
  load()
}

const modelMap = computed(() => new Map(models.value.map((m) => [m.code, m])))
const typeMap = computed(() => new Map(carrierTypes.value.map((t) => [t.code, t])))

/** 选中型号的规格提示：目标对象是否超载重 */
const formModel = computed(() => modelMap.value.get(form.modelCode))
const formType = computed(() => typeMap.value.get(form.carrierTypeCode))
const loadWarning = computed(() => {
  const m = formModel.value
  const t = formType.value
  if (!m || !t || !t.ratedLoadKg || !m.ratedLoadKg) return ''
  if (t.ratedLoadKg > m.ratedLoadKg) {
    return `载具类型额定载重 ${t.ratedLoadKg}kg 超过型号额定载重 ${m.ratedLoadKg}kg，实际作业会触发超载告警`
  }
  return ''
})

const dialog = reactive({ visible: false, mode: 'create' as 'create' | 'edit', id: 0 })
const formRef = ref<FormInstance>()
const form = reactive<RobotTargetSaveReq>({
  modelCode: '',
  carrierTypeCode: '',
  status: '启用',
  remark: ''
})

const rules: FormRules = {
  modelCode: [{ required: true, message: '请选择机器人型号', trigger: 'change' }],
  carrierTypeCode: [{ required: true, message: '请选择目标对象（载具类型）', trigger: 'change' }]
}

function openCreate() {
  dialog.mode = 'create'
  dialog.id = 0
  Object.assign(form, {
    modelCode: query.modelCode || '',
    carrierTypeCode: '',
    status: '启用',
    remark: ''
  })
  dialog.visible = true
  formRef.value?.clearValidate()
}

function openEdit(row: RobotTargetVO) {
  dialog.mode = 'edit'
  dialog.id = row.id
  Object.assign(form, {
    modelCode: row.modelCode,
    carrierTypeCode: row.carrierTypeCode,
    status: row.status,
    remark: row.remark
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
      await robotTargetApi.create({ ...form })
      ElMessage.success('目标对象配置已新增')
    } else {
      await robotTargetApi.update(dialog.id, { ...form })
      ElMessage.success('目标对象配置已更新')
    }
    dialog.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    saving.value = false
  }
}

async function toggle(row: RobotTargetVO) {
  const next = row.status === '启用' ? '停用' : '启用'
  try {
    await ElMessageBox.confirm(
      next === '停用'
        ? `停用后型号「${row.modelName}」将不再派发「${row.carrierTypeName}」的搬运任务，确认停用？`
        : `确认恢复型号「${row.modelName}」对「${row.carrierTypeName}」的派单？`,
      next === '停用' ? '停用配置' : '启用配置',
      { type: 'warning', confirmButtonText: `确认${next}`, cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await robotTargetApi.changeStatus(row.id, next)
  } catch {
    return
  }
  ElMessage.success(`配置已${next}`)
  await load()
}

async function remove(row: RobotTargetVO) {
  try {
    await ElMessageBox.confirm(
      `确认删除「${row.modelName} × ${row.carrierTypeName}」的目标对象配置？删除后该组合不再参与派单。`,
      '删除目标对象配置',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await robotTargetApi.remove(row.id)
  } catch {
    return
  }
  ElMessage.success('目标对象配置已删除')
  await load()
}

onMounted(async () => {
  const [ms, ts] = await Promise.all([
    robotModelApi.list().catch(() => []),
    carrierTypeApi.list().catch(() => [])
  ])
  models.value = ms
  carrierTypes.value = ts
  await load()
})

/* 批量删除：目标对象配置按 id 删除 */
const { selectedCount, onSelectionChange, batchDelete, deleting } = useBatchDelete<RobotTargetVO>({
  api: (ids) => robotTargetApi.batchRemove(ids),
  keyOf: (row) => String(row.id),
  labelOf: (row) => `${row.modelCode}/${row.carrierTypeCode}`,
  name: '目标对象配置',
  onDone: load
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>机器人目标对象配置
        <PageTip>
          <b>关联链：</b>机器人型号（t_robot_model.code）— 目标对象配置（t_robot_target）— 载具类型（t_carrier_type.code）；
          额定载重取自型号，用于与载具类型规格做超载校验。

          目标对象 = 机器人<b>能搬运哪一类载具（箱型）</b>。一条配置代表「某型号 × 某载具类型」的可派单组合，
        调度在下发任务前按此表校验，未配置的组合会被直接拒绝。同一组合只能存在一条（后端 2084）。<br />
          <b>承载单位（整箱 / 整托）：</b>型号能搬箱还是搬托，由这里生效——配了承载单位为「整箱」的载具，
          该型号才能接整箱任务；配了「整托」的载具才能接整托任务。型号本身不单独配置该能力。<br />
          <b>注意：</b>没有启用配置的型号派不到任何任务。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="load">
        <el-select v-model="query.modelCode" placeholder="机器人型号：全部" clearable filterable style="width: 180px" @change="load">
          <el-option v-for="m in models" :key="m.code" :label="`${m.name}（${m.code}）`" :value="m.code" />
        </el-select>
        <el-select v-model="query.carrierTypeCode" placeholder="载具类型：全部" clearable filterable style="width: 180px" @change="load">
          <el-option v-for="t in carrierTypes" :key="t.code" :label="`${t.name}（${t.code}）`" :value="t.code" />
        </el-select>
        <el-select v-model="query.status" placeholder="状态：全部" clearable style="width: 110px" @change="load">
          <el-option label="启用" value="启用" />
          <el-option label="停用" value="停用" />
        </el-select>
        <el-button @click="load">查询</el-button>
        <el-button @click="reset">重置</el-button>

        <div class="action-bar">
          <el-button v-perm="'BTN:P27:CREATE'" type="primary" @click="openCreate">新增配置</el-button>
          <el-button v-perm="'BTN:P27:DELETE'" type="danger" plain :disabled="!selectedCount" :loading="deleting" @click="batchDelete">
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
        <el-table-column label="机器人型号" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">
            {{ row.modelName }}
            <span class="mono">（{{ row.modelCode }}）</span>
          </template>
        </el-table-column>
        <el-table-column label="目标对象（载具类型）" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">
            {{ row.carrierTypeName }}
            <span class="mono">（{{ row.carrierTypeCode }}）</span>
          </template>
        </el-table-column>
        <el-table-column label="承载单位" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="row.cargoType === '整托' ? 'warning' : 'info'" effect="plain">
              {{ row.cargoType || '整箱' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="ratedLoadKg" label="额定载重(kg)" width="120" align="right" />
        <el-table-column prop="remark" label="备注" min-width="200" show-overflow-tooltip />
        <el-table-column label="状态" width="86">
          <template #default="{ row }">
            <span class="status">
              <i class="dot" :class="row.status === '启用' ? 'on' : 'off'" />
              {{ row.status }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="operator" label="操作人" width="100" />
        <el-table-column label="更新时间" width="160">
          <template #default="{ row }">{{ row.updatedAt?.replace('T', ' ').slice(0, 16) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="180" fixed="right">
          <template #default="{ row }">
            <span class="op-link" v-perm="'BTN:P27:EDIT'" @click="openEdit(row)">编辑</span>
            <span class="op-divider">|</span>
            <span class="op-link" v-perm="'BTN:P27:TOGGLE'" @click="toggle(row)">{{ row.status === '启用' ? '停用' : '启用' }}</span>
            <span class="op-divider">|</span>
            <span class="op-link" v-perm="'BTN:P27:DELETE'" @click="remove(row)">删除</span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog
      v-model="dialog.visible"
      :title="dialog.mode === 'create' ? '新增目标对象配置' : '编辑目标对象配置'"
      width="560px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="120px">
        <el-form-item label="机器人型号" prop="modelCode">
          <el-select v-model="form.modelCode" filterable placeholder="选择型号" style="width: 100%">
            <el-option v-for="m in models" :key="m.code" :label="`${m.name}（${m.code}）`" :value="m.code" />
          </el-select>
        </el-form-item>
        <el-form-item label="目标对象" prop="carrierTypeCode">
          <el-select v-model="form.carrierTypeCode" filterable placeholder="选择载具类型或 ALL" style="width: 100%">
            <el-option label="ALL（全部载具）" value="ALL" />
            <el-option
              v-for="t in carrierTypes"
              :key="t.code"
              :label="`${t.name}（${t.code}）· ${t.cargoType || '整箱'}`"
              :value="t.code"
            />
          </el-select>
          <div class="sub" style="font-size: 12px; line-height: 1.6">
            选具体载具：只有该类型载具的任务能派给此型号；选 <b>ALL</b>：整箱与整托任务都能接。
          </div>
        </el-form-item>
        <div v-if="loadWarning" class="rel-tip" style="margin-bottom: 12px">
          <span><b>规格提醒：</b>{{ loadWarning }}</span>
        </div>
        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio value="启用">启用</el-radio>
            <el-radio value="停用">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" placeholder="如 需加装限位挡块 / 满载超重暂停派单" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>
