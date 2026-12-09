<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { authApi } from '@/api/admin'
import { getSession, setSession, setToken } from '@/api/http'
import AuroraBackdrop from '@/components/brand/AuroraBackdrop.vue'
import brandLogo from '@/assets/brand-logo.png'

const route = useRoute()
const router = useRouter()

const form = reactive({ account: '', password: '' })
const remember = ref(true)
const loading = ref(false)
const errMsg = ref('')

/** 视频背景状态：就绪后淡入；加载失败则保留深色动画兜底 */
const videoReady = ref(false)
const videoFailed = ref(false)
const videoA = ref<HTMLVideoElement>()
const videoB = ref<HTMLVideoElement>()
/** 当前显示哪一路视频（A/B 交替，用于结尾交叉淡化） */
const showA = ref(true)
/** 提前启动下一路的余量（秒）：在结尾前这么多秒就开始下一段并淡入 */
const CROSSFADE = 0.7

/** 漂浮粒子：随机分布 / 尺寸 / 时长 / 透明度，营造轻柔的科技氛围 */
const particles = Array.from({ length: 16 }, (_, i) => ({
  id: i,
  left: Math.round(Math.random() * 1000) / 10,
  size: (2 + Math.random() * 3).toFixed(1),
  dur: (18 + Math.random() * 22).toFixed(1),
  delay: (-Math.random() * 30).toFixed(1),
  op: (0.18 + Math.random() * 0.4).toFixed(2)
}))

/** 让指定视频从头开始播放（供交叉淡化切换时调用） */
function playFromStart(v: HTMLVideoElement | undefined) {
  if (!v) return
  v.currentTime = 0
  v.play().catch(() => {
    /* 被策略拦截时保持现状 */
  })
}

/** A 接近结尾时提前淡入 B，实现无缝循环 */
function onTimeA() {
  const a = videoA.value
  const b = videoB.value
  if (!a || !b) return
  if (a.duration - a.currentTime <= CROSSFADE) {
    a.removeEventListener('timeupdate', onTimeA)
    playFromStart(b)
    showA.value = false
    b.addEventListener('timeupdate', onTimeB)
  }
}

/** B 接近结尾时提前淡入 A */
function onTimeB() {
  const a = videoA.value
  const b = videoB.value
  if (!a || !b) return
  if (b.duration - b.currentTime <= CROSSFADE) {
    b.removeEventListener('timeupdate', onTimeB)
    playFromStart(a)
    showA.value = true
    a.addEventListener('timeupdate', onTimeA)
  }
}

/** 已登录直接进系统，避免重复登录 */
onMounted(() => {
  const s = getSession()
  if (s) router.replace('/dashboard')
  const saved = localStorage.getItem('wcs_login_account')
  if (saved) form.account = saved

  // 兜底触发播放：部分浏览器不认 autoplay 属性，muted + playsinline 下可编程播放
  const a = videoA.value
  if (a) {
    a.muted = true
    a.play().catch(() => {
      // 仍被策略拦截时保留深色动画，不报错、不影响登录
    })
    a.addEventListener('timeupdate', onTimeA)
  }
  const b = videoB.value
  if (b) b.muted = true
})

async function submit() {
  errMsg.value = ''
  if (!form.account.trim()) {
    errMsg.value = '请输入账号'
    return
  }
  if (!form.password) {
    errMsg.value = '请输入密码'
    return
  }
  loading.value = true
  try {
    const r = await authApi.login(form.account.trim(), form.password)
    // 先落令牌再生效会话：后续请求都靠这个 token 通过鉴权
    setToken(r.token, r.expiresIn)
    const u = r.user
    setSession({
      account: u.account,
      name: u.name,
      roleCode: u.roleCode,
      roleName: u.roleName,
      dept: u.dept,
      visibleWarehouses: u.visibleWarehouses,
      phone: u.phone,
      lastLogin: u.lastLogin
    })
    if (remember.value) localStorage.setItem('wcs_login_account', u.account)
    else localStorage.removeItem('wcs_login_account')
    ElMessage.success(`欢迎回来，${u.name}`)
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/dashboard'
    router.replace(redirect)
  } catch (e) {
    errMsg.value = (e as Error)?.message?.includes('business') ? '账号或密码不正确' : ''
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <!-- 背景：官网启动视频循环播放；视频未就绪或加载失败时，用深色动画兜底 -->
    <div class="video-bg" aria-hidden="true">
      <AuroraBackdrop class="fallback" />
      <!-- 双视频交叉淡化：A/B 交替播放，结尾提前淡入下一段，消除循环跳变 -->
      <video
        ref="videoA"
        class="hero-video"
        :class="{ show: showA, failed: videoFailed }"
        src="/media/hero-bg.mp4"
        muted
        playsinline
        preload="auto"
        disablepictureinpicture
        @canplay="videoReady = true"
        @error="videoFailed = true"
      />
      <video
        ref="videoB"
        class="hero-video"
        :class="{ show: !showA, failed: videoFailed }"
        src="/media/hero-bg.mp4"
        muted
        playsinline
        preload="auto"
        disablepictureinpicture
        @error="videoFailed = true"
      />
      <!-- 压层：保证左侧文字与右侧卡片在任意画面上都清晰 -->
      <div class="veil" />
      <!-- 漂浮粒子，营造科技氛围（置于压层之上才可见） -->
      <div class="fx">
        <span
          v-for="p in particles"
          :key="p.id"
          class="pt"
          :style="{ left: p.left + '%', width: p.size + 'px', height: p.size + 'px', animationDuration: p.dur + 's', animationDelay: p.delay + 's', '--op': p.op }"
        />
      </div>
    </div>

    <!-- 左上角品牌区：logo 在上、系统名在下，中间用短分隔线隔开 -->
    <header class="brand">
      <div class="logo-box">
        <img :src="brandLogo" alt="北京擎仓机器人科技有限公司" />
      </div>
      <span class="rule" />
      <div class="brand-txt">
        <h1 class="sys-cn">WCS 调度系统</h1>
        <p class="sys-en">Warehouse Control System</p>
        <p class="sys-desc">多机调度与作业管控平台</p>
      </div>
    </header>

    <main class="stage">
      <!-- 右：登录表单卡 -->
      <section class="panel">
        <div class="panel-hd">
          <h2>登录</h2>
          <p>请使用系统分配的账号</p>
        </div>

        <el-form @submit.prevent="submit">
          <el-form-item>
            <el-input
              v-model="form.account"
              size="large"
              placeholder="账号"
              autocomplete="username"
              clearable
              @keyup.enter="submit"
            />
          </el-form-item>
          <el-form-item>
            <el-input
              v-model="form.password"
              size="large"
              type="password"
              show-password
              placeholder="密码"
              autocomplete="current-password"
              @keyup.enter="submit"
            />
          </el-form-item>

          <div class="row">
            <el-checkbox v-model="remember">记住账号</el-checkbox>
          </div>

          <div v-if="errMsg" class="err">{{ errMsg }}</div>

          <button class="submit" type="button" :disabled="loading" @click="submit">
            <span>{{ loading ? '登录中' : '登录' }}</span>
            <i v-if="loading" class="spin" />
          </button>
        </el-form>
      </section>
    </main>

    <footer class="copy">
      <span>Copyright © 2026 北京擎仓机器人科技有限公司 版权所有</span>
      <span class="en">All Rights Reserved.</span>
    </footer>
  </div>
</template>

<style scoped>
.login-page {
  position: relative;
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  overflow: hidden;
  background: #0d1726;
  font-family: -apple-system, BlinkMacSystemFont, 'SF Pro Display', 'SF Pro Text', 'PingFang SC',
    'Helvetica Neue', system-ui, sans-serif;
  -webkit-font-smoothing: antialiased;
  text-rendering: optimizeLegibility;
  color: #eef3fa;
}

/* 背景容器：视频 + 兜底动画 + 压层，整层铺满且不拦截交互 */
.video-bg {
  position: absolute;
  inset: 0;
  overflow: hidden;
  pointer-events: none;
  background: #0d1726;
}
.fallback {
  position: absolute;
  inset: 0;
}

/* 视频：铺满裁切，首帧就绪后淡入；双路交叉淡化消除循环跳变 */
.hero-video {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  object-position: center;
  opacity: 0;
  transition: opacity 0.9s ease;
  /* 整体压暗并往冷色收，与系统深色侧栏保持同调 */
  filter: brightness(0.62) saturate(0.82) contrast(1.05);
}
.hero-video.show {
  opacity: 1;
}
.hero-video.failed {
  display: none;
}

/* 压层：左上角（品牌文字）提亮压实，中部让出视频，右侧保证卡片可读 */
.veil {
  position: absolute;
  inset: 0;
  background:
    linear-gradient(90deg, rgba(9, 17, 30, 0.9) 0%, rgba(9, 17, 30, 0.62) 28%, rgba(7, 14, 26, 0.22) 54%, rgba(9, 17, 30, 0.55) 100%),
    linear-gradient(180deg, rgba(9, 17, 30, 0.72) 0%, rgba(9, 17, 30, 0.12) 42%, rgba(6, 12, 22, 0.6) 100%);
}

/* ---------- 科技氛围层：漂浮粒子 ---------- */
.fx {
  position: absolute;
  inset: 0;
  pointer-events: none;
}

/* 漂浮粒子：极淡蓝点，从底部缓慢上浮并轻微横移 */
.pt {
  position: absolute;
  bottom: -12px;
  border-radius: 50%;
  background: #8ec5ff;
  opacity: 0;
  filter: blur(0.6px);
  animation-name: rise;
  animation-timing-function: linear;
  animation-iteration-count: infinite;
}
@keyframes rise {
  0% { transform: translate3d(0, 0, 0); opacity: 0; }
  8% { opacity: var(--op, 0.3); }
  88% { opacity: var(--op, 0.3); }
  100% { transform: translate3d(18px, -108vh, 0); opacity: 0; }
}

/* ---------- 主舞台：表单靠右，左侧留给视频画面 ---------- */
.stage {
  position: relative;
  z-index: 2;
  flex: 1;
  display: flex;
  justify-content: flex-end;
  align-items: center;
  width: 100%;
  padding: 132px 72px 24px 52px;
}

/* ---------- 品牌区：锁定左上角，logo 在上、系统名在下 ---------- */
.brand {
  position: absolute;
  top: 44px;
  left: 52px;
  z-index: 3;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 14px;
  animation: enter 0.7s cubic-bezier(0.16, 1, 0.3, 1) both;
}
/* 浅色底上直接放 logo，不再套白框 */
.logo-box {
  display: inline-flex;
  align-items: center;
  flex: none;
}
.logo-box img {
  display: block;
  height: 44px;
  width: auto;
}
/* logo 与系统名之间的短分隔线 */
.rule {
  width: 34px;
  height: 2px;
  border-radius: 1px;
  background: #1e5eff;
}
.brand-txt {
  display: flex;
  flex-direction: column;
  min-width: 0;
}
.sys-cn {
  margin: 0;
  font-size: 25px;
  font-weight: 600;
  letter-spacing: -0.4px;
  line-height: 1.15;
  color: #eef3fa;
}
.sys-en {
  margin: 5px 0 0;
  font-size: 10.5px;
  font-weight: 500;
  letter-spacing: 2.4px;
  text-transform: uppercase;
  color: #8fa2ba;
}
.sys-desc {
  margin: 7px 0 0;
  font-size: 12.5px;
  line-height: 1.7;
  color: #9fb0c7;
}

/* ---------- 登录卡：深色磨砂玻璃，与系统深色侧栏同调 ---------- */
.panel {
  flex: none;
  width: 396px;
  max-width: 100%;
  padding: 32px 30px 28px;
  border-radius: 20px;
  background: rgba(13, 23, 38, 0.72);
  border: 1px solid rgba(255, 255, 255, 0.1);
  backdrop-filter: blur(22px) saturate(130%);
  -webkit-backdrop-filter: blur(22px) saturate(130%);
  box-shadow:
    0 1px 2px rgba(0, 0, 0, 0.3),
    0 24px 60px rgba(0, 0, 0, 0.45);
  animation: enter 0.7s cubic-bezier(0.16, 1, 0.3, 1) 0.08s both;
}

@keyframes enter {
  from {
    opacity: 0;
    transform: translateY(12px);
  }
  to {
    opacity: 1;
    transform: none;
  }
}

.panel-hd h2 {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  letter-spacing: -0.2px;
  color: #eef3fa;
}
.panel-hd p {
  margin: 6px 0 24px;
  font-size: 12.5px;
  color: #8fa2ba;
}

/* 表单：无边框填充式输入，聚焦时主色描边；账号栏与密码栏在任意状态下背景一致 */
.panel :deep(.el-form-item) {
  margin-bottom: 14px;
}
.panel :deep(.el-input__wrapper) {
  height: 48px;
  padding: 0 14px;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.07);
  box-shadow: inset 0 0 0 1px rgba(255, 255, 255, 0.1);
  transition: box-shadow 0.2s ease;
}
/* hover 不改背景，仅边框微亮，避免悬停时账号栏 / 密码栏颜色出现差异 */
.panel :deep(.el-input__wrapper:hover) {
  background: rgba(255, 255, 255, 0.07);
  box-shadow: inset 0 0 0 1px rgba(255, 255, 255, 0.18);
}
.panel :deep(.el-input__wrapper.is-focus) {
  background: rgba(255, 255, 255, 0.07);
  box-shadow:
    inset 0 0 0 1px #1e5eff,
    0 0 0 3px rgba(30, 94, 255, 0.2);
}
.panel :deep(.el-input__inner) {
  font-size: 14px;
  color: #eef3fa;
}
.panel :deep(.el-input__inner::placeholder) {
  color: #6b7d96;
}
.panel :deep(.el-input__suffix-inner) {
  color: #6b7d96;
}
/* 统一输入框内的图标颜色（清空 / 显示密码），与占位符同灰阶，账号栏与密码栏视觉一致 */
.panel :deep(.el-input__icon) {
  color: #6b7d96;
}
/* 深色主题下覆盖浏览器自动填充的浅色底，用不透明深色填实，避免账号栏 / 密码栏被 autofill 染成白底 */
.panel :deep(.el-input__inner:-webkit-autofill),
.panel :deep(.el-input__inner:-webkit-autofill:hover),
.panel :deep(.el-input__inner:-webkit-autofill:focus) {
  -webkit-text-fill-color: #eef3fa;
  -webkit-box-shadow: 0 0 0 1000px #16202f inset;
  box-shadow: 0 0 0 1000px #16202f inset;
  caret-color: #eef3fa;
  transition: background-color 9999s ease-out 0s;
}

.row {
  display: flex;
  align-items: center;
  margin: 2px 0 20px;
}
.panel :deep(.el-checkbox__label) {
  font-size: 12.5px;
  color: #9fb0c7;
}
.panel :deep(.el-checkbox__inner) {
  border-radius: 4px;
  border-color: #4a5c78;
  background: rgba(255, 255, 255, 0.06);
}

.err {
  margin: -6px 0 14px;
  font-size: 12.5px;
  line-height: 1.6;
  color: #ff6b6b;
}

/* 主按钮：主色蓝，与深色背景形成稳定重心 */
.submit {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  width: 100%;
  height: 48px;
  border: 0;
  border-radius: 12px;
  background: #1e5eff;
  color: #fff;
  font-family: inherit;
  font-size: 14.5px;
  font-weight: 500;
  letter-spacing: 1.6px;
  cursor: pointer;
  transition: background 0.18s ease, transform 0.12s ease, opacity 0.18s ease;
}
.submit:hover:not(:disabled) {
  background: #1647d6;
}
.submit:active:not(:disabled) {
  transform: scale(0.988);
}
.submit:disabled {
  opacity: 0.5;
  cursor: default;
}
.submit:focus-visible {
  outline: 2px solid #1e5eff;
  outline-offset: 3px;
}

.spin {
  width: 13px;
  height: 13px;
  border: 1.6px solid rgba(255, 255, 255, 0.3);
  border-top-color: #fff;
  border-radius: 50%;
  animation: spin 0.7s linear infinite;
}
@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

/* ---------- 软著 ---------- */
.copy {
  position: relative;
  z-index: 2;
  flex: none;
  padding: 8px 20px 22px;
  text-align: center;
  font-size: 11px;
  line-height: 1.9;
  color: rgba(255, 255, 255, 0.42);
  user-select: none;
}
.copy .en {
  display: block;
  font-size: 10px;
  letter-spacing: 0.3px;
  color: rgba(255, 255, 255, 0.3);
}

/* 中等宽度：品牌区与表单卡同处一行，轻微收紧即可，无需隐藏说明 */
@media (max-width: 1280px) and (min-width: 921px) {
  .brand {
    top: 36px;
    left: 40px;
    gap: 10px;
  }
  .logo-box img {
    height: 40px;
  }
  .sys-cn {
    font-size: 24px;
  }
  .sys-en {
    font-size: 10px;
    letter-spacing: 2.2px;
  }
  .sys-desc {
    font-size: 12px;
  }
  .stage {
    padding: 116px 40px 24px 40px;
  }
  .panel {
    width: 356px;
  }
}

/* 窄屏：品牌在上、表单在下，单列排布 */
@media (max-width: 920px) {
  .brand {
    position: static;
    flex-direction: column;
    align-items: center;
    gap: 10px;
    padding: 36px 20px 0;
    text-align: center;
  }
  .logo-box img {
    height: 40px;
  }
  .sys-cn {
    font-size: 22px;
  }
  .sys-desc {
    margin-top: 6px;
    font-size: 12px;
  }
  .stage {
    justify-content: center;
    padding: 28px 20px 20px;
  }
  .panel {
    width: 100%;
    padding: 26px 20px 22px;
  }
}

/* 矮屏：品牌区与表单同时上移，避免被裁切 */
@media (max-height: 720px) {
  .brand {
    top: 28px;
  }
  .stage {
    padding-top: 104px;
  }
}
</style>
