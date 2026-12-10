<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { chargeRuleApi } from '@/api/policy'
import { robotModelApi } from '@/api/robotModel'
import { robotApi } from '@/api/robot'
import type { ChargeRule, ChargeRuleSaveReq, Robot } from '@/types/domain'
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
const allRobots = ref<Robot[]>([])

const MODEL_ALL = '全部机型'
const PREEMPT_OPTIONS = ['不抢占', '任务可抢占', '强制抢占']
const AFTER_FULL_OPTIONS = ['释放充电桩并归巢待命', '保留桩位等待任务', '转入空闲停放区']
const PERIOD_OPTIONS = ['全天', '12:00 - 13:30', '22:00 - 06:00', '08:00 - 20:00']

const modelSelectOptions = computed(() => [MODEL_ALL, ...modelOptions.value.map((m) => m.code)])

/** 机器人下拉：只列当前适用机型下的机器人（全部机型则列出全部） */
const robotOptions = computed(() =>
  allRobots.value
    .filter((r) => form.modelCode === MODEL_ALL || r.modelCode === form.modelCode)
    .map((r) => ({ code: r.code, name: r.name || '' }))
)
const robotsOfModel = () =>
  allRobots.value
    .filter((r) => form.modelCode === MODEL_ALL || r.modelCode === form.modelCode)
    .map((r) => r.code)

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

function defaultForm(): ChargeRuleSaveReq {
  return {
    ruleCode: '',
    ruleName: '',
    modelCode: MODEL_ALL,
    robotCodes: [],
    triggerSoc: 40,
    targetSoc: 95,
    minOrderSoc: 30,
    idleChargeEnabled: '关闭',
    idleChargeSoc: 60,
    idleMinIdleMin: 30,
    forceChargeSoc: 20,
    swapLowSoc: 10,
    swapGapSoc: 10,
    unloadBeforeCharge: '开启',
    maxChargeMin: 200,
    retryTimes: 3,
    retryIntervalSec: 30,
    allowOrderCharging: '是',
    preemptRule: '不抢占',
    afterFullAction: '释放充电桩并归巢待命',
    activePeriod: '全天',
    status: '启用',
    remark: ''
  }
}

const form = reactive<ChargeRuleSaveReq>(defaultForm())

/** 切换适用机型时，机器人范围默认改为该机型下全部机器人 */
watch(
  () => form.modelCode,
  (m, old) => {
    if (old === undefined || !dialog.value) return
    if (editing.value) {
      // 编辑态只在机型被改动时复位，避免打开弹窗即覆盖已保存的范围
      if (m === old) return
    }
    form.robotCodes = allRobots.value
      .filter((r) => m === MODEL_ALL || r.modelCode === m)
      .map((r) => r.code)
  }
)

function resetForm() {
  Object.assign(form, defaultForm())
}

function openCreate() {
  editing.value = null
  resetForm()
  form.robotCodes = robotsOfModel()
  dialog.value = true
}

function openEdit(row: ChargeRule) {
  editing.value = row.ruleCode
  Object.assign(form, defaultForm(), {
    ruleCode: row.ruleCode,
    ruleName: row.ruleName,
    modelCode: row.modelCode || MODEL_ALL,
    robotCodes: [...(row.robotCodes || [])],
    triggerSoc: row.triggerSoc ?? null,
    targetSoc: row.targetSoc ?? null,
    minOrderSoc: row.minOrderSoc ?? null,
    idleChargeEnabled: row.idleChargeEnabled || '关闭',
    idleChargeSoc: row.idleChargeSoc ?? 60,
    idleMinIdleMin: row.idleMinIdleMin ?? 30,
    forceChargeSoc: row.forceChargeSoc ?? 20,
    swapLowSoc: row.swapLowSoc ?? 10,
    swapGapSoc: row.swapGapSoc ?? 10,
    unloadBeforeCharge: row.unloadBeforeCharge || '开启',
    maxChargeMin: row.maxChargeMin ?? null,
    retryTimes: row.retryTimes ?? null,
    retryIntervalSec: row.retryIntervalSec ?? 30,
    allowOrderCharging: row.allowOrderCharging || '否',
    preemptRule: row.preemptRule || '不抢占',
    afterFullAction: row.afterFullAction || '释放充电桩并归巢待命',
    activePeriod: row.activePeriod || '全天',
    status: row.status || '启用',
    remark: row.remark || ''
  })
  dialog.value = true
}

const sw = (v: string | undefined, on = '开启') => v === on

/** 数值参数只允许正整数：拦截小数点、负号、正号与科学计数法等字符输入 */
function intKeydown(e: KeyboardEvent) {
  if (['.', ',', '-', '+', 'e', 'E'].includes(e.key)) {
    e.preventDefault()
  }
}

/** 失焦时把粘贴 / 输入法带入的非整数值纠正为整数，并夹在允许区间内 */
function clampInt(v: number | null | undefined, min: number, max: number): number | null {
  if (v == null || Number.isNaN(Number(v))) return null
  const n = Math.trunc(Number(v))
  return Math.min(Math.max(n, min), max)
}

/** 提交前统一整形：任何小数 / 负数都不会落到后端 */
function normalizeNumbers() {
  form.triggerSoc = clampInt(form.triggerSoc, 0, 100)
  form.targetSoc = clampInt(form.targetSoc, 0, 100)
  form.minOrderSoc = clampInt(form.minOrderSoc, 0, 100)
  form.idleChargeSoc = clampInt(form.idleChargeSoc, 0, 100)
  form.forceChargeSoc = clampInt(form.forceChargeSoc, 0, 100)
  form.swapLowSoc = clampInt(form.swapLowSoc, 0, 100)
  form.swapGapSoc = clampInt(form.swapGapSoc, 0, 100)
  form.idleMinIdleMin = clampInt(form.idleMinIdleMin, 0, 720)
  form.maxChargeMin = clampInt(form.maxChargeMin, 0, 1440)
  form.retryTimes = clampInt(form.retryTimes, 0, 10)
  form.retryIntervalSec = clampInt(form.retryIntervalSec, 0, 3600)
}

async function submit() {
  if (!form.ruleName?.trim()) {
    ElMessage.warning('请填写规则名称')
    return
  }
  normalizeNumbers()
  const trigger = form.triggerSoc
  const target = form.targetSoc
  const idle = form.idleChargeSoc
  if (trigger != null && target != null && target <= trigger) {
    ElMessage.warning('目标充电电量需高于触发充电电量')
    return
  }
  if (idle != null && idle > 0 && target != null && idle > target) {
    ElMessage.warning(`闲时充电触发电量不能大于目标充电电量（${target}%）`)
    return
  }
  if ((form.forceChargeSoc ?? 0) > 0 && trigger != null && (form.forceChargeSoc ?? 0) > trigger) {
    ElMessage.warning(`强制回充电量不应高于触发充电电量（${trigger}%）`)
    return
  }
  if (!/^[A-Za-z0-9_-]{2,32}$/.test(form.ruleCode?.trim() || '')) {
    if (form.ruleCode?.trim()) {
      ElMessage.warning('规则编码只能由字母、数字、- 和 _ 组成，长度 2~32')
      return
    }
  }
  submitting.value = true
  try {
    const body: ChargeRuleSaveReq = { ...form, ruleCode: form.ruleCode?.trim() || undefined }
    if (editing.value) {
      await chargeRuleApi.update(editing.value, body)
      ElMessage.success('策略已保存')
    } else {
      await chargeRuleApi.create(body)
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
        ? `启用 ${row.ruleCode} 后，${row.robotSummary || row.modelCode} 将按此规则充电。`
        : `停用 ${row.ruleCode} 后，${row.robotSummary || row.modelCode} 将回落到其他启用规则或系统默认口径。`,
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
    const [models, robots] = await Promise.all([
      robotModelApi.list(),
      robotApi.page({ page: 1, size: 500 })
    ])
    modelOptions.value = (models || []).map((m: any) => ({ code: m.code, name: m.name }))
    allRobots.value = robots.records || []
  } catch {
    /* 下拉降级为仅「全部机型」 */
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
        <PageTip :width="520">
          按<b>机器人</b>维护充电策略：一个机型下可以有多条规则，但同一台机器人同时只能命中一条<b>启用</b>规则。
          规则优先取「适用机器人」精确命中的那条；未指定机器人时按机型兜底，「全部机型」为最后兜底。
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
          <el-button v-perm="'BTN:P13:CREATE'" type="primary" @click="openCreate">新增策略</el-button>
          <el-button v-perm="'BTN:P13:DELETE'" type="danger" plain :disabled="!selectedCount" :loading="deleting" @click="batchDelete">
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
        <el-table-column prop="ruleCode" label="规则编码" width="130" fixed>
          <template #default="{ row }"><span class="mono">{{ row.ruleCode }}</span></template>
        </el-table-column>
        <el-table-column prop="ruleName" label="规则名称" min-width="150" show-overflow-tooltip />
        <el-table-column prop="modelCode" label="适用机型" width="96" />
        <el-table-column prop="robotSummary" label="适用机器人" min-width="150" show-overflow-tooltip />
        <el-table-column prop="triggerTarget" label="触发 → 目标" width="118" />
        <el-table-column prop="minOrderSoc" label="最低接单" width="84">
          <template #default="{ row }">{{ row.minOrderSoc == null ? '—' : row.minOrderSoc + '%' }}</template>
        </el-table-column>
        <el-table-column prop="idleSummary" label="闲时充电" min-width="170" show-overflow-tooltip />
        <el-table-column prop="forceSummary" label="强制回充" width="118" />
        <el-table-column prop="swapSummary" label="紧急交换充电" min-width="180" show-overflow-tooltip />
        <el-table-column prop="unloadBeforeCharge" label="充电前卸货" width="104" />
        <el-table-column prop="activePeriod" label="生效时段" width="118" />
        <el-table-column prop="status" label="状态" width="84">
          <template #default="{ row }">
            <span class="status">
              <i class="dot" :class="row.status === '启用' ? 'on' : 'off'" />
              {{ row.status }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="更新时间" width="170">
          <template #default="{ row }">
            <span class="mono">{{ row.updatedAt ? row.updatedAt.replace('T', ' ').slice(0, 19) : '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="140" fixed="right">
          <template #default="{ row }">
            <span class="op-link" v-perm="'BTN:P13:EDIT'" @click="openEdit(row)">编辑</span>
            <span class="op-divider">｜</span>
            <span class="op-link" v-perm="'BTN:P13:TOGGLE'" @click="toggleStatus(row)">{{ row.status === '启用' ? '停用' : '启用' }}</span>
            <span class="op-divider">｜</span>
            <span class="op-link" v-perm="'BTN:P13:DELETE'" :class="{ 'is-disabled': row.status === '启用' }" @click="row.status === '启用' ? null : remove(row)">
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
      width="820px"
      destroy-on-close
    >
      <!-- 适用范围 -->
      <div class="grp">
        <div class="grp-hd">
          适用范围
          <PageTip :width="460">
            <b>规则编码：</b>可自定义（字母 / 数字 / - / _，2~32 位），留空则自动生成 <code>CHG-RUL-0xx</code>；同一仓库内不可重复。<br />
            <b>适用机器人：</b>默认选中适用机型下的全部机器人，可只挑几台，让同一机型的不同车走不同口径。<br />
            <b>优先级：</b>指定机器人的规则生效范围最小、优先级最高；其次是具体机型规则；<b>全部机型</b>为最后兜底。<br />
            <b>冲突：</b>只有<b>同一层级</b>且范围重叠才算冲突（如两条都指定了同一台机器人）。机器人级规则与机型级规则可以并存，前者覆盖后者。
          </PageTip>
        </div>
        <div class="form-grid">
          <el-form-item label="规则编码">
            <el-input
              v-model="form.ruleCode"
              :readonly="!!editing"
              :placeholder="editing ? '' : '留空自动生成，可自定义'"
              maxlength="32"
            />
          </el-form-item>
          <el-form-item label="规则名称" required>
            <el-input v-model="form.ruleName" placeholder="如 QC-A 标准充电策略" maxlength="32" show-word-limit />
          </el-form-item>
          <el-form-item label="适用机型" required>
            <el-select v-model="form.modelCode" style="width: 100%">
              <el-option v-for="m in modelSelectOptions" :key="m" :label="m" :value="m" />
            </el-select>
          </el-form-item>
          <el-form-item label="适用机器人">
            <el-select
              v-model="form.robotCodes"
              multiple
              collapse-tags
              collapse-tags-tooltip
              filterable
              placeholder="不选 = 该机型全部机器人"
              style="width: 100%"
            >
              <el-option v-for="r in robotOptions" :key="r.code" :label="`${r.code} ${r.name}`" :value="r.code" />
            </el-select>
          </el-form-item>
          <el-form-item label="状态">
            <el-radio-group v-model="form.status">
              <el-radio value="启用">启用</el-radio>
              <el-radio value="停用">停用</el-radio>
            </el-radio-group>
          </el-form-item>
        </div>
      </div>

      <!-- 基础充电 -->
      <div class="grp">
        <div class="grp-hd">
          基础充电
          <PageTip :width="460">
            <b>触发 / 目标：</b>电量降到「触发充电电量」及以下时派桩，充到「目标充电电量」停止。<br />
            <b>最低接单电量：</b>低于该值不再派新任务，避免接了活却没电跑完。<br />
            <b>时长上限：</b>单次充电超过该时长仍未达目标则停止并回落到待命。<br />
            <b>生效时段：</b>只在时段内响应充电；全天表示不限制。
          </PageTip>
        </div>
        <div class="form-grid">
          <el-form-item label="触发充电电量">
            <div class="num-row">
              <el-input-number
                v-model="form.triggerSoc"
                :min="0"
                :max="100"
                :step="1"
                :precision="0"
                controls-position="right"
                @keydown="intKeydown"
              />
              <span class="unit">%</span>
            </div>
          </el-form-item>
          <el-form-item label="目标充电电量">
            <div class="num-row">
              <el-input-number
                v-model="form.targetSoc"
                :min="0"
                :max="100"
                :step="1"
                :precision="0"
                controls-position="right"
                @keydown="intKeydown"
              />
              <span class="unit">%</span>
            </div>
          </el-form-item>
          <el-form-item label="最低接单电量">
            <div class="num-row">
              <el-input-number
                v-model="form.minOrderSoc"
                :min="0"
                :max="100"
                :step="1"
                :precision="0"
                controls-position="right"
                @keydown="intKeydown"
              />
              <span class="unit">%</span>
            </div>
          </el-form-item>
          <el-form-item label="充电时长上限">
            <div class="num-row">
              <el-input-number
                v-model="form.maxChargeMin"
                :min="0"
                :max="1440"
                :step="1"
                :precision="0"
                controls-position="right"
                @keydown="intKeydown"
              />
              <span class="unit">min</span>
            </div>
          </el-form-item>
          <el-form-item label="生效时段" class="span2">
            <el-select v-model="form.activePeriod" filterable allow-create style="width: 100%">
              <el-option v-for="p in PERIOD_OPTIONS" :key="p" :label="p" :value="p" />
            </el-select>
          </el-form-item>
        </div>
      </div>

      <!-- 闲时充电 -->
      <div class="grp">
        <div class="grp-hd">
          闲时充电
          <PageTip :width="470">
            不必等电量掉到触发线，<b>没有任务就补电</b>，用来拉高续航余量。<br />
            <b>开启条件：</b>开关打开，且电量低于「闲时充电触发电量」、连续空闲达到「闲时等待时长」。<br />
            <b>派桩顺序：</b>满足条件的机器人按当前电量<b>从低到高</b>依次派桩，先救最缺电的。<br />
            <b>关闭方式：</b>关掉开关，或把触发电量填 <code>0</code>，两者任一即可停用。<br />
            <b>电量上限：</b>触发电量不能大于目标充电电量。
          </PageTip>
        </div>
        <div class="form-grid">
          <el-form-item label="开启闲时充电">
            <el-switch
              :model-value="sw(form.idleChargeEnabled)"
              @update:model-value="(v: boolean | string | number) => (form.idleChargeEnabled = v ? '开启' : '关闭')"
            />
          </el-form-item>
          <el-form-item label="闲时充电触发电量">
            <div class="num-row">
              <el-input-number
                v-model="form.idleChargeSoc"
                :min="0"
                :max="100"
                :step="1"
                :precision="0"
                controls-position="right"
                :disabled="!sw(form.idleChargeEnabled)"
                @keydown="intKeydown"
              />
              <span class="unit">%（0 = 关闭）</span>
            </div>
          </el-form-item>
          <el-form-item label="闲时等待时长">
            <div class="num-row">
              <el-input-number
                v-model="form.idleMinIdleMin"
                :min="0"
                :max="720"
                :step="1"
                :precision="0"
                controls-position="right"
                :disabled="!sw(form.idleChargeEnabled)"
                @keydown="intKeydown"
              />
              <span class="unit">min</span>
            </div>
          </el-form-item>
        </div>
      </div>

      <!-- 低电量强制回充 -->
      <div class="grp">
        <div class="grp-hd">
          低电量强制回充
          <PageTip :width="430">
            电量低于该值时<b>无条件</b>回充：不做任务排序、不看时段，优先抢桩，避免半路趴窝。<br />
            填 <code>0</code> 表示不启用强制回充。填 0 以外的值时应低于「触发充电电量」，否则强制与常规口径重合。
          </PageTip>
        </div>
        <div class="form-grid">
          <el-form-item label="强制回充电量">
            <div class="num-row">
              <el-input-number
                v-model="form.forceChargeSoc"
                :min="0"
                :max="100"
                :step="1"
                :precision="0"
                controls-position="right"
                @keydown="intKeydown"
              />
              <span class="unit">%（0 = 不强制）</span>
            </div>
          </el-form-item>
        </div>
      </div>

      <!-- 紧急交换充电 -->
      <div class="grp">
        <div class="grp-hd">
          紧急交换充电
          <PageTip :width="450">
            车快没电但还压在任务上时，<b>换一台电量更足的车接手</b>，原车直接去充，减少等待。<br />
            <b>触发条件：</b>当前机器人电量低于第一个参数，且被交换机器人的电量比它高出第二个参数的幅度。<br />
            两个参数默认都是 10：即低于 10% 且对方高出 10% 以上才换车。
          </PageTip>
        </div>
        <div class="form-grid">
          <el-form-item label="当前机器人电量低于">
            <div class="num-row">
              <el-input-number
                v-model="form.swapLowSoc"
                :min="0"
                :max="100"
                :step="1"
                :precision="0"
                controls-position="right"
                @keydown="intKeydown"
              />
              <span class="unit">%</span>
            </div>
          </el-form-item>
          <el-form-item label="被交换机器人电量高出">
            <div class="num-row">
              <el-input-number
                v-model="form.swapGapSoc"
                :min="0"
                :max="100"
                :step="1"
                :precision="0"
                controls-position="right"
                @keydown="intKeydown"
              />
              <span class="unit">%</span>
            </div>
          </el-form-item>
        </div>
      </div>

      <!-- 充电与作业 -->
      <div class="grp">
        <div class="grp-hd">
          充电与作业
          <PageTip :width="470">
            <b>充电前是否放下带载物：</b>打开时必须先把身上任务做完、卸下货再去充（货不会跟着车进桩）；
            关闭时无视是否带货，电量触发就直接回充，货暂存在车上。<br />
            <b>充电中是否接单：</b>开启时充电中的车可被派新任务，充满前也会被拉走。<br />
            <b>抢占规则：</b>桩位被占时的处理方式；<b>满电后动作：</b>充满后是否让出桩位。
          </PageTip>
        </div>
        <div class="form-grid">
          <el-form-item label="充电前放下带载物">
            <el-switch
              :model-value="sw(form.unloadBeforeCharge)"
              @update:model-value="(v: boolean | string | number) => (form.unloadBeforeCharge = v ? '开启' : '关闭')"
            />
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
      </div>

      <!-- 失败与重试 -->
      <div class="grp">
        <div class="grp-hd">
          失败与重试
          <PageTip :width="420">
            回充失败（无可用桩、进桩超时等）时的重试策略：最多重试几次、每次间隔多久。
            用尽后任务转异常并提示人工介入。
          </PageTip>
        </div>
        <div class="form-grid">
          <el-form-item label="回充重试次数">
            <div class="num-row">
              <el-input-number
                v-model="form.retryTimes"
                :min="0"
                :max="10"
                :step="1"
                :precision="0"
                controls-position="right"
                @keydown="intKeydown"
              />
              <span class="unit">次</span>
            </div>
          </el-form-item>
          <el-form-item label="重试间隔">
            <div class="num-row">
              <el-input-number
                v-model="form.retryIntervalSec"
                :min="0"
                :max="3600"
                :step="1"
                :precision="0"
                controls-position="right"
                @keydown="intKeydown"
              />
              <span class="unit">s</span>
            </div>
          </el-form-item>
          <el-form-item label="备注" class="span2">
            <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="200" show-word-limit />
          </el-form-item>
        </div>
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
/* 分组卡片：标题条 + 字段区，形态与页面整体卡片一致 */
.grp {
  border: 1px solid #e5e6eb;
  border-radius: 6px;
  padding: 0 14px 4px;
  margin-bottom: 12px;
  background: #fff;
}
.grp-hd {
  display: flex;
  align-items: center;
  height: 36px;
  margin: 0 -14px 12px;
  padding: 0 14px;
  border-bottom: 1px solid #f2f3f5;
  border-radius: 6px 6px 0 0;
  background: linear-gradient(180deg, #fafbfc 0%, #f7f8fa 100%);
  font-size: 13px;
  font-weight: 600;
  color: #1d2129;
}
.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  column-gap: 20px;
}
.span2 {
  grid-column: span 2;
}
/* 数值 + 单位：输入框占满剩余宽度，单位紧贴右侧不换行 */
.num-row {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
}
.num-row :deep(.el-input-number) {
  flex: 1;
  min-width: 0;
}
.unit {
  flex: none;
  font-size: 12px;
  color: #86909c;
  white-space: nowrap;
}
:deep(.el-form-item) {
  margin-bottom: 14px;
}
:deep(.el-form-item__label) {
  font-size: 12px;
  color: #4e5969;
}
:deep(.el-dialog__body) {
  max-height: 62vh;
  overflow-y: auto;
  padding-bottom: 0;
}
</style>
