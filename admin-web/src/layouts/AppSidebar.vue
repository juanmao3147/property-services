<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { Sunny } from '@element-plus/icons-vue'
import BrandMark from '@/components/BrandMark.vue'
import { MENU_GROUPS, MENU_ICON_MAP, appRoutes } from '@/router/routes'
import { useAuthStore } from '@/stores/auth'

/**
 * 侧边栏（桌面常驻 + 窄屏抽屉复用）。
 * 菜单由 `appRoutes` 的 meta 生成：menu !== false；adminOnly / menuAdminOnly 仅 ADMIN 可见。
 */
const emit = defineEmits<{ navigate: [] }>()

const route = useRoute()
const auth = useAuthStore()

interface MenuItem {
  path: string
  title: string
  icon: string
  group: string
}

const menuItems = computed<MenuItem[]>(() => {
  const items: MenuItem[] = []
  for (const record of appRoutes) {
    const meta = record.meta
    if (!meta?.title || meta.menu === false) continue
    if ((meta.adminOnly || meta.menuAdminOnly) && !auth.isAdmin) continue
    items.push({
      path: record.path,
      title: meta.title,
      icon: meta.icon ?? 'Menu',
      group: meta.group ?? 'overview',
    })
  }
  return items
})

const menuGroups = computed(() =>
  MENU_GROUPS.map((group) => ({
    ...group,
    items: menuItems.value.filter((item) => item.group === group.key),
  })).filter((group) => group.items.length > 0),
)

/** 支持详情页通过 meta.activeMenu 指定高亮项；当前未定义时按当前 path 精确匹配 */
const activePath = computed(() => route.meta.activeMenu ?? route.path)

function resolveIcon(name: string) {
  return MENU_ICON_MAP[name] ?? MENU_ICON_MAP.Menu
}

function handleNavigate(): void {
  emit('navigate')
}
</script>

<template>
  <div class="app-sidebar">
    <router-link to="/dashboard" class="app-sidebar__brand" aria-label="栖居物业 · 返回数据看板" @click="handleNavigate">
      <BrandMark :size="40" />
      <span class="app-sidebar__brand-text">
        <strong>栖居物业</strong>
        <small>便民服务平台</small>
      </span>
    </router-link>

    <nav class="app-sidebar__nav" aria-label="主导航">
      <section v-for="group in menuGroups" :key="group.key" class="nav-group">
        <h2 class="nav-group__title">{{ group.label }}</h2>
        <ul class="nav-group__list">
          <li v-for="item in group.items" :key="item.path">
            <router-link
              :to="item.path"
              class="nav-item"
              :class="{ 'is-active': activePath === item.path }"
              :aria-current="activePath === item.path ? 'page' : undefined"
              @click="handleNavigate"
            >
              <el-icon class="nav-item__icon"><component :is="resolveIcon(item.icon)" /></el-icon>
              <span class="nav-item__title">{{ item.title }}</span>
              <span class="nav-item__dot" aria-hidden="true"></span>
            </router-link>
          </li>
        </ul>
      </section>
    </nav>

    <div class="app-sidebar__foot">
      <div class="sidebar-note">
        <span class="sidebar-note__icon"><el-icon><Sunny /></el-icon></span>
        <div class="sidebar-note__text">
          <strong>让服务有迹可循</strong>
          <p>报修 · 诉求 · 费用 · 公告</p>
        </div>
      </div>
      <p class="app-sidebar__version">管理端 v1.0 · 栖居物业</p>
    </div>
  </div>
</template>

<style scoped>
.app-sidebar {
  position: relative;
  display: flex;
  flex-direction: column;
  width: 100%;
  height: 100%;
  padding: 22px 16px 14px;
  overflow: hidden;
  color: #def4ea;
  background:
    radial-gradient(130% 54% at 8% 0%, rgba(54, 190, 143, 0.28), transparent 62%),
    linear-gradient(178deg, #0c3e32 0%, #0a372c 46%, #082e25 100%);
}

.app-sidebar::before {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(255, 255, 255, 0.032) 1px, transparent 1px),
    linear-gradient(90deg, rgba(255, 255, 255, 0.032) 1px, transparent 1px);
  background-size: 38px 38px;
  mask-image: linear-gradient(180deg, rgba(0, 0, 0, 0.7), transparent 56%);
  content: '';
  pointer-events: none;
}

.app-sidebar::after {
  position: absolute;
  right: -110px;
  bottom: -130px;
  width: 300px;
  height: 300px;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(57, 196, 149, 0.2), transparent 68%);
  content: '';
  pointer-events: none;
}

.app-sidebar__brand,
.app-sidebar__nav,
.app-sidebar__foot {
  position: relative;
  z-index: 1;
}

.app-sidebar__brand {
  display: flex;
  flex: none;
  align-items: center;
  gap: 11px;
  padding: 4px 8px 18px;
  border-radius: 14px;
}

.app-sidebar__brand-text {
  display: flex;
  flex-direction: column;
  line-height: 1.25;
}

.app-sidebar__brand-text strong {
  color: #ffffff;
  font-size: 18px;
  font-weight: 700;
  letter-spacing: 0.02em;
}

.app-sidebar__brand-text small {
  margin-top: 4px;
  color: rgba(205, 240, 228, 0.62);
  font-size: 10.5px;
  letter-spacing: 0.2em;
}

.app-sidebar__nav {
  flex: 1;
  min-height: 0;
  margin-right: -6px;
  padding-right: 6px;
  overflow-y: auto;
  overscroll-behavior: contain;
}

.app-sidebar__nav::-webkit-scrollbar {
  width: 5px;
}

.app-sidebar__nav::-webkit-scrollbar-thumb {
  border: 0;
  background: rgba(255, 255, 255, 0.16);
  background-clip: border-box;
}

.nav-group + .nav-group {
  margin-top: 18px;
}

.nav-group__title {
  margin: 0 0 8px;
  padding: 0 12px;
  color: rgba(203, 238, 226, 0.44);
  font-size: 10.5px;
  font-weight: 600;
  letter-spacing: 0.16em;
}

.nav-group__list {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.nav-item {
  position: relative;
  display: flex;
  align-items: center;
  gap: 11px;
  height: 42px;
  padding: 0 12px;
  border: 1px solid transparent;
  border-radius: 12px;
  color: rgba(224, 246, 238, 0.74);
  font-size: 13.5px;
  font-weight: 500;
  transition:
    color 0.18s ease,
    background 0.18s ease,
    border-color 0.18s ease;
}

.nav-item:hover {
  color: #ffffff;
  background: rgba(255, 255, 255, 0.055);
}

.nav-item:focus-visible {
  outline: 2px solid #9ff3ce;
  outline-offset: -2px;
}

.nav-item.is-active {
  color: #ffffff;
  font-weight: 600;
  border-color: rgba(151, 240, 206, 0.18);
  background: linear-gradient(90deg, rgba(88, 217, 168, 0.23), rgba(88, 217, 168, 0.075));
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.06);
}

.nav-item__icon {
  flex: none;
  font-size: 17px;
  color: rgba(203, 238, 226, 0.7);
  transition: color 0.18s ease;
}

.nav-item:hover .nav-item__icon,
.nav-item.is-active .nav-item__icon {
  color: #a9f4d2;
}

.nav-item__title {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.nav-item__dot {
  flex: none;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #9ff3ce;
  box-shadow: 0 0 0 4px rgba(159, 243, 206, 0.12);
  opacity: 0;
  transform: scale(0.5);
  transition:
    opacity 0.18s ease,
    transform 0.18s ease;
}

.nav-item.is-active .nav-item__dot {
  opacity: 1;
  transform: scale(1);
}

.app-sidebar__foot {
  flex: none;
  margin-top: 14px;
  padding-top: 12px;
}

.sidebar-note {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 11px 12px;
  border: 1px solid rgba(255, 255, 255, 0.08);
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.045);
}

.sidebar-note__icon {
  display: flex;
  flex: none;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: 10px;
  background: rgba(125, 234, 191, 0.15);
  color: #a9f4d2;
  font-size: 16px;
}

.sidebar-note__text strong {
  display: block;
  color: #e9fbf4;
  font-size: 12px;
  font-weight: 600;
}

.sidebar-note__text p {
  margin-top: 2px;
  color: rgba(205, 240, 228, 0.5);
  font-size: 10.5px;
  letter-spacing: 0.03em;
}

.app-sidebar__version {
  margin: 10px 0 0;
  color: rgba(190, 227, 214, 0.34);
  font-size: 10.5px;
  letter-spacing: 0.08em;
  text-align: center;
}
</style>
