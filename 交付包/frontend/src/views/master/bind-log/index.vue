<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { onMounted, reactive, ref } from 'vue'
import { bindLogApi } from '@/api/location'
import type { BindLog } from '@/types/domain'

const loading = ref(false)
const rows = ref<BindLog[]>([])
const total = ref(0)
const range = ref<[string, string] | null>(null)

const query = reactive({
  locCode: '',
  source: '',
  operator: '',
  page: 1,
  size: 20
})

async function load() {
  loading.value = true
  try {
    const data = await bindLogApi.page({
      ...query,
      start: range.value?.[0] || undefined,
      end: range.value?.[1] || undefined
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
  query.locCode = ''
  query.source = ''
  query.operator = ''
  query.page = 1
  range.value = null
  load()
}

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>绑定日志
        <PageTip>
          <b>关联链：</b>t_loc_point_bind_log.loc_code → t_location.code；
          old_point_code / new_point_code → t_map_point.code。本表只增不改，删除库位不会删除历史。

          作业点绑定的全量留痕：记录库位、变更前后的点位、来源（单条绑定 / 批量绑定 / 解绑 / 地图版本切换）、操作人与 traceId，
        用于「库位为什么指向这个点位」的追溯。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="search">
        <el-input v-model="query.locCode" placeholder="库位编码" clearable style="width: 160px" />
        <el-select v-model="query.source" placeholder="来源：全部" clearable style="width: 140px">
          <el-option label="单条绑定" value="单条绑定" />
          <el-option label="批量绑定" value="批量绑定" />
          <el-option label="解绑" value="解绑" />
          <el-option label="版本切换" value="版本切换" />
        </el-select>
        <el-input v-model="query.operator" placeholder="操作人" clearable style="width: 130px" />
        <el-date-picker v-model="range" type="datetimerange" value-format="YYYY-MM-DDTHH:mm:ss" start-placeholder="开始时间" end-placeholder="结束时间" style="width: 340px" />
        <el-button @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="rows" border style="width: 100%">
        <el-table-column prop="operatedAt" label="操作时间" width="170" />
        <el-table-column prop="locCode" label="库位编码" width="140" />
        <el-table-column label="原点位" width="130">
          <template #default="{ row }">
            <span class="mono">{{ row.oldPointCode || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="新点位" width="130">
          <template #default="{ row }">
            <span class="mono">{{ row.newPointCode || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="source" label="来源" width="110" />
        <el-table-column prop="operator" label="操作人" width="110" />
        <el-table-column prop="traceId" label="traceId" min-width="220" show-overflow-tooltip />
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
