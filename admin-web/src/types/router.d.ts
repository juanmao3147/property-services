import 'vue-router'

export {}

declare module 'vue-router' {
  interface RouteMeta {
    /** 浏览器标题与顶栏面包屑文案 */
    title?: string
    /** Element Plus 图标组件名（见 `src/router/routes.ts` 的 MENU_ICON_MAP） */
    icon?: string
    /** 侧边栏分组 key（见 MENU_GROUPS） */
    group?: string
    /** 是否出现在侧边栏菜单，默认 true（隐藏路由可显式设 false） */
    menu?: boolean
    /** 仅 ADMIN 可访问（路由守卫会重定向到 /403），同时仅 ADMIN 可见菜单 */
    adminOnly?: boolean
    /** 仅 ADMIN 在菜单中可见，但 STAFF 仍可只读访问（如小区管理：写权限仅 ADMIN） */
    menuAdminOnly?: boolean
    /** 公开路由（登录页、403、404），不要求登录 */
    public?: boolean
    /** 详情等子页面可指定高亮的菜单路径（如 `/repairs`） */
    activeMenu?: string
  }
}
