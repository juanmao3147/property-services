# 栖居物业 · 便民服务平台（管理端 Web）

小区物业便民服务系统管理端：Vue 3 + TypeScript + Vite + Element Plus + Vue Router 4 + Pinia + Axios + ECharts 5。
本目录由 `admin-core` 交付，包含工程脚手架、登录与角色鉴权、后台布局、完整路由、共享组件/映射与数据看板；
业务页面为**占位页**，由后续 `admin-community` / `admin-ops` 页面代理直接替换对应 view 文件。

> 接口契约以 [`../docs/API.md`](../docs/API.md) 为准，开发约定见 [`../docs/DEVELOPMENT.md`](../docs/DEVELOPMENT.md) 第 4 节。

## 快速开始

环境：Node.js ≥ 20.19（CI 使用 Node 22）、npm。

```bash
cd admin-web
npm ci
npm run dev -- --port 5173
# 打开 http://127.0.0.1:5173 （开发自测请用 5180 等空闲端口，勿占用 5173 / 4173）
```

- 后端默认运行在 `http://127.0.0.1:8080`，Vite 的 **dev / preview** 都把 `/api` 代理到该地址。
- 需要修改代理目标时，新建 `.env.local`（已忽略）并参考 `.env.example`：

```bash
VITE_API_PROXY_TARGET=http://127.0.0.1:8080
```

- 生产构建后使用 history 路由，部署时需把未知路径回退到 `index.html`（Vite preview 已内置回退；nginx 示例：`try_files $uri $uri/ /index.html;`，并把 `/api` 反代到后端）。

### npm scripts

| 命令 | 说明 |
|---|---|
| `npm run dev` | Vite 开发服务器（默认 5173，HMR） |
| `npm run type-check` | `vue-tsc --noEmit` + `tsc --noEmit -p tsconfig.node.json` |
| `npm run build` | 先 type-check，再 `vite build` 输出 `dist/` |
| `npm run preview` | 预览 `dist/`（默认 4173，同样代理 `/api`） |

### 演示账号（密码统一 `Prop@123`）

| 账号 | 角色 | 管理端行为 |
|---|---|---|
| `admin` | ADMIN + STAFF | 全部页面 + 操作日志 + 小区管理入口 |
| `staff1` | STAFF | 不含「操作日志」「小区管理」菜单；直接访问 `/audit` → `/403` |
| `owner1` | OWNER | **登录被拒**：提示“业主账号请使用微信小程序登录”，不写入持久化 token |

登录页提供 `admin` / `staff1` 演示账号一键填充。

## 目录结构

```
admin-web/
├── index.html                    # 标题、favicon、首屏 loading 占位
├── vite.config.ts                # @ alias；server.proxy / preview.proxy → 8080
├── tsconfig.json                 # 应用代码（strict + noUnused*）
├── tsconfig.node.json            # vite.config.ts 类型检查
├── .env.example
├── public/favicon.svg
└── src/
    ├── main.ts / App.vue
    ├── api/
    │   ├── http.ts               # Axios 实例 + 拦截器 + 类型化 http 客户端 + ApiError
    │   ├── auth.ts               # 登录 / me / logout
    │   ├── dashboard.ts          # GET /api/admin/dashboard
    │   ├── community.ts          # 当前仅 listCommunities（看板筛选用，后续可扩展）
    │   └── notifications.ts      # 未读数（顶栏角标）
    ├── components/
    │   ├── BrandMark.vue         # 品牌 logo 标
    │   ├── EChart.vue            # ECharts 封装（resize / dispose / option 更新 / 空态）
    │   ├── StatusTag.vue         # 统一状态标签（type + value → 中文 el-tag）
    │   ├── PageHeader.vue        # 统一页面标题区（eyebrow / title / description / actions 插槽）
    │   ├── PageEmpty.vue         # 空态封装（el-empty）
    │   ├── PagePlaceholder.vue   # 占位页统一骨架（供后续替换前使用）
    │   └── ErrorPage.vue         # 403 / 404 全屏错误页
    ├── layouts/
    │   ├── AdminLayout.vue       # 侧栏 + 顶栏（面包屑/未读角标/用户菜单）+ 内容 + 移动抽屉
    │   └── AppSidebar.vue        # 品牌 + 分组菜单（按 meta 与角色生成）
    ├── router/
    │   ├── routes.ts             # 路由表 + 菜单分组 + 图标映射（权限 meta 见文件注释）
    │   └── index.ts              # createWebHistory + 全局守卫 + 文档标题
    ├── stores/auth.ts            # token 持久化、user、roles、login/logout/fetchMe/initialize
    ├── styles/
    │   ├── tokens.css            # 设计变量（品牌绿、语义色、圆角、阴影、字体）
    │   ├── base.css              # reset / 滚动条 / chart tooltip 全局类
    │   ├── element.css           # Element Plus 主题变量覆盖 + 组件细节
    │   └── index.css             # 汇总入口
    ├── types/                    # api / user / community / notification / dashboard / router 声明
    ├── utils/
    │   ├── labels.ts             # 全部枚举中文映射、Tag 语义色、图表色与 *_OPTIONS
    │   ├── format.ts             # 金额 / 百分比 / 日期时间 / 账期 / 手机号 / 日期区间
    │   └── storage.ts            # token 持久化（property_admin_token）与 JSON 存储
    └── views/
        ├── login/LoginView.vue
        ├── dashboard/
        │   ├── DashboardView.vue
        │   ├── chartOptions.ts   # 12 个 ECharts option 构造器（纯函数）
        │   └── components/ChartPanel.vue
        ├── error/{ForbiddenView,NotFoundView}.vue
        ├── announcements/AnnouncementList.vue   ← 占位（admin-community 替换）
        ├── community/{CommunityList,BuildingList,RoomList}.vue  ← 占位
        ├── users/UserList.vue                    ← 占位
        ├── repairs/RepairList.vue                ← 占位（admin-ops 替换）
        ├── appeals/AppealList.vue                ← 占位
        ├── billing/BillingView.vue               ← 占位
        ├── fund/FundView.vue                     ← 占位
        └── audit/AuditLogList.vue                ← 占位
```

## 路由与权限

| 路由 | 名称 | 菜单 | 访问规则 | 当前实现 |
|---|---|---|---|---|
| `/login` | login | — | 公开；已登录（STAFF/ADMIN）访问会回 `/dashboard` | 登录页 |
| `/dashboard` | dashboard | 工作台 | STAFF / ADMIN | 数据看板（真实接口） |
| `/announcements` | announcements | 社区资讯 | STAFF / ADMIN | 占位 |
| `/community/communities` | communities | 基础信息（**仅 ADMIN 菜单可见**） | STAFF 可直接访问只读；写操作仅 ADMIN（页面判断） | 占位 |
| `/community/buildings` | buildings | 基础信息 | STAFF / ADMIN | 占位 |
| `/community/rooms` | rooms | 基础信息 | STAFF / ADMIN | 占位 |
| `/users` | users | 基础信息 | STAFF 只读 / ADMIN 全量 | 占位 |
| `/repairs` | repairs | 物业业务 | STAFF / ADMIN | 占位 |
| `/appeals` | appeals | 物业业务 | STAFF / ADMIN | 占位 |
| `/billing` | billing | 物业业务 | STAFF / ADMIN | 占位 |
| `/fund` | fund | 物业业务 | STAFF / ADMIN | 占位 |
| `/audit` | audit | 系统管理 | **仅 ADMIN**；STAFF 访问被守卫重定向 `/403` | 占位 |
| `/403` | forbidden | — | 公开（权限不足提示） | 403 页 |
| `/:pathMatch(.*)*` | not-found | — | 公开 | 404 页 |

- 路由守卫（`src/router/index.ts`）：
  1. 首次导航 `await auth.initialize()`：有 token 时调用 `GET /api/auth/me` 恢复用户，避免刷新闪烁；
  2. 未登录访问受保护路由 → `/login?redirect=<fullPath>`；
  3. 已登录访问 `/login` → `/dashboard`（仅 OWNER 的残留会话会被清理并提示）；
  4. 仅 OWNER → 清会话 + `/login?reason=owner`，登录页展示“业主账号请使用微信小程序登录”；
  5. `meta.adminOnly`（`/audit`）且非 ADMIN → `/403`。
- **菜单显隐由 meta 驱动**：`meta.menu !== false`、`meta.adminOnly`、`meta.menuAdminOnly` 仅 ADMIN；`/community/communities` 使用 `menuAdminOnly: true`（STAFF 路由可达但菜单不展示，页面需按 `auth.isAdmin` 只读渲染）；`/audit` 使用 `adminOnly: true`（守卫拦截）。
- 子页面（当前未预置）：若确需新增子路由，请先与 Lead 协调，在 `appRoutes` 中追加 `meta: { menu: false, activeMenu: '/repairs' }` 的记录，侧边栏会自动高亮 `activeMenu`。**常规详情优先用抽屉 / 对话框实现**，避免改动路由结构。

## 认证与 API 约定（后续页面请直接复用）

### `src/api/http.ts`

- `baseURL = '/api'`，超时 20s；请求拦截器从 `localStorage['property_admin_token']` 注入 `Authorization: Bearer <token>`。
- 响应拦截器已**解包 `ApiResponse.data`**：调用方的 `await` 结果就是业务数据，不是 AxiosResponse。
- 失败统一抛出 `ApiError`（`message` 为中文提示，`code`/`status`）；默认用 `ElMessage.error(后端 message)` 提示；`401` 清 token 并由 `main.ts` 注入的处理器跳转 `/login`（保留 redirect）。
- 通过 `RequestConfig` 可关闭默认行为：
  - `silent: true` — 不弹全局错误消息（调用方自行展示，如登录表单 / 看板错误态）；
  - `skipAuthRedirect: true` — 401 时不清会话、不跳转（登录 / 初始化 `/auth/me` / 后台静默请求）。
- 导出：`http`（类型化客户端）、`axiosInstance`（原始 Axios 实例，特殊场景用）、`ApiError`、`isApiError`、`setUnauthorizedHandler`、`API_BASE_URL`，并 re-export `ApiResponse`、`PageResult`。

```ts
import { http, isApiError } from '@/api/http'
import type { PageResult } from '@/api/http'

interface RepairVO { id: number; status: string /* …以 docs/API.md §6 为准 */ }

// GET：URL 不带 /api 前缀（baseURL 已处理），返回解包后的 data
const page = await http.get<PageResult<RepairVO>>('/repairs', {
  params: { page: 1, size: 10, status: 'PENDING' },
})

// POST / PUT / PATCH / DELETE
const row = await http.post<RepairVO>(`/repairs/${id}/accept`, { workerName: '张敏' })
await http.delete<null>(`/announcements/${id}`)

// 自行处理错误（不弹全局 toast）
try {
  await http.post('/appeals/1/accept', undefined, { silent: true })
} catch (error) {
  if (isApiError(error)) ElMessage.error(error.message)
}
```

- 每个业务域建议新增 `src/api/<module>.ts` 并导出 `xxxApi` 对象（参考 `auth.ts` / `dashboard.ts`）；`api/community.ts` 目前只有 `listCommunities`，可继续扩展小区/楼栋/房屋接口。
- 类型：`src/types/` 已有 `ApiResponse`、`PageResult`、`PageQuery`、`UserVO`、`AuthResponse`、`CommunityVO`、`DashboardVO`；请为新模块增加 `src/types/<module>.ts`（字段严格照 `docs/API.md`，例如 `RepairVO`/`AppealVO`/`BillVO`/`FundPublicVO`/`AuditLogVO`）。

### Auth Store（`src/stores/auth.ts`）

```ts
const auth = useAuthStore()
auth.user            // UserVO | null
auth.roles           // string[]
auth.isAdmin         // 是否含 ADMIN
auth.isStaff         // 是否含 STAFF
auth.canAccessAdmin  // STAFF 或 ADMIN
auth.isLoggedIn
auth.displayName     // realName → nickname → username
auth.primaryRole     // 'ADMIN' | 'STAFF' | 'OWNER' | null
auth.login({ username, password })
auth.logout()
auth.initialize()    // 守卫内已 await；页面一般无需手动调用
```

- Token 持久化 key：`property_admin_token`（`src/utils/storage.ts`）。不要另起 key。
- 页面写操作请以 `auth.isAdmin` 判断（API 仍会做最终鉴权，前端仅做展示控制）。

## 共享映射：`src/utils/labels.ts`

**界面上的中文状态、类型、缴费方式、公告分类等请勿硬编码**，统一从这里取：

- `*_META`：`{ label, type, color }` — `type` 为 el-tag 语义色（`primary/success/info/warning/danger`），`color` 为图表色。
- `*_LABELS`：`value → 中文`。
- `*_OPTIONS`：`{ label, value }[]`，直接绑 `el-select` / `el-radio-group`。

已覆盖（均可直接用于页面筛选与 `StatusTag`）：

| 域 | META / LABELS | OPTIONS | 说明 |
|---|---|---|---|
| 报修状态 | `REPAIR_STATUS_META/LABELS` | `REPAIR_STATUS_OPTIONS` | PENDING / ASSIGNED / PROCESSING / PENDING_CONFIRM / REWORK / CONFIRMED / EVALUATED |
| 报修紧急度 | `REPAIR_URGENCY_META/LABELS` | `REPAIR_URGENCY_OPTIONS` | NORMAL / URGENT |
| 报修分类 | — | `REPAIR_CATEGORY_OPTIONS` | 文本枚举（种子常见值） |
| 报修事件 | `REPAIR_EVENT_META/LABELS` | — | 时间线用 |
| 诉求状态 | `APPEAL_STATUS_META/LABELS` | `APPEAL_STATUS_OPTIONS` | PENDING / ACCEPTED / PROCESSING / REPLIED / COMPLETED |
| 诉求类型 | `APPEAL_TYPE_META/LABELS` | `APPEAL_TYPE_OPTIONS` | APPEAL / COMPLAINT |
| 诉求分类 | `APPEAL_CATEGORY_META/LABELS` | `APPEAL_CATEGORY_OPTIONS` | 文本枚举 |
| 诉求事件 | `APPEAL_EVENT_META/LABELS` | — | 时间线用 |
| 账单状态 | `BILL_STATUS_META/LABELS` | `BILL_STATUS_OPTIONS` | UNPAID / PAID / OVERDUE |
| 费用类型 | `FEE_TYPE_META/LABELS` | `FEE_TYPE_OPTIONS` | PROPERTY / PARKING |
| 支付方式 | `PAY_METHOD_META/LABELS` | `PAY_METHOD_OPTIONS` | WECHAT / ALIPAY / BANK |
| 收费标准状态 | `FEE_STANDARD_STATUS_META/LABELS` | `FEE_STANDARD_STATUS_OPTIONS` | ACTIVE / INACTIVE |
| 停车位状态 | `PARKING_STATUS_META/LABELS` | `PARKING_STATUS_OPTIONS` | ACTIVE / INACTIVE |
| 公告分类/状态 | `ANNOUNCEMENT_CATEGORY_META/LABELS`、`ANNOUNCEMENT_STATUS_META/LABELS` | 对应 `*_OPTIONS` | NOTICE / RENOVATION；DRAFT / PUBLISHED |
| 入住状态 | `OCCUPANCY_STATUS_META/LABELS` | `OCCUPANCY_STATUS_OPTIONS` | OCCUPIED / VACANT / RENOVATING |
| 角色 | `ROLE_META/LABELS` | `ROLE_OPTIONS` | ADMIN / STAFF / OWNER |
| 用户状态 | `USER_STATUS_META/LABELS` | `USER_STATUS_OPTIONS`（value 为 number 1/0） | 启用 / 停用 |
| 审计结果 | `AUDIT_RESULT_META/LABELS` | `AUDIT_RESULT_OPTIONS` | SUCCESS / FAILURE |
| 通知类型/推送状态 | `NOTIFICATION_TYPE_META/LABELS`、`PUSH_STATUS_META/LABELS` | 对应 `*_OPTIONS` | 消息中心用 |

辅助函数：`getStatusMeta(type, value)`、`getStatusLabel(type, value)`、`getStatusColor(type, value)`、`getOptionLabel(options, value)`、`getRoleNames(roles, roleNames)`。
`STATUS_META_REGISTRY` 的 key 即 `<StatusTag type="..." />` 的合法取值：`repairStatus`、`repairUrgency`、`repairEvent`、`appealStatus`、`appealType`、`appealCategory`、`appealEvent`、`billStatus`、`feeType`、`payMethod`、`feeStandardStatus`、`parkingStatus`、`announcementCategory`、`announcementStatus`、`occupancyStatus`、`role`、`userStatus`、`auditResult`、`notificationType`、`pushStatus`。

```vue
<StatusTag type="repairStatus" :value="row.status" />
<StatusTag type="repairUrgency" :value="row.urgency" />
<StatusTag type="billStatus" :value="row.status" :fallback="row.statusLabel" />
```

`src/utils/format.ts`：`formatMoney`（`¥1,234.50`）、`formatNumber`、`formatPercent`、`formatCompactNumber`、`formatMoneyCompact`、`formatDate`、`formatDateTime`、`formatShortDateTime`、`formatPeriod`（`2026-12` → `2026年12月`）、`maskPhone`、`initialsOf`、`formatChineseDate`、`formatClock`、`toDateString`、`parseDate`、`addDays`、`getDateRange(days)`、`countDaysInclusive`、`sumBy`。
金额/比率展示优先在这些函数基础上做，不要各自 `toFixed` 拼接。

## 共享组件

| 组件 | 用法 / 说明 |
|---|---|
| `PageHeader` | 统一页面标题：`<PageHeader eyebrow="基础信息" title="楼栋管理" description="…">`，`#actions` 插槽放右侧按钮。占位页已示范。 |
| `PagePlaceholder` | 仅占位页使用；替换 view 时整文件替换即可。固定文案「功能页面由后续 PR 交付」在此组件内。 |
| `StatusTag` | `<StatusTag type="repairStatus" :value="row.status" size="small" />`；未知值显示 `fallback` 或原值，不会报错。 |
| `EChart` | `<EChart :option="option" :empty="!hasData" empty-text="暂无数据" :height="300" aria-label="…" />`；自动 `init` / `ResizeObserver` / `window.resize` / `dispose`，`option` 深度变化 `setOption(notMerge: true)`；`empty=true` 显示 `el-empty`（`src/components/PageEmpty.vue`）。**必须给容器一个有高度的父级**（组件自身按 `height` 设置高度；支持数字或 `"300"`/`"300px"`）。 |
| `PageEmpty` | `<PageEmpty description="暂无数据" hint="…" />`，可放默认插槽操作按钮。 |
| `BrandMark` | 仅登录页 / 侧栏 / 错误页使用，一般无需改动。 |
| `ErrorPage` | 403/404 共用；子路由无需使用。 |

> 后续页面若需要图表，可直接复用 `EChart`，并参考 `src/views/dashboard/chartOptions.ts` 的配色/坐标轴/tooltip 写法。
> 表格 / 筛选区 / 分页 / 抽屉等业务布局尚无统一封装，请保持与看板、占位页一致的卡片风格（圆角 `--radius-lg`、白底、`--shadow-card`、绿色主色、留白 16–24px）。

### 全局样式

- 设计变量在 `src/styles/tokens.css`：`--c-brand-*`、`--c-surface`、`--c-border`、`--c-text*`、`--radius-*`、`--shadow-card`、`--font-sans`、`--sidebar-width` 等；页面 scoped 样式直接用 `var(--c-*)`。
- Element Plus 已全局改为绿色主题（`--el-color-primary: #0f9167` 等，见 `src/styles/element.css`；`el-table` / `el-pagination` / `el-dialog` / `el-message` 也做了统一外观）。**无需**再单独引入 Element CSS。
- 图标：按需 `import { Tools } from '@element-plus/icons-vue'`（已安装；未做全局注册）。侧栏图标在 `src/router/routes.ts` 的 `MENU_ICON_MAP` 中登记。
- 全局类：`.tabular-nums`、`.sr-only`、`.chart-tip*`（ECharts 自定义 tooltip HTML 的全局样式，见 `chartOptions.ts`）。

## 数据看板（`src/views/dashboard/`）

- 数据源：`GET /api/admin/dashboard?communityId&startDate&endDate` → `DashboardVO`（类型见 `src/types/dashboard.ts`，与 `docs/API.md` §10 完全对应）。
- 默认筛选：最近 30 天（含今天）；小区默认全部；日期上限 366 天（超出自动截断并提示）；未来日期不可选。日期快捷项：近 7 / 30 / 90 天、本月、上月。
- 小区选项：`GET /api/communities`；失败时静默降级，用 dashboard 响应里的 `*ByCommunity` 数组推导选项（`deriveCommunityOptions`）。
- 加载态：首次加载显示骨架屏；刷新时保留旧数据并显示轻量遮罩；错误态（首屏）带后端 message + 重试按钮；刷新失败显示顶部提示条 + 重试。
- 空态：每个图表按业务量判定（如报修趋势 `created/completed` 全为 0）显示 `el-empty`，不会用全 0 数据画假图；全范围无业务数据时额外显示提示条。
- 12 个图表（`chartOptions.ts`，均为纯函数，返回 `EChartsOption`）：报修趋势、报修状态环形、报修分类横向柱、诉求类型环形、诉求状态横向柱、诉求趋势、费用类型环形、费用状态环形、费用账期柱+折线、按小区报修堆叠柱、按小区公告发布/浏览、按小区费用实收/欠费+收缴率。
- 图例 / tooltip 全中文；配色统一绿 / 青 / 橙 / 红 / 灰；tooltip 自定义 HTML 样式在 `src/styles/base.css` 的 `.chart-tip*`。
- 金额为元；比率按接口保留两位；`avgEvaluationScore` 在无评价时显示 `—`；`fundBalanced=false` 时基金卡显示「账实不平」并提示核对账目。
- 顶栏未读消息角标调用 `GET /api/notifications/unread-count`（静默失败，不影响页面）；点击提示前往微信小程序消息中心。**不包含**站内消息页面（不在本任务范围）。

## 给后续页面代理（admin-community / admin-ops）的接续清单

### 直接替换这些文件（整文件替换，保留路由即可）

| 归属 | 占位文件 | 页面 | 可参考的 API（docs/API.md） |
|---|---|---|---|
| admin-community | `src/views/announcements/AnnouncementList.vue` | 公告通知 | §5 `/api/announcements*` |
| admin-community | `src/views/community/CommunityList.vue` | 小区管理（ADMIN 写 / STAFF 只读） | §4.1 `/api/communities*` |
| admin-community | `src/views/community/BuildingList.vue` | 楼栋管理 | §4.2 `/api/buildings*` |
| admin-community | `src/views/community/RoomList.vue` | 房屋管理 | §4.3 `/api/rooms*` |
| admin-community | `src/views/users/UserList.vue` | 住户与账号（STAFF 只读） | §3 `/api/users*`、`/api/roles` |
| admin-ops | `src/views/repairs/RepairList.vue` | 报修工单 | §6 `/api/repairs*`、`/api/admin/repairs/*` |
| admin-ops | `src/views/appeals/AppealList.vue` | 诉求投诉 | §7 `/api/appeals*` |
| admin-ops | `src/views/billing/BillingView.vue` | 费用管理 | §8 `/api/bills*`、`/api/payments`、`/api/fee-standards*`、`/api/parking-spaces*` |
| admin-ops | `src/views/fund/FundView.vue` | 大修基金 | §9 `/api/fund/*` |
| admin-ops | `src/views/audit/AuditLogList.vue` | 操作日志（仅 ADMIN） | §12 `/api/admin/audit-logs*` |

### 约定与边界

1. **不要改路由结构 / 菜单分组 / 守卫**（`src/router/routes.ts`、`src/router/index.ts`、`src/layouts/*`）；如需详情子路由，先与 Lead 协调（建议用抽屉 / 对话框）。
2. **不要改共享基础文件**：`src/api/http.ts`、`src/stores/auth.ts`、`src/utils/format.ts`、`src/components/{EChart,StatusTag,PageHeader,PageEmpty,PagePlaceholder}.vue`、`src/styles/*`。如确需增强（比如新增 labels 域），请只做向后兼容的追加并在 PR 中说明。`src/api/community.ts` 目前只有 `listCommunities`，`admin-community` 可直接在其基础上扩展。
3. 新增 API 模块 / 类型请放到你负责的 `src/api/<module>.ts`、`src/types/<module>.ts`，不要都塞进已有文件；不要修改 `src/views/dashboard/*` 与 `src/api/dashboard.ts`。
4. **权限**：`auth.isAdmin` 控制 ADMIN 专属写操作（小区维护、用户增改/重置密码）；`/users` 对 STAFF 只读；`/community/communities` 对 STAFF 只读（菜单仅 ADMIN 显示，但 STAFF 直接访问仍可进入，页面必须判 `isAdmin` 隐藏写按钮并把表单/删除操作挡住）；`/audit` 已由守卫限制 ADMIN。
5. **错误/加载/空态**：沿用「静默 API + 页面内提示」或默认全局 `ElMessage`（`http` 默认会弹）；列表要有 loading、空态、分页；写操作成功后 `ElMessage.success` 并刷新列表；删除/状态流转用 `ElMessageBox.confirm`。
6. **状态与映射**：优先 `<StatusTag type="..." :value="..." />` + `*_OPTIONS` + `getStatusLabel/getStatusColor`，不要在前端另写一套中文 label（详见上表）。后端 VO 的 `xxxLabel` 字段可作 fallback。
7. **日期/金额**：`formatDateTime`（后端返回 `yyyy-MM-dd HH:mm:ss` 字符串）、`formatMoney`、`formatPercent`、`formatPeriod`；筛选传 `yyyy-MM-dd` / `yyyy-MM`。
8. 金额、权限、状态机以 `docs/API.md` 为准；写操作记录审计由后端 `@Audit` 自动完成，前端不需要额外上报。
9. 提交前跑：`npm run type-check`、`npm run build`；保持 `npm ci` 可复现（如新增依赖请更新 `package-lock.json`，但本任务不需要新增依赖）。

### 常用片段

```vue
<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import StatusTag from '@/components/StatusTag.vue'
import PageEmpty from '@/components/PageEmpty.vue'
import { http } from '@/api/http'
import type { PageResult } from '@/api/http'
import { BILL_STATUS_OPTIONS } from '@/utils/labels'
import { formatMoney, formatDateTime } from '@/utils/format'
</script>

<template>
  <div class="page">
    <PageHeader eyebrow="基础信息" title="楼栋管理" description="…" />
    <!-- 筛选卡片 → el-table → el-pagination；空态用 PageEmpty；状态列用 StatusTag -->
  </div>
</template>
```

- 表格与分页可直接使用 Element Plus（全局已安装、主题已覆盖）；建议 `el-table` 外包裹白色圆角卡片（`border: 1px solid var(--c-border); border-radius: var(--radius-lg); background: var(--c-surface); box-shadow: var(--shadow-card); padding: …`），表头/分页样式已在 `element.css` 统一。

## 已验证（admin-core 自测记录）

- `npm ci`（lockfile 可复现）、`npm run type-check`、`npm run build` 均通过（构建无类型/打包错误）。
- Playwright（Chrome headless，1440×900 / 1280×800 / 1024×768 / 768×900 / 390×844）验证：
  - 未登录访问 `/dashboard` → `/login?redirect=/dashboard`；登录后回跳；
  - `admin` / `staff1` 一键填充 + 登录、token 持久化、刷新后 `fetchMe` 恢复；
  - STAFF 菜单不含「操作日志」「小区管理」，直接访问 `/audit` → `/403`；ADMIN 可访问全部占位页；
  - OWNER 登录被拒（提示“业主账号请使用微信小程序登录”，不残留 token）；OWNER 残留 token 访问受保护路由 → 清会话 + `/login?reason=owner` + 提示；
  - 退出登录（确认弹窗）→ `/login` 且 token 清除；用户下拉展示姓名/角色/小区；
  - 全部 10 个占位页、403、404、移动端侧栏抽屉、移动端无横向溢出、矮屏登录页；
  - 看板：真实接口加载 / 12 图表渲染 / 小区筛选 / 日期快捷（近 7 天）/ 重置 / 刷新遮罩 / 空数据（12 个 el-empty）/ 500 错误态 + 重试 / `/api/communities` 失败 fallback / 筛选请求参数；
- **真实后端端到端回归**（主后端合入全部模块并恢复 8080 后，使用真实账号与真实 `DashboardVO`）：
  - `staff1` / `admin` 真实登录 → 真实 Dashboard：KPI 数值与 `GET /api/admin/dashboard` 响应逐项核对（验证时点：报修 9、实收 ¥2,344.40、基金余额 ¥552,000.00、平均满意度 4.50 等；演示库数据会随操作动态变化，以页面与 API 实时一致为准），12 个图表正常渲染；
  - 真实小区筛选（阳光花园小区 → 报修总数 6）、真实日期快捷（近 7 天）、重置筛选；
  - 真实 `staff1` → `/audit` → `/403`；`admin` → `/audit` 占位页；`owner1` 真实登录被拒、残留 OWNER token 清理；真实退出登录（`/api/auth/logout`）；刷新后 `/auth/me` 恢复会话；
  - 全程浏览器 console 无 error / warning。
- 边界态使用与 `docs/API.md` §10 同构的临时 Playwright 路由 fixture 验证（仅存在于本机 `/tmp`，**未进入仓库与产品代码**）：空数据（12 个 `el-empty`）、500 错误态 + 重试恢复、`/api/communities` 失败 fallback、366 天限制等真实数据不易触发的场景。
- 截图证据（未提交仓库，临时目录）：`/tmp/admin-core-e2e/shots/`（`real-dashboard-*` 真实数据、`login-*`、`login-owner-blocked`、`dashboard-mock-empty`、`dashboard-mock-error`、`403`、`404`、占位页、移动端等）。
- 已知说明：
  - ECharts 采用全量引入以降低按需注册的维护成本：看板 chunk 约 1.08 MB（gzip ≈ 354 KB），主包（Element Plus 全量）约 1.14 MB（gzip ≈ 378 KB）；后台管理系统可接受，如需优化可后续改为按需引入。
  - 看板依赖 `GET /api/admin/dashboard`（backend-stats）与 `GET /api/communities`（backend-community）。两者未就绪时分别呈现错误态（带重试）与安静 fallback，不影响构建与其他页面。
  - 站内消息页面 / 个人资料页不在 `admin-core` 范围；顶栏消息按钮仅展示未读数并提示前往小程序查看。
