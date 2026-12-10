<script setup lang="ts">
import PageTip from '@/components/PageTip.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { permissionApi, type PermMatrix, type PermRoleRow, type PermTreeNode } from '@/api/system'

const loading = ref(false)
const saving = ref(false)
const matrix = ref<PermMatrix | null>(null)
const activeCode = ref('')
/** 编辑中的授权码集合（MENU:P06 / BTN:P06:VIEW） */
const draft = reactive(new Set<string>())

const roles = computed<PermRoleRow[]>(() => matrix.value?.roles ?? [])
const pages = computed(() => matrix.value?.pages ?? [])
const activeRole = computed(() => roles.value.find((r) => r.code === activeCode.value) || null)
const isBuiltin = computed(() => !!activeRole.value?.builtin)

/** 一级分组 → 二级分组（设备管理下分机器人/充电桩）→ 叶子页面 */
const tree = computed<PermTreeNode[]>(() => matrix.value?.menuTree ?? [])

const menuCount = computed(() => pages.value.filter((p) => draft.has(`MENU:${p.code}`)).length)
const btnCount = computed(() => [...draft].filter((c) => c.startsWith('BTN:')).length)

async function load() {
  loading.value = true
  try {
    matrix.value = await permissionApi.matrix()
    if (!activeCode.value && matrix.value.roles.length) {
      activeCode.value = matrix.value.roles[0].code
    }
    resetDraft()
  } catch {
    matrix.value = null
  } finally {
    loading.value = false
  }
}

function resetDraft() {
  draft.clear()
  const role = activeRole.value
  if (!role) return
  role.menus.forEach((m) => draft.add(`MENU:${m}`))
  Object.entries(role.buttons).forEach(([page, acts]) => {
    acts.forEach((a) => draft.add(`BTN:${page}:${a}`))
  })
}

function selectRole(code: string) {
  activeCode.value = code
  resetDraft()
}

/** 勾选菜单：取消菜单时联动清空该页按钮；开启菜单时默认给「查看」 */
function toggleMenu(code: string, on: boolean) {
  if (isBuiltin.value) return
  const key = `MENU:${code}`
  if (on) {
    draft.add(key)
    draft.add(`BTN:${code}:VIEW`)
  } else {
    draft.delete(key)
    ;[...draft].filter((c) => c.startsWith(`BTN:${code}:`)).forEach((c) => draft.delete(c))
  }
}

/** 勾选按钮：没有「查看」时自动补上菜单与查看 */
function toggleBtn(page: string, action: string) {
  if (isBuiltin.value) return
  const key = `BTN:${page}:${action}`
  if (draft.has(key)) {
    draft.delete(key)
    if (action === 'VIEW') {
      // 取消查看 → 该页按钮全部清空
      ;[...draft].filter((c) => c.startsWith(`BTN:${page}:`)).forEach((c) => draft.delete(c))
    }
  } else {
    draft.add(key)
    draft.add(`MENU:${page}`)
    draft.add(`BTN:${page}:VIEW`)
  }
}

const hasMenu = (code: string) => draft.has(`MENU:${code}`)
const hasBtn = (page: string, action: string) => draft.has(`BTN:${page}:${action}`)
/** 页面未授权时整行按钮不可操作 */
const pageOn = (code: string) => draft.has(`MENU:${code}`)

/** 该页是否具备某按钮（不具备显示「–」） */
function pageHasAction(pageCode: string, action: string) {
  const p = pages.value.find((x) => x.code === pageCode)
  return !!p?.actions.some((a) => a.key === action)
}

function toggleAllPages(on: boolean) {
  if (isBuiltin.value) return
  pages.value.forEach((p) => toggleMenu(p.code, on))
}

async function save() {
  if (!activeRole.value) return
  if (isBuiltin.value) {
    ElMessage.warning('系统管理员为内置角色，权限不可修改')
    return
  }
  saving.value = true
  try {
    await permissionApi.saveRole(activeRole.value.code, [...draft])
    ElMessage.success(`「${activeRole.value.name}」权限已保存，对该角色用户下次登录生效`)
    await load()
  } catch {
    /* 提示已弹出 */
  } finally {
    saving.value = false
  }
}

function reset() {
  resetDraft()
  ElMessage.info('已还原为上次保存的权限配置')
}

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h1>权限维护
        <PageTip>
          <b>生效规则：</b>菜单决定「能不能看到」，按钮决定「能不能操作」，用户通过角色继承；
          取消某页的「查看」会联动清空该页按钮授权；权限变更保存后对该角色下全部用户下次登录生效，已登录会话不即时踢出。<br />
          <b>内置角色：</b>系统管理员（ROLE-ADMIN）权限固定为全量，不可修改。

          按角色配置两件事：<b>能看到哪些菜单</b>、<b>能操作哪些功能按钮</b>；未勾选的菜单不出现在侧边栏，
        未勾选的按钮置灰或隐藏。
        </PageTip></h1>
    </div>

    <div class="card">
      <div v-loading="loading" class="perm-wrap">
        <!-- 左：角色列表 -->
        <aside class="prole">
          <div class="prole-hd">角色 <b>{{ roles.length }}</b><span>按用户数排序</span></div>
          <div class="prole-list">
            <div
              v-for="r in roles"
              :key="r.code"
              class="prole-item"
              :class="{ on: r.code === activeCode }"
              @click="selectRole(r.code)"
            >
              <div class="prl-top">
                <span class="prl-name">{{ r.name }}</span>
                <span v-if="r.builtin" class="prl-tag">内置</span>
              </div>
              <div class="prl-sub">
                <span class="mono">{{ r.code }}</span>
                <span>· {{ r.userCount }} 人</span>
              </div>
            </div>
            <el-empty v-if="!roles.length" description="暂无角色" :image-size="60" />
          </div>
        </aside>

        <!-- 右：菜单树 + 按钮矩阵 -->
        <section class="ppanel">
          <div class="pp-hd">
            <span class="tt">{{ activeRole?.name || '—' }}</span>
            <span class="sc">{{ activeRole?.dataScope || '—' }}</span>
            <span class="ds">{{ activeRole?.remark || '—' }}</span>
            <el-tag v-if="isBuiltin" size="small" type="warning">内置角色，权限不可改</el-tag>
          </div>

          <div class="pp-body">
            <div class="psec">
              <div class="psec-hd">
                菜单权限
                <span>控制登录后侧边栏可见的菜单项</span>
                <span class="psec-cnt">已选 {{ menuCount }} / {{ pages.length }}</span>
                <span class="psec-act">
                  <el-button link type="primary" :disabled="isBuiltin" @click="toggleAllPages(true)">全选</el-button>
                  <el-button link :disabled="isBuiltin" @click="toggleAllPages(false)">清空</el-button>
                </span>
              </div>
              <div class="mtree">
                <template v-for="g in tree" :key="g.name">
                  <div class="mtree-group">{{ g.name }}</div>
                  <div class="mtree-items">
                    <template v-for="c in g.children || []" :key="c.name">
                      <!-- 二级分组（设备管理 → 机器人 / 充电桩） -->
                      <template v-if="c.children">
                        <div class="mtree-sub">{{ c.name }}</div>
                        <el-checkbox
                          v-for="leaf in c.children"
                          :key="leaf.code"
                          :model-value="hasMenu(leaf.code || '')"
                          :disabled="isBuiltin"
                          @change="(v: any) => toggleMenu(leaf.code || '', !!v)"
                        >
                          {{ leaf.name }}
                        </el-checkbox>
                      </template>
                      <el-checkbox
                        v-else
                        :model-value="hasMenu(c.code || '')"
                        :disabled="isBuiltin"
                        @change="(v: any) => toggleMenu(c.code || '', !!v)"
                      >
                        {{ c.name }}
                      </el-checkbox>
                    </template>
                  </div>
                </template>
              </div>
            </div>

            <div class="psec">
              <div class="psec-hd">
                按钮权限
                <span>「–」表示该页没有这个按钮；页面未授权时整行不可操作</span>
                <span class="psec-cnt">已选 {{ btnCount }} 项</span>
              </div>
              <div class="bwrap">
                <table class="btb">
                  <thead>
                    <tr>
                      <th class="pg-col">页面</th>
                      <th v-for="a in matrix?.actions || []" :key="a.key">{{ a.label }}</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr v-for="p in pages" :key="p.code" :class="{ off: !pageOn(p.code) }">
                      <td class="pg-col">
                        <span class="mono pg-code">{{ p.code }}</span>
                        {{ p.name }}
                      </td>
                      <td v-for="a in matrix?.actions || []" :key="a.key" class="c">
                        <span v-if="!pageHasAction(p.code, a.key)" class="na">–</span>
                        <el-checkbox
                          v-else
                          :model-value="hasBtn(p.code, a.key)"
                          :disabled="isBuiltin || !pageOn(p.code)"
                          @change="() => toggleBtn(p.code, a.key)"
                        />
                      </td>
                    </tr>
                  </tbody>
                </table>
              </div>
            </div>
          </div>

          <div class="perm-foot">
            <span class="tip">
              当前角色：{{ activeRole?.name }}（{{ activeRole?.code }}）· 菜单 {{ menuCount }} 项 · 按钮 {{ btnCount }} 项
            </span>
            <el-button :disabled="isBuiltin" @click="reset">还原</el-button>
            <el-button v-perm="'BTN:P20:EDIT'" type="primary" :disabled="isBuiltin" :loading="saving" @click="save">保存权限</el-button>
          </div>
        </section>
      </div>
    </div>
  </div>
</template>

<style scoped lang="scss">
.perm-wrap {
  display: grid;
  grid-template-columns: 232px minmax(0, 1fr);
  gap: 12px;
  padding: 0 16px 12px;
  min-height: 420px;
}

/* 左：角色 */
.prole {
  border: 1px solid #e9ecf2;
  border-radius: 8px;
  overflow: hidden;
  background: #fff;
}

.prole-hd {
  display: flex;
  align-items: baseline;
  gap: 6px;
  padding: 10px 12px;
  font-size: 12.5px;
  border-bottom: 1px solid #eef0f4;
  background: #fafbfd;

  span {
    margin-left: auto;
    font-size: 11px;
    color: #86909c;
  }
}

.prole-list {
  max-height: 520px;
  overflow-y: auto;
}

.prole-item {
  padding: 9px 12px;
  border-bottom: 1px solid #f5f6fa;
  cursor: pointer;
  transition: background 0.12s;

  &:hover {
    background: #f7f9ff;
  }

  &.on {
    background: #eff4ff;
    box-shadow: inset 3px 0 0 var(--wcs-primary, #1e5eff);
  }
}

.prl-top {
  display: flex;
  align-items: center;
  gap: 6px;
}

.prl-name {
  font-size: 13px;
  color: #1d2129;
  font-weight: 500;
}

.prl-tag {
  padding: 0 5px;
  font-size: 10px;
  line-height: 15px;
  border-radius: 3px;
  background: #fff5e6;
  color: #d25f00;
}

.prl-sub {
  margin-top: 2px;
  font-size: 11px;
  color: #86909c;
}

/* 右：面板 */
.ppanel {
  border: 1px solid #e9ecf2;
  border-radius: 8px;
  background: #fff;
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.pp-hd {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 14px;
  border-bottom: 1px solid #eef0f4;
  flex-wrap: wrap;

  .tt {
    font-size: 14px;
    font-weight: 600;
    color: #1d2129;
  }

  .sc {
    padding: 1px 7px;
    font-size: 11px;
    border-radius: 10px;
    background: #eff4ff;
    color: #1d4ed8;
  }

  .ds {
    font-size: 12px;
    color: #86909c;
  }
}

.pp-body {
  padding: 6px 14px 10px;
  flex: 1;
}

.psec + .psec {
  margin-top: 12px;
  border-top: 1px dashed #eef0f4;
  padding-top: 10px;
}

.psec-hd {
  display: flex;
  align-items: baseline;
  gap: 8px;
  font-size: 13px;
  font-weight: 500;
  color: #1d2129;
  margin-bottom: 8px;
  flex-wrap: wrap;

  span {
    font-size: 11.5px;
    font-weight: 400;
    color: #86909c;
  }

  .psec-cnt {
    margin-left: auto;
    color: #1d4ed8;
  }

  .psec-act {
    display: inline-flex;
    gap: 2px;
  }
}

/* 菜单树 */
.mtree {
  border: 1px solid #eef0f4;
  border-radius: 6px;
  padding: 8px 10px;
  max-height: 250px;
  overflow-y: auto;
}

.mtree-group {
  font-size: 12px;
  font-weight: 600;
  color: #1d2129;
  margin: 6px 0 2px;

  &:first-child {
    margin-top: 0;
  }
}

.mtree-items {
  display: flex;
  flex-wrap: wrap;
  gap: 2px 14px;
  padding-left: 6px;
}

.mtree-sub {
  width: 100%;
  font-size: 11.5px;
  color: #86909c;
  margin: 4px 0 0;
}

/* 按钮矩阵 */
.bwrap {
  overflow: auto;
  max-height: 300px;
  border: 1px solid #eef0f4;
  border-radius: 6px;
}

.btb {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;

  th,
  td {
    padding: 6px 8px;
    border-bottom: 1px solid #f5f6fa;
    text-align: center;
    white-space: nowrap;
  }

  th {
    position: sticky;
    top: 0;
    z-index: 1;
    background: #fafbfd;
    color: #86909c;
    font-weight: 500;
  }

  .pg-col {
    text-align: left;
    min-width: 190px;
  }

  .pg-code {
    margin-right: 6px;
    color: #86909c;
    font-size: 11px;
  }

  tbody tr:hover {
    background: #f9fbff;
  }

  tr.off {
    color: #c0c4cc;

    .pg-code {
      color: #c0c4cc;
    }
  }

  .c {
    width: 64px;
  }

  .na {
    color: #d6dae2;
  }
}

.perm-foot {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 14px;
  border-top: 1px solid #eef0f4;
  background: #fafbfd;
  border-radius: 0 0 8px 8px;

  .tip {
    flex: 1;
    font-size: 12px;
    color: #86909c;
  }
}

.mono {
  font-family: var(--wcs-mono, ui-monospace, Menlo, Consolas, monospace);
}
</style>
