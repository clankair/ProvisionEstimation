import { createApp } from 'vue'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import * as ElementPlusIconsVue from '@element-plus/icons-vue'
import 'element-plus/dist/index.css'
import './styles.css'
import App from './App.vue'
import router from './router'
import { bootstrap } from './api'
import { restoreSession } from './store/auth'

const app = createApp(App)
for (const [key, component] of Object.entries(ElementPlusIconsVue)) {
  app.component(key, component)
}
app.use(ElementPlus, { locale: zhCn })
app.use(router)

// 启动时先加载基础数据（单位/指标/期间）并恢复登录态，再挂载应用
bootstrap()
  .catch((e) => {
    console.error('基础数据加载失败，请确认后端服务已启动（http://127.0.0.1:8080）', e)
  })
  .then(() => restoreSession())
  .finally(() => app.mount('#app'))
