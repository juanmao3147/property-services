# 管理端 Playwright 端到端验收（E2E）

> 真实后端 + 独立数据库 + `admin-web` production preview + 本机 Google Chrome。
> 覆盖登录/RBAC、数据看板、公告、基础信息、住户账号、报修闭环/退回重办/SLA、诉求督办、费用、大修基金、操作审计、权限只读与页面响应耗时。
> 画面截图归档于 [`docs/screenshots/`](../../docs/screenshots/)。

## 1. 环境与隔离

| 项 | 值 |
|---|---|
| 后端 | 独立 Spring Boot，`http://127.0.0.1:18084`（`APP_SCHEDULING_ENABLED=false`、`WECHAT_MOCK_ENABLED=true`） |
| 数据库 | 独立库 `property_services_ui` @ MySQL `127.0.0.1:3307`（podman 容器 `property-services-mysql`）；每次运行 DROP + CREATE，由 Flyway 建表 + 种子 |
| 管理端 | `admin-web` 生产构建 `vite preview`，`http://127.0.0.1:4184`，`/api` 代理 → `18084`（`VITE_API_PROXY_TARGET`） |
| 浏览器 | 本机 Google Chrome（`channel: 'chrome'`，无需 `playwright install`）；headless |
| 视口 | 1440×900（`locale=zh-CN`、`timezoneId=Asia/Shanghai`） |
| 隔离 | **不使用** 8080 演示后端 / `property_services` 演示库 / 5173 / 4173 / 5181 / 5182 端口；只写独立库与独立端口 |
| E2E 库重置守卫 | 脚本拒绝 `property_services`、`property_services_test*`、`property_services_perf` 等受保护库名 |

依赖：Node.js ≥ 20.19、npm、JDK 17、Maven、podman、`curl`/`lsof`、Google Chrome、`gh`（仅 PR 用）。

## 2. 一键运行

```bash
# 全量（推荐）：重置库 → 后端 18084 → preview 4184 → Playwright → 汇总 → trap 清理
bash tests/e2e/run-e2e.sh

# 只跑某个 spec（环境仍完整准备；有顺序依赖的 spec 建议全量跑）
bash tests/e2e/run-e2e.sh specs/01-login.spec.ts
```

常用环境变量：

| 变量 | 默认 | 说明 |
|---|---|---|
| `E2E_PORT` | `18084` | 独立后端端口（禁止 8080） |
| `E2E_UI_PORT` | `4184` | admin preview 端口（禁止 5173/4173/5181/5182） |
| `E2E_DB_NAME` | `property_services_ui` | 独立 UI 库 |
| `E2E_DB_PORT` / `E2E_DB_USER` / `E2E_DB_PASSWORD` | `3307` / `dbadmin` / `dbadmin` | MySQL 连接（`prop`/`proppass` 用于后端） |
| `E2E_BUILD` | `auto` | 后端 jar：`auto` 缺失或源码更新时 `mvn -B -ntp -DskipTests package`；`always` / `never` |
| `E2E_WEB_BUILD` | `auto` | admin-web：`auto` 缺失或源码更新时 `npm run build`（含 `vue-tsc`）；`always` / `never` |
| `E2E_RESET_DB` | `true` | 重置 schema + 种子（推荐；不重置时数据会累积） |
| `E2E_KEEP_RUNNING` | `0` | `1` = 结束保留后端/preview 便于人工查看（需自行清理） |
| `E2E_RUN_ID` | 自动生成 | 运行唯一后缀（用于公告/楼栋/房屋/用户/项目标题，避免重名冲突） |
| `E2E_BASE_URL` / `E2E_API_URL` | 由脚本注入 | 直接执行 `npx playwright test` 时可手动指定 |
| `E2E_SCREENSHOT_DIR` | `<repo>/docs/screenshots` | 截图输出目录 |

脚本行为：端口占用检查 → MySQL 容器检查/启动 → 重置 UI 库 → 按需构建后端 jar 与 admin-web → 启动后端（映射 18084）→ 启动 preview（代理到 18084，并验证 `/api/health`）→ `npx playwright test` → `summarize-run.mjs` 汇总 → `trap` 清理后端/preview。
日志写入 `tests/e2e/results/`（`backend-18084.log`、`admin-preview-4184.log`、`backend-build.log`、`admin-web-build.log`，均被忽略）。

直接运行（已有后端/preview 时）：

```bash
cd tests/e2e
npm ci                     # 仅首次；或 npm install
npx playwright test        # 需 E2E_BASE_URL / E2E_API_URL 指向你的环境
npx tsc --noEmit           # 测试源码类型检查
```

产物（`.gitignore` 已忽略 `node_modules/`、`test-results/`、`playwright-report/`、`.auth/`、日志；仅 `results/ui-timing.json`、`results/run-summary.json` 可提交）：

- `playwright-report/`（HTML，`npx playwright show-report` 查看）
- `test-results/`（失败 trace / 截图；`npx playwright show-trace <trace.zip>`）
- `results/playwright-report.json`、`results/run-summary.json`（通过/失败汇总）、`results/console-errors.json`、`results/ui-timing.json`；`.auth/seed.json` 不在提交内
- `.auth/sessions.json`（admin/staff1/owner1 的 token，由 global-setup 通过真实 `POST /api/auth/login` 获取）、`.auth/run.json`（runId/today/billingPeriod）

> 前端页面操作全部走真实 UI；仅「业务数据准备 / 业主侧动作」使用真实 API 辅助（见 §3）：`owner1` 创建报修/诉求、确认/评价、退回、督办、确认办结、校验业主消息；以及统计/审计的响应对照。**没有 mock 任何接口**。

## 3. 用例与断言清单（19 条，单 worker 串行）

> 顺序即文件名顺序；`workers: 1`、`fullyParallel: false`；用例有顺序依赖（共用同一 UI 库状态）。
> 所有用例自动收集 `console.error` / `pageerror`（`helpers/fixtures.ts`）：未预期错误直接让用例失败并写入 `results/console-errors.json`；本轮 **0 条**。

### `specs/01-login.spec.ts`（3 条）
- 未登录访问 `/` → `/login?redirect=/dashboard`；登录页用户名/密码/登录按钮/演示账号可读；无 token；截图 `admin-login.png`。
- `owner1 / Prop@123` → 提示「业主账号请使用微信小程序登录」，停留 `/login`，不进入管理端布局，`localStorage.property_admin_token` 为 null；截图 `admin-login-owner-blocked.png`。
- `admin / Prop@123` 登录 → `/dashboard`，KPI 可见；刷新经 `/api/auth/me` 恢复会话；用户菜单 → 退出登录 → `/login` 且 token 清除。

### `specs/02-dashboard.spec.ts`（2 条）
- 抓取页面真实 `/api/admin/dashboard` 响应，逐项核对 5 个 KPI 主数值（报修总数/诉求总数/实收/公告总数/基金余额）与卡片内次级指标（待处理/超时/未办结/应收/欠费/收缴率/累计缴存/支出/基础底数）、`12` 个图表面板全部渲染（`12` 个 ECharts canvas，`0` 空态）；截图 `admin-dashboard.png`（1440×900 视口）与 `admin-dashboard-full.png`（整页全高 1440×3047）。
- 小区筛选（阳光花园小区）→ 请求带 `communityId=1` 且 KPI 与响应一致（报修总数小于全量）；日期快捷「近 7 天」→ 请求 `startDate=今天−6,endDate=今天` 且 KPI 更新；「重置筛选」→ 回到默认（全部小区+近 30 天）。

### `specs/03-community.spec.ts`（4 条）
- 公告：UI 新建草稿（小区/分类/草稿/标题/正文）→ 关键字筛选出现「草稿」→ 服务端 `GET /api/announcements` 为 DRAFT、owner1 列表不可见 → 列表「发布」（确认「发布并通知」）→ 状态「已发布」→ owner1 列表可见且 `GET /api/notifications` 收到 `ANNOUNCEMENT` 消息 → 打开详情抽屉校验标题/正文/小区 → 清筛选截图 `admin-announcements.png` → 删除并验证服务端已不存在。
- 小区管理页可访问（2 个种子小区、ADMIN 有「新增小区」）；楼栋：小区筛选 3 栋 → UI 新增（服务端核对 code/name/floors/totalUnits）→ 截图 `admin-buildings.png` → 编辑名称/层数（服务端生效）→ 删除（服务端不再返回）。
- 房屋：小区筛选（无翠湖雅苑行）→ UI 新增（1号楼/房号/面积 88.5/空置，服务端核对）→ 截图 `admin-rooms.png` → 编辑面积 99.5 + 已入住（服务端生效）→ 删除。
- 住户：角色/关键字筛选 + 重置 → UI 新增用户（owner 角色、服务端核对 status=1/communityId=1）→ 截图 `admin-users.png` → 编辑姓名 + 角色 OWNER→STAFF → 重置密码（新密码 API 登录成功/旧密码 401）→ 停用（status=0，登录 403）。数据用 runId 唯一化，测后停用清理。

### `specs/04-repairs.spec.ts`（3 条）
- owner1 API 创建报修 → UI 搜索 → 详情抽屉 → 接单派工（填维修人「E2E维修员」）→ 开始维修（确认「确认开始维修」）→ 提交完工（填维修结果）→ 各步服务端状态 ASSIGNED/PROCESSING/PENDING_CONFIRM + 事件核对 → 截图 `admin-repair-detail.png`、`admin-repair-timeline.png` → owner1 API 确认 + 5 星评价 → UI 刷新出现「已评价」、评价内容、6 个时间线节点（提交报修/受理派工/开始维修/提交完工/确认完成/服务评价）→ 清筛选截图 `admin-repairs.png`。
- 退回重办：UI 接单/开始/完工 → owner1 API 退回（`REWORK`, `reworkCount=1`）→ UI 刷新「重新处理中」→ UI 再次开始/完工 → owner1 确认+4 星评价 → 详情显示退回原因与「退回重办」事件、`reworkReason` 一致。
- ADMIN「SLA 超时扫描」：确认框「开始扫描」→ 抓取真实响应 `{reminded, escalated, scannedAt}` → 弹窗与页面 `.sla-result` 文案一致 → 审计存在 `执行报修SLA超时扫描` → 立即再次扫描 `reminded=0, escalated=0`（幂等）。

### `specs/05-appeals.spec.ts`（1 条）
- owner1 API 提交诉求 → UI 搜索/详情 → UI 受理 → 开始处理 → ADMIN UI 督办（填原因）→ owner1 API 再督办（`superviseCount=2`）→ 关闭抽屉刷新，列表督办次数=2，详情「督办记录（2）」含两条原因 → UI 反馈处理结果 → 待确认办结 → owner1 API 确认办结 → UI 已办结 → 详情时间线（提交诉求/受理/开始处理/督办/反馈结果/办结）→ 截图 `admin-appeals.png` → 类型=便民诉求 + 状态=已办结 筛选后仍命中（筛选结果 1 条）。

### `specs/06-billing.spec.ts`（1 条）
- 4 个 tab 均打开且有真实数据：账单列表 / 缴费记录 / 收费标准（物业服务费、地下车位管理费）/ 停车位（B1-001）。
- UI「生成月度账单」：在月份面板选择**当前月−3**（动态，本次 `2026-09`）→ 真实 `/api/bills/generate` 返回 `created>0, skipped=0` → 页面提示 `created/skipped/totalAmount` 与响应一致 → 服务端该账期数量=created 且全 UNPAID → API 重复生成 `created=0, skipped=created`（幂等）→ 截图 `admin-billing-generate.png`。
- UI 对某张未缴账单「登记缴费」（微信支付+备注）→ 行变「已缴清」，`GET /api/bills/{id}` 为 PAID 且有 `paymentNo`，`GET /api/payments` 可查。
- UI「标记逾期」（确认「确认标记」）→ 抓取 `affected` → 提示条 `本次受影响（affected）N 张账单` 与服务端一致；该账期 `1 PAID + affected OVERDUE`；截图 `admin-billing.png`；缴费记录 tab 关键字搜索到新缴费（含微信支付/备注）。

### `specs/07-fund.spec.ts`（1 条）
- 总览 KPI 与 `GET /api/fund/public` 一致；`账实平衡` + 公式「缴存合计 − 支出合计 = 余额」；楼栋平衡表 5 行。
- UI 登记缴存（阳光花园 3号楼，1234.56）→ `depositTotal/balance/depositCount` 与 3 号楼余额 +1234.56，流水可查；UI 登记项目支出（阳光花园 1号楼，500）→ `expenditureTotal` +500、1 号楼余额 −500、总余额变化一致，公式平衡。
- UI「重新对账」→ 确认「开始对账」→ 弹窗「大修基金对账结果 / 对账通过 / 对账结果（balanced）/ 差额合计 ¥0.00」；抓取响应 `balanced=true, differenceTotal=0`；截图 `admin-fund-reconcile.png`、`admin-fund.png`；最终各楼栋均 `deposit − expenditure = balance`。

### `specs/08-audit.spec.ts`（1 条）
- `GET /api/admin/audit-logs?size=100` 断言本轮 28 类关键动作全部落审计（发布/删除公告、楼栋/房屋/用户增改删、重置密码、报修各步/退回/评价、SLA 扫描、诉求各步/督办、账单生成/缴费/逾期、基金缴存/支出/对账）。
- UI 首屏最新日志含 `校验大修基金账目`、`登记缴费`、`标记逾期账单`；截图 `admin-audit.png`。
- 动作=发布公告 → 列表全为发布公告、无用户登录 → 查看详情抽屉 → `pre.audit-json` 可 `JSON.parse`、含请求方法/路径。
- 结果=失败（登录失败审计）→ 本页全为失败；再切 成功 → 全为成功。
- 日期筛选：点击「今天」两次形成 `[今天, 今天]` → 两个输入框均为今天 → 列表条数 = `GET /api/admin/audit-logs?startDate=endDate=今天` 的 total、各行含今天日期 → 重置恢复。

### `specs/09-rbac.spec.ts`（2 条）
- `staff1` 登录：侧边栏无「操作日志」「小区管理」；直接 `/audit` → `/403`（截图 `admin-403.png`）；`/users` 只读（无新增/编辑/重置按钮、无行内按钮、有「只读」标记，截图 `admin-users-readonly.png`）；直接进 `/community/communities` 只读（无「新增小区」）。
- STAFF 可操作：API 建一条投诉 → UI 受理成功（服务端 `ACCEPTED`、handler=张敏）；可进入账单/基金页；`/repairs` 刷新（reload）经 `/auth/me` 恢复会话；退出登录清 token；退出后 `/repairs` → `/login?redirect=/repairs`。

### `specs/10-timing.spec.ts`（1 条）
- 登录后通过侧边栏依次点击 10 个核心页面（Dashboard/公告/楼栋/房屋/用户/报修/诉求/费用/基金/审计），**整轮重复 3 次（每轮访问 10 页）= 每页 3 个样本、共 30 个样本**；从 click 开始计时到目标路由 `h1` + 关键内容可见（KPI 数值/表格首行/楼栋平衡表）。
- 另测 3 次独立上下文的「登录 → Dashboard KPI 可见」。
- 产出 `results/ui-timing.json`（含原始样本、分位数、分轮次、方法学、环境与阈值），断言 overall `p97.5 ≤ 2000ms`、`max ≤ 5000ms`、≥97.5% 样本 ≤2000ms。

## 4. 实测结果（最终一轮，main `a1c1946`）

- **19 passed / 0 failed / 0 skipped**（单 worker，81.7s；含全套真实数据操作）。
- 运行：`runId=e2emy1wmttu`（以最新一次 `results/run-summary.json` 为准）；`today=2026-12-25`，历史账期 `2026-09`。
- 控制台错误：**0 条**（`console.error`/`pageerror` 均无；无 mock）。
- 截图：**19 张**（14 张标准 + 5 张可选，见 §5）。
- 通过数、失败用例、逐文件统计、控制台错误明细、耗时摘要见 `results/run-summary.json`；逐次明细见 `results/playwright-report.json`（HTML：`playwright-report/`）。

### 4.1 页面跳转耗时（`results/ui-timing.json`）

条件：production preview（**无 Vite dev 编译/热更新**），本机后端 18084 + podman MySQL；1440×900；Chrome headless；单 worker；样本含路由懒加载 chunk、页面接口请求与渲染。

| 页面 | 样本 | p50 (ms) | p95 (ms) | p97.5 (ms) | max (ms) |
|---|---:|---:|---:|---:|---:|
| 数据看板 | 3 | 334.7 | 359.3 | 360.6 | 362.0 |
| 公告通知 | 3 | 291.8 | 333.3 | 335.6 | 337.9 |
| 楼栋管理 | 3 | 299.9 | 312.0 | 312.7 | 313.4 |
| 房屋管理 | 3 | 290.8 | 303.2 | 303.9 | 304.6 |
| 住户与账号 | 3 | 291.9 | 312.4 | 313.6 | 314.7 |
| 报修工单 | 3 | 294.7 | 316.3 | 317.5 | 318.7 |
| 诉求投诉 | 3 | 295.8 | 313.4 | 314.4 | 315.4 |
| 费用管理 | 3 | 301.4 | 323.2 | 324.4 | 325.6 |
| 大修基金 | 3 | 310.3 | 327.0 | 327.9 | 328.8 |
| 操作日志 | 3 | 302.1 | 315.0 | 315.7 | 316.4 |
| **整体（30 样本）** | **30** | **301.0** | **336.5** | **344.5** | **362.0** |

- 满足：**97.5% 的情况下 ≤ 2000ms**（整体 30 个样本 100% ≤2000ms，p97.5 = 344.5ms，最大 362ms）；峰值亦远低于 5000ms。
- 样本口径：**整轮重复 3 次**（非每页 5 次）——每轮依次访问 10 页，因此每页 3 个样本、整体 30 个样本（`rounds=3`、`overall.count=30`、`byRound[].count=10`）；单页仅 3 个样本时 p97.5 近似该页最大值，达标判定以 overall 30 样本为准。
- 分轮次：round1（含首次懒加载 chunk）p97.5=335.9ms / max=337.9ms；round2 p97.5=328.4ms / max=334.7ms；round3 p97.5=350.4ms / max=362.0ms → **无显著冷启动/编译影响**（production preview，无 dev 编译）。
- 登录 → Dashboard 首次可交互（新上下文、无 token）：`389.2ms / 390.2ms / 398.9ms`（3 次，p50=390.2ms，max 398.9ms）。
- 说明：单机本地环境、无并发负载；500 并发容量与高峰延迟见 `tests/performance/` 与 `docs/TEST_REPORT.md`。E2E 的耗时目标只覆盖「基础页面响应与跳转」。

### 4.2 控制台错误

`results/console-errors.json`：本轮 `entries: []`（0 条 `console.error` / `pageerror`，无「预期错误」豁免）。未使用 favicon 忽略列表（`DEFAULT_ALLOWED` 仅防御性保留 `favicon.ico`，未实际触发）。若未来出现可解释错误，需在测试内 `allowConsoleError('...')` 显式标注并在本节说明原因。

## 5. 截图清单（`docs/screenshots/`，1440×900，真实页面）

标准（任务要求的 12 张 + lead 补充的 dashboard 全高 + 403）：

| 文件 | 页面/状态 |
|---|---|
| `admin-login.png` | 登录页（未登录访问 `/` 重定向后） |
| `admin-dashboard.png` | 数据看板（全部小区 + 近 30 天，KPI + 图表） |
| `admin-dashboard-full.png` | 数据看板整页全高（1440×3047，含 12 个图表） |
| `admin-announcements.png` | 公告通知列表（含本轮新建并发布的公告） |
| `admin-buildings.png` | 楼栋管理（阳光花园小区筛选 + 新增的楼栋） |
| `admin-rooms.png` | 房屋管理（关键字命中本轮新增房屋） |
| `admin-users.png` | 住户与账号（关键字命中本轮新增用户） |
| `admin-repairs.png` | 报修工单列表（新闭环工单在首位） |
| `admin-repair-detail.png` | 报修详情抽屉（待业主确认 + 时间线） |
| `admin-appeals.png` | 诉求投诉列表（督办 2 次/已办结） |
| `admin-billing.png` | 费用管理 · 账单列表（新生成历史账期、逾期/已缴清状态） |
| `admin-fund.png` | 大修基金（总览 KPI + 楼栋平衡 + 流水） |
| `admin-audit.png` | 操作日志（ADMIN，最新操作列表） |
| `admin-403.png` | STAFF 直接访问 `/audit` → 403 页面 |

可选补充：

| 文件 | 页面/状态 |
|---|---|
| `admin-login-owner-blocked.png` | OWNER 登录被拒 + “业主账号请使用微信小程序登录” |
| `admin-repair-timeline.png` | 报修详情时间线滚动视图 |
| `admin-billing-generate.png` | 生成历史账期后的 created/skipped/totalAmount 提示条 |
| `admin-fund-reconcile.png` | 重新对账弹窗（对账通过 / balanced / 差额 ¥0.00） |
| `admin-users-readonly.png` | STAFF 只读的住户与账号页 |

截图通过 `page.screenshot({ animations: 'disabled' })` 生成；视口 1440×900，无浏览器开发者工具；`admin-dashboard-full.png` 为 `fullPage: true`。文件大小约 195–690 KB/张，尺寸已用 `sips` 核对（视口图 1440×900）。

## 6. 数据策略与可重复性

- 每次 `run-e2e.sh` 重置 `property_services_ui`（Flyway V1/V2 种子），runId 保证每次标题/用户名/凭证号唯一。
- 临时数据：公告/楼栋/房屋 **删除**；测试用户 **停用**（无删除 API）；新建报修/诉求/账单/基金流水/审计保留（作为验收证据，重跑会重置）。
- 测试不会触碰 `property_services` 演示库；`E2E_RESET_DB=true` 时仅 DROP `property_services_ui`。
- 顺序依赖：`workers=1`、文件/用例串行。`08-audit` 依赖前序业务用例产生的 28 类审计动作；`10-timing` 依赖前面已产生的数据。**请全量运行**；只跑单个 spec 时（如 `05`）通常可独立通过，但不要以单 spec 结果代替全量。
- 首次运行（`npm ci` + 构建 backend/admin-web）较慢；后续 `auto` 会复用产物。

## 7. 已知限制 / 未覆盖项

- 仅在 **1440×900** 做严格验收与截图；1280×800 及更窄视口未纳入本套自动断言（admin-core 自测已覆盖 1280/1024/768/390；admin-community 提示 1280 下公告/用户表格容器内可横向滚动，1440 完整展示）。**1280×800 / 移动端响应式未自动化复验**。
- ECharts 仅断言 12 个 canvas 存在、尺寸非零、KPI 与接口一致；**未做图表 tooltip hover 或逐点数据比对**。
- 公告：`编辑`、置顶切换、撤回草稿未在 UI 覆盖（新建草稿→发布→查看→删除已覆盖）；图片字段/上传不涉及（种子为空）。
- 小区管理：列表与 ADMIN 写按钮存在性验证；**未在 UI 做小区 CRUD**（由 API 验收覆盖）。
- 收费标准/停车位：仅 tab、列表断言；**未在 UI 做新增/编辑/删除**（API 验收覆盖）。停车费账单生成随月度生成一起覆盖。
- 报修 `升级督办` 按钮未在 UI 点击（SLA 扫描与退回重办已覆盖）；`workerName` 自定义已覆盖。
- 诉求：`办结` 由 owner1 API 确认（按任务允许的混合方式）；ADMIN 督办、反馈、受理、开始处理走 UI。
- 账单/逾期：未测「账单生成未来月份被拒」「重复缴费 409」等负向 UI 提示（API 验收覆盖）。
- 大修基金：超额支出 409、篡改台账后对账不平未在 UI 覆盖（API 验收覆盖）；本次只验证正常登记与 balanced 对账。
- 审计：仅覆盖动作/结果/日期筛选与详情 JSON；资源类型/关键字筛选未逐一验证；未做失败业务写操作审计断言（API 验收覆盖）。
- 空态/错误态/500 重试、移动端侧栏抽屉等非主链路状态未纳入本套 E2E（admin-core 自测、组件与 API 测试覆盖）。
- 耗时为本机单用户无并发、production preview 条件下测得；不含 500 并发压测（见 `tests/performance/`）。
- 测试依赖本机 Google Chrome（`channel: 'chrome'`）；无 Chrome 的 CI 环境需改用 `npx playwright install chromium` 并调整 `playwright.config.ts` 的 `channel`。
- Playwright 报告/轨迹/日志不入库（见 `.gitignore`）；仅 `results/ui-timing.json`、`results/run-summary.json` 及 `docs/screenshots/*.png` 提交。

## 8. 本轮发现与说明

- **未发现阻断管理端验收的 UI/业务缺陷**；19 条用例全绿，控制台 0 error。
- 测试适配（非产品缺陷，已在 helpers 处理）：
  - Element Plus 非 `filterable` 的 `el-select` 将 `id` 放在只读 `input` 上，placeholder `<span>` 会拦截直接点击 → `chooseSelectOption` 改点 `.el-select__wrapper`；
  - 审计日期范围选择器同理（内部 input 被占位符覆盖）→ 点击 `.audit-field--date .el-date-editor` 根节点，再点日期面板 `td.today` 两次；
  - 基金对账弹窗实际文案为「对账结果（balanced）」「平衡差额合计（differenceTotal）」，非「账实平衡」→ 断言按真实页面文案调整（对账通过/balanced/差额 ¥0.00）。
- 观察（可接受，未当缺陷）：`/audit` 被 STAFF 访问会跳 `/403`（符合契约）；公告详情读取会令 `viewCount +1`；`/community/communities` 对 STAFF 菜单不可见但直达只读可进入（与 admin-core 设计一致）。
