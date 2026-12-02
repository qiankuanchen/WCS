<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { chargeRuleApi } from '@/api/policy'
import { robotModelApi } from '@/api/robotModel'
import { pileTypeApi } from '@/api/model'
import type { ChargeRule, ChargeRuleSaveReq } from '@/types/domain'
import { useBatchDelete } from '@/composables/useBatchDelete'

const loading = ref(false)
const submitting = ref(false)
const rows = ref<ChargeRule[]>([])
const total = ref(0)

const query = reactive({
  keyword: '',
  modelCode: '',
  preemptRule: '',
  status: '',
  page: 1,
  size: 20
})

const modelOptions = ref<{ code: string; name: string }[]>([])
const pileOptions = ref<{ code: string; name: string }[]>([])

const MODEL_ALL = '全部机型'
const PILE_ALL = '不限型号'
const PREEMPT_OPTIONS = ['不抢占', '任务可抢占', '强制抢占']
const PILE_SELECT_OPTIONS = ['就近空闲桩', '排队最短的桩', '同库区空闲桩', '换电站位', '指定桩位']
const AFTER_FULL_OPTIONS = ['释放充电桩并归巢待命', '保留桩位等待任务', '转入空闲停放区']
const PERIOD_OPTIONS = ['全天', '12:00 - 13:30', '22:00 - 06:00', '08:00 - 20:00']

const modelSelectOptions = computed(() => [MODEL_ALL, ...modelOptions.value.map((m) => m.code)])
const pileSelectOptions = computed(() => [PILE_ALL, ...pileOptions.value.map((p) => p.code)])

async function load() {
  loading.value = true
  try {
    const res = await chargeRuleApi.page({ ...query })
    rows.value = res.records || []
    total.value = res.total || 0
  } catch {
    /* 提示已弹出 */
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  load()
}

function resetQuery() {
  query.keyword = ''
  query.modelCode = ''
  query.preemptRule = ''
  query.status = ''
  query.page = 1
  load()
}

/* ---------------- 新增 / 编辑弹窗 ---------------- */
const dialog = ref(false)
const editing = ref<string | null>(null)

const form = reactive<ChargeRuleSaveReq>({
  ruleCode: '',
  ruleName: '',
  modelCode: MODEL_ALL,
  triggerSoc: 20,
  targetSoc: 90,
  minOrderSoc: 25,
  pileModelScope: PILE_ALL,
  pileSelect: '就近空闲桩',
  maxChargeMin: 120,
  retryTimes: 3,
  retryIntervalMin: 30,
  allowOrderCharging: '否',
  preemptRule: '不抢占',
  afterFullAction: '释放充电桩并归巢待命',
  forceCharge: '开启',
  activePeriod: '全天',
  status: '启用',
  remark: ''
})

function resetForm() {
  Object.assign(form, {
    ruleCode: '',
    ruleName: '',
    modelCode: MODEL_ALL,
    triggerSoc: 20,
    targetSoc: 90,
    minOrderSoc: 25,
    pileModelScope: PILE_ALL,
    pileSelect: '就近空闲桩',
    maxChargeMin: 120,
    retryTimes: 3,
    retryIntervalMin: 30,
    allowOrderCharging: '否',
    preemptRule: '不抢占',
    afterFullAction: '释放充电桩并归巢待命',
    forceCharge: '开启',
    activePeriod: '全天',
    status: '启用',
    remark: ''
  })
}

function openCreate() {
  editing.value = null
  resetForm()
  dialog.value = true
}

function openEdit(row: ChargeRule) {
  editing.value = row.ruleCode
  Object.assign(form, {
    ruleCode: row.ruleCode,
    ruleName: row.ruleName,
    modelCode: row.modelCode || MODEL_ALL,
    triggerSoc: row.triggerSoc ?? null,
    targetSoc: row.targetSoc ?? null,
    minOrderSoc: row.minOrderSoc ?? null,
    pileModelScope: row.pileModelScope || PILE_ALL,
    pileSelect: row.pileSelect || '就近空闲桩',
    maxChargeMin: row.maxChargeMin ?? null,
    retryTimes: row.retryTimes ?? null,
    retryIntervalMin: row.retryIntervalMin ?? null,
    allowOrderCharging: row.allowOrderCharging || '否',
    preemptRule: row.preemptRule || '不抢占',
    afterFullAction: row.afterFullAction || '释放充电桩并归巢待命',
    forceCharge: row.forceCharge || '开启',
    activePeriod: row.activePeriod || '全天',
    status: row.status || '启用',
    remark: row.remark || ''
  })
  dialog.value = true
}

async function submit() {
  if (!form.ruleName?.trim()) {
    ElMessage.warning('请填写规则名称')
    return
  }
  const trigger = form.triggerSoc
  const target = form.targetSoc
  if (trigger != null && target != null && target <= trigger) {
    ElMessage.warning('目标充电电量需高于触发充电电量')
    return
  }
  submitting.value = true
  try {
    if (editing.value) {
      await chargeRuleApi.update(editing.value, { ...form })
      ElMessage.success('策略已保存')
    } else {
      await chargeRuleApi.create({ ...form })
      ElMessage.success('策略已新增')
    }
    dialog.value = false
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    submitting.value = false
  }
}

async function toggleStatus(row: ChargeRule) {
  const next = row.status === '启用' ? '停用' : '启用'
  try {
    await ElMessageBox.confirm(
      next === '启用'
        ? `启用 ${row.ruleCode} 后，机型 ${row.modelCode} 将按此规则充电。`
        : `停用 ${row.ruleCode} 后，机型 ${row.modelCode} 将回落到其他启用规则或系统默认口径。`,
      `${next}策略`,
      { type: 'warning', confirmButtonText: next, cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await chargeRuleApi.changeStatus(row.ruleCode, next)
    ElMessage.success(`已${next}`)
    await load()
  } catch {
    /* 提示已弹出 */
  }
}

async function remove(row: ChargeRule) {
  try {
    await ElMessageBox.confirm(`删除策略 ${row.ruleCode}（${row.ruleName}）后不可恢复。`, '删除策略', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await chargeRuleApi.remove(row.ruleCode)
    ElMessage.success('已删除')
    await load()
  } catch {
    /* 提示已弹出 */
  }
}

onMounted(async () => {
  load()
  try {
    const [models, piles] = await Promise.all([robotModelApi.list(), pileTypeApi.list()])
    modelOptions.value = (models || []).map((m: any) => ({ code: m.code, name: m.name }))
    pileOptions.value = (piles || []).map((p: any) => ({ code: p.code, name: p.name }))
  } catch {
    /* 下拉降级为仅「全部机型 / 不限型号」 */
  }
})

/* 批量删除：生效中的规则逐条失败，需先停用 */
const { selectedCount, onSelectionChange, batchDelete, deleting } = useBatchDelete<ChargeRule>({
  api: (codes) => chargeRuleApi.batchRemove(codes),
  keyOf: (row) => row.ruleCode,
  labelOf: (row) => `${row.ruleName}（${row.ruleCode}）`,
  name: '充电规则',
  onDone: load
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>智能充电配置
        <PageTip>
          按机型维护充电策略：触发 / 目标电量、选桩口径、排队与接单规则。
        同一机型同时只允许一条<b>启用</b>规则，机型专属规则优先于「全部机型」兜底规则；命中多条时按规则编码升序取第一条。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="search">
        <el-input v-model="query.keyword" placeholder="规则编码 / 名称" clearable style="width: 200px" />
        <el-select v-model="query.modelCode" placeholder="全部机型" clearable style="width: 140px">
          <el-option v-for="m in modelSelectOptions" :key="m" :label="m" :value="m" />
        </el-select>
        <el-select v-model="query.preemptRule" placeholder="全部抢占规则" clearable style="width: 140px">
          <el-option v-for="p in PREEMPT_OPTIONS" :key="p" :label="p" :value="p" />
        </el-select>
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 110px">
          <el-option label="启用" value="启用" />
          <el-option label="停用" value="停用" />
        </el-select>
        <el-button @click="search">查询</el-button>
        <el-button @click="resetQuery">重置</el-button>

        <div class="action-bar">
          <el-button type="primary" @click="openCreate">新增策略</el-button>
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
        <el-table-column prop="ruleCode" label="规则编码" width="118" fixed>
          <template #default="{ row }"><span class="mono">{{ row.ruleCode }}</span></template>
        </el-table-column>
        <el-table-column prop="ruleName" label="规则名称" min-width="150" show-overflow-tooltip />
        <el-table-column prop="modelCode" label="适用机型" width="96" />
        <el-table-column prop="triggerTarget" label="触发 → 目标" width="118" />
        <el-table-column prop="minOrderSoc" label="最低接单" width="84">
          <template #default="{ row }">{{ row.minOrderSoc == null ? '—' : row.minOrderSoc + '%' }}</template>
        </el-table-column>
        <el-table-column prop="pileSummary" label="选桩口径" min-width="190" show-overflow-tooltip />
        <el-table-column prop="maxChargeMin" label="时长上限" width="88">
          <template #default="{ row }">{{ row.maxChargeMin == null ? '—' : row.maxChargeMin + ' min' }}</template>
        </el-table-column>
        <el-table-column prop="retrySummary" label="重试次数 / 间隔" width="118" />
        <el-table-column prop="allowOrderCharging" label="充电中接单" width="98" />
        <el-table-column prop="preemptRule" label="抢占规则" width="98" />
        <el-table-column prop="afterFullAction" label="满电后动作" min-width="150" show-overflow-tooltip />
        <el-table-column prop="activePeriod" label="生效时段" width="118" />
        <el-table-column prop="status" label="状态" width="84">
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
        <el-table-column label="操作" width="140" fixed="right">
          <template #default="{ row }">
            <span class="op-link" @click="openEdit(row)">编辑</span>
            <span class="op-divider">｜</span>
            <span class="op-link" @click="toggleStatus(row)">{{ row.status === '启用' ? '停用' : '启用' }}</span>
            <span class="op-divider">｜</span>
            <span class="op-link" :class="{ 'is-disabled': row.status === '启用' }" @click="row.status === '启用' ? null : remove(row)">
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
          layout="total, sizes, prev, pager, next"
          background
          @current-change="load"
          @size-change="search"
        />
      </div>
    </div>

    <el-dialog
      v-model="dialog"
      :title="editing ? `编辑充电策略 ${editing}` : '新增充电策略'"
      width="760px"
      destroy-on-close
    >
      <div class="sec">适用范围</div>
      <div class="form-grid">
        <el-form-item label="规则编码">
          <el-input :model-value="editing || '保存时自动生成 CHG-RUL-0xx'" readonly />
        </el-form-item>
        <el-form-item label="规则名称" required>
          <el-input v-model="form.ruleName" placeholder="如 QC-A 标准充电策略" maxlength="32" show-word-limit />
        </el-form-item>
        <el-form-item label="适用机型" required>
          <el-select v-model="form.modelCode" style="width: 100%">
            <el-option v-for="m in modelSelectOptions" :key="m" :label="m" :value="m" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio value="启用">启用</el-radio>
            <el-radio value="停用">停用</el-radio>
          </el-radio-group>
        </el-form-item>
      </div>

      <div class="sec">充电触发</div>
      <div class="form-grid">
        <el-form-item label="触发充电电量">
          <el-input-number v-model="form.triggerSoc" :min="0" :max="100" :controls-position="'right'" style="width: 100%">
            <template #suffix>%</template>
          </el-input-number>
        </el-form-item>
        <el-form-item label="目标充电电量">
          <el-input-number v-model="form.targetSoc" :min="0" :max="100" :controls-position="'right'" style="width: 100%" />
        </el-form-item>
        <el-form-item label="最低接单电量">
          <el-input-number v-model="form.minOrderSoc" :min="0" :max="100" :controls-position="'right'" style="width: 100%" />
        </el-form-item>
        <el-form-item label="低电量强制回充">
          <el-switch
            :model-value="form.forceCharge === '开启'"
            @update:model-value="(v: boolean | string | number) => (form.forceCharge = v ? '开启' : '关闭')"
          />
        </el-form-item>
        <el-form-item label="生效时段">
          <el-select v-model="form.activePeriod" filterable allow-create style="width: 100%">
            <el-option v-for="p in PERIOD_OPTIONS" :key="p" :label="p" :value="p" />
          </el-select>
        </el-form-item>
      </div>

      <div class="sec">选桩与排队</div>
      <div class="form-grid">
        <el-form-item label="充电桩型号范围">
          <el-select v-model="form.pileModelScope" style="width: 100%">
            <el-option v-for="p in pileSelectOptions" :key="p" :label="p" :value="p" />
          </el-select>
        </el-form-item>
        <el-form-item label="选桩口径">
          <el-select v-model="form.pileSelect" style="width: 100%">
            <el-option v-for="p in PILE_SELECT_OPTIONS" :key="p" :label="p" :value="p" />
          </el-select>
        </el-form-item>
        <el-form-item label="充电时长上限">
          <el-input-number v-model="form.maxChargeMin" :min="0" :max="1440" :controls-position="'right'" style="width: 100%" />
        </el-form-item>
        <el-form-item label="充电中是否接单">
          <el-switch
            :model-value="form.allowOrderCharging === '是'"
            @update:model-value="(v: boolean | string | number) => (form.allowOrderCharging = v ? '是' : '否')"
          />
        </el-form-item>
        <el-form-item label="抢占规则">
          <el-select v-model="form.preemptRule" style="width: 100%">
            <el-option v-for="p in PREEMPT_OPTIONS" :key="p" :label="p" :value="p" />
          </el-select>
        </el-form-item>
        <el-form-item label="满电后动作">
          <el-select v-model="form.afterFullAction" style="width: 100%">
            <el-option v-for="p in AFTER_FULL_OPTIONS" :key="p" :label="p" :value="p" />
          </el-select>
        </el-form-item>
      </div>

      <div class="sec">失败与重试</div>
      <div class="form-grid">
        <el-form-item label="回充重试次数">
          <el-input-number v-model="form.retryTimes" :min="0" :max="10" :controls-position="'right'" style="width: 100%" />
        </el-form-item>
        <el-form-item label="重试间隔">
          <el-input-number v-model="form.retryIntervalMin" :min="0" :max="120" :controls-position="'right'" style="width: 100%" />
        </el-form-item>
        <el-form-item label="备注" class="span2">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="200" show-word-limit />
        </el-form-item>
      </div>

      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.card-head {
  align-items: flex-start;
}
.sec {
  font-size: 12px;
  color: var(--wcs-sub);
  margin: 4px 0 8px;
  padding-left: 6px;
  border-left: 2px solid var(--wcs-primary);
}
.form-grid {
  grid-template-columns: 1fr 1fr;
  column-gap: 16px;
}
.span2 {
  grid-column: span 2;
}
:deep(.el-form-item) {
  margin-bottom: 12px;
}
:deep(.el-form-item__label) {
  font-size: 12px;
  color: #4e5969;
}
</style>
