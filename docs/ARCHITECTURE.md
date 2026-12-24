# 系统架构与数据库设计

> 关联文档：[需求规格](REQUIREMENTS.md)、[API 契约](API.md)、[开发协作指南](DEVELOPMENT.md)、[部署运维手册](DEPLOYMENT.md)。

## 1. 总体架构

系统采用 B/S 前后端分离架构，三端解耦：

```mermaid
flowchart TB
    subgraph Clients["客户端层"]
        MP["微信小程序（原生）<br/>业主端 / 物业移动工作台"]
        WEB["管理端 Web<br/>Vue 3 + Element Plus + ECharts"]
    end

    subgraph Edge["接入层（可选生产 Nginx）"]
        NGINX["HTTPS / 静态资源 / 反向代理<br/>/api → backend:8080"]
    end

    subgraph App["应用层（Spring Boot 3.3 / Java 17）"]
        FILTER["JWT Filter → Spring Security<br/>RBAC / 数据归属校验"]
        CTRL["Spring MVC Controllers<br/>/api/**（统一 ApiResponse）"]
        SVC["业务 Service 层<br/>事务 / 状态机 / 幂等"]
        AOP["AuditAspect（@Audit）<br/>自动审计 + 脱敏"]
        JOB["Spring Scheduling<br/>SLA 扫描 / 月度账单 / 逾期扫描"]
        NOTI["NotificationService<br/>站内消息 + 微信订阅消息适配"]
        MAPPER["MyBatis Mappers + XML<br/>参数化 SQL"]
    end

    subgraph Data["数据层"]
        MYSQL[("MySQL 8.4 容器（podman）<br/>21 张业务表 + Flyway 历史")]
    end

    subgraph External["外部服务"]
        WX["微信开放接口<br/>jscode2session / subscribe/send / token"]
    end

    MP --> NGINX
    WEB --> NGINX
    NGINX --> FILTER --> CTRL --> SVC --> MAPPER --> MYSQL
    SVC -.-> AOP -.-> MYSQL
    JOB --> SVC
    SVC --> NOTI --> MYSQL
    NOTI -.-> WX
    FILTER -.-> WX
```

### 关键架构决策

| 决策 | 选择 | 理由 |
|---|---|---|
| 认证 | JWT（HS256）+ 每次请求从 DB 加载用户与角色 | 无状态、易横向扩展；角色变更/停用立即生效；不依赖 Session |
| 授权 | URL 认证 + 方法级 `@PreAuthorize` + Service 数据归属校验 | 粗粒度角色与细粒度资源归属分层；防止 IDOR |
| ORM | MyBatis + XML | 符合技术约束；复杂统计 SQL 可控、可优化；全部 `#{}` 参数化 |
| 数据库迁移 | Flyway（V1 表结构 + V2 演示种子，禁止改写已应用迁移） | 版本可追溯、CI 从空库验证；并行开发通过新增迁移避免冲突 |
| 审计 | AOP `@Audit` 注解 + 切面统一采集 | 业务代码无侵入；统一获取操作者/IP/参数/失败；自动脱敏 |
| 通知 | 站内消息表 + `WeChatPushService` 适配器 | 站内消息必达、可靠；外部微信推送失败不影响业务事务 |
| 定时任务 | Spring `@Scheduled` + 幂等条件更新 + `@ConditionalOnProperty` | 演示环境默认开启、测试 profile 关闭，测试可确定性调用 service |
| 大修基金 | 流水表 + 楼栋台账 `fund_accounts` + 对账校验 | 流水可追溯；台账支撑快速汇总；`缴存−支出=余额` 可独立复核并发现篡改 |
| 前端状态 | Pinia（管理端）+ 原生 storage（小程序） | 轻量、与 Vue 3 生态一致；不引入多余状态框架 |
| 图表 | ECharts 5 + 统一封装组件 | 满足多维度可视化；按需重绘与响应式 resize |

## 2. 工程结构

```
property-services/
├── backend/                          Spring Boot 3.3.5（Java 17 / Maven）
│   └── src/main/java/com/community/property/
│       ├── common/                   ApiResponse、PageResult、异常、Jackson、标签、健康检查
│       ├── security/                 JWT、SecurityConfig、AuthController/Service、WeChatAuthService
│       ├── system/                   用户/角色实体、UserMapper、用户与角色管理
│       ├── community/                小区/楼栋/房屋
│       ├── announcement/             公告与装修通知
│       ├── repair/                   报修工单、事件、SLA 调度
│       ├── appeal/                   便民诉求/投诉、事件、督办
│       ├── billing/                  收费标准、停车位、账单、缴费、逾期与账单调度
│       ├── fund/                     大修基金缴存/支出/台账/公示/对账
│       ├── dashboard/                统计看板聚合
│       ├── audit/                    @Audit 注解、切面、审计日志查询
│       └── notification/             站内消息、微信订阅消息推送
│   └── src/main/resources/
│       ├── application.yml           Spring/数据库/MyBatis/业务配置
│       ├── db/migration/             V1__init_schema.sql、V2__seed_demo.sql
│       └── mapper/<module>/*.xml     MyBatis XML
├── admin-web/                        Vue 3 + TS + Element Plus + Vite 管理端
├── miniprogram/                      微信原生小程序（业主端 + 物业移动工作台）
├── deploy/                           podman 部署清单、MySQL 初始化、Nginx、Dockerfile
├── scripts/                          数据库/启停/验收/压测脚本
├── tests/                            Playwright E2E、500 并发性能脚本
├── docs/                             需求/架构/API/部署/测试/演示/协作
└── .github/workflows/                CI / CD / PR 自动审批门禁
```

### 后端请求处理链

1. `JwtAuthenticationFilter` 解析 `Authorization: Bearer`，读取用户 + 角色（DB 实时），写入 `SecurityContext`；
2. Spring Security 对受保护资源做认证检查；`@PreAuthorize` 校验角色；
3. `AuditAspect` 在标注 `@Audit` 的 Controller 方法前后采集审计；异常时记 `FAILURE` 并原样抛出；
4. Controller 参数校验（Bean Validation）→ Service 业务校验/事务/状态机 → Mapper/XML 参数化 SQL；
5. Service 调用 `NotificationService` 写站内消息并尝试订阅消息推送（失败隔离）；
6. 返回 `ApiResponse<T>`；`GlobalExceptionHandler` 统一包装业务异常、参数错误、403/409/500；
7. 401/403 由 Security 的 `AuthenticationEntryPoint` / `AccessDeniedHandler` 或全局处理器输出统一 JSON。

## 3. 数据库设计

MySQL 8.4，库 `property_services`，InnoDB + `utf8mb4_unicode_ci`。共 **21 张业务表**（另加 Flyway `flyway_schema_history`），由 `V1__init_schema.sql` 创建，`V2__seed_demo.sql` 写入相对当前日期的演示数据。

### 3.1 领域分组

| 领域 | 表 | 说明 |
|---|---|---|
| 组织与权限 | `communities`, `users`, `roles`, `user_roles` | 小区；账号（含 openid、community_id、status）；角色；用户-角色多对多 |
| 基础信息 | `buildings`, `rooms` | 楼栋；房屋（面积、业主、入住状态；社区冗余便于统计/过滤） |
| 公告 | `announcements` | 小区公告/装修通知、草稿/发布、置顶、浏览量 |
| 报修 | `repair_orders`, `repair_events` | 工单（状态、派工、完工、确认、评价、退回、SLA 字段）；事件时间线 |
| 诉求 | `appeals`, `appeal_events`, `appeal_supervisions` | 诉求/投诉；事件；督办记录（次数冗余在 appeals） |
| 费用 | `fee_standards`, `parking_spaces`, `bills`, `payments` | 标准；车位；账单（`source_key` 幂等）；缴费记录（bill 唯一） |
| 大修基金 | `fund_deposits`, `fund_expenditures`, `fund_accounts` | 缴存流水；支出流水；楼栋台账（累计、余额） |
| 消息 | `notifications` | 站内消息 + `push_status` 推送状态 |
| 审计 | `audit_logs` | 操作者/动作/资源/请求参数/IP/结果；无业务删除接口 |

### 3.2 核心 ER 关系

```mermaid
erDiagram
    communities ||--o{ buildings : has
    communities ||--o{ users : contains
    communities ||--o{ announcements : publishes
    buildings ||--o{ rooms : has
    users ||--o{ rooms : owns
    users }o--o{ roles : user_roles
    rooms ||--o{ repair_orders : reports
    users ||--o{ repair_orders : submits
    repair_orders ||--o{ repair_events : timeline
    rooms ||--o{ appeals : reports
    users ||--o{ appeals : submits
    appeals ||--o{ appeal_events : timeline
    appeals ||--o{ appeal_supervisions : supervised
    communities ||--o{ fee_standards : prices
    communities ||--o{ parking_spaces : has
    rooms ||--o{ bills : property_bill
    parking_spaces ||--o{ bills : parking_bill
    users ||--o{ bills : owes
    bills ||--o| payments : paid_by
    buildings ||--o{ fund_deposits : receives
    buildings ||--o{ fund_expenditures : spends
    buildings ||--|| fund_accounts : ledger
    users ||--o{ notifications : receives
    users ||--o{ audit_logs : operates
```

说明：
- `repair_orders` 冗余 `community_id/building_id`，并记录 `owner_user_id`、受理人、维修人姓名；评论/结果/评价直接存于工单；事件表记录全时间线。
- `appeals` 采用同样结构；督办明细独立表，`supervise_count` 与 `last_supervised_at` 冗余加速列表。
- `bills.source_key` 唯一（`PROPERTY:{roomId}:{period}` / `PARKING:{spaceId}:{period}`）是月度生成幂等的关键；`payments.bill_id` 唯一保证一账一缴；`bills.bill_no` 唯一。
- `fund_accounts.building_id` 唯一；流水与台账在同一事务中保持一致。
- 所有外键使用 `RESTRICT / SET NULL / CASCADE` 明确策略；被引用基础数据不可随意删除（业务层同时给出 409 中文提示）。
- `users.username`、`users.openid`、`communities.code`、`roles.code` 唯一；`buildings (community_id, name/code)`、`rooms (building_id, room_no)`、`fee_standards (community_id, fee_type)`、`parking_spaces (community_id, space_no)` 唯一。

### 3.3 索引与查询设计

- 高频列表：`repair_orders(community_id,status)`、`owner_user_id`、`created_at`；`appeals(community_id,status)`、`owner_user_id`、`created_at`；`bills(owner_user_id,period)`、`(community_id,status)`、`period`、`due_date`；`notifications(user_id,is_read,created_at)`；`audit_logs(created_at)`、`(user_id)`、`(action)`、`(resource_type,resource_id)`。
- SLA 扫描使用 `accept_deadline`、`process_deadline` 索引；逾期扫描使用 `due_date` 索引。
- 列表查询在 SQL 中 `JOIN` 小区/楼栋/房屋/用户并分页，避免 N+1；Dashboard 通过分组聚合 SQL + 日期维度补零组装，不逐条查询。
- 所有金额字段为 `DECIMAL(12,2)` / 基金 `DECIMAL(14,2)`，避免浮点误差。
- 时间字段统一 `DATETIME`，服务器/应用/DB 时区 `Asia/Shanghai`；演示种子用 `CURDATE()/NOW()` 相对日期，跨月仍可演示。

### 3.4 演示种子

`V2__seed_demo.sql` 写入：
- 2 个小区（阳光花园小区、翠湖雅苑）；5 栋楼；10 套房屋（含空置/装修中、1 个业主多套房）；
- 6 个账号（admin、staff1、staff2、owner1、owner2、owner3）；密码统一 `Prop@123` 的 BCrypt；
- 7 条公告（6 发布 + 1 草稿，含公告/装修通知）；
- 9 张报修工单（覆盖 PENDING/ASSIGNED/PROCESSING/PENDING_CONFIRM/REWORK/CONFIRMED/EVALUATED，其中 1 张已超时待受理，用于 SLA 演示）；
- 6 条诉求/投诉（覆盖所有状态、2 条督办）；
- 每栋楼缴存/支出流水与平衡台账（合计 755000 / 203000 / 552000）；
- 当前月 + 上月共 20 张账单（已缴、待缴、逾期）、9 条缴费记录、3 个停车位；
- 站内消息 12 条（多种类型、未读/已读、推送状态 MOCK）与 4 条审计示例。

> 演示密码为公开演示用途；生产部署必须修改。种子日期相对执行日生成，测试通过 Flyway clean+migrate 获得一致数据。

## 4. 核心业务设计

### 4.1 报修闭环与 SLA

```
PENDING ──accept──▶ ASSIGNED ──start──▶ PROCESSING ──complete──▶ PENDING_CONFIRM
                                                              │ confirm              │ reject
                                                              ▼                      ▼
                                                          CONFIRMED ──evaluate──▶ EVALUATED
                                                                                  REWORK ──start──▶ PROCESSING
```

- 状态迁移通过 Service 中 `expectStatus`/条件 `UPDATE ... WHERE id=? AND status=?` 实现；不匹配抛 409。
- 提交设置 `accept_deadline = now + acceptSlaMinutes`；接单设置 `process_deadline = now + handleSlaMinutes`；退回/返工开始重置处理时限。
- SLA 扫描器（每分钟）查询活跃且超时工单：
  - 首次超时：原子 `UPDATE ... SET reminder_count=reminder_count+1 WHERE id=? AND reminder_count=0` 成功 → 写 `REMINDER` 事件 + 通知物业/管理员；
  - 超期 ≥ `escalateAfterMinutes`：原子 `UPDATE ... SET escalated=1, escalation_level=1, escalated_at=? WHERE id=? AND escalation_level=0` 成功 → 写 `ESCALATED` 事件 + 通知管理员/物业/业主；
  - 幂等：重复扫描不会重复提醒/升级；通知失败不影响状态；调度成功有变化时写系统审计。
- 业主确认后进入 `CONFIRMED`，评价后 `EVALUATED` 闭环结束；退回重办保留次数、原因、上轮结果与完整事件。
- 实时可见：详情/列表返回当前状态 + `overdue` 计算值 + 时间线；小程序 `onShow`/下拉刷新/操作后刷新。

### 4.2 诉求/投诉与督办

- 状态 `PENDING → ACCEPTED → PROCESSING → REPLIED → COMPLETED`；每一步写入 `appeal_events`，非法迁移 409。
- 督办：非 COMPLETED 可被业主本人或 ADMIN 督办；事务内写 `appeal_supervisions`、`supervise_count+1`、`last_supervised_at`、`SUPERVISED` 事件，并通知 STAFF+ADMIN。
- 办结：`REPLIED` 后业主可确认办结，或物业直接办结；写 `completed_at` 与 `COMPLETED` 事件。
- 列表/详情返回 `typeLabel/statusLabel`、事件与督办记录；OWNER 仅本人。

### 4.3 月度账单、缴费与逾期

- `POST /api/bills/generate`：校验账期（≤ 当前月）；遍历活跃收费标准与房源/车位生成：
  - 物业费 `amount = ROUND(area × unitPrice, 2)`；
  - 停车费 `amount = unitPrice`；
  - `due_date = LAST_DAY(period)`；`source_key` 唯一 → `INSERT`（重复键跳过）实现幂等；
  - 生成后对有新账单的业主聚合发送账单通知；返回 created/skipped/totalAmount。
- 逾期扫描：`UPDATE bills SET status='OVERDUE' WHERE status='UNPAID' AND due_date < CURDATE()`；对受影响账单发送提醒；重复执行 affected=0。
- 缴费：事务内条件更新 `UPDATE bills SET status='PAID', paid_at=NOW() WHERE id=? AND status IN ('UNPAID','OVERDUE')`，受影响行数=1 才写 `payments`（`bill_id` 唯一兜底）；受影响 0 → 409；OWNER 归属校验；STAFF/ADMIN 代登记；通知业主。
- 定时：每日 `app.billing.scan-cron` 逾期扫描；每月 1 日 `app.billing.generate-cron` 自动生成本月账单；应用启动补齐当前月+逾期扫描；仅在 `app.scheduling.enabled=true` 注册。

### 4.4 大修基金与平衡校验

- 登记缴存（`POST /api/fund/deposits`）/支出（`POST /api/fund/expenditures`）：
  1. 校验楼栋、金额 > 0、日期；
  2. `@Transactional` 内 `SELECT ... FROM fund_accounts WHERE building_id=? FOR UPDATE`；无记录则初始化 0 台账；
  3. 支出校验 `balance >= amount`，否则 409；
  4. 写流水；更新 `deposit_total/expenditure_total/balance`；台账与流水同事务提交。
- 校验口径：`balance` 取台账；`depositTotal/expenditureTotal` 取流水 SUM；`difference = depositTotal - expenditureTotal - balance`；`balanced = |difference| < 0.005`；`summary` 同理汇总。
- 公示接口 `/api/fund/public`：匿名可访问；支持 `communityId/buildingId`；返回 summary、checkedAt、buildings、deposits、expenditures；对台账被篡改场景显示 `balanced=false` 与差额。
- `/api/fund/reconcile`：重新聚合流水对账并汇总 `differenceTotal`，不修改台账；供管理与演示验证。

### 4.5 审计与消息

- `@Audit(action, resourceType, summary)` 标注 Controller 写方法；`AuditAspect`：
  - 成功：记录操作者、请求方法/路径/IP/UA、参数 JSON（密码/secret/token 脱敏）、资源 ID（路径变量或响应数据 id）、结果 SUCCESS；
  - 失败：记 FAILURE、错误信息与脱敏参数，并继续抛出原异常；
  - 审计落库失败只记录应用日志，不影响主业务。
- 认证登录成功/失败同样审计；定时任务用 `AuditService.recordSystem`。
- `NotificationService` 统一写站内消息并调用 `WeChatPushService`；接收人解析支持用户、角色+小区范围（`community_id = ? OR IS NULL` 使管理员可接收所有小区提醒）；`push_status` 记录 `MOCK/SENT/FAILED/SKIPPED`。
- 消息链接统一小程序页面路径；`markRead` 校验归属；未读数用于首页/消息中心角标。

### 4.6 统计看板

- 单接口 `GET /api/admin/dashboard` 聚合返回；以 Mapper 聚合 SQL 为主、Service 补零/算比率：
  - 基础量：小区/楼栋/房屋/业主（不受日期过滤，受小区过滤）；
  - 报修/诉求/公告：按 `created_at` 范围；状态分布、分类、趋势（逐日补零）、按小区对比；
  - 费用：按 `period` 月份范围；KPI、状态/类型分布、按账期收缴、按小区对比；
  - 大修基金：当前台账汇总 + 平衡判断（不受日期过滤）。
- 所有比率/金额用 `BigDecimal`，四舍五入 2 位；分母 0 返回 0；`repairOpen = total - evaluated`；`paid + unpaid = total`；分小区求和与全量一致。
- **高并发优化（PR #17）**：看板一次聚合 24 条 SQL，500 并发下会造成尾延迟放大。`DashboardService` 提供可配置短 TTL 缓存（`app.dashboard.cache-seconds`，默认 3 秒）：
  - 首次计算使用 single-flight，同一 `communityId + startDate + endDate` 只计算一次；
  - TTL 过期后采用 **stale-while-revalidate**：立即返回上一版快照，由单个后台线程异步刷新，调用方不阻塞；刷新失败保留旧值并 1 秒退避；
  - 数据最多滞后约 3 秒；测试 profile 将 TTL 设为 0，保证断言实时一致；
  - 实测 500 并发 p97.5 从 1686.86ms → 812.34ms，max 从 7414.38ms → 2575.48ms，错误率 0（详见 TEST_REPORT §6.2）。

## 5. 安全设计

- 认证：JWT HS256，默认 24h 过期；密钥 `JWT_SECRET` 至少 32 字节；生产禁止使用默认值。
- 密码：BCrypt；种子密码仅演示；重置密码需 ADMIN。
- 授权：接口角色 + Service 数据归属；OWNER 查询强制 owner 条件；写操作校验资源归属；管理员保护规则。
- 输入：Bean Validation + 长度限制；MyBatis 参数绑定；枚举/状态白名单校验；文件/URL 字段不涉本地文件访问。
- 审计：敏感字段脱敏；只读接口无删除；审计仅 ADMIN；记录失败尝试（含登录失败）。
- CORS：允许来源模式配置；生产通过 Nginx 同源，无需开放宽泛跨域。
- 数据：外键与唯一键；基金台账/流水事务；乐观/条件更新防重复与越权；接口不返回 password_hash/openid（UserVO 不含）。
- 隐私：公开基金公示展示缴存人姓名与房号、凭证，属于小区公共公示口径；生产可按当地规定脱敏。

## 6. 性能与容量设计

- **无状态应用**：JWT 不依赖 Session，可水平扩展多实例；文件上传/本地存储未引入，部署简单。
- **连接池/线程**：Hikari `maximum-pool-size=40`、`minimum-idle=10`、超时 10s；Tomcat `max-threads=300`、`accept-count=300`、`max-connections=10000`（可通过环境变量调整）。
- **SQL 优化**：关键查询走索引；列表分页使用 LIMIT；Dashboard 聚合/分组而非 N+1；`repairTrend` 等日维度在服务层补零。
- **缓存**：Dashboard 采用 3 秒短 TTL + single-flight + stale-while-revalidate（见 §4.6）；登录鉴权每次从 DB 读取角色，保证权限即时生效（未缓存）。
- **容量实测**：500 并发虚拟用户（70% 业主 / 25% 物业 / 5% 管理员）压测：p97.5=812.34ms、p99=1062.29ms、max=2575.48ms、1439.18 req/s、0 错误；更激进高峰场景（思考 30ms）p97.5=854.38ms、max=2044.19ms、0 错误。详见 [TEST_REPORT.md](TEST_REPORT.md) §6.2 与 `docs/performance/`。
- **热点写入**：缴费（条件 UPDATE + 唯一键）、基金台账（行锁）、SLA（条件 UPDATE）、状态迁移（条件 UPDATE）串行化关键段；列表读多写少，缓存与索引已覆盖。
- **异步/外部依赖**：微信订阅消息非核心路径；真实模式失败仅影响 `push_status`，不阻塞工单/缴费事务（当前同步调用设有 3s/5s 超时；未来可改消息队列异步化）。
- **前端性能**：Vite 生产构建、路由懒加载、按需组件、ECharts 实例复用与 resize 防抖；gzip 压缩；静态资源长缓存（Nginx）。
- **容量目标**：支持 500 并发用户操作；基础页面 97.5% ≤ 2s、高峰 ≤ 5s（实际测试数据/环境见 [TEST_REPORT.md](TEST_REPORT.md)）。

## 7. 部署拓扑

- **本地/演示**（本仓库默认）：podman 运行 MySQL 8.4（宿主机 3307）；Spring Boot jar（8080）；Vite dev/preview（4173/5173）或 Nginx 提供静态并代理 `/api`。脚本见 `scripts/`。
- **完整容器部署**：`deploy/` 提供后端/管理端镜像 Dockerfile、Nginx 配置与 podman play 清单：MySQL 容器 + 后端容器 + 管理端 Nginx 容器，数据卷持久化；管理端同源访问 `/api`，无需 CORS。
- **CI/CD**：GitHub Actions CI 跑测试/构建；PR Gate 自动审批+合并；CD 在 main 构建交付物与镜像推送 GHCR（见 `.github/workflows/` 与 [DEPLOYMENT.md](DEPLOYMENT.md)）。
- **生产建议**：HTTPS 反向代理、环境变量注入密钥、MySQL 数据卷备份与监控、日志收集、多实例后端 + 托管 MySQL、真实微信 AppID/Secret/订阅模板、关闭 mock、限制 DB 公网访问。

## 8. 扩展点

- 图片上传：报修/完工图片字段已预留 URL 数组与 JSON 存储，可接对象存储与上传接口。
- 真实支付：缴费接口可替换为微信支付/银行回调，`payments` 与账单状态机可复用。
- 消息异步：将 `WeChatPushService` 改为消息队列消费者，支持重试与失败补偿。
- 多小区数据隔离：目前 STAFF/ADMIN 跨小区运营、OWNER 按归属/小区限制；如物业公司按小区隔离员工，可在 Service 增加 `community_id` 数据范围。
- 大修基金：可增加项目审批流程、银行对账单导入与差异处理、公示附件。
- 报表导出、移动端管理页、工单派工到具体维修工账号等。
