# 小区物业便民服务系统

[![CI](https://github.com/juanmao3147/property-services/actions/workflows/ci.yml/badge.svg)](https://github.com/juanmao3147/property-services/actions/workflows/ci.yml)
[![CD](https://github.com/juanmao3147/property-services/actions/workflows/cd.yml/badge.svg)](https://github.com/juanmao3147/property-services/actions/workflows/cd.yml)
[![License](https://img.shields.io/badge/license-MIT-green.svg)](LICENSE)

面向小区业主、物业工作人员与系统管理员的一体化物业便民服务系统：**原生微信小程序**（业主端 / 移动工作台）+ **Vue 3 + Element Plus 管理端** + **Spring Boot 3 + Spring MVC + MyBatis 后端** + **MySQL 8.4（podman 容器）**，采用 B/S 前后端分离架构。

系统以“报修闭环”和“费用/大修基金公示”为核心，覆盖微信授权与多角色权限、公告与装修通知、住户/楼栋基础信息、报修闭环与 SLA 升级、诉求投诉督办、月度账单与缴费、大修基金平衡校验、消息推送、可视化统计和操作审计。

## 功能总览

| # | 业务能力 | 实现要点 |
|---|---|---|
| 1 | 微信授权登录与多角色权限 | `jscode2session` 真实模式 + mock 演示模式；JWT 无状态登录；`users / roles / user_roles` 多对多角色；`@PreAuthorize` + 数据归属校验 |
| 2 | 公告、装修通知与基础信息 | 公告草稿/发布/置顶/浏览统计；小区、楼栋、房屋、住户/账号维护；发布触发业主消息 |
| 3 | 报修闭环 | `提交 → 接单派工 → 维修处理 → 业主确认 → 服务评价`，不认可可退回重办；实时时间线；超时自动提醒与升级 |
| 4 | 便民诉求与投诉 | 分类受理、处理反馈、办结确认；未办结可督办并通知物业；全流程轨迹 |
| 5 | 物业费/停车费账单 | 按月幂等生成、费用明细、缴费登记、缴费记录；欠费自动标记与提醒 |
| 6 | 大修基金 | 分楼栋缴存/支出登记、公共公示（免登录可查）、余额不足拦截、`缴存合计 − 支出合计 = 余额` 对账校验 |
| 7 | 小程序消息推送 | 站内消息中心 + 未读数；工单/通知/账单/公告/督办提醒；微信订阅消息适配器（mock / 真实接口） |
| 8 | 可视化统计面板 | 按小区、日期范围的报修/诉求/费用/公告统计；ECharts 图表与 KPI |
| 9 | 操作日志审计 | `@Audit` 切面自动记录操作者、IP、请求、脱敏参数、成功/失败；管理员分页筛选 |

### 核心流程

- **报修闭环**：`PENDING` → `ASSIGNED` → `PROCESSING` → `PENDING_CONFIRM` → `CONFIRMED` → `EVALUATED`；`PENDING_CONFIRM` 可 `reject` 进入 `REWORK`，返工完成后重新待确认。
- **超时升级**：接单 SLA 120 分钟、处理 SLA 720 分钟、超时 60 分钟升级；调度器每分钟扫描（幂等），写入提醒/升级事件、站内消息与订阅消息，管理员可手动扫描或升级督办。
- **费用公示平衡校验**：每笔大修基金流水在同一事务内更新楼栋台账；公共公示和 `/api/fund/reconcile` 均实时复核 `缴存合计 − 支出合计 = 余额`，不平衡时 `balanced=false` 并展示差额。
- **月度账单**：每月 1 日自动生成当月账单；应用启动幂等补齐；`source_key` 唯一键防重；到期未缴自动 `OVERDUE`。

## 技术栈

| 层 | 技术 |
|---|---|
| 微信小程序 | 微信原生框架（WXML / WXSS / JS / JSON），无第三方依赖 |
| 管理端 | Vue 3 + TypeScript + Vite + Element Plus + Vue Router + Pinia + Axios + ECharts |
| 后端 | Java 17、Spring Boot 3.3、Spring MVC、Spring Security、MyBatis 3、Flyway、JJWT、Bean Validation |
| 数据库 | MySQL 8.4，podman 容器（`property-services-mysql`，宿主机 3307 → 容器 3306）；Flyway V1 建 **21 张业务表** + V2 演示种子 |
| 部署 | podman / Docker 镜像、Nginx、静态产物；GitHub Actions CI/CD |
| 测试 | JUnit 5 + MockMvc + MySQL 集成测试（167 项）、跨模块 API 验收（Node，107 场景 / 2233 断言）、Playwright E2E（19 条）、500 并发压测（p97.5 812ms / 0 错误） |
| 工具 | 微信开发者工具、Maven 3.9、Node 22+、gh CLI、Git worktree |

## 系统架构

```mermaid
flowchart LR
    subgraph Client["客户端"]
        MP["微信小程序<br/>业主 / 物业移动工作台"]
        WEB["管理端 Web<br/>Vue3 + Element Plus"]
    end
    subgraph Server["应用服务（Spring Boot 3）"]
        SEC["Spring Security + JWT<br/>多角色 RBAC"]
        API["Spring MVC REST API"]
        BIZ["报修 / 诉求 / 账单 / 基金 / 公告 / 统计"]
        JOB["SLA 扫描 / 月度账单 / 逾期扫描"]
        AUDIT["@Audit 审计切面"]
        NOTIFY["NotificationService<br/>微信订阅消息适配器"]
    end
    DB[("MySQL 8.4<br/>podman 容器")]
    MP -->|HTTPS JSON| SEC --> API --> BIZ
    WEB -->|HTTPS JSON| SEC
    BIZ --> DB
    JOB --> DB
    BIZ --> AUDIT --> DB
    BIZ --> NOTIFY --> DB
    NOTIFY -.->|subscribe/send| WX["微信开放接口"]
    SEC -.->|jscode2session| WX
```

更多设计见 [系统架构与数据库设计](docs/ARCHITECTURE.md)、[API 契约](docs/API.md)、[开发协作指南](docs/DEVELOPMENT.md)。

数据库共 **21 张业务表**（`backend/src/main/resources/db/migration/V1__init_schema.sql`），`V2__seed_demo.sql` 提供按当前日期相对生成的演示种子（2 小区 / 5 楼栋 / 10 房屋 / 6 账号 / 9 报修 / 6 诉求 / 20 账单 / 7 公告 / 5 栋基金台账 / 12 消息）。重置与演示见 [DEMO.md](docs/DEMO.md)。

## 目录结构

```
property-services/
├── backend/                 Spring Boot + MyBatis 后端（Maven）
│   ├── src/main/java/com/community/property/
│   │   ├── common/ security/ system/ audit/ notification/
│   │   ├── community/ announcement/ repair/ appeal/
│   │   ├── billing/ fund/ dashboard/
│   │   └── ...
│   ├── src/main/resources/db/migration/   Flyway V1 表结构 + V2 演示种子
│   └── src/test/            JUnit 5 + MockMvc 集成测试
├── admin-web/               Vue 3 + Element Plus 管理端（Vite）
├── miniprogram/             微信原生小程序
├── deploy/                  podman 全栈部署（compose）、Dockerfile、MySQL 初始化、Nginx
├── scripts/                 start-db / acceptance-api / perf-test / deploy-podman 辅助脚本
├── tests/
│   ├── api/                 跨模块 API 验收（零依赖 Node；107 场景 / 2233 断言）
│   ├── e2e/                 管理端 Playwright E2E（19 条，独立 UI 库 + preview；真实截图）
│   └── performance/         500 并发压测脚本（load-test.mjs）与说明
├── docs/                    需求、架构、API、测试报告、演示脚本、小程序指南、部署与协作记录
│   ├── performance/         500 并发压测原始结果（baseline/cache-sync/final/peak）
│   ├── screenshots/         真实截图 39 张（19 管理端 admin-* + 20 小程序 miniprogram-*）
│   └── MINIPROGRAM_DEVTOOLS_VERIFICATION.md  DevTools 编译级验收记录（16 页/3 角色）
└── .github/workflows/       ci.yml / cd.yml / pr-gate.yml（CI、CD、PR 自动审批门禁）
```

## 快速开始

> 环境：macOS/Linux、JDK 17、Maven 3.9+、Node 22+、podman 5+、微信开发者工具；GitHub CLI（可选，用于 PR 流程）。
> 本地 podman MySQL 使用 **3307** 端口，避免与本机已有 3306 服务冲突；可通过 `MYSQL_PORT` 调整。

```bash
# 1) 启动 MySQL 容器（首次自动建库、创建演示账号）
bash scripts/start-db.sh

# 2) 启动后端（8080）
cd backend
mvn -B -DskipTests package
java -jar target/property-services-backend.jar
# 或：mvn spring-boot:run

# 3) 启动管理端（另开终端）——开发 5173 / 生产预览 4173
cd admin-web
npm ci
npm run dev -- --port 5173
# 打开 http://127.0.0.1:5173 ，账号 admin / Prop@123
# 生产构建预览（/api 代理到 8080）：npm run build && npm run preview -- --port 4173

# 4) 微信小程序（步骤见 docs/MINIPROGRAM.md 与 docs/MINIPROGRAM_DEVTOOLS_VERIFICATION.md）
# 微信开发者工具导入 ./miniprogram；导入页如提示游客 AppID 不可用，点「测试号」后创建
# project.config.json 已设 urlCheck:false；默认 mock 登录页可选 5 个演示身份（业主/物业/管理员）
node miniprogram/scripts/validate-miniprogram.mjs   # 静态校验（CI 同款）

# 5) podman 全栈 Compose（可选；独立数据卷与 8088/18080 端口，可与本地方式并存）
cp deploy/.env.example deploy/.env
bash scripts/deploy-podman.sh up
# 管理端 http://127.0.0.1:8088 ；后端调试 http://127.0.0.1:18080/api/health

# 6) 自动化验收（详见 docs/TEST_REPORT.md）
cd backend && DB_NAME=property_services_test_qa mvn -B -ntp test   # 后端 167 项
cd .. && bash scripts/acceptance-api.sh                           # 跨模块 API 107 场景/2233 断言（独立 18082 库）
bash tests/e2e/run-e2e.sh                                         # Playwright E2E 19 条 + 截图 + 页面耗时（独立 UI 库/4184）
bash scripts/perf-test.sh                                         # 500 并发压测（独立 18081 库）
```

**端口速查**：本地后端 **8080** · 管理端开发 **5173** · 管理端预览 **4173** · 全栈 Compose 管理端 **8088**（后端调试 18080）· MySQL **3307**。API 验收使用独立 **18082**（库 `property_services_e2e`）、性能压测使用独立 **18081**（库 `property_services_perf`），不占用演示端口。
**演示与重置**：演示脚本、演示账号、重置演示库与重置后 seed 快照（9 报修 / 6 诉求 / 20 账单 / 7 公告 / 5 栋基金 / 12 消息）见 [DEMO.md](docs/DEMO.md)。

**演示账号**（全部密码 `Prop@123`）：

| 角色 | 账号 | 姓名 | 说明 |
|---|---|---|---|
| 系统管理员 | `admin` | 系统管理员 | 同时拥有 ADMIN + STAFF 多角色；可看审计、用户与全部业务 |
| 物业工作人员 | `staff1` / `staff2` | 张敏 / 李强 | 阳光花园 / 翠湖雅苑；公告、工单、诉求、费用、基金 |
| 业主 | `owner1` / `owner2` / `owner3` | 陈晨 / 林悦 / 周舟 | 阳光花园（owner1/2）、翠湖雅苑（owner3）；小程序 mock 身份 `demo-owner` 等 |

> 小程序登录页提供 5 个演示身份：陈晨 `demo-owner`、林悦 `demo-owner2`、周舟 `demo-owner3`、张敏 `demo-staff`、系统管理员 `demo-admin`（后端另有 `demo-staff2` mock code，未在登录页卡片展示）；`owner1` 等纯业主账号登录管理端会被拦截并提示使用小程序。

## 界面截图

> 以下 19 张管理端截图由 QA UI 工作线通过 Playwright 在真实管理端页面抓取并归档到 `docs/screenshots/`（1440×900；14 张标准 + 5 张可选）。截图来自**独立 UI 验收库**（`property_services_ui`），含验收过程中新建的公告/报修/账单/基金流水等测试数据，因此部分数值与 seed 初始快照略有差异；业务操作后页面数值也会变化。完整清单与说明见 [tests/e2e/README.md](tests/e2e/README.md) §5 与 [TEST_REPORT.md](docs/TEST_REPORT.md) §6.4。另有 **20 张微信小程序 DevTools 验收截图**（`docs/screenshots/miniprogram-*.png`），见 [MINIPROGRAM_DEVTOOLS_VERIFICATION.md](docs/MINIPROGRAM_DEVTOOLS_VERIFICATION.md)。

![管理端数据看板（真实数据）](docs/screenshots/admin-dashboard.png)

| 页面 | 截图 | 页面 | 截图 |
|---|---|---|---|
| 登录 | [admin-login.png](docs/screenshots/admin-login.png) | 数据看板 | [admin-dashboard.png](docs/screenshots/admin-dashboard.png) · [admin-dashboard-full.png](docs/screenshots/admin-dashboard-full.png) |
| 公告通知 | [admin-announcements.png](docs/screenshots/admin-announcements.png) | 楼栋管理 | [admin-buildings.png](docs/screenshots/admin-buildings.png) |
| 房屋管理 | [admin-rooms.png](docs/screenshots/admin-rooms.png) | 住户与账号 | [admin-users.png](docs/screenshots/admin-users.png) |
| 报修工单 | [admin-repairs.png](docs/screenshots/admin-repairs.png) | 报修详情 | [admin-repair-detail.png](docs/screenshots/admin-repair-detail.png) |
| 诉求投诉 | [admin-appeals.png](docs/screenshots/admin-appeals.png) | 费用管理 | [admin-billing.png](docs/screenshots/admin-billing.png) |
| 大修基金 | [admin-fund.png](docs/screenshots/admin-fund.png) | 操作日志 | [admin-audit.png](docs/screenshots/admin-audit.png) |
| 无权限（403） | [admin-403.png](docs/screenshots/admin-403.png) | | |

### 微信小程序（DevTools 2.02.2612010 编译级验收）

![微信开发者工具编译后业主首页](docs/screenshots/miniprogram-home.png)

| 页面 | 截图 | 页面 | 截图 |
|---|---|---|---|
| 登录 | [miniprogram-login.png](docs/screenshots/miniprogram-login.png) | 业主首页 | [miniprogram-home.png](docs/screenshots/miniprogram-home.png) |
| 大修基金公示 | [miniprogram-fund.png](docs/screenshots/miniprogram-fund.png) | 报修详情 | [miniprogram-repair-detail.png](docs/screenshots/miniprogram-repair-detail.png) |
| 物业工作台 | [miniprogram-staff-home.png](docs/screenshots/miniprogram-staff-home.png) | 管理员首页 | [miniprogram-admin-home.png](docs/screenshots/miniprogram-admin-home.png) |
| DevTools 全窗口 | [miniprogram-devtools.png](docs/screenshots/miniprogram-devtools.png) | 全部 16 页 | [MINIPROGRAM_DEVTOOLS_VERIFICATION.md](docs/MINIPROGRAM_DEVTOOLS_VERIFICATION.md) |

## 文档导航

- [需求与验收矩阵](docs/REQUIREMENTS.md)
- [系统架构与数据库设计](docs/ARCHITECTURE.md)
- [API 接口契约](docs/API.md)
- [开发协作指南](docs/DEVELOPMENT.md)
- [部署运维手册](docs/DEPLOYMENT.md)
- [微信小程序开发与调试指南](docs/MINIPROGRAM.md)
- [微信开发者工具编译级验收记录](docs/MINIPROGRAM_DEVTOOLS_VERIFICATION.md)
- [测试与验收报告](docs/TEST_REPORT.md)
- [Git 分支、Commit 与 PR 规范](docs/GIT_WORKFLOW.md)
- [多智能体协作记录](docs/COLLABORATION.md)
- [演示脚本与验收清单](docs/DEMO.md)

工程子文档：[跨模块 API 验收说明](tests/api/README.md) · [500 并发压测说明](tests/performance/README.md) · [管理端 README](admin-web/README.md) · [小程序 README](miniprogram/README.md)

## 质量与工程化

- **CI**（`.github/workflows/ci.yml`）：后端 MySQL 集成测试 + 打包；管理端 type-check/build；小程序静态校验。所有已合并 PR 的启用 job 均 SUCCESS。
- **CD**（`.github/workflows/cd.yml`）：构建 release bundle（jar/dist/小程序源码/deploy/scripts）并推送后端/管理端镜像到 GHCR（`:latest`、`:main`、`:sha-<commit>`）；最终 `main a1c1946` 的 CD run `51644714107` 三个 job 全绿。
- **PR 自动门禁**（`.github/workflows/pr-gate.yml`）：CI 全绿后由 `gh pr review --approve` 审批，并 `gh pr merge --squash --delete-branch` 自动合并；#15 起合并后 `gh workflow run cd.yml` 显式触发 CD；#19 放行 `perf/*`、`ci/*` 分支。
- **分支规范**：`feat/*`、`fix/*`、`chore/*`、`docs/*`、`test/*`、`perf/*`、`ci/*`；Conventional Commits；小步 PR，可独立验收（PR #1–#22 及收尾文档 PR #23，见 [COLLABORATION.md](docs/COLLABORATION.md)）。
- **测试结果（2026-12-25；`main` @ `a1c1946`）**：
  - 后端集成测试 **167 / 167**（0 failures / 0 errors，BUILD SUCCESS）；
  - 跨模块 API 验收 **107 / 107 场景、2233 条断言**（独立 e2e 库 + 18082 端口）；
  - 管理端 19 条 Playwright E2E **19/19 通过**（0 console error，81.7s；独立 UI 库 + 4184 preview）；10 个核心页面 × 3 轮跳转 p50 301ms、**p97.5 344.5ms**、max 362ms；登录→看板 p50 390.2ms；
  - **500 并发压测通过**：87,724 请求 / 60s、吞吐 **1439.18 req/s**、p50 162.6ms、**p97.5 812.34ms**、p99 1062.29ms、**max 2575.48ms**、错误率 **0%**；高峰场景（思考 30ms）p97.5 854.38ms / max 2044.19ms / 0 错误；
  - 小程序静态校验：**16 页面 / 8 组件 / 27 JSON / 33 JS / 24 WXML / 25 WXSS / 10 tab 图标**；页面级真实后端 harness **110 项 + 14 项**通过；
  - 微信开发者工具 **2.02.2612010 编译级验收通过**：16/16 页面、owner1/staff1/admin 三角色、0 error/0 exception（2 类非阻塞 `status-tag` warning）；20 张 DevTools 截图；见 [MINIPROGRAM_DEVTOOLS_VERIFICATION.md](docs/MINIPROGRAM_DEVTOOLS_VERIFICATION.md)；
  - podman 全栈 Compose 实测通过（3 容器；管理端/登录/看板经 Nginx 均 200）；CD 交付物与 GHCR 镜像推送成功；
  - 原始数据：[docs/TEST_REPORT.md](docs/TEST_REPORT.md)（§2–§6）、[docs/performance/](docs/performance/)、[tests/e2e/README.md](tests/e2e/README.md)。
- **安全**：JWT + BCrypt；`@PreAuthorize` + 服务层归属校验；审计脱敏；密码/密钥环境变量注入；CORS 白名单；SQL 全部参数化（MyBatis `#{}`）。

## 验收状态与已知限制

- ✅ **已通过（本地验收环境）**：
  - 后端 167 项集成测试；跨模块 API 验收 107 场景 / 2233 断言；
  - 管理端全部页面构建 + 19 条 Playwright E2E（登录/RBAC、看板、公告/基础信息/用户、报修闭环/重办/SLA、诉求督办、账单生成/逾期/缴费、基金登记/对账、审计）+ 19 张真实截图；基础页面跳转 p97.5 344.5ms；
  - 500 并发压测：p97.5 812.34ms、max 2575.48ms、0 错误、1439.18 req/s；高峰场景同样通过；
  - 小程序静态校验 + 页面级真实后端 harness（110 + 14 项）+ **微信开发者工具 2.02.2612010 编译级验收**（16/16 页面、3 角色、0 error/0 exception，20 张截图）；
  - podman MySQL 容器、全栈 Compose、CD 交付物与 GHCR 镜像；PR #1–#22 均经 CI + `gh` 自动审批合并（#1 初始 PR 手动合并）；`BuildingRef` 冲突已修复并回归。
- ⏳ **未完成 / 上线前人工待办（不宣称通过）**：
  - 真实微信登录（`jscode2session`）与订阅消息需真实 AppID/Secret/模板，未真实联调（DevTools 验收为 mock 登录模式）；真机预览未做；
  - 报修图片上传未实现（图片字段仅展示）；缴费为模拟登记（不接真实支付）；生产主机 SSH 自动部署未配置（CD 已交付镜像/产物）；
  - DevTools 验收仍有 2 类非阻塞 `status-tag` null 属性 warning（页面渲染正常，建议后续用 `|| ''` 兜底）。
- ⚠️ 演示/验收数据：API/性能/E2E 各用独立库，不触碰演示库；演示库会被联调写入，演示前按 [DEMO.md](docs/DEMO.md) §1.2 重置（seed 快照见 §1.3）。`docs/screenshots/` 为独立 UI 验收库真实快照（含验收新增数据），数值与 seed 略有差异属正常。

## 许可

[MIT](LICENSE)
