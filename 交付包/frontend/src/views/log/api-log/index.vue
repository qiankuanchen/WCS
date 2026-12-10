<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { apiLogApi } from '@/api/apiLog'
import type { ApiLog } from '@/types/domain'

const loading = ref(false)
const rows = ref<ApiLog[]>([])
const total = ref(0)
const busy = ref<number | null>(null)

const query = reactive({
  keyword: '',
  apiType: '',
  status: '',
  page: 1,
  size: 20
})

const API_TYPES = ['任务回报', '任务下发', '状态上报']
const STATUSES = ['成功', '失败']

async function load() {
  loading.value = true
  try {
    const data = await apiLogApi.page({ ...query })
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
  Object.assign(query, { keyword: '', apiType: '', status: '', page: 1 })
  load()
}

const fmt = (t?: string | null) => (t ? t.replace('T', ' ').slice(0, 19) : '—')

/** 人工重试：仅失败记录有入口，成功记录不重复上报 */
async function retry(row: ApiLog) {
  busy.value = row.id
  try {
    const r = await apiLogApi.retry(row.id)
    ElMessage.success(`重试成功：${r.apiType}${r.bizNo ? ` ${r.bizNo}` : ''}（第 ${r.retryCount} 次）`)
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    busy.value = null
  }
}

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>接口交互记录
        <PageTip :width="560">
          <b>用途：</b>记录 WCS 与上游系统（WMS / RCS）之间的每一次接口交互，用于对账与排障。<br />
          <b>字段：</b>交互时间、方向（上报 = WCS 发给上游，如任务回报；下发 = 上游发给 WCS，如任务下发指令）、接口类型、业务单号、
          请求与响应报文摘要、结果、失败原因、重试次数。<br />
          <b>重试口径：</b>只有「失败」的记录可以人工重试；「成功」的记录不提供重试入口，避免上游收到重复消息。
          重试成功会同步把对应 WCS 订单的回报状态改为「已回报」，并写一条作业日志。<br />
          <b>自动上报：</b>订单取消等状态变化后由系统自动向上游回报，产生的记录同样出现在本页。<br />
          <b>说明：</b>任务池里的回报状态由系统自动维护，不再提供手工回报按钮——需要补偿时在本页重试。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="search">
        <el-input v-model="query.keyword" placeholder="业务单号 / 接口类型 / 地址" clearable style="width: 230px" />
        <el-select v-model="query.apiType" placeholder="接口类型：全部" clearable style="width: 150px">
          <el-option v-for="t in API_TYPES" :key="t" :label="t" :value="t" />
        </el-select>
        <el-select v-model="query.status" placeholder="结果：全部" clearable style="width: 120px">
          <el-option v-for="s in STATUSES" :key="s" :label="s" :value="s" />
        </el-select>
        <el-button @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="rows" border>
        <el-table-column label="交互时间" width="160">
          <template #default="{ row }"><span class="mono">{{ fmt(row.apiTime) }}</span></template>
        </el-table-column>
        <el-table-column prop="direction" label="方向" width="80" />
        <el-table-column prop="apiType" label="接口类型" width="110" />
        <el-table-column label="业务单号" width="190">
          <template #default="{ row }">
            <span v-if="row.bizNo" class="mono" :title="row.bizNo">{{ row.bizNo }}</span>
            <span v-else class="sub">—</span>
          </template>
        </el-table-column>
        <el-table-column label="接口地址" min-width="170" show-overflow-tooltip>
          <template #default="{ row }">{{ row.endpoint || '—' }}</template>
        </el-table-column>
        <el-table-column label="结果" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === '成功' ? 'success' : 'danger'">{{ row.status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="失败原因" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.failReason" class="fail">{{ row.failReason }}</span>
            <span v-else class="sub">—</span>
          </template>
        </el-table-column>
        <el-table-column label="报文" width="100">
          <template #default="{ row }">
            <el-popover placement="left" :width="460" trigger="click">
              <template #reference>
                <el-button link type="primary">查看</el-button>
              </template>
              <div class="msg">
                <div class="msg-hd">请求</div>
                <pre class="msg-body">{{ row.requestBody || '—' }}</pre>
                <div class="msg-hd">响应</div>
                <pre class="msg-body">{{ row.responseBody || '—' }}</pre>
              </div>
            </el-popover>
          </template>
        </el-table-column>
        <el-table-column label="重试" width="150">
          <template #default="{ row }">
            <span v-if="!row.retryCount" class="sub">未重试</span>
            <span v-else class="sub">
              {{ row.retryCount }} 次 · {{ fmt(row.lastRetryAt) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="row.status === '失败'"
              v-perm="'BTN:P31:EDIT'"
              link
              type="primary"
              :loading="busy === row.id"
              @click="retry(row)"
            >
              重试
            </el-button>
            <span v-else class="sub">—</span>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.size"
          :total="total"
          :page-sizes="[20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          @current-change="load"
          @size-change="search"
        />
      </div>
    </div>
  </div>
</template>

<style scoped>
.fail { color: #f53f3f; }
.msg-hd {
  margin: 4px 0 2px;
  font-size: 12px;
  font-weight: 600;
  color: #4e5969;
}
.msg-body {
  margin: 0 0 8px;
  padding: 8px;
  background: #f7f8fa;
  border-radius: 4px;
  font-family: ui-monospace, Menlo, Consolas, monospace;
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-all;
}
.pager {
  display: flex;
  justify-content: flex-end;
  padding: 12px 4px 4px;
}
</style>
