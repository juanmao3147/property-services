<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowDown, Bell, Expand, SwitchButton } from '@element-plus/icons-vue'
import AppSidebar from '@/layouts/AppSidebar.vue'
import StatusTag from '@/components/StatusTag.vue'
import { getMenuGroupLabel } from '@/router/routes'
import { useAuthStore } from '@/stores/auth'
import { getUnreadCount } from '@/api/notifications'
import { formatChineseDate, initialsOf } from '@/utils/format'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const mobileNavOpen = ref(false)
const unreadCount = ref(0)
const todayLabel = formatChineseDate()
let unreadTimer: number | undefined
let unreadLoading = false

const pageTitle = computed(() => route.meta.title ?? '管理端')
const groupLabel = computed(() => getMenuGroupLabel(route.meta.group))
const avatarInitial = computed(() => initialsOf(auth.displayName))

async function loadUnreadCount(): Promise<void> {
  if (unreadLoading || !auth.isLoggedIn) return
  unreadLoading = true
  try {
    // 消息角标为增强能力：静默失败，不影响主流程
    const result = await getUnreadCount({ silent: true, skipAuthRedirect: true })
    unreadCount.value = Number(result?.count) || 0
  } catch {
    unreadCount.value = 0
  } finally {
    unreadLoading = false
  }
}

function handleBellClick(): void {
  if (unreadCount.value > 0) {
    ElMessage.info(`当前有 ${unreadCount.value} 条未读站内消息，请前往微信小程序消息中心查看。`)
  } else {
    ElMessage.info('暂无未读消息，站内消息请在微信小程序消息中心查看。')
  }
}

async function handleLogout(): Promise<void> {
  try {
    await ElMessageBox.confirm(
      '退出后需要重新登录才能继续管理社区服务，确定退出当前账号吗？',
      '退出登录',
      {
        confirmButtonText: '退出登录',
        cancelButtonText: '取消',
        type: 'warning',
        distinguishCancelAndClose: true,
      },
    )
  } catch {
    return
  }
  await auth.logout()
  ElMessage.success('已安全退出登录')
  await router.replace({ name: 'login' })
}

function handleUserCommand(command: string | number | object): void {
  if (command === 'logout') void handleLogout()
}

watch(
  () => route.fullPath,
  () => {
    mobileNavOpen.value = false
    void loadUnreadCount()
  },
)

onMounted(() => {
  void loadUnreadCount()
  unreadTimer = window.setInterval(() => void loadUnreadCount(), 60_000)
})

onBeforeUnmount(() => {
  if (unreadTimer) window.clearInterval(unreadTimer)
})
</script>

<template>
  <div class="admin-layout">
    <aside class="admin-layout__aside" aria-label="侧边导航">
      <AppSidebar />
    </aside>

    <div class="admin-layout__body">
      <header class="topbar">
        <div class="topbar__left">
          <button
            type="button"
            class="topbar__menu-btn"
            aria-label="打开导航菜单"
            @click="mobileNavOpen = true"
          >
            <el-icon><Expand /></el-icon>
          </button>

          <nav class="breadcrumb" aria-label="面包屑">
            <span class="breadcrumb__root">栖居物业</span>
            <span class="breadcrumb__sep" aria-hidden="true">/</span>
            <template v-if="groupLabel">
              <span class="breadcrumb__group">{{ groupLabel }}</span>
              <span class="breadcrumb__sep" aria-hidden="true">/</span>
            </template>
            <span class="breadcrumb__current" aria-current="page">{{ pageTitle }}</span>
          </nav>
        </div>

        <div class="topbar__right">
          <span class="topbar__date">{{ todayLabel }}</span>

          <el-tooltip
            :content="unreadCount > 0 ? `${unreadCount} 条未读站内消息` : '暂无未读消息'"
            placement="bottom"
          >
            <button type="button" class="icon-btn" aria-label="站内消息" @click="handleBellClick">
              <el-badge :value="unreadCount" :hidden="unreadCount === 0" :max="99">
                <el-icon><Bell /></el-icon>
              </el-badge>
            </button>
          </el-tooltip>

          <span class="topbar__divider" aria-hidden="true"></span>

          <el-dropdown trigger="click" placement="bottom-end" @command="handleUserCommand">
            <button type="button" class="user-chip" aria-label="账号菜单">
              <span class="avatar">
                <img v-if="auth.user?.avatarUrl" :src="auth.user.avatarUrl" alt="" class="avatar__img" />
                <span v-else>{{ avatarInitial }}</span>
              </span>
              <span class="user-chip__meta">
                <span class="user-chip__name">{{ auth.displayName }}</span>
                <span class="user-chip__role">{{ auth.roleLabel || '管理端用户' }}</span>
              </span>
              <el-icon class="user-chip__caret"><ArrowDown /></el-icon>
            </button>

            <template #dropdown>
              <el-dropdown-menu class="user-menu">
                <li class="user-menu__head" role="presentation">
                  <span class="avatar avatar--lg">{{ avatarInitial }}</span>
                  <div class="user-menu__info">
                    <strong>{{ auth.displayName }}</strong>
                    <span>@{{ auth.user?.username }} · {{ auth.communityName }}</span>
                    <div class="user-menu__roles">
                      <StatusTag v-for="role in auth.roles" :key="role" type="role" :value="role" />
                    </div>
                  </div>
                </li>
                <el-dropdown-item divided command="logout">
                  <el-icon><SwitchButton /></el-icon>
                  <span>退出登录</span>
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </header>

      <main class="admin-layout__main">
        <div class="admin-layout__content">
          <router-view v-slot="{ Component, route: currentRoute }">
            <transition name="page-fade" mode="out-in">
              <component :is="Component" :key="currentRoute.path" />
            </transition>
          </router-view>
        </div>

        <footer class="admin-layout__foot">
          <span>© 2026 栖居物业 · 便民服务平台</span>
          <span>报修 · 诉求 · 费用 · 公告，一屏统览</span>
        </footer>
      </main>
    </div>

    <el-drawer
      v-model="mobileNavOpen"
      direction="ltr"
      size="272px"
      :with-header="false"
      modal-class="nav-drawer-modal"
      class="nav-drawer"
    >
      <AppSidebar @navigate="mobileNavOpen = false" />
    </el-drawer>
  </div>
</template>

<style scoped>
.admin-layout {
  display: flex;
  min-height: 100vh;
  background: var(--c-bg);
}

.admin-layout__aside {
  position: sticky;
  top: 0;
  z-index: 40;
  flex: none;
  width: var(--sidebar-width);
  height: 100vh;
}

.admin-layout__body {
  position: relative;
  display: flex;
  flex: 1;
  flex-direction: column;
  min-width: 0;
  min-height: 100vh;
  background:
    radial-gradient(900px 420px at 88% -12%, rgba(43, 179, 136, 0.1), transparent 68%),
    radial-gradient(760px 380px at 8% 108%, rgba(226, 162, 60, 0.05), transparent 70%),
    var(--c-bg);
}

/* ------------------------------ 顶栏 ------------------------------ */
.topbar {
  position: sticky;
  top: 0;
  z-index: 30;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  height: var(--topbar-height);
  padding: 0 32px;
  border-bottom: 1px solid rgba(220, 233, 227, 0.9);
  background: rgba(255, 255, 255, 0.82);
  backdrop-filter: blur(16px) saturate(1.15);
}

.topbar__left {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.topbar__menu-btn {
  display: none;
  flex: none;
  align-items: center;
  justify-content: center;
  width: 38px;
  height: 38px;
  border: 1px solid var(--c-border);
  border-radius: 10px;
  background: var(--c-surface);
  color: var(--c-text-secondary);
  font-size: 18px;
}

.topbar__menu-btn:hover {
  border-color: var(--c-brand-200);
  background: var(--c-brand-50);
  color: var(--c-brand-600);
}

.breadcrumb {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  overflow: hidden;
  color: var(--c-text-muted);
  font-size: 13px;
  white-space: nowrap;
}

.breadcrumb__root {
  color: var(--c-text-secondary);
  font-weight: 600;
}

.breadcrumb__sep {
  color: var(--c-text-faint);
  font-size: 11px;
}

.breadcrumb__group {
  color: var(--c-text-muted);
}

.breadcrumb__current {
  overflow: hidden;
  color: var(--c-text);
  font-weight: 600;
  text-overflow: ellipsis;
}

.topbar__right {
  display: flex;
  flex: none;
  align-items: center;
  gap: 10px;
}

.topbar__date {
  padding-right: 6px;
  color: var(--c-text-muted);
  font-size: 12px;
  letter-spacing: 0.01em;
  white-space: nowrap;
}

.topbar__divider {
  width: 1px;
  height: 22px;
  background: var(--c-border);
}

.icon-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 38px;
  height: 38px;
  border-radius: 10px;
  color: var(--c-text-secondary);
  font-size: 18px;
  transition:
    background 0.18s ease,
    color 0.18s ease;
}

.icon-btn:hover {
  background: var(--c-brand-50);
  color: var(--c-brand-600);
}

.icon-btn :deep(.el-badge__content) {
  top: 1px;
  right: 4px;
  height: 16px;
  min-width: 16px;
  padding: 0 4px;
  border: 2px solid #ffffff;
  background: var(--c-rose);
  font-size: 10px;
  line-height: 12px;
}

.user-chip {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 4px 8px 4px 5px;
  border: 1px solid transparent;
  border-radius: 12px;
  transition:
    background 0.18s ease,
    border-color 0.18s ease;
}

.user-chip:hover,
.user-chip[aria-expanded='true'] {
  border-color: var(--c-border);
  background: var(--c-surface);
}

.avatar {
  display: inline-flex;
  flex: none;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  overflow: hidden;
  border-radius: 50%;
  background: linear-gradient(140deg, #35bb8f, #0d7056);
  box-shadow:
    inset 0 0 0 1px rgba(255, 255, 255, 0.22),
    0 6px 14px -8px rgba(10, 86, 63, 0.6);
  color: #ffffff;
  font-size: 14px;
  font-weight: 600;
}

.avatar--lg {
  width: 42px;
  height: 42px;
  font-size: 16px;
}

.avatar__img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.user-chip__meta {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  line-height: 1.25;
}

.user-chip__name {
  max-width: 108px;
  overflow: hidden;
  color: var(--c-text);
  font-size: 13px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.user-chip__role {
  margin-top: 2px;
  color: var(--c-text-muted);
  font-size: 11px;
}

.user-chip__caret {
  color: var(--c-text-muted);
  font-size: 12px;
}

/* 用户下拉面板（slot 内容带本组件 scope，teleport 后样式仍生效） */
.user-menu {
  min-width: 252px;
}

.user-menu__head {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 8px 10px 12px;
  list-style: none;
}

.user-menu__info {
  display: flex;
  flex-direction: column;
  min-width: 0;
  line-height: 1.4;
}

.user-menu__info strong {
  color: var(--c-text);
  font-size: 14px;
  font-weight: 600;
}

.user-menu__info > span {
  margin-top: 2px;
  overflow: hidden;
  color: var(--c-text-muted);
  font-size: 11.5px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.user-menu__roles {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin-top: 7px;
}

/* ------------------------------ 主内容 ------------------------------ */
.admin-layout__main {
  display: flex;
  flex: 1;
  flex-direction: column;
  width: 100%;
  max-width: calc(var(--content-max-width) + 64px);
  margin: 0 auto;
  padding: 30px 32px 0;
}

.admin-layout__content {
  flex: 1;
  width: 100%;
  min-width: 0;
}

.admin-layout__foot {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 30px 2px 24px;
  color: var(--c-text-muted);
  font-size: 12px;
}

/* 路由切换的轻柔过渡 */
.page-fade-enter-active,
.page-fade-leave-active {
  transition:
    opacity 0.18s ease,
    transform 0.18s ease;
}

.page-fade-enter-from {
  opacity: 0;
  transform: translateY(6px);
}

.page-fade-leave-to {
  opacity: 0;
  transform: translateY(-2px);
}

/* ------------------------------ 响应式 ------------------------------ */
@media (max-width: 1180px) {
  .topbar__date {
    display: none;
  }
}

@media (max-width: 1024px) {
  .admin-layout__aside {
    display: none;
  }

  .topbar__menu-btn {
    display: inline-flex;
  }

  .topbar {
    padding: 0 22px;
  }

  .admin-layout__main {
    padding: 24px 22px 0;
  }
}

@media (max-width: 720px) {
  .topbar {
    height: 60px;
    padding: 0 14px;
  }

  .breadcrumb__root,
  .breadcrumb__group,
  .breadcrumb__sep {
    display: none;
  }

  .breadcrumb {
    font-size: 14px;
  }

  .admin-layout__main {
    padding: 20px 14px 0;
  }

  .user-chip__meta {
    display: none;
  }

  .user-chip {
    padding: 3px;
  }

  .topbar__right {
    gap: 4px;
  }

  .admin-layout__foot {
    flex-direction: column;
    align-items: center;
    gap: 4px;
    padding: 24px 0 20px;
    text-align: center;
  }
}
</style>
