import { createApp } from 'vue'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'
import './styles/index.scss'
import App from './App.vue'
import router from './router'
import SelectFilterable from './components/SelectFilterable'
import { vPerm } from './perm'

const app = createApp(App)
app.use(router)
app.use(ElementPlus, { locale: zhCn })
app.directive('perm', vPerm)

// 覆盖 ElSelect：所有下拉默认支持输入模糊筛选（显式 :filterable="false" 时保持关闭）。
// 先移除 ElementPlus 已注册的同名组件，避免 Vue 重复注册告警。
const appContext = (app as unknown as { _context: { components: Record<string, unknown> } })._context
delete appContext.components.ElSelect
app.component('ElSelect', SelectFilterable)

app.mount('#app')
