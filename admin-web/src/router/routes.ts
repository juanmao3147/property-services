import type { Component } from 'vue'
import type { RouteRecordRaw } from 'vue-router'
import {
  Bell,
  ChatDotRound,
  Coin,
  DataAnalysis,
  Document,
  HomeFilled,
  House,
  Menu as MenuIcon,
  OfficeBuilding,
  Tools,
  User,
  Wallet,
} from '@element-plus/icons-vue'

/** 侧边栏分组（顺序即展示顺序；新增菜单只需在 appRoutes 中指定 group） */
export interface MenuGroup {
  key: string
  label: string
}

export const MENU_GROUPS: MenuGroup[] = [
  { key: 'overview', label: '工作台' },
  { key: 'content', label: '社区资讯' },
  { key: 'community', label: '基础信息' },
  { key: 'operations', label: '物业业务' },
  { key: 'system', label: '系统管理' },
]

export function getMenuGroupLabel(key: string | undefined): string {
  return MENU_GROUPS.find((group) => group.key === key)?.label ?? ''
}

/**
 * 菜单图标名 → Element Plus 图标组件。
 * 路由 meta.icon 存字符串（可序列化），侧边栏在此映射；未登记的图标回退 Menu。
 */
export const MENU_ICON_MAP: Record<string, Component> = {
  DataAnalysis,
  Bell,
  OfficeBuilding,
  House,
  HomeFilled,
  User,
  Tools,
  ChatDotRound,
  Wallet,
  Coin,
  Document,
  Menu: MenuIcon,
}

/**
 * 管理端布局内的业务路由（全部预置，页面代理只需替换对应的 view 文件，不要改路由结构）。
 *
 * 权限说明（与 docs/API.md §1.2 一致）：
 * - 所有菜单 STAFF 与 ADMIN 可见；
 * - `/audit`：`adminOnly: true` → 菜单仅 ADMIN 可见，路由守卫对 STAFF 重定向 `/403`；
 * - `/community/communities`：写权限仅 ADMIN（STAFF 可只读），因此设置 `menuAdminOnly: true`：
 *   菜单仅向 ADMIN 展示“小区管理”入口；STAFF 直接访问该路由仍可进入只读页面（由页面按 isAdmin 控制写操作）。
 * - `/users`：STAFF 可查看列表 / 选项（写操作仅 ADMIN），菜单对 STAFF 保留。
 */
export const appRoutes: RouteRecordRaw[] = [
  {
    path: '/dashboard',
    name: 'dashboard',
    component: () => import('@/views/dashboard/DashboardView.vue'),
    meta: { title: '数据看板', icon: 'DataAnalysis', group: 'overview' },
  },
  {
    path: '/announcements',
    name: 'announcements',
    component: () => import('@/views/announcements/AnnouncementList.vue'),
    meta: { title: '公告通知', icon: 'Bell', group: 'content' },
  },
  {
    path: '/community/communities',
    name: 'communities',
    component: () => import('@/views/community/CommunityList.vue'),
    meta: { title: '小区管理', icon: 'OfficeBuilding', group: 'community', menuAdminOnly: true },
  },
  {
    path: '/community/buildings',
    name: 'buildings',
    component: () => import('@/views/community/BuildingList.vue'),
    meta: { title: '楼栋管理', icon: 'House', group: 'community' },
  },
  {
    path: '/community/rooms',
    name: 'rooms',
    component: () => import('@/views/community/RoomList.vue'),
    meta: { title: '房屋管理', icon: 'HomeFilled', group: 'community' },
  },
  {
    path: '/users',
    name: 'users',
    component: () => import('@/views/users/UserList.vue'),
    meta: { title: '住户与账号', icon: 'User', group: 'community' },
  },
  {
    path: '/repairs',
    name: 'repairs',
    component: () => import('@/views/repairs/RepairList.vue'),
    meta: { title: '报修工单', icon: 'Tools', group: 'operations' },
  },
  {
    path: '/appeals',
    name: 'appeals',
    component: () => import('@/views/appeals/AppealList.vue'),
    meta: { title: '诉求投诉', icon: 'ChatDotRound', group: 'operations' },
  },
  {
    path: '/billing',
    name: 'billing',
    component: () => import('@/views/billing/BillingView.vue'),
    meta: { title: '费用管理', icon: 'Wallet', group: 'operations' },
  },
  {
    path: '/fund',
    name: 'fund',
    component: () => import('@/views/fund/FundView.vue'),
    meta: { title: '大修基金', icon: 'Coin', group: 'operations' },
  },
  {
    path: '/audit',
    name: 'audit',
    component: () => import('@/views/audit/AuditLogList.vue'),
    meta: { title: '操作日志', icon: 'Document', group: 'system', adminOnly: true },
  },
]

/** 顶层路由：登录 / 布局与业务 / 403 / 404（404 必须放最后） */
export const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/login/LoginView.vue'),
    meta: { title: '登录', public: true, menu: false },
  },
  {
    path: '/',
    component: () => import('@/layouts/AdminLayout.vue'),
    redirect: '/dashboard',
    children: appRoutes,
  },
  {
    path: '/403',
    name: 'forbidden',
    component: () => import('@/views/error/ForbiddenView.vue'),
    meta: { title: '无访问权限', public: true, menu: false },
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/views/error/NotFoundView.vue'),
    meta: { title: '页面不存在', public: true, menu: false },
  },
]
