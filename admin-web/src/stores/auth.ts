import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { authApi } from '@/api/auth'
import type { AuthResponse, LoginPayload, UserVO } from '@/types/user'
import { ROLE_LABELS, getRoleNames } from '@/utils/labels'
import { clearStoredToken, getStoredToken, setStoredToken } from '@/utils/storage'

/**
 * 管理端登录态：
 * - token 持久化在 localStorage（key: `property_admin_token`）
 * - 刷新页面后由路由守卫调用 `initialize()` → `/api/auth/me` 恢复用户（避免闪烁）
 * - 角色判断：ADMIN / STAFF 才可进入后台；仅 OWNER 会被登录页与守卫拒绝
 */
export const useAuthStore = defineStore('auth', () => {
  const token = ref<string>(getStoredToken() ?? '')
  const user = ref<UserVO | null>(null)
  const initialized = ref(false)
  let initPromise: Promise<void> | null = null

  const roles = computed<string[]>(() => user.value?.roles ?? [])
  const isLoggedIn = computed(() => Boolean(token.value))
  const isAdmin = computed(() => roles.value.includes('ADMIN'))
  const isStaff = computed(() => roles.value.includes('STAFF'))
  /** 是否允许进入管理端（STAFF 或 ADMIN） */
  const canAccessAdmin = computed(() => isAdmin.value || isStaff.value)

  /** 顶栏 / 用户信息展示的“主角色”（ADMIN 优先） */
  const primaryRole = computed<'ADMIN' | 'STAFF' | 'OWNER' | null>(() => {
    if (isAdmin.value) return 'ADMIN'
    if (isStaff.value) return 'STAFF'
    if (roles.value.includes('OWNER')) return 'OWNER'
    return null
  })
  const displayName = computed(
    () => user.value?.realName || user.value?.nickname || user.value?.username || '未登录',
  )
  const roleLabel = computed(() => (primaryRole.value ? ROLE_LABELS[primaryRole.value] : ''))
  const roleNames = computed(() => getRoleNames(roles.value, user.value?.roleNames))
  const communityName = computed(() => user.value?.communityName || '全平台')

  /** 登录：仅保存会话，不负责跳转；OWNER 拒绝逻辑由 LoginView / 路由守卫处理 */
  async function login(payload: LoginPayload): Promise<UserVO> {
    const data: AuthResponse = await authApi.login(payload, { silent: true, skipAuthRedirect: true })
    token.value = data.token
    setStoredToken(data.token)
    user.value = data.user
    initialized.value = true
    return data.user
  }

  /** 拉取当前用户（刷新恢复会话）；失败时由调用方决定是否清理 */
  async function fetchMe(): Promise<UserVO> {
    const me = await authApi.me({ silent: true, skipAuthRedirect: true })
    user.value = me
    return me
  }

  /**
   * 初始化会话：仅执行一次；并发调用共享同一个 Promise。
   * 无 token 时直接完成（守卫据此跳转登录页）；有 token 时调用 /auth/me 恢复用户。
   */
  async function initialize(): Promise<void> {
    if (initialized.value) return
    if (initPromise) return initPromise
    initPromise = (async () => {
      if (!token.value) {
        initialized.value = true
        return
      }
      try {
        await fetchMe()
      } catch {
        // token 失效 / 网络异常：清理本地会话，由守卫引导重新登录
        clearSession()
      } finally {
        initialized.value = true
        initPromise = null
      }
    })()
    return initPromise
  }

  /** 仅清理本地会话（不调用后端） */
  function clearSession(): void {
    token.value = ''
    user.value = null
    clearStoredToken()
    initialized.value = true
  }

  /** 退出登录：无状态注销接口失败也保证本地退出 */
  async function logout(): Promise<void> {
    try {
      if (token.value) {
        await authApi.logout({ silent: true, skipAuthRedirect: true })
      }
    } catch {
      // 后端无状态注销失败不阻塞本地退出
    } finally {
      clearSession()
    }
  }

  return {
    token,
    user,
    initialized,
    roles,
    isLoggedIn,
    isAdmin,
    isStaff,
    canAccessAdmin,
    primaryRole,
    displayName,
    roleLabel,
    roleNames,
    communityName,
    login,
    fetchMe,
    initialize,
    clearSession,
    logout,
  }
})
