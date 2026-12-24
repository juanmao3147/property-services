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
| 数据库 | MySQL 8.4，podman 容器（`property-services-mysql`，宿主机 3307 → 容器 3306） |
| 部署 | podman / Docker 镜像、Nginx、静态产物；GitHub Actions CI/CD |
| 测试 | JUnit 5 + MockMvc + MySQL 集成测试、Playwright E2E、500 并发压测脚本 |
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
├── deploy/                  podman 部署、MySQL 初始化、Nginx
├── scripts/                 数据库/启动/验收/压测辅助脚本
├── tests/                   Playwright E2E 与 500 并发性能测试
├── docs/                    需求、架构、API、测试、部署、验收与协作记录
└── .github/workflows/       CI / CD / PR 自动审批门禁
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

# 3) 启动管理端（另开终端）
cd admin-web
npm ci
npm run dev -- --port 5173
# 打开 http://127.0.0.1:5173 ，账号 admin / Prop@123

# 4) 微信小程序
# 用微信开发者工具导入 ./miniprogram，project.config.json 已设置 touristappid 与本地不校验域名
# 默认 mock 登录页可选择 业主 / 物业 / 管理员 演示身份
```

**演示账号**（全部密码 `Prop@123`）：

| 角色 | 账号 | 姓名 | 说明 |
|---|---|---|---|
| 系统管理员 | `admin` | 系统管理员 | 同时拥有 ADMIN + STAFF 多角色；可看审计、用户与全部业务 |
| 物业工作人员 | `staff1` / `staff2` | 张敏 / 李强 | 阳光花园 / 翠湖雅苑；公告、工单、诉求、费用、基金 |
| 业主 | `owner1` / `owner2` / `owner3` | 陈晨 / 林悦 / 周舟 | 阳光花园（owner1/2）、翠湖雅苑（owner3）；小程序 mock 身份 `demo-owner` 等 |

## 文档导航

- [需求与验收矩阵](docs/REQUIREMENTS.md)
- [系统架构与数据库设计](docs/ARCHITECTURE.md)
- [API 接口契约](docs/API.md)
- [开发协作指南](docs/DEVELOPMENT.md)
- [部署运维手册](docs/DEPLOYMENT.md)
- [微信小程序开发与调试指南](docs/MINIPROGRAM.md)
- [测试与性能报告](docs/TEST_REPORT.md)
- [Git 分支、Commit 与 PR 规范](docs/GIT_WORKFLOW.md)
- [多智能体协作记录](docs/COLLABORATION.md)
- [演示脚本与验收清单](docs/DEMO.md)

## 质量与工程化

- **CI**（`.github/workflows/ci.yml`）：后端 MySQL 集成测试 + 打包；管理端 type-check/build；小程序静态校验。
- **CD**（`.github/workflows/cd.yml`）：main 分支构建镜像并推送 GHCR，产出交付物；支持目标主机部署脚本。
- **PR 自动门禁**（`.github/workflows/pr-gate.yml`）：CI 全绿后由 `gh pr review --approve` 审批，并 `gh pr merge --squash` 自动合并。
- **分支规范**：`feat/*`、`fix/*`、`chore/*`、`docs/*`、`test/*`；Conventional Commits；小步 PR，可独立验收。
- **测试**：后端集成测试覆盖认证/RBAC/审计/消息及全部业务；Playwright E2E 覆盖核心闭环；500 并发压测报告见 `docs/TEST_REPORT.md`。
- **安全**：JWT + BCrypt；`@PreAuthorize` + 服务层归属校验；审计脱敏；密码/密钥环境变量注入；CORS 白名单；SQL 全部参数化（MyBatis `#{}`）。

## 许可

[MIT](LICENSE)
