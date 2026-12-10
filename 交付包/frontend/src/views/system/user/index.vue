<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { roleApi, userApi } from '@/api/admin'
import {
  DEFAULT_PASSWORD,
  USER_DEPTS,
  USER_STATUS,
  type RoleVO,
  type UserSaveReq,
  type UserVO
} from '@/types/domain'
import { useBatchDelete } from '@/composables/useBatchDelete'

const loading = ref(false)
const rows = ref<UserVO[]>([])
const roles = ref<RoleVO[]>([])
const query = reactive({ keyword: '', roleCode: '', dept: '', status: '' })

async function load() {
  loading.value = true
  try {
    rows.value = await userApi.list({
      keyword: query.keyword || undefined,
      roleCode: query.roleCode || undefined,
      dept: query.dept || undefined,
      status: query.status || undefined
    })
  } catch {
    rows.value = []
  } finally {
    loading.value = false
  }
}

function reset() {
  query.keyword = ''
  query.roleCode = ''
  query.dept = ''
  query.status = ''
  load()
}

const summary = computed(() => ({
  total: rows.value.length,
  enabled: rows.value.filter((r) => r.status === '启用').length,
  locked: rows.value.filter((r) => r.status === '锁定').length
}))

const dialog = reactive({ visible: false, mode: 'create' as 'create' | 'edit', account: '' })
const formRef = ref<FormInstance>()
const blank = (): UserSaveReq => ({
  account: '',
  name: '',
  roleCode: '',
  dept: '',
  phone: '',
  expireAt: '',
  status: '启用',
  remark: ''
})
const form = reactive<UserSaveReq>(blank())

const rules: FormRules = {
  account: [
    { required: true, message: '请输入登录账号', trigger: 'blur' },
    { pattern: /^[a-zA-Z][a-zA-Z0-9_]{2,31}$/, message: '3~32 位，字母开头，可含数字与下划线', trigger: 'blur' }
  ],
  name: [{ required: true, message: '请输入姓名', trigger: 'blur' }],
  roleCode: [{ required: true, message: '请选择所属角色', trigger: 'change' }]
}

function openCreate() {
  dialog.mode = 'create'
  dialog.account = ''
  Object.assign(form, blank())
  form.roleCode = roles.value.find((r) => r.status === '启用')?.code || ''
  dialog.visible = true
  formRef.value?.clearValidate()
}

function openEdit(row: UserVO) {
  dialog.mode = 'edit'
  dialog.account = row.account
  Object.assign(form, {
    account: row.account,
    name: row.name,
    roleCode: row.roleCode,
    dept: row.dept,
    phone: row.phone,
    expireAt: row.expireAt,
    status: row.status,
    remark: row.remark
  })
  dialog.visible = true
  formRef.value?.clearValidate()
}

/** 初始口令：新建由系统生成，编辑不在表单里改 */
const pwdText = computed(() =>
  dialog.mode === 'create'
    ? `${DEFAULT_PASSWORD}（系统统一初始口令，可用右上角「修改密码」更换）`
    : '不随表单修改，请在列表中用「重置密码」'
)

const saving = ref(false)

async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    if (dialog.mode === 'create') {
      await userApi.create({ ...form })
      ElMessage.success(`用户已创建，初始口令 ${DEFAULT_PASSWORD}，请告知其登录后自行修改`)
    } else {
      await userApi.update(dialog.account, { ...form })
      ElMessage.success('用户已更新')
    }
    dialog.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    saving.value = false
  }
}

async function changeStatus(row: UserVO, status: string) {
  try {
    await ElMessageBox.confirm(
      `确认将用户「${row.name}（${row.account}）」置为${status}？${status !== '启用' ? '该用户将无法登录系统。' : ''}`,
      '变更账号状态',
      { type: 'warning', confirmButtonText: `确认${status}`, cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await userApi.changeStatus(row.account, status)
  } catch {
    return
  }
  ElMessage.success(`账号已${status}`)
  await load()
}

async function resetPwd(row: UserVO) {
  try {
    await ElMessageBox.confirm(
      `将「${row.name}」的口令重置为初始口令 ${DEFAULT_PASSWORD}，重置后该用户需重新登录。`,
      '重置密码',
      { type: 'warning', confirmButtonText: '确认重置', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    const r = await userApi.resetPassword(row.account)
    ElMessage.success(`已重置为 ${r.tempPassword}，请线下告知 ${row.name}`)
    await load()
  } catch {
    /* 提示已弹出 */
  }
}

async function remove(row: UserVO) {
  try {
    await ElMessageBox.confirm(
      `确认删除用户「${row.name}（${row.account}）」？内置管理员账号删除会被拒绝（后端 2092）。`,
      '删除用户',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await userApi.remove(row.account)
  } catch {
    return
  }
  ElMessage.success('用户已删除')
  await load()
}

onMounted(async () => {
  roles.value = await roleApi.list().catch(() => [])
  await load()
})

/* 批量删除：内置管理员等受保护的账号会逐条失败 */
const { selectedCount, onSelectionChange, batchDelete, deleting } = useBatchDelete<UserVO>({
  api: (accounts) => userApi.batchRemove(accounts),
  keyOf: (row) => row.account,
  labelOf: (row) => `${row.name}（${row.account}）`,
  name: '用户',
  onDone: load
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>用户维护
          <PageTip :width="520">
            <b>当前统计：</b>{{ summary.total }} 个账号，启用 {{ summary.enabled }} 个，锁定 {{ summary.locked }} 个；
            锁定账号需管理员在列表内改为启用后恢复登录。<br />
            <b>关联链：</b>用户（t_user.role_code）→ 角色（t_role.code）→ 权限点（t_permission）。<br />
            <b>数据范围只看「可见仓库」</b>：不选或选「全部仓库」表示不限，否则只允许该用户查看这些仓库的仓库 / 库区 / 货架 /
            库位 / 库存 / 任务池数据（后端按请求头里的登录账号收敛，下拉也只有这些仓库）。所属组织已取消。<br />
            <b>部门</b>为仓储行业枚举（仓储运营部、拣选作业部、设备运维部等），仅用于分组统计，不参与数据范围。<br />
            守卫：<code>admin</code> 内置账号不可停用或删除（后端 2092）；新建与重置的初始口令均为
            <code>quic@2025</code>，用户登录后可在右上角自行修改。
          </PageTip></h1>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="load">
        <el-select v-model="query.roleCode" placeholder="角色：全部" clearable style="width: 150px" @change="load">
          <el-option v-for="r in roles" :key="r.code" :label="r.name" :value="r.code" />
        </el-select>
        <el-select v-model="query.dept" placeholder="部门：全部" clearable style="width: 150px" @change="load">
          <el-option v-for="d in USER_DEPTS" :key="d" :label="d" :value="d" />
        </el-select>
        <el-select v-model="query.status" placeholder="状态：全部" clearable style="width: 110px" @change="load">
          <el-option v-for="s in USER_STATUS" :key="s" :label="s" :value="s" />
        </el-select>
        <el-input v-model="query.keyword" placeholder="搜索账号 / 姓名 / 手机号" clearable style="width: 210px" @clear="load" />
        <el-button @click="load">查询</el-button>
        <el-button @click="reset">重置</el-button>

        <div class="action-bar">
          <el-button v-perm="'BTN:P18:CREATE'" type="primary" @click="openCreate">新增用户</el-button>
          <el-button v-perm="'BTN:P18:DELETE'" type="danger" plain :disabled="!selectedCount" :loading="deleting" @click="batchDelete">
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
        <el-table-column prop="account" label="登录账号" width="120" />
        <el-table-column prop="name" label="姓名" width="100" />
        <el-table-column prop="roleName" label="角色" width="130" />
        <el-table-column prop="dept" label="部门" width="130" />
        <el-table-column prop="phone" label="手机号" width="130" />
        <el-table-column prop="expireAt" label="有效期" width="110" />
        <el-table-column label="最近登录" width="160">
          <template #default="{ row }">{{ row.lastLogin?.replace('T', ' ').slice(0, 16) || '—' }}</template>
        </el-table-column>
        <el-table-column prop="loginCount" label="登录次数" width="100" align="right" />
        <el-table-column label="状态" width="86">
          <template #default="{ row }">
            <span class="status">
              <i
                class="dot"
                :class="row.status === '启用' ? 'on' : row.status === '锁定' ? 'warn' : 'off'"
              />
              {{ row.status }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="更新时间" width="170">
          <template #default="{ row }">
            <span class="mono">{{ row.updatedAt ? row.updatedAt.replace('T', ' ').slice(0, 19) : '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="250" fixed="right">
          <template #default="{ row }">
            <span class="op-link" v-perm="'BTN:P18:EDIT'" @click="openEdit(row)">编辑</span>
            <span class="op-divider">|</span>
            <span class="op-link" v-perm="'BTN:P18:RESET'" @click="resetPwd(row)">重置密码</span>
            <span class="op-divider">|</span>
            <span class="op-link" v-perm="'BTN:P18:TOGGLE'" @click="changeStatus(row, row.status === '启用' ? '停用' : '启用')">
              {{ row.status === '启用' ? '停用' : '启用' }}
            </span>
            <span class="op-divider">|</span>
            <span class="op-link" v-perm="'BTN:P18:DELETE'" @click="remove(row)">删除</span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog
      v-model="dialog.visible"
      :title="dialog.mode === 'create' ? '新增用户' : '编辑用户'"
      width="720px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px">
        <div class="form-grid">
          <el-form-item label="登录账号" prop="account">
            <el-input v-model="form.account" :disabled="dialog.mode === 'edit'" placeholder="英文小写 + 数字" />
          </el-form-item>
          <el-form-item label="姓名" prop="name">
            <el-input v-model="form.name" placeholder="真实姓名" />
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="所属角色" prop="roleCode">
            <el-select v-model="form.roleCode" placeholder="选择角色" style="width: 100%">
              <el-option
                v-for="r in roles"
                :key="r.code"
                :label="`${r.name}（${r.code}）`"
                :value="r.code"
                :disabled="r.status === '停用'"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="账号状态">
            <el-select v-model="form.status" style="width: 100%">
              <el-option v-for="s in USER_STATUS" :key="s" :label="s" :value="s" />
            </el-select>
          </el-form-item>
        </div>
        <div class="form-grid">
          <el-form-item label="所属部门">
            <el-select v-model="form.dept" clearable filterable placeholder="选择仓储部门" style="width: 100%">
              <el-option v-for="d in USER_DEPTS" :key="d" :label="d" :value="d" />
            </el-select>
          </el-form-item>
          <el-form-item label="手机号">
            <el-input v-model="form.phone" placeholder="11 位手机号" />
          </el-form-item>
        </div>
        <el-form-item label="账号有效期">
          <el-date-picker
            v-model="form.expireAt"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="不填则长期有效"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="初始密码">
          <el-input :model-value="pwdText" readonly />
          <div class="form-tip">
            新建用户的初始口令固定为 <b>{{ DEFAULT_PASSWORD }}</b>，创建后请线下告知本人，登录后可在右上角「修改密码」自行更换；
            忘记密码时用列表里的「重置密码」回到该初始口令。
          </div>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" placeholder="岗位变动 / 停用原因等" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.form-tip {
  margin-top: 4px;
  font-size: 11.5px;
  line-height: 1.7;
  color: var(--wcs-sub);
}
.form-tip b {
  color: var(--wcs-text);
  font-weight: 500;
}
</style>
