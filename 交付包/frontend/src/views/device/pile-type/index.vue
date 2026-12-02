<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { pileTypeApi } from '@/api/model'
import { pileApi } from '@/api/pile'
import { useBatchDelete } from '@/composables/useBatchDelete'
import { CHARGE_MODES, type PileType, type PileTypeSaveReq } from '@/types/domain'

const loading = ref(false)
const rows = ref<PileType[]>([])
const query = reactive({ keyword: '', status: '' })

/** 在用桩数：型号下挂的充电桩台数（列表聚合，与删除守卫口径一致） */
const pileCounts = ref<Record<string, number>>({})

async function loadPileCounts() {
  try {
    const data = await pileApi.page({ page: 1, size: 500 })
    const map: Record<string, number> = {}
    for (const p of data.records) {
      map[p.typeCode] = (map[p.typeCode] || 0) + 1
    }
    pileCounts.value = map
  } catch {
    pileCounts.value = {}
  }
}

async function load() {
  loading.value = true
  try {
    rows.value = await pileTypeApi.list({
      keyword: query.keyword || undefined,
      status: query.status || undefined
    })
  } catch {
    rows.value = []
  } finally {
    loading.value = false
  }
}

const dialog = reactive({ visible: false, mode: 'create' as 'create' | 'edit', code: '' })
const formRef = ref<FormInstance>()
const blank = (): PileTypeSaveReq => ({
  code: '',
  name: '',
  chargeMode: CHARGE_MODES[0],
  ratedPowerKw: 3,
  outputVoltageV: 48,
  outputCurrentA: 60,
  slots: 1,
  fitModels: '',
  status: '启用'
})
const form = reactive<PileTypeSaveReq>(blank())

const rules: FormRules = {
  code: [{ pattern: /^PT-[A-Z0-9]{2,8}$/, message: '格式为 PT-大写字母数字，如 PT-S1', trigger: 'blur' }],
  name: [{ required: true, message: '请输入型号名称', trigger: 'blur' }],
  ratedPowerKw: [{ required: true, message: '请输入额定功率', trigger: 'blur' }]
}

function openCreate() {
  dialog.mode = 'create'
  dialog.code = ''
  Object.assign(form, blank())
  dialog.visible = true
  formRef.value?.clearValidate()
}

function openEdit(row: PileType) {
  dialog.mode = 'edit'
  dialog.code = row.code
  Object.assign(form, { ...row })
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
      await pileTypeApi.create({ ...form })
      ElMessage.success('充电桩型号已创建')
    } else {
      await pileTypeApi.update(dialog.code, { ...form })
      ElMessage.success('充电桩型号已更新')
    }
    dialog.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    saving.value = false
  }
}

async function remove(row: PileType) {
  try {
    await ElMessageBox.confirm(
      `确认删除充电桩型号「${row.name}」？已有充电桩引用该型号时会被拒绝（后端 2032）。`,
      '删除充电桩型号',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await pileTypeApi.remove(row.code)
  } catch {
    return
  }
  ElMessage.success('充电桩型号已删除')
  await load()
}

onMounted(() => {
  load()
  loadPileCounts()
})

/* 批量删除：被充电桩引用的型号会逐条失败，不影响其它行 */
const { selectedCount, onSelectionChange, batchDelete, deleting } = useBatchDelete<PileType>({
  api: (codes) => pileTypeApi.batchRemove(codes),
  name: '充电桩型号',
  onDone: async () => {
    await Promise.all([load(), loadPileCounts()])
  }
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>充电桩型号（策略配置）
        <PageTip>
          <b>关联链：</b>充电桩型号（t_pile_type.code）← 充电桩（t_pile.type_code）→ 停靠点位（t_pile.point_code）。
          删除守卫：型号被充电桩引用时拒绝删除（后端 2032）。

          充电桩型号决定桩的<b>充电方式、功率、输出电压 / 电流与充电位数</b>：新建充电桩时按型号带出规格，
        调度选桩时以功率与充电位数作为候选约束，因此属于策略配置项而非纯台账。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="load">
        <el-select v-model="query.status" placeholder="状态：全部" clearable style="width: 110px" @change="load">
          <el-option label="启用" value="启用" />
          <el-option label="停用" value="停用" />
        </el-select>
        <el-input v-model="query.keyword" placeholder="搜索型号编码 / 名称" clearable style="width: 200px" @clear="load" />
        <el-button @click="load">查询</el-button>

        <div class="action-bar">
          <el-button type="primary" @click="openCreate">新增型号</el-button>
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
        <el-table-column prop="code" label="型号编码" width="110" />
        <el-table-column prop="name" label="型号名称" min-width="170" show-overflow-tooltip />
        <el-table-column prop="chargeMode" label="充电方式" width="110" />
        <el-table-column prop="ratedPowerKw" label="额定功率(kW)" width="120" align="right" />
        <el-table-column prop="outputVoltageV" label="输出电压(V)" width="110" align="right" />
        <el-table-column prop="outputCurrentA" label="输出电流(A)" width="110" align="right" />
        <el-table-column prop="slots" label="充电位数" width="90" align="right" />
        <el-table-column prop="fitModels" label="适配机型" min-width="140" show-overflow-tooltip />
        <el-table-column label="在用桩数" width="100" align="right">
          <template #default="{ row }">{{ pileCounts[row.code] ?? 0 }}</template>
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
      :title="dialog.mode === 'create' ? '新增充电桩型号' : '编辑充电桩型号'"
      width="560px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="120px">
        <el-form-item label="型号编码" prop="code">
          <el-input v-model="form.code" :disabled="dialog.mode === 'edit'" placeholder="PT-S1" />
        </el-form-item>
        <el-form-item label="型号名称" prop="name">
          <el-input v-model="form.name" placeholder="如 单枪 3kW 接触式充电桩" />
        </el-form-item>
        <el-form-item label="充电方式">
          <el-select v-model="form.chargeMode" style="width: 100%">
            <el-option v-for="m in CHARGE_MODES" :key="m" :label="m" :value="m" />
          </el-select>
        </el-form-item>
        <div class="form-grid">
          <el-form-item label="额定功率(kW)" prop="ratedPowerKw">
            <el-input-number v-model="form.ratedPowerKw" :min="0" :step="0.5" style="width: 100%" />
          </el-form-item>
          <el-form-item label="充电位数">
            <el-input-number v-model="form.slots" :min="1" :max="20" style="width: 100%" />
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="输出电压(V)">
            <el-input-number v-model="form.outputVoltageV" :min="0" :step="1" style="width: 100%" />
          </el-form-item>
          <el-form-item label="输出电流(A)">
            <el-input-number v-model="form.outputCurrentA" :min="0" :step="1" style="width: 100%" />
          </el-form-item>
        </div>
        <el-form-item label="适配机型">
          <el-input v-model="form.fitModels" placeholder="如 RBT-S 系列，多值用逗号分隔" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio value="启用">启用</el-radio>
            <el-radio value="停用">停用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>
