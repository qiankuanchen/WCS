<script setup lang="ts">
/**
 * 登录页背景兜底：深色冷调「青雾」场景，做成纯动画版本，不含任何文字。
 *
 * 与系统深色侧栏（#0D1726）+ 主色蓝（#1E5EFF）同调，作为视频加载失败/被拦截时的兜底。
 * 在还原青雾层次的基础上增加缓慢呼吸、光带漂移与细网格，替代视频动效。
 * 全部 CSS 绘制，零请求，`aria-hidden` 对读屏隐藏。
 */
</script>

<template>
  <div class="scene" aria-hidden="true">
    <!-- 底层：深蓝黑渐变，与侧栏同调 -->
    <div class="base" />
    <!-- 中心青色光晕（呼吸） -->
    <div class="halo" />
    <!-- 漂移光雾：三团极柔的冷光，缓慢移动 -->
    <div class="mist m1" />
    <div class="mist m2" />
    <div class="mist m3" />
    <!-- 细网格：科技感的骨架，只在中心可见 -->
    <div class="grid" />
    <!-- 缓慢横扫的光带 -->
    <div class="sweep" />
    <!-- 顶部压暗：让上半部分更收敛、内容区更干净 -->
    <div class="wash" />
    <!-- 底部冷黑收边 -->
    <div class="floor" />
  </div>
</template>

<style scoped>
.scene {
  position: absolute;
  inset: 0;
  overflow: hidden;
  pointer-events: none;
  background: #0d1726;
}

/* 深蓝黑 145° 渐变，与登录页底色一致 */
.base {
  position: absolute;
  inset: 0;
  background: linear-gradient(145deg, #0d1726 5%, #0f1f33 58%, #0a1522 100%);
}

/* 中心青色光晕，带轻微呼吸 */
.halo {
  position: absolute;
  inset: 0;
  background: radial-gradient(circle at 50% 68%, rgba(46, 132, 178, 0.28), rgba(0, 0, 0, 0) 34%);
  animation: breathe 12s ease-in-out infinite;
}
@keyframes breathe {
  0%, 100% { transform: scale(1); opacity: 0.85; }
  50% { transform: scale(1.08); opacity: 1; }
}

/* 光雾：大半径柔光，靠位移与透明度变化制造「流动的空气」 */
.mist {
  position: absolute;
  border-radius: 50%;
  filter: blur(80px);
  will-change: transform, opacity;
}
.mist.m1 {
  width: 720px;
  height: 720px;
  left: -8%;
  top: 8%;
  background: radial-gradient(circle, rgba(40, 118, 165, 0.3), rgba(40, 118, 165, 0) 68%);
  animation: drift-a 26s ease-in-out infinite;
}
.mist.m2 {
  width: 640px;
  height: 640px;
  right: -10%;
  top: 26%;
  background: radial-gradient(circle, rgba(54, 130, 185, 0.26), rgba(54, 130, 185, 0) 70%);
  animation: drift-b 32s ease-in-out infinite;
}
.mist.m3 {
  width: 820px;
  height: 820px;
  left: 24%;
  bottom: -34%;
  background: radial-gradient(circle, rgba(30, 96, 140, 0.24), rgba(30, 96, 140, 0) 70%);
  animation: drift-c 38s ease-in-out infinite;
}
@keyframes drift-a {
  0%, 100% { transform: translate3d(0, 0, 0) scale(1); opacity: 0.9; }
  50% { transform: translate3d(60px, 46px, 0) scale(1.12); opacity: 1; }
}
@keyframes drift-b {
  0%, 100% { transform: translate3d(0, 0, 0) scale(1); opacity: 0.85; }
  50% { transform: translate3d(-56px, 38px, 0) scale(1.1); opacity: 1; }
}
@keyframes drift-c {
  0%, 100% { transform: translate3d(0, 0, 0) scale(1); opacity: 0.8; }
  50% { transform: translate3d(36px, -44px, 0) scale(1.14); opacity: 0.98; }
}

/* 细网格：低不透明度，径向遮罩只在中心可见 */
.grid {
  position: absolute;
  inset: -12%;
  background-image:
    linear-gradient(rgba(90, 140, 190, 0.05) 1px, transparent 1px),
    linear-gradient(90deg, rgba(90, 140, 190, 0.05) 1px, transparent 1px);
  background-size: 64px 64px;
  -webkit-mask-image: radial-gradient(circle at 50% 52%, #000 0%, rgba(0, 0, 0, 0.42) 46%, transparent 76%);
  mask-image: radial-gradient(circle at 50% 52%, #000 0%, rgba(0, 0, 0, 0.42) 46%, transparent 76%);
  animation: grid-slide 48s linear infinite;
}
@keyframes grid-slide {
  to { background-position: 64px 64px; }
}

/* 横扫光带：极慢、极淡，模拟视频里的光扫过 */
.sweep {
  position: absolute;
  top: -30%;
  left: -60%;
  width: 60%;
  height: 160%;
  transform: rotate(14deg);
  background: linear-gradient(
    100deg,
    rgba(255, 255, 255, 0) 0%,
    rgba(130, 180, 230, 0.16) 46%,
    rgba(255, 255, 255, 0) 100%
  );
  filter: blur(26px);
  animation: sweep 16s ease-in-out infinite;
}
@keyframes sweep {
  0% { left: -60%; opacity: 0; }
  18% { opacity: 0.85; }
  70% { opacity: 0.5; }
  100% { left: 118%; opacity: 0; }
}

/* 顶部压暗：让上半部分更收敛，内容区更干净 */
.wash {
  position: absolute;
  inset: 0 0 auto 0;
  height: 62%;
  background: linear-gradient(
    rgba(9, 17, 30, 0.8) 0%,
    rgba(9, 17, 30, 0.4) 46%,
    rgba(7, 14, 26, 0.05) 78%
  );
}

/* 底部：一层冷黑渐隐，收住画面 */
.floor {
  position: absolute;
  inset: auto 0 0 0;
  height: 26%;
  background: linear-gradient(180deg, rgba(8, 15, 26, 0) 0%, rgba(5, 11, 20, 0.6) 100%);
}

@media (prefers-reduced-motion: reduce) {
  .halo,
  .mist,
  .grid,
  .sweep {
    animation: none;
  }
}
</style>
