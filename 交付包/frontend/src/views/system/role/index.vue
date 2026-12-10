<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { roleApi } from '@/api/admin'
import { DATA_SCOPES, type RoleSaveReq, type RoleVO } from '@/types/domain'
import { useBatchDelete } from '@/composables/useBatchDelete'

const loading = ref(false)
const rows = ref<RoleVO[]>([])
const query = reactive({ keyword: '', status: '' })

async function load() {
  loading.value = true
  try {
    rows.value = await roleApi.list({
      keyword: query.keyword || undefined,
      status: query.status || undefined
    })
  } catch {
    rows.value = []
  } finally {
    loading.value = false
  }
}

const summary = computed(() => ({
  total: rows.value.length,
  users: rows.value.reduce((s, r) => s + (r.userCount || 0), 0),
  global: rows.value.filter((r) => r.dataScope === '全部数据').length
}))

const dialog = reactive({ visible: false, mode: 'create' as 'create' | 'edit', code: '' })
const formRef = ref<FormInstance>()
const blank = (): RoleSaveReq => ({
  code: '',
  name: '',
  dataScope: DATA_SCOPES[1],
  menuCount: 0,
  buttonCount: 0,
  status: '启用',
  remark: ''
})
const form = reactive<RoleSaveReq>(blank())

const rules: FormRules = {
  code: [
    { required: true, message: '请输入角色编码', trigger: 'blur' },
    { pattern: /^[A-Z][A-Z0-9-]{1,23}$/, message: '大写字母开头，2~24 位大写字母 / 数字 / 短横线', trigger: 'blur' }
  ],
  name: [{ required: true, message: '请输入角色名称', trigger: 'blur' }]
}

function openCreate() {
  dialog.mode = 'create'
  dialog.code = ''
  Object.assign(form, blank())
  dialog.visible = true
  formRef.value?.clearValidate()
}

function openEdit(row: RoleVO) {
  dialog.mode = 'edit'
  dialog.code = row.code
  Object.assign(form, {
    code: row.code,
    name: row.name,
    dataScope: row.dataScope,
    menuCount: row.menuCount,
    buttonCount: row.buttonCount,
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
      await roleApi.create({ ...form })
      ElMessage.success('角色已创建')
    } else {
      await roleApi.update(dialog.code, { ...form })
      ElMessage.success('角色已更新')
    }
    dialog.visible = false
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    saving.value = false
  }
}

async function remove(row: RoleVO) {
  const tip = row.userCount > 0
    ? `该角色下仍有 ${row.userCount} 个用户，删除会被拒绝（后端 2097），请先调整用户角色。`
    : row.code === 'ROLE-ADMIN'
      ? '系统管理员角色受保护，删除会被拒绝（后端 2092）。'
      : '删除后该角色的菜单与按钮授权一并失效。'
  try {
    await ElMessageBox.confirm(`确认删除角色「${row.name}」？${tip}`, '删除角色', {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await roleApi.remove(row.code)
  } catch {
    return
  }
  ElMessage.success('角色已删除')
  await load()
}

onMounted(load)

/* 批量删除：内置角色或仍有用户的角色会逐条失败 */
const { selectedCount, onSelectionChange, batchDelete, deleting } = useBatchDelete<RoleVO>({
  api: (codes) => roleApi.batchRemove(codes),
  name: '角色',
  onDone: load
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>角色维护
          <PageTip :width="480">
            <b>当前统计：</b>{{ summary.total }} 个角色，覆盖用户 {{ summary.users }} 个，其中 {{ summary.global }} 个角色可跨仓查看数据。<br />
            <b>关联链：</b>角色（t_role.code）← 用户（t_user.role_code）；角色 → 权限点（t_permission，按菜单 / 按钮计数汇总）。<br />
            <b>口径：</b>角色是菜单与按钮授权的集合，一个用户只挂一个角色；数据范围不按角色区分，
            统一由用户维护里的「可见仓库」决定。<code>ROLE-ADMIN</code> 为系统内置角色，不可停用或删除。<br />
            <b>删除守卫：</b>角色下有用户时拒绝删除（后端 2097）。
          </PageTip></h1>
    </div>

    <div class="card">
      <div class="filter-bar" @keyup.enter="load">
        <el-select v-model="query.status" placeholder="状态：全部" clearable style="width: 110px" @change="load">
          <el-option label="启用" value="启用" />
          <el-option label="停用" value="停用" />
        </el-select>
        <el-input v-model="query.keyword" placeholder="搜索角色编码 / 名称" clearable style="width: 200px" @clear="load" />
        <el-button @click="load">查询</el-button>

        <div class="action-bar">
          <el-button v-perm="'BTN:P19:CREATE'" type="primary" @click="openCreate">新增角色</el-button>
          <el-button v-perm="'BTN:P19:DELETE'" type="danger" plain :disabled="!selectedCount" :loading="deleting" @click="batchDelete">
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
        <el-table-column prop="code" label="角色编码" width="140" />
        <el-table-column prop="name" label="角色名称" min-width="140" />
        <el-table-column prop="dataScope" label="数据范围" width="110" />
        <el-table-column prop="userCount" label="用户数" width="90" align="right" />
        <el-table-column prop="menuCount" label="可访问菜单" width="110" align="right" />
        <el-table-column prop="buttonCount" label="可操作按钮" width="110" align="right" />
        <el-table-column prop="remark" label="角色说明" min-width="240" show-overflow-tooltip />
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
            <span class="op-link" v-perm="'BTN:P19:EDIT'" @click="openEdit(row)">编辑</span>
            <span class="op-divider">|</span>
            <span class="op-link" v-perm="'BTN:P19:DELETE'" @click="remove(row)">删除</span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog
      v-model="dialog.visible"
      :title="dialog.mode === 'create' ? '新增角色' : '编辑角色'"
      width="560px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="120px">
        <el-form-item label="角色编码" prop="code">
          <el-input v-model="form.code" :disabled="dialog.mode === 'edit'" placeholder="如 ROLE-QC-LEAD" />
        </el-form-item>
        <el-form-item label="角色名称" prop="name">
          <el-input v-model="form.name" placeholder="如 质检组长" />
        </el-form-item>
        <el-form-item label="数据范围">
          <el-radio-group v-model="form.dataScope">
            <el-radio v-for="s in DATA_SCOPES" :key="s" :value="s">{{ s }}</el-radio>
          </el-radio-group>
          <div class="form-tip">
            这里是<b>授权上限</b>（能看多少层级）；具体可见哪些仓库在「用户维护」里按账号设置，
            两者取交集：最终可见 = 所属组织仓库 ∩ 用户可见仓库 ∩ 角色数据范围。
          </div>
        </el-form-item>
        <div class="form-grid">
          <el-form-item label="可访问菜单">
            <el-input-number v-model="form.menuCount" :min="0" :max="99" style="width: 100%" />
          </el-form-item>
          <el-form-item label="可操作按钮">
            <el-input-number v-model="form.buttonCount" :min="0" :max="999" style="width: 100%" />
          </el-form-item>
        </div>
        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio value="启用">启用</el-radio>
            <el-radio value="停用">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="角色说明">
          <el-input v-model="form.remark" type="textarea" :rows="2" placeholder="该角色的职责边界与授权范围" />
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
