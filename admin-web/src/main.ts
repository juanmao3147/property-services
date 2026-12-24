import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'
import '@/styles/index.css'
import App from './App.vue'
import router from './router'
import { setUnauthorizedHandler } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const app = createApp(App)
const pinia = createPinia()

// Pinia 必须先于 router 安装：路由守卫中会使用 auth store
app.use(pinia)
app.use(ElementPlus, { locale: zhCn })
app.use(router)

// 401 统一处理：清理会话并回到登录页（在 main.ts 注入处理函数，避免 http ↔ store 循环依赖）
setUnauthorizedHandler(async () => {
  const auth = useAuthStore(pinia)
  auth.clearSession()
  const current = router.currentRoute.value
  if (current.name !== 'login') {
    const query: Record<string, string> = {}
    if (current.fullPath && current.fullPath !== '/') query.redirect = current.fullPath
    await router.replace({ name: 'login', query })
  }
})

app.mount('#app')
