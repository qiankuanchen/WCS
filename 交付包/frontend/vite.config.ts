import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

/**
 * 开发 / 预览共用的后端转发：同源代理，避免 CORS。
 * 注意 Origin：浏览器对 POST/PUT/PATCH 一定会带 Origin 头（即便同源），
 * 用局域网 IP 访问时 Origin 是 http://192.168.x.x:端口，后端 CORS 白名单不含它就会 403。
 * 这里统一把 Origin 改写成本地来源，配合后端只信任 localhost 的策略。
 */
const apiProxy = {
  '/api': {
    target: 'http://127.0.0.1:8080',
    changeOrigin: true,
    headers: { origin: 'http://localhost:4173' }
  },
  // 实时推送：前端连的是 location.host/ws，局域网访问时必须由这里转发到后端，
  // 否则只有本机能收到 STOMP 消息。Origin 同样改写成本地来源以通过后端校验。
  '/ws': {
    target: 'ws://127.0.0.1:8080',
    ws: true,
    changeOrigin: true,
    headers: { origin: 'http://localhost:4173' }
  }
}

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) }
  },
  server: {
    // 日常开发用 dev server（带 HMR 热更新），端口与原来一致，访问地址不变；
    // 0.0.0.0 = 监听全部网卡，同局域网的其它机器可通过本机 IP 访问
    host: '0.0.0.0',
    port: 4173,
    strictPort: true,
    proxy: apiProxy,
    // 集中管理要监听的文件，避免 node_modules 变动触发无意义重载
    watch: {
      ignored: ['**/node_modules/**', '**/dist/**', '**/dist_snap/**']
    }
  },
  preview: {
    // 仅用于「生产产物」验收：跑 dist，端口让开 4173 避免与 dev server 冲突
    host: '0.0.0.0',
    port: 4180,
    proxy: apiProxy
  }
})
