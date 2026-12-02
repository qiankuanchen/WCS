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
  }
}

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) }
  },
  server: {
    // 0.0.0.0 = 监听全部网卡，同局域网的其它机器可通过本机 IP 访问
    host: '0.0.0.0',
    port: 5173,
    proxy: apiProxy
  },
  preview: {
    // 供局域网分享使用：跑 dist 生产产物，同样监听全部网卡并反代 /api
    host: '0.0.0.0',
    port: 4173,
    proxy: apiProxy
  }
})
