<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { robotTaskApi } from '@/api/task'
import { robotApi } from '@/api/robot'
import type { Robot, RobotTaskVO } from '@/types/domain'

const route = useRoute()
const router = useRouter()

const loading = ref(false)
const rows = ref<RobotTaskVO[]>([])
const total = ref(0)

const query = reactive({
  keyword: '',
  robotCode: '',
  taskType: '',
  status: '',
  wcsNo: (route.query.wcsNo as string) || '',
  page: 1,
  size: 20
})

const STATUS = ['待分派', '已分派', '执行中', '已挂起', '已完成', '人工完成', '已取消', '异常']
const TASK_TYPES = ['移动', '拣货出库', '补货入库', '空箱回收']

const robots = ref<Robot[]>([])

async function load() {
  loading.value = true
  try {
    const data = await robotTaskApi.page({ ...query })
    rows.value = data.records
    total.value = data.total
  } catch {
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

async function loadRobots() {
  try {
    const data = await robotApi.page({ page: 1, size: 200 })
    robots.value = data.records
  } catch {
    robots.value = []
  }
}

function search() {
  query.page = 1
  load()
}

function reset() {
  Object.assign(query, { keyword: '', robotCode: '', taskType: '', status: '', wcsNo: '', page: 1 })
  router.replace({ path: '/task/robot' })
  load()
}

const wcsFiltered = computed(() => !!query.wcsNo)

const fmt = (t?: string) => (t ? t.replace('T', ' ').slice(0, 16) : '—')

function statusType(s: string) {
  if (s === '已完成' || s === '人工完成') return 'success'
  if (s === '执行中') return 'primary'
  if (s === '已挂起') return 'warning'
  if (s === '异常') return 'danger'
  return 'info'
}

/** 终态不允许再动作，与后端规则一致 */
const isTerminal = (s: string) => ['已完成', '人工完成', '已取消'].includes(s)

/* ---------------- 状态动作 ---------------- */
const busy = ref(0)
const dispatch = reactive({ visible: false, row: null as RobotTaskVO | null, robotCode: '', remark: '' })

async function act(row: RobotTaskVO, status: string, robotCode?: string) {
  busy.value = row.id
  try {
    await robotTaskApi.act(row.id, { status, robotCode, remark: dispatch.remark || undefined })
    ElMessage.success(`已更新为「${status}」`)
    dispatch.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    busy.value = 0
  }
}

async function confirmAct(row: RobotTaskVO, status: string, tip: string) {
  try {
    await ElMessageBox.confirm(tip, `确认${status}`, {
      type: 'warning',
      confirmButtonText: '确认',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  await act(row, status)
}

function openDispatch(row: RobotTaskVO) {
  dispatch.row = row
  dispatch.robotCode = row.robotCode || ''
  dispatch.remark = ''
  dispatch.visible = true
}

/** 派发 / 重派：必须指定机器人，后端会把状态拉回执行中 */
async function submitDispatch() {
  if (!dispatch.row) return
  if (!dispatch.robotCode) {
    ElMessage.warning('请选择要执行任务的机器人')
    return
  }
  await act(dispatch.row, '执行中', dispatch.robotCode)
}

function onCommand(cmd: string, row: RobotTaskVO) {
  if (cmd === 'hang') return confirmAct(row, '已挂起', `挂起 ${row.taskNo} 后机器人停止执行，可再恢复。`)
  if (cmd === 'resume') return act(row, '执行中')
  if (cmd === 'dispatch') return openDispatch(row)
  if (cmd === 'manual') return confirmAct(row, '人工完成', '人工完成会按已完成收尾，请确认现场已处理妥当。')
  if (cmd === 'cancel') return confirmAct(row, '已取消', '取消后该机器人任务不再参与调度，且不可恢复。')
  if (cmd === 'error') return confirmAct(row, '异常', '标记异常会记 ERROR 日志并挂起该任务，等待人工排查。')
}

/** 顶部统计：当前筛选结果的状态分布 */
const stats = computed(() =>
  ['执行中', '已挂起', '异常'].map((s) => ({ label: s, value: rows.value.filter((r) => r.status === s).length, s }))
)

onMounted(async () => {
  await Promise.all([load(), loadRobots()])
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>机器人任务
        <PageTip>
          机器人任务是调度派给单台设备的执行单元，一个机器人任务可承载多个 WCS 订单；
        人工挂起 / 恢复 / 重派 / 人工完成都会回写任务池并记一条作业日志。
        </PageTip></h1>
    </div>

    <div class="card">
      <div class="card-head">
        <span class="hint">
          <template v-for="s in stats" :key="s.s">
            <b :class="s.s">{{ s.value }}</b> {{ s.label }}
          </template>
        </span>
      </div>

      <el-alert
        v-if="wcsFiltered"
        type="info"
        :closable="false"
        show-icon
        style="margin: 0 16px 10px"
      >
        正在查看 WCS 订单 <b>{{ query.wcsNo }}</b> 的机器人任务
        <el-button link type="primary" size="small" style="margin-left: 8px" @click="reset">查看全部</el-button>
      </el-alert>

      <div class="filter-bar" @keyup.enter="search">
        <el-input
          v-model="query.keyword"
          placeholder="任务号 / 机器人 / 点位"
          clearable
          style="width: 200px"
          @clear="search"
        />
        <el-input v-model="query.wcsNo" placeholder="WCS 订单号" clearable style="width: 140px" />
        <el-select v-model="query.robotCode" placeholder="机器人：全部" clearable filterable style="width: 150px">
          <el-option v-for="r in robots" :key="r.code" :label="`${r.code} ${r.name || ''}`" :value="r.code" />
        </el-select>
        <el-select v-model="query.taskType" placeholder="任务类型：全部" clearable style="width: 130px">
          <el-option v-for="t in TASK_TYPES" :key="t" :label="t" :value="t" />
        </el-select>
        <el-select v-model="query.status" placeholder="任务状态：全部" clearable style="width: 140px">
          <el-option v-for="s in STATUS" :key="s" :label="s" :value="s" />
        </el-select>
        <el-button @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="rows" border>
        <el-table-column label="机器人任务号" width="140">
          <template #default="{ row }">
            <span class="mono">{{ row.taskNo }}</span>
            <span class="sub"> · {{ row.seq ?? 1 }}</span>
          </template>
        </el-table-column>
        <el-table-column label="WCS 订单号" width="120">
          <template #default="{ row }">
            <span class="mono">{{ row.wcsNo || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="执行机器人" width="130">
          <template #default="{ row }">
            <span v-if="row.robotCode" class="mono">{{ row.robotCode }}</span>
            <span v-else class="sub">待分派</span>
            <div v-if="row.robotName" class="sub">{{ row.robotName }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="taskType" label="任务类型" width="100" />
        <el-table-column label="起点 → 终点" min-width="180">
          <template #default="{ row }">
            <span class="mono">{{ row.fromPoint || '—' }}</span>
            <span class="sub"> → </span>
            <span class="mono">{{ row.toPoint || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="任务状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="statusType(row.status)">{{ row.status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="分派时间" width="140">
          <template #default="{ row }">{{ fmt(row.dispatchAt) }}</template>
        </el-table-column>
        <el-table-column label="完成时间" width="140">
          <template #default="{ row }">{{ fmt(row.finishAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <template v-if="!isTerminal(row.status)">
              <el-button v-if="row.status === '执行中'" link type="warning" :loading="busy === row.id" @click="onCommand('hang', row)">
                挂起
              </el-button>
              <el-button v-else-if="row.status === '已挂起'" link type="primary" :loading="busy === row.id" @click="onCommand('resume', row)">
                恢复
              </el-button>
              <el-button v-else link type="primary" :loading="busy === row.id" @click="onCommand('dispatch', row)">
                派发
              </el-button>
              <el-dropdown trigger="click" @command="(c: string) => onCommand(c, row)">
                <el-button link type="primary">更多</el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item command="dispatch">重派机器人</el-dropdown-item>
                    <el-dropdown-item command="manual">人工完成</el-dropdown-item>
                    <el-dropdown-item command="error">标记异常</el-dropdown-item>
                    <el-dropdown-item command="cancel" divided>取消任务</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </template>
            <span v-else class="sub">已结束</span>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.size"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          small
          @current-change="load"
          @size-change="search"
        />
      </div>
    </div>

    <el-dialog v-model="dispatch.visible" title="派发 / 重派机器人" width="440px">
      <div v-if="dispatch.row" class="sub" style="margin-bottom: 12px">
        机器人任务 <span class="mono">{{ dispatch.row.taskNo }}</span>
        <template v-if="dispatch.row.wcsNo"> · WCS {{ dispatch.row.wcsNo }}</template>
      </div>
      <el-form label-width="80px">
        <el-form-item label="执行机器人">
          <el-select v-model="dispatch.robotCode" filterable placeholder="选择机器人" style="width: 100%">
            <el-option
              v-for="r in robots"
              :key="r.code"
              :label="`${r.code} · ${r.name || '未命名'} · ${r.runState || r.jobState || ''}`"
              :value="r.code"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="原因">
          <el-input v-model="dispatch.remark" type="textarea" :rows="2" placeholder="如 原机器人故障 / 电量不足" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dispatch.visible = false">取消</el-button>
        <el-button type="primary" :loading="!!busy" @click="submitDispatch">确认派发</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.card-head .hint b { font-weight: 600; margin-left: 10px; }
.card-head .hint b.执行中 { color: var(--wcs-primary); }
.card-head .hint b.已挂起 { color: #ff7d00; }
.card-head .hint b.异常 { color: #f53f3f; }
</style>
