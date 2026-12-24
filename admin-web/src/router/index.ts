import { createRouter, createWebHistory } from 'vue-router'
import { ElMessage } from 'element-plus'
import { routes } from './routes'
import { useAuthStore } from '@/stores/auth'

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
  scrollBehavior(_to, _from, savedPosition) {
    return savedPosition ?? { top: 0 }
  },
})

/**
 * 路由守卫：
 * 1. 未登录访问受保护路由 → `/login?redirect=...`
 * 2. 已登录访问 `/login`（且可进入后台）→ `/dashboard`
 * 3. 仅 OWNER 角色 → 清会话 + 回 `/login?reason=owner`（登录页展示“业主账号请使用微信小程序登录”）
 * 4. `/audit` 等 `meta.adminOnly` 路由：非 ADMIN → `/403`
 * 5. 首次进入前 await auth.initialize()（有 token 时调 /auth/me 恢复用户，避免闪烁）
 */
router.beforeEach(async (to) => {
  const auth = useAuthStore()

  if (!auth.initialized) {
    await auth.initialize()
  }

  // 登录页：已登录可进后台则回看板；仅 OWNER 的残留会话则清理并提示
  if (to.name === 'login') {
    if (auth.isLoggedIn) {
      if (auth.canAccessAdmin) return { name: 'dashboard' }
      auth.clearSession()
      return { name: 'login', query: { reason: 'owner' }, replace: true }
    }
    return true
  }

  // 仅 OWNER 会话（例如本地残留 token）：清理并回登录页提示
  if (auth.isLoggedIn && !auth.canAccessAdmin) {
    auth.clearSession()
    ElMessage.warning('业主账号请使用微信小程序登录')
    return { name: 'login', query: { reason: 'owner' }, replace: true }
  }

  // 公开路由（403 / 404）：已登录用户直接放行；未登录也可查看
  if (to.meta.public) return true

  // 未登录 → 登录页并携带 redirect
  if (!auth.isLoggedIn) {
    return to.fullPath && to.fullPath !== '/'
      ? { name: 'login', query: { redirect: to.fullPath } }
      : { name: 'login' }
  }

  // 仅 ADMIN 可访问的页面（如操作日志）
  if (to.meta.adminOnly && !auth.isAdmin) {
    return { name: 'forbidden', query: { from: to.fullPath }, replace: true }
  }

  return true
})

router.afterEach((to) => {
  document.title = to.meta.title ? `${to.meta.title} · 小区物业便民服务系统` : '小区物业便民服务系统'
})

export default router
