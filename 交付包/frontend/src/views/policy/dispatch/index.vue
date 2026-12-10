<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { dispatchPolicyApi } from '@/api/policy'
import {
  ALL_FIELDS,
  POLICY_TABS,
  baselineValues,
  upperTabValues,
  type PolicyField,
  type PolicyTab
} from './policy-defs'

const activeTab = ref('wcs')
const curTab = computed<PolicyTab>(() => POLICY_TABS.find((t) => t.key === activeTab.value) ?? POLICY_TABS[0])

const values = reactive<Record<string, string>>(baselineValues())
const saved = ref<Record<string, string>>({})
const meta = ref<{ updatedBy?: string | null; updatedAt?: string | null }>({})
const loading = ref(false)
const saving = ref(false)
const openGroups = reactive<Record<string, boolean>>({})

const groupKey = (tabKey: string, i: number) => `${tabKey}-${i}`
const isOpen = (tabKey: string, i: number) => openGroups[groupKey(tabKey, i)] !== false

function initOpen() {
  POLICY_TABS.forEach((t) => t.groups.forEach((g, i) => { openGroups[groupKey(t.key, i)] = i === 0 }))
}

function toggle(key: string) {
  openGroups[key] = !openGroups[key]
}

function toggleAll() {
  const allOpen = curTab.value.groups.every((g, i) => isOpen(curTab.value.key, i))
  curTab.value.groups.forEach((g, i) => { openGroups[groupKey(curTab.value.key, i)] = allOpen ? false : true })
}

/** 与已保存值（或基线值）不同的参数 */
const changedKeys = computed(() =>
  ALL_FIELDS.filter((f) => (values[f.key] ?? f.def) !== (saved.value[f.key] ?? f.def)).map((f) => f.key)
)

function tabChanged(tabKey: string) {
  const keys = new Set(ALL_FIELDS.filter((f) => f.tab === tabKey).map((f) => f.key))
  return changedKeys.value.some((k) => keys.has(k))
}

function toNum(v: string | undefined) {
  const n = Number(v)
  return Number.isFinite(n) && v !== '' && v != null ? n : undefined
}

function setNum(f: PolicyField, v: number | null | undefined) {
  values[f.key] = v == null ? '' : String(v)
}

function fmt(t?: string | null) {
  if (!t) return '—'
  return t.replace('T', ' ').slice(0, 16)
}

async function load() {
  loading.value = true
  try {
    const res = await dispatchPolicyApi.get()
    const base = baselineValues()
    Object.keys(values).forEach((k) => delete values[k])
    Object.assign(values, base, res.items || {})
    saved.value = { ...(res.items || {}) }
    meta.value = { updatedBy: res.updatedBy, updatedAt: res.updatedAt }
  } catch {
    /* 提示已弹出，保留基线值 */
  } finally {
    loading.value = false
  }
}

async function save() {
  const miss = ALL_FIELDS.find((f) => f.required && !String(values[f.key] ?? '').trim())
  if (miss) {
    ElMessage.warning(`「${miss.label}」不能为空`)
    return
  }
  const n = changedKeys.value.length
  if (!n) {
    ElMessage.info('参数没有变更')
    return
  }
  saving.value = true
  try {
    const res = await dispatchPolicyApi.save({ ...values })
    saved.value = { ...values }
    meta.value = { updatedBy: res.updatedBy, updatedAt: res.updatedAt }
    ElMessage.success(`已保存并下发 ${n} 项参数，下一调度周期生效`)
  } catch {
    /* 提示已弹出 */
  } finally {
    saving.value = false
  }
}

async function pushUpper() {
  const n = ALL_FIELDS.filter((f) => f.tab === 'upper').length
  try {
    await ElMessageBox.confirm(
      `将把「上位机策略」当前 ${n} 项参数下发至 Robot OS，WCS 侧参数不改动。`,
      '仅下发上位机策略',
      { type: 'warning', confirmButtonText: '确认下发', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await dispatchPolicyApi.pushUpper(upperTabValues(values))
    ElMessage.success('上位机策略已下发，WCS 侧参数未改动')
    await load()
  } catch {
    /* 提示已弹出 */
  }
}

async function reset() {
  try {
    await ElMessageBox.confirm(
      '恢复后本仓自定义的调度参数将被清除，全部回落到系统基线值，是否继续？',
      '恢复基线值',
      { type: 'warning', confirmButtonText: '恢复', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await dispatchPolicyApi.reset()
    await load()
    ElMessage.success('已恢复基线值')
  } catch {
    /* 提示已弹出 */
  }
}

onMounted(() => {
  initOpen()
  load()
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>基础策略配置
        <PageTip :width="520">
          <b>{{ curTab.title }}</b>：{{ curTab.hint }}<br />
          全仓生效的调度与上位机参数。分车只看两件事：<b>符合作业对象的机器人</b> + <b>就近 / 同库区</b>，
          不做距离、负载、电量、优先级加权评分。保存后于下一个调度周期生效，变更记入作业日志。<br />
          <b>单仓部署：</b>参数只作用于本机部署的仓库，无需选择仓库。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="card-head">
        <div class="tabs">
          <button v-for="t in POLICY_TABS" :key="t.key" class="tab" :class="{ on: activeTab === t.key }" @click="activeTab = t.key">
            {{ t.title }}
            <i v-if="tabChanged(t.key)" class="mark" />
          </button>
        </div>
        <div class="action-bar">
          <span v-if="meta.updatedAt" class="sub">
            最近保存 {{ meta.updatedBy || '—' }} · {{ fmt(meta.updatedAt) }}
          </span>
          <el-button link @click="toggleAll">全部展开 / 收起</el-button>
        </div>
      </div>



      <div v-loading="loading" class="groups">
        <div v-for="(g, gi) in curTab.groups" :key="g.title" class="pgroup">
          <div class="pgroup-hd" @click="toggle(groupKey(curTab.key, gi))">
            <span class="chev" :class="{ open: isOpen(curTab.key, gi) }">›</span>
            <b>{{ g.title }}</b>
            <span class="cnt">{{ g.fields.length }} 项</span>
            <span class="hh">{{ g.hint }}</span>
          </div>

          <div v-show="isOpen(curTab.key, gi)" class="pgroup-bd">
            <div class="fields">
              <div v-for="f in g.fields" :key="f.key" class="fld">
                <label>
                  <i v-if="f.rec" class="rec" />
                  <span>{{ f.label }}</span>
                  <em v-if="f.required" class="req">*</em>
                  <el-tooltip v-if="f.tip" :content="f.tip" placement="top" :show-after="200">
                    <span class="ih">i</span>
                  </el-tooltip>
                </label>

                <div class="ctl">
                  <el-input-number
                    v-if="f.type === 'number'"
                    :model-value="toNum(values[f.key])"
                    :disabled="f.readonly || f.disabled"
                    :controls-position="'right'"
                    :min="f.min ?? 0"
                    :max="f.max"
                    :step="f.unit === 'm/s' ? 0.1 : 1"
                    :precision="f.unit === 'm/s' || f.unit === 'm/s²' || f.unit === 's' && f.key === 'dock_settle_s' ? 1 : undefined"
                    class="num"
                    @update:model-value="(v: number | undefined) => setNum(f, v)"
                  />
                  <el-select
                    v-else-if="f.type === 'select'"
                    v-model="values[f.key]"
                    :disabled="f.disabled"
                    class="sel"
                  >
                    <el-option v-for="o in f.options" :key="o" :label="o" :value="o" />
                  </el-select>
                  <el-switch
                    v-else-if="f.type === 'switch'"
                    :model-value="values[f.key] === '开启'"
                    :disabled="f.disabled"
                    @update:model-value="(v: boolean | string | number) => (values[f.key] = v ? '开启' : '关闭')"
                  />
                  <el-input
                    v-else
                    v-model="values[f.key]"
                    :readonly="f.readonly || f.disabled"
                    class="txt"
                  />
                  <span v-if="f.unit" class="unit">{{ f.unit }}</span>
                </div>
              </div>
            </div>
          </div>
        </div>
      </div>

      <div class="savebar">
        <div class="sb-l">
          <span v-if="changedKeys.length" class="pending">
            <i class="dot-warn" />
            {{ changedKeys.length }} 项待保存
          </span>
          <span v-else class="sub">参数与已保存值一致</span>
        </div>
        <div class="action-bar">
          <el-button v-perm="'BTN:P10:EDIT'" :disabled="loading || saving" @click="reset">恢复基线值</el-button>
          <el-button v-perm="'BTN:P10:EDIT'" :disabled="loading || saving" @click="pushUpper">仅下发上位机策略</el-button>
          <el-button v-perm="'BTN:P10:EDIT'" type="primary" :loading="saving" @click="save">保存并下发</el-button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.tabs {
  display: flex;
  gap: 4px;
}
.tab {
  position: relative;
  padding: 6px 14px;
  font-size: 13px;
  color: #4e5969;
  background: transparent;
  border: 1px solid transparent;
  border-radius: 4px;
  cursor: pointer;
}
.tab:hover {
  color: var(--wcs-primary);
}
.tab.on {
  color: var(--wcs-primary);
  background: #eff4ff;
  border-color: #d6e4ff;
  font-weight: 500;
}
.tab .mark {
  position: absolute;
  top: 4px;
  right: 4px;
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: #ff7d00;
}

.groups {
  padding: 0 16px 4px;
  min-height: 120px;
}
.pgroup {
  border: 1px solid var(--wcs-border);
  border-radius: 6px;
  margin-bottom: 10px;
  overflow: hidden;
}
.pgroup-hd {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 12px;
  background: #fafbfd;
  cursor: pointer;
  user-select: none;
}
.pgroup-hd b {
  font-size: 13px;
  font-weight: 500;
}
.pgroup-hd .cnt {
  font-size: 12px;
  color: var(--wcs-sub);
}
.pgroup-hd .hh {
  font-size: 12px;
  color: var(--wcs-sub);
  margin-left: auto;
  text-align: right;
  max-width: 56%;
}
.chev {
  display: inline-block;
  color: var(--wcs-sub);
  transition: transform 0.15s;
  transform: rotate(0deg);
}
.chev.open {
  transform: rotate(90deg);
}

.pgroup-bd {
  padding: 6px 12px 12px;
  border-top: 1px solid var(--wcs-border);
}
.fields {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  column-gap: 20px;
}
@media (max-width: 1400px) {
  .fields {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
.fld {
  padding: 9px 0;
  border-bottom: 1px dashed #f0f2f5;
}
.fld label {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: #4e5969;
  margin-bottom: 5px;
}
.fld .req {
  color: #f53f3f;
  font-style: normal;
}
.fld .rec {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: #f53f3f;
  display: inline-block;
}
.fld .ih {
  width: 14px;
  height: 14px;
  line-height: 13px;
  text-align: center;
  font-size: 10px;
  color: #86909c;
  border: 1px solid #d9dde3;
  border-radius: 50%;
  cursor: help;
  font-style: normal;
}
.ctl {
  display: flex;
  align-items: center;
  gap: 6px;
}
.ctl .num,
.ctl .sel,
.ctl .txt {
  flex: 0 1 200px;
  max-width: 200px;
}
.ctl .unit {
  font-size: 12px;
  color: var(--wcs-sub);
  white-space: nowrap;
}

.savebar {
  position: sticky;
  bottom: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 6px;
  padding: 12px 16px;
  background: #fff;
  border-top: 1px solid var(--wcs-border);
  border-radius: 0 0 8px 8px;
  box-shadow: 0 -2px 10px rgba(0, 0, 0, 0.04);
}
.sb-l {
  display: flex;
  align-items: center;
  gap: 8px;
}
.pending {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #ff7d00;
}
.dot-warn {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #ff7d00;
  display: inline-block;
}
</style>
