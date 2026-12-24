# 测试与验收报告

> 被测基线：`main` @ `9d78c76`（2026-12-25，PR #1–#15 已合入；#15 仅修改 `.github/workflows/pr-gate.yml`，无业务代码变更）。后端测试与 API 验收在 `478e1f5`（#15 合入前）复跑；`9d78c76` 相对 `478e1f5` 只有 CI 工作流差异。
> 复跑环境：macOS 26.5.1（arm64）· JDK 17.0.21.1（Temurin）· Maven 3.9.16 · Node v26.15.1 · Chrome 159 · podman 6.2.1（MySQL 8.4，宿主机 3307）。
> 说明：本文所有结论均标注来源（本次实测 / PR 记录 / 待执行）；未执行项明确写为“待补充”，不构成验收结论。
> 关联：[需求与验收矩阵](REQUIREMENTS.md)、[API 契约](API.md)、[演示脚本](DEMO.md)、[多代理协作记录](COLLABORATION.md)、[API 验收说明](../tests/api/README.md)、[压测说明](../tests/performance/README.md)。

## 0. 结论速览

| 层次 | 验证内容 | 结果 | 证据 |
|---|---|---|---|
| 后端集成测试 | JUnit 5 + MockMvc + 真实 MySQL，全部业务模块 | **167 / 167 通过**（0 failures / 0 errors / 0 skipped，BUILD SUCCESS） | 本文档编写时在 `main 478e1f5` 复跑，见 §2 |
| 跨模块 API 验收 | 真实 HTTP + 独立 e2e 库，A–J 10 组 | **107 / 107 场景，2233 条断言通过** | QA 在 `66ee287` 复跑；本文档编写时在 `478e1f5` 再次复跑通过（运行标识 `MY1W09IBXW`），见 §3 |
| 小程序静态校验 | 页面/组件/JSON/JS/WXML/WXSS/图标 | **通过**：16 页面 · 8 组件 · 27 JSON · 33 JS · 24 WXML · 25 WXSS · 10 图标 | `node miniprogram/scripts/validate-miniprogram.mjs`，见 §4 |
| 小程序页面级联调 | 真实 8080 后端 + Node 页面 harness | **110 项 + 分页/工作台专项 14 项通过** | PR #12 / `miniprogram/README.md`，见 §4 |
| 微信开发者工具编译 | 模拟器导入、编译、真机预览 | **未完成（环境限制：IDE 服务端口/授权/扫码）** | PR #12 验证记录，见 §4.4 |
| 管理端（核心） | type-check / build / 真实登录与 Dashboard / 权限 / 响应式 | **通过**（admin-core，PR #11） | `admin-web/README.md`，见 §5.1 |
| 管理端业务页面 | 公告/基础信息/用户、报修/诉求/费用/基金/审计页面 | **进行中**：`task-10` / `task-11` 未合入；`main` 当前为占位页 | 任务看板 + `gh pr list`，见 §5.2 |
| UI E2E（Playwright 全流程） | 页面响应/跳转、核心闭环浏览器 E2E | **待 Lead 执行后补充** | 见 §6.1（当前 `main` 的 `tests/` 尚无 e2e 脚本） |
| 500 并发性能压测 | 500 并发读路径、p97.5 / max / 错误率 / 吞吐 | **待 Lead 执行后补充**（脚本与独立 perf 库已就绪） | 见 §6.2 |
| 全栈 Compose 部署 | podman-compose 启动 + 管理端 8088 冒烟 | **待 Lead 执行后补充** | 见 §6.3 |

**已关闭的阻塞缺陷**：MyBatis 类型别名 `BuildingRef` 冲突（`#6` + `#8` 合并后暴露，`#10` 修复，167 测试回归通过），详见 §7.1。

---

## 1. 测试策略与环境

### 1.1 分层策略

| 层次 | 位置 / 工具 | 目标 | 运行方式 |
|---|---|---|---|
| 后端集成测试 | `backend/src/test/**`（JUnit 5 + MockMvc + 真实 MySQL） | 每个模块的接口契约、状态机、权限、数据归属、通知、审计、并发与金额口径 | `cd backend && DB_NAME=<独立测试库> mvn -B -ntp test` |
| 跨模块 API 验收 | `tests/api/acceptance.mjs` + `scripts/acceptance-api.sh` | 真实 HTTP 黑盒走通 A–J 全链路（不 mock、不依赖后端测试框架） | `bash scripts/acceptance-api.sh` |
| 小程序静态校验 | `miniprogram/scripts/validate-miniprogram.mjs` | 页面四件套、JSON、JS 语法、WXML/WXSS、tabBar 图标、组件引用 | `node miniprogram/scripts/validate-miniprogram.mjs`（CI 已接入） |
| 小程序页面级联调 | 本地临时 Node harness（PR #12，未纳入仓库） | 直接执行页面 JS 方法 + 真实 8080 接口 | 见 PR #12 / `miniprogram/README.md` §8 |
| 管理端构建与浏览器验证 | `admin-web`（Vue 3 + Vite）+ Playwright + 本机 Chrome headless | type-check/build、真实登录、Dashboard、权限守卫、响应式 | `cd admin-web && npm run type-check && npm run build`；Playwright 见 `admin-web/README.md` |
| UI E2E | 待 Lead 补充（`tests/e2e` 尚未合入） | 浏览器级核心业务闭环与基础页面响应 | 见 §6.1 |
| 性能压测 | `tests/performance/load-test.mjs` + `scripts/perf-test.sh` | 500 并发虚拟用户读路径容量 | `bash scripts/perf-test.sh` |

测试层次分工：后端测试保证“模块内正确”，API 验收保证“跨模块闭环 + 契约一致”，页面级验证保证“真实渲染与交互”；三层数据相互独立，互不污染。

### 1.2 环境与版本（本次复跑实测）

| 组件 | 版本 |
|---|---|
| 操作系统 | macOS 26.5.1（arm64） |
| JDK | 17.0.21.1（Eclipse Adoptium） |
| Maven | 3.9.16 |
| Node.js | v26.15.1（满足文档要求的 22+） |
| MySQL | 8.4，podman 容器 `property-services-mysql`，宿主机 3307 → 容器 3306 |
| podman | 6.2.1 |
| Chrome | 159.0.8154.113（admin-core Playwright 使用本机 Chrome headless） |

### 1.3 测试库隔离与防污染

| 用途 | 数据库 / 端口 | 关键设置 |
|---|---|---|
| 本地演示 | `property_services` / 8080 | Flyway V1（21 张表）+ V2（种子）；**联调/验收操作会修改数据，演示前按 [DEMO.md](DEMO.md) 重置** |
| 后端集成测试（本次） | `property_services_test_docs` | `DB_NAME` 指定；test profile 自动 Flyway **clean + migrate**；`app.scheduling.enabled=false`；`wechat.mock-enabled=true`；JWT 测试密钥 |
| 各后端工作线并行测试 | `property_services_test_{community,repair,appeal,billing,fund,stats,...}` | 每条工作线一个库，禁止共用（clean 会互相清库） |
| 跨模块 API 验收 | `property_services_e2e` / 18082 | 一键脚本每次 **DROP + CREATE**；独立端口 `18082`；`APP_SCHEDULING_ENABLED=false`；`WECHAT_MOCK_ENABLED=true`；脚本 `trap` 回收自己启动的进程 |
| 性能压测 | `property_services_perf` / 18081 | `scripts/perf-test.sh` 自动清空并重建；不触碰演示库 |

测试隔离要点：

- `backend/src/test/resources/application-test.yml`：`spring.flyway.clean-disabled: false`，Flyway **clean + migrate**；关闭调度 `app.scheduling.enabled=false`；使用测试 JWT 密钥。
- 集成测试继承 `IntegrationTestSupport`：真实登录 token + `MockMvc` + `JdbcTemplate` 校验数据库；大部分测试 `@Transactional` 自动回滚；并发/调度类用例使用独立事务并在 `finally` 清理自建数据，不污染种子。
- 测试直接使用真实 MySQL（非 H2），种子 `V2__seed_demo.sql` 依据当前日期相对生成，跨月/跨年可运行；API 验收脚本按 `Asia/Shanghai` “今天”动态计算目标账期（当前月 −2），不硬编码日期。
- 禁止对演示库 `property_services`、测试库运行 `scripts/acceptance-api.sh`（脚本会拒绝 `property_services` 与 `property_services_test*`）。

---

## 2. 后端测试

### 2.1 命令与结果（本次实测）

```bash
cd backend
DB_NAME=property_services_test_docs mvn -B -ntp test
```

```text
Tests run: 167, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
Total time: 28.432 s
```

- 基线：`main` @ `478e1f5`（2026-12-25，Asia/Shanghai；#15 合入前，`9d78c76` 仅改 CI 工作流，无业务代码差异）。
- 环境：JDK 17 / Maven 3.9.16 / MySQL 8.4（podman 3307）/ 测试库 `property_services_test_docs`。
- 与 QA 在 `66ee287` 的分组口径一致：**167 tests, 0 failures, 0 errors**。

### 2.2 分组与覆盖重点

| 模块 | 测试类（数量） | 小计 | 覆盖重点 |
|---|---|---:|---|
| 基础平台 | `FoundationIntegrationTest`（10） | 10 | 健康检查公开；登录/多角色 `ADMIN+STAFF`；错误密码 401；无 token 401；`/auth/me`；审计 OWNER/STAFF 403、ADMIN 200；登录失败审计且密码脱敏；通知未读/已读/全部已读；微信 mock 登录；校验错误统一包装 |
| 用户 / 小区 / 公告 | `UserManagementIntegrationTest` 17、`CommunityBuildingIntegrationTest` 8、`RoomIntegrationTest` 5、`AnnouncementIntegrationTest` 10 | 40 | 用户分页/角色/状态/重置密码/自我保护/最后一名管理员保护；小区/楼栋/房屋 CRUD、唯一冲突 409、引用删除 409、`rooms/mine`；公告草稿→发布通知一次、重复发布幂等、浏览量、OWNER 仅本小区已发布、审计 |
| 报修 | `RepairClosedLoopIntegrationTest` 3、`RepairAccessAndQueryIntegrationTest` 5、`RepairSlaIntegrationTest` 7、`RepairValidationIntegrationTest` 5 | 20 | 完整闭环 6 事件；退回重办 `REWORK → PROCESSING → PENDING_CONFIRM`（`reworkCount`/重置 `processDeadline`/保留上次结果）；非法迁移 409 且不改状态；OWNER 归属、STAFF/ADMIN 角色矩阵；超时口径与 `overdueOnly`；SLA 提醒/升级幂等与阈值；手动升级/扫描及系统审计；评分边界、参数校验、404 |
| 诉求 | `AppealFlowIntegrationTest` 7、`AppealQueryPermissionIntegrationTest` 7、`AppealSupervisionIntegrationTest` 3、`AppealStateMachineIntegrationTest` 3、`AppealValidationIntegrationTest` 5 | 25 | 提交→受理→处理→反馈→确认办结；业主/物业双办结；督办可重复累计、`superviseCount`/记录/事件一致、完成后再督办 409；OWNER 仅本人、STAFF 督办 403、ADMIN 跨小区；状态机条件更新；筛选/分页/字段边界；通知与审计 |
| 账单 / 缴费 | `BillGenerateIntegrationTest` 5、`BillPaymentIntegrationTest` 8、`BillOverdueIntegrationTest` 3、`BillQueryIntegrationTest` 5、`FeeStandardIntegrationTest` 4、`ParkingSpaceIntegrationTest` 4、`BillingSchedulerUnitTest` 5、`BillingSchedulingIntegrationTest` 1 | 35 | 月度生成幂等（`created=10/skipped=10`）、物业费=面积×单价、停车费=标准价、`source_key`/`billNo`、到期日=月末、未来账期 400、停用标准/无主车位不生成；缴费、重复 409、越权、代登记、**2 线程并发仅成功 1 次**；逾期标记幂等与聚合通知；收费标准/停车位 CRUD；调度 Bean 条件注册、启动补齐、`recordSystem` 审计 |
| 大修基金 | `FundPublicIntegrationTest` 6、`FundWriteIntegrationTest` 9、`FundReconcileIntegrationTest` 5、`FundManagementIntegrationTest` 4、`FundConcurrencyIntegrationTest` 2 | 26 | 匿名公示、5 栋平衡 755000 − 203000 = 552000、community/building 过滤与 `buildings` 口径；缴存/支出事务内锁台账、`communityId` 由楼栋推导；超额 409 且无残留；支出=余额边界；**6 线程并发不超支/不丢更新**；对账发现篡改/缺失台账；审计 |
| 统计看板 | `DashboardIntegrationTest` 11 | 11 | 默认近 30 天；seed 全字段口径；状态/类型/分类分布；趋势补 0；费用账期口径（当前月/上月/无数据月）；`communityId=1/2` 过滤与分小区求和一致；日期校验（非法/反向/366 天边界）400；STAFF/ADMIN 200、OWNER 403 |
| **合计** | 28 个测试类 | **167** | 0 failures · 0 errors · 0 skipped |

> 说明：`FoundationIntegrationTest` 的 10 项在每个独立模块分支上都存在，合并后全量只计一次；上表按“模块测试类”归组，加总 167。

### 2.3 关键闭环与高风险点覆盖

- **状态机**：报修/诉求所有迁移均用带当前状态条件的 `UPDATE`，影响行数 0 → 409；测试验证非法迁移后状态、事件、通知均未改变，重复操作只成功一次。
- **权限与数据归属**：OWNER 仅本人；`ownerUserId` 伪造参数被忽略；STAFF 仅能读用户/选项、不能督办；STAFF/ADMIN 可跨小区；ADMIN 专属接口（审计、SLA 扫描、用户写操作）有 403 用例。
- **SLA**：种子 `#2` 首次扫描 `reminded=1, escalated=1`；重复扫描 `0/0` 且事件/通知不重复；仅提醒（超时 <60 分钟）与升级（≥60 分钟）阈值；受理/返工/处理时限路径；手动升级 `#3`、重复升级 409；调度器仅在发生变化时写系统审计。
- **并发**：并发缴费（同一账单两路）恰好 1 成功 + 1×409、仅 1 笔 payment；基金 6 线程并发支出不超支、并发缴存不丢更新；测试不污染种子数据。
- **金额与口径**：`BigDecimal` 2 位小数、四舍五入；物业费 `ROUND(面积×单价, 2)`；收缴率公式；大修基金 `缴存合计 − 支出合计 = 余额` 实时复核；Dashboard 恒等式（`repairTotal = open + evaluated`、`billAmountTotal = paid + unpaid` 等）与分小区求和一致。
- **消息与审计**：每个业务写操作的 `@Audit` 落库、`resourceId` 回填、失败审计（含登录失败）密码脱敏；通知类型/接收人/link 与未读数增量；系统任务审计只在有变化时写入。
- **测试基础设施**：`@Transactional` 回滚；真实 JWT + MockMvc；`JdbcTemplate` 直查断言；`ApplicationContextRunner` 验证调度 Bean 条件注册；无外网/真实微信依赖。

---

## 3. 跨模块 API 验收（真实 HTTP）

### 3.1 命令与结果

```bash
# 独立 e2e 库 property_services_e2e → 独立端口 18082 → 必要时构建 jar → 真实 HTTP 验收
bash scripts/acceptance-api.sh
```

| 项 | 值 |
|---|---|
| 脚本 | `tests/api/acceptance.mjs`（零 npm 依赖，Node 18+ 原生 `fetch`） |
| 被测对象 | 真实启动的后端 jar + 真实 MySQL 种子库（不 mock、不经后端测试框架） |
| 环境 | `property_services_e2e`（每次 DROP+CREATE）；`SERVER_PORT=18082`；`APP_SCHEDULING_ENABLED=false`；`WECHAT_MOCK_ENABLED=true`；`TZ=Asia/Shanghai`；独立于 8080 演示后端 |
| 结果（QA，`66ee287`） | **107 / 107 场景通过，0 失败；2233 条断言全部通过**；响应包装校验 395 次；HTTP 请求 395 次 + 并发原始请求 2 次；测试耗时约 3.6 s；重复跑 `E2E_PORT=18083` 再得 107/107 |
| 结果（本次复跑，`478e1f5`，2026-12-25 02:20–02:21） | **107 / 107 场景通过，0 失败；2233 条断言（0 失败）；响应包装校验 395 次；HTTP 请求 395 次 + 并发原始请求 2 次；耗时 34.0 s；运行标识 `MY1W09IBXW`；退出码 0**（`478e1f5` 相对 `66ee287` 仅合入 PR #14 部署/脚本/压测相关改动，无后端业务代码变更；本次脚本自动重新打包 jar） |

> 详细运行方式、环境变量与口径见 [tests/api/README.md](../tests/api/README.md)。

### 3.2 覆盖矩阵（A–J 10 组）

| 组 | 场景数 | 核心覆盖 |
|---|---:|---|
| A 认证与 RBAC | 8 | admin=ADMIN+STAFF；staff/owner 登录；错误密码 401；无/非法 token 401；审计日志 OWNER/STAFF 403、ADMIN 200；OWNER 列表仅本人（伪造 `ownerUserId` 被忽略）；OWNER 读他人详情 403/404；OWNER 调员工/管理接口 403 |
| B 公告与基础信息 | 10 | 2 小区/5 楼栋；`rooms/mine`（owner1=3、owner2=2、owner3=2）；公告 OWNER 仅本小区 PUBLISHED；草稿/他小区 404；浏览计数；admin 新建草稿→发布→业主未读/消息/列表/浏览量；重复发布幂等；审计 |
| C 报修完整闭环 | 21 | 提交→接单→开始→完工→确认→5 星评价（6 事件有序）；**退回重办**（`reworkCount=1`、REJECTED、`processDeadline` 重置、返工 9 事件、4 星）；非法迁移 409、评分 0/6→400、越权 403/404；通知与 6 项审计；筛选 |
| D SLA 自动提醒与升级 | 10 | 种子 `#2` 超时 PENDING；首次 scan `reminded=1, escalated=1`；#2 的 `reminderCount/escalated/escalationLevel` 与事件；staff1/admin/owner2 通知；二次扫描 `0/0` 幂等；手动升级 `#3` 成功、重复/已升级 409；`overdueOnly` |
| E 诉求与督办 | 11 | 提交→督办→受理→处理→反馈→再次督办累计（count=2）→业主确认办结；7 事件有序；办结后督办 409；owner2 越权 403/404、staff1 督办 403；通知与筛选 |
| F 账单 / 缴费 / 逾期 | 15 | 动态生成**当前月 −2** 账期：`created=10`（7 有主房屋 + 3 有主车位）、重复 `0/10`；面积×单价（2.80/3.20）、停车费 150/180、dueDate 月末；`mark-overdue affected=10`、重复 0；缴费→PAID+payment、重复 409、越权 403/404、staff 代登记、OWNER/staff 缴费记录范围；**并发支付 1 成功 + 1×409、仅 1 笔 payment**；未来/非法账期 400 |
| G 大修基金 | 9 | 匿名公示 755000/203000/552000、balanced、5 栋平衡；community/building 过滤；缴存 1234.56（3 号楼）+ 支出 500.25（1 号楼）→楼栋/总余额同步；超额（余额 +0.01）409 且余额/笔数不变、无残留；`reconcile`；OWNER 403 |
| H 通知与审计 | 10 | 流程后 owner1/staff1/admin 未读增长；`unread-count` == `unreadOnly` total；标记已读、他人 404、`read-all`；四类通知 link；18 个 action；15 组关键 action 审计字段完整；失败登录 `detail.request.password="***"`；重复/越权缴费 FAILURE；筛选/分页 |
| I Dashboard 一致性 | 7 | 默认 30 天；全部恒等式；overview 与原始列表逐项一致；状态/分类/类型分布与趋势/账期聚合；按小区数组之和=overview；`communityId=1` 过滤；非法日期/跨度>366 天 400；OWNER 403 |
| J 基础安全与分页 | 6 | 统一响应包装 code↔HTTP 一致；404 读/写；非法 JSON/空 body/缺必填 400；非法 `payMethod` 400 不改状态；分页不重叠/`size` 上限 100/越界页；并发缴费最终复核 |

- 全量断言：每个 2xx 校验 `code=0` + `message/data/timestamp`；4xx/5xx 校验 `code === HTTP 状态` 且 `data=null`（共 395 次）。
- 动态日期：`TARGET_PERIOD = 当前月 −2`，`RUN_ID` 写入标题/凭证号，跨月/跨年可重跑；脚本每次重置 e2e 库。
- 边界：不覆盖管理端/小程序页面、真实微信订阅消息、真实资金渠道；不验证“篡改台账→reconcile 报不平衡”（基金单测覆盖）。完整边界见 [tests/api/README.md](../tests/api/README.md) §4.3。

---

## 4. 微信小程序验证

### 4.1 静态校验（CI 已接入）

```bash
node miniprogram/scripts/validate-miniprogram.mjs
```

```text
统计：页面 16 · 组件 8 · JSON 27 · JS 33 · WXML 24 · WXSS 25 · tab 图标 10
✓ JSON 解析、JS 语法（node --check）、页面四件套、tabBar 图标、组件引用、WXML 标签/键/事件、WXSS 花括号 全部通过
✅ 校验通过（16 个页面，8 个组件，10 个 tab 图标）
```

覆盖：必需文件齐全；全部 JSON 可解析；全部 JS/MJS `node --check`；`app.json` 页面四件套齐全不重复；tabBar 页面已注册 + PNG 合法/≤40KB/81×81；`usingComponents` 四件套 + `component:true`；WXML 标签配对、`wx:for` 带 `wx:key`、事件函数存在、`{{ }}` 配对；WXSS 花括号配对；`project.config.json` 关键配置。

### 4.2 页面级真实后端联调（PR #12）

- 方式：本地临时 Node harness（**未纳入仓库**）mock `wx` / `Page` / `App`，直接执行真实页面 JS 并请求真实 `http://127.0.0.1:8080/api`。
- 结果：**页面级 110 项断言全部通过** + **分页/工作台专项 14 项断言全部通过**。
- 覆盖：mock 登录→token→首页；首页角色化/未读/角标；公告筛选/浏览；报修提交→接单派工→开始→完工→退回重办→再完工→确认→评价、管理员升级 409；诉求提交→受理→处理→反馈→督办→办结；费用汇总/筛选/缴费/支付记录；大修基金公开与楼栋切换；消息已读/跳转；我的/关于/退出；分页与工作人员工作台。
- 局限：harness 只能验证页面逻辑与真实接口，**不能替代微信开发者工具的编译与渲染验证**。

### 4.3 微信开发者工具（编译级验证未完成）

- 本机已安装 `/Applications/wechatwebdevtools.app`（v2.02.2612010）；已尝试 CLI `open --port 9420`、`wechatide` 连接与直接启动 Electron。
- 结果：IDE 本地服务端口默认关闭且开启后仍报 `IDE service port disabled`；`wechatide` 需要 IDE 内人工授权/扫码；无人值守会话无法完成界面确认。**编译级验证未完成，未声称通过 DevTools 编译。**
- 留待人工：导入 `miniprogram/`（`touristappid`、`urlCheck:false`、`libVersion 3.7.12`）→ 开启服务端口/扫码授权 → 编译并按演示路径逐页验收。步骤见 [MINIPROGRAM.md](MINIPROGRAM.md) 与 [miniprogram/README.md](../miniprogram/README.md) §8。

---

## 5. 管理端验证

### 5.1 admin-core（数据看板与登录鉴权，PR #11 已合入）

- [x] `npm ci`、`npm run type-check`、`npm run build` 全部通过（0 error；看板 chunk ≈ 1.08 MB / gzip 354 KB）。
- [x] Playwright + Chrome headless（1440×900 / 1280×800 / 1024×768 / 768×900 / 390×844）真实后端验证：
  - 未登录访问受保护路由 → `/login?redirect=...`；登录后回跳；刷新经 `/auth/me` 恢复会话；
  - `admin` / `staff1` 真实登录；OWNER 登录被拒并清 token；STAFF 访问 `/audit` → `/403`；ADMIN 可访问；退出登录清 token；
  - 真实 Dashboard：KPI 与 `GET /api/admin/dashboard` 逐项一致（验证时点 seed：报修 9、实收 ¥2,344.40、基金余额 ¥552,000.00、平均满意度 4.50 等），**12 个 ECharts 图表**正常渲染；小区筛选（阳光花园 → 报修 6）、近 7 天、重置；
  - 边界态：空数据（12 个 `el-empty`）、500 错误态 + 重试、社区接口失败 fallback；
  - 响应式：无横向溢出，≤1024 侧栏收为抽屉，移动端可导航；全程 console 无 error/warning。
- [x] 截图：`docs/screenshots/admin-login.png`、`admin-dashboard.png`、`admin-dashboard-full.png`、`admin-403.png` 等（由 QA UI 工作线统一归档，见 §6.4）。

### 5.2 业务页面（admin-community / admin-ops，进行中）

- 截至本文档定稿：`main` 已合入 `#1–#15`，`admin-community`（task-10：公告、小区/楼栋/房屋、用户）与 `admin-ops`（task-11：报修、诉求、费用、基金、审计）**尚未合入**；`main` 上对应路由仍为 `PagePlaceholder` 占位页。
- 因此本报告**不将业务页面计为已验收**；页面级 Playwright 结果、真实截图与缺陷记录待两个页面 PR 合入后由页面代理补充并由 Lead 复核。
- 已承诺的归档截图（QA UI 生成）：`admin-announcements.png`、`admin-buildings.png`、`admin-rooms.png`、`admin-users.png`、`admin-repairs.png`、`admin-repair-detail.png`、`admin-appeals.png`、`admin-billing.png`、`admin-fund.png`、`admin-audit.png`。

---

## 6. E2E 与性能验收（待 Lead 执行后更新）

> ⚠️ 本节为**占位小节**：以下执行结果由 Lead 在最终 `main` 上执行后补充；在填入实测数据前，相关性能/容量指标**不构成验收结论**。

### 6.1 UI E2E（Playwright，待补充）

| 项目 | 结果 | 证据 / 备注 |
|---|---|---|
| 浏览器 E2E 主流程（登录→公告→基础信息→报修→诉求→账单→基金→审计） | 待 Lead 补充 | 当前 `main` 的 `tests/` 尚无 e2e 脚本 |
| 小程序/管理端前后端联调 | 待 Lead 补充 | — |
| 基础页面响应与跳转 p95 / p97.5（目标 97.5% ≤ 2s） | 待 Lead 补充 | 记录口径：页面导航/接口响应耗时 |
| 业务高峰响应（目标 ≤ 5s） | 待 Lead 补充 | — |
| 关键页面 console error / 失败请求 | 待 Lead 补充 | — |
| 执行命令 | 待 Lead 补充 | 例：`npx playwright test`（以 Lead 合入的脚本为准） |

### 6.2 500 并发性能压测（待 Lead 补充）

- 脚本：`tests/performance/load-test.mjs`；一键：`bash scripts/perf-test.sh`（独立 perf 库 `property_services_perf`、端口 18081、不触碰演示库）。
- 负载模型（只读页面接口）：500 并发虚拟用户；业主 70% / 物业 25% / 管理员 5%；预热 8 s、记录 60 s、思考时间 120 ms（±40%）；登录仅开始时 3 个种子账号各一次，复用 keep-alive。
- 命令参考：
  ```bash
  bash scripts/perf-test.sh
  CONCURRENCY=500 DURATION_SECONDS=60 THINK_MS=120 bash scripts/perf-test.sh
  THINK_MS=30 DURATION_SECONDS=30 bash scripts/perf-test.sh   # 高峰/更激进场景
  ```
- 结果占位（由 Lead 执行后填写；JSON 写入 `tests/performance/results/`，目录已 gitignore）：

  | 指标 | 目标 | 实测 | 是否达标 |
  |---|---|---:|---|
  | 并发虚拟用户 | 500 | 待补充 | — |
  | 记录时长 / 预热 | 60 s / 8 s | 待补充 | — |
  | p50 延迟 | — | 待补充 | — |
  | p95 延迟 | — | 待补充 | — |
  | **p97.5 延迟** | **≤ 2000 ms** | 待补充 | 待判定 |
  | p99 延迟 | — | 待补充 | — |
  | **max 延迟** | **≤ 5000 ms** | 待补充 | 待判定 |
  | 吞吐（req/s） | — | 待补充 | — |
  | 错误率 | **< 1%** | 待补充 | 待判定 |
  | 环境 | — | 待补充（参考：本地 podman VM 4 vCPU / 4GiB + 本机 Spring Boot / MySQL 容器，单机基准） | — |

- 判定标准（脚本未达标以 exit 1 退出）：`overall.p97_5Ms <= 2000`、`overall.maxMs <= 5000`、`errorRatePct < 1%`。
- 覆盖边界：压测聚焦“500 并发用户操作”的**读路径**容量；写操作正确性/并发安全由后端集成测试与 API 验收覆盖（见 §2、§3）。

### 6.3 podman 全栈 Compose 部署验证（待 Lead 补充）

- 待补充：`bash scripts/deploy-podman.sh up` 全栈启动结果、`http://127.0.0.1:8088` 管理端冒烟、`/api/health` / `/actuator/health`、容器日志、重启/数据持久化验证、CD 镜像推送结果。
- 相关脚本与配置已由 PR #14 合入（`deploy/`、`scripts/deploy-podman.sh`、`.github/workflows/cd.yml`），实际运行结果待 Lead 在最终 main 上执行后记录。

### 6.4 截图归档（QA UI）

- `docs/screenshots/` 由 QA UI 工作线统一归档，标准文件名为 `admin-login.png`、`admin-dashboard.png`、`admin-dashboard-full.png`、`admin-announcements.png`、`admin-buildings.png`、`admin-rooms.png`、`admin-users.png`、`admin-repairs.png`、`admin-repair-detail.png`、`admin-appeals.png`、`admin-billing.png`、`admin-fund.png`、`admin-audit.png`（另可含 `admin-403.png`）。
- README / DEMO 中的截图引用以此清单为准；若合并时个别截图尚未出现，以 QA UI PR 合入后的最终目录为准（由 Lead 复核）。

---

## 7. 缺陷、修复与已知限制

### 7.1 阻塞缺陷：MyBatis 类型别名 `BuildingRef` 冲突（PR #10）

- **现象**：`#6` 大修基金（`fund.dto.BuildingRef`）与 `#8` 账单（`billing.dto.BuildingRef`）先后合入后，`main` 后端启动即失败：
  ```text
  Failed to instantiate [org.apache.ibatis.session.SqlSessionFactory]:
  The alias 'BuildingRef' is already mapped to the value
  'com.community.property.fund.dto.BuildingRef'.
  ```
- **根因**：`mybatis.type-aliases-package: com.community.property` 按**简单类名**注册别名，两个模块各自新增同名 DTO。两个 PR 各自基于旧 `main` 的 CI 都通过；`#8` 合并后整合 main 才暴露。
- **修复（PR #10，`5ab4c1f`）**：仅 billing 路径内重命名 `BuildingRef → BillingBuildingRef`、`UserRef → BillingUserRef`，同步 Mapper XML / Service 引用；无表结构/接口/字段变化。修复前全量 `Failed to load ApplicationContext`；修复后 `167 tests, 0 failures, 0 errors`（本次在 `478e1f5` 复跑再次确认）。全仓简单类名重复检查：0 组。
- **教训**：
  1. 模块级 CI 绿 ≠ 合并后 main 绿；**合并后必须跑一次全量集成回归**（本次由 Lead 发现并由 #10 修复）。
  2. MyBatis `type-aliases-package` 的别名是全局简单类名；DTO 命名应带模块前缀（`Billing*`），或对通用名显式 `@Alias` / 关闭自动别名。
  3. 建议把“简单类名重复检查”和“合并后 main 全量测试”加入门禁；避免多个新增同类 DTO 的 PR 同时基于旧 main 合并。

### 7.2 其他已记录的问题与处置

| 问题 | 处置 | 状态 |
|---|---|---|
| API 验收首轮 7 个失败，均为测试脚本口径/精度问题（`processDeadline` 秒级相等、手动升级选错小区 `#6`、金额 cents 二次换算、误要求业主收到退回通知、`/actuator/health` 路径） | 修正断言后 107/107 全绿；非业务缺陷 | 已关闭（PR #13） |
| `docs/API.md` §10 Dashboard 示例与 V2 种子不一致（示例自身 paid 6845.50 ≠ 分小区之和 7200、c1/c2 报修/公告数不符） | 本文档 PR 按真实 seed 口径重写 §10 示例并标注“seed 快照，操作后变化”；后端实现本身按 seed+公式计算（PR #5） | 本 PR 修正 |
| PR #14 合并后 CD 未被自动触发（`GITHUB_TOKEN` 合并产生的 push 不触发 push 类工作流） | PR #15（已合并 `9d78c76`）在 PR Gate 合并后显式 `gh workflow run cd.yml` 并加 `actions: write`；手动 dispatch 已验证可触发（run `51642458374`）。#15 自身的合并运行仍用旧门禁工作流，新逻辑从下一次门禁合并（含本 PR）起生效 | 已修复；自动触发 CD 待下一次合并验证 |
| 小程序 DevTools 编译级验证受阻（IDE 服务端口/授权/扫码） | 退回静态校验 + 真实后端页面级 harness，并如实记录限制 | 未完成（人工待办） |
| 演示库被联调/验收操作写入（小程序 harness 在 8080 演示库新增报修/诉求、部分账单缴纳、消息已读等） | 演示/验收前按 [DEMO.md](DEMO.md) 重置演示库；API 验收只用自己的 e2e 库 | 已知，需重置 |

### 7.3 已知限制与风险（验收人须知）

1. **DevTools 编译未验证**：静态校验 + 页面级 harness 通过，但未在微信开发者工具模拟器中完成编译/渲染验收（扫码/授权为人工步骤）；不得据此宣称已通过微信端编译。
2. **页面代理未合入**：`main` 上管理端业务页面（公告、基础信息、用户、报修、诉求、费用、基金、审计）仍为占位页；相关页面级验证与截图待 task-10 / task-11 合入后补齐。
3. **UI E2E 与性能压测未出数**：§6 数据待 Lead 执行；当前不宣称性能达标（97.5% ≤2s / 高峰 ≤5s / 500 并发）。
4. **报修图片上传未实现**：`images` / `completeImages` 仅展示 URL 数组，无上传接口；提交默认不传图。
5. **缴费为模拟登记**：不接微信支付/支付宝资金渠道，仅做业务登记与支付记录。
6. **订阅消息默认关闭**：`subscribeTemplateIds: []`，mock 模式仅写 `pushStatus=MOCK`；真实微信登录/订阅消息需真实 AppID/Secret/模板并人工联调，未验证。
7. **Dashboard 数值随操作变化**：API §10 示例与截图是 seed 快照；重置演示库后若操作（发布/缴费/报修/浏览）数值会变化；截图时点不同也可能 differ（例如浏览总量 266→267）。
8. **e2e / perf 库会被清空**：`scripts/acceptance-api.sh`、`scripts/perf-test.sh` 会重建各自独立库，不要指向演示库；演示库联调后需重置。
9. **小程序客户端汇总上限**：首页/费用汇总按可见列表前 100 条计算（种子规模内准确）；报修/诉求筛选为单状态（无多状态组合）。
10. **管理端前端包体**：ECharts/Element Plus 全量引入（看板 chunk gzip ≈ 354 KB），后台场景可接受，后续可优化按需引入。
11. **测试并行口径**：各工作线并发跑测试必须用各自独立库（Flyway clean）；共享库会相互清库。

---

## 8. 验收判据对照

### 8.1 功能验收（FR-01 ～ FR-09）

| 需求 | 验收要点 | 证据 | 状态 |
|---|---|---|---|
| FR-01 登录与多角色权限 | 多角色、401/403、OWNER 仅本人、最后管理员保护、微信 mock | Foundation + 用户管理测试；API A；admin-core 登录/权限 Playwright；小程序 harness | 后端/API/核心页面 **通过**；小程序 DevTools 渲染待人工 |
| FR-02 公告与基础信息 | 草稿不可见、发布通知、浏览计数、CRUD/唯一/引用冲突 | 40 项测试；API B；admin-core 占位页 | 后端/API **通过**；管理端页面待 task-10 合入 |
| FR-03 报修闭环与 SLA | 完整闭环、退回重办、SLA 提醒/升级幂等、越权/非法迁移 | 20 项测试；API C/D；小程序 harness | **通过**（后端/API/小程序逻辑）；DevTools 待人工 |
| FR-04 诉求与督办 | 主流程、督办累计、办结、越权、通知审计 | 25 项测试；API E | **通过** |
| FR-05 账单与缴费 | 生成幂等、金额、缴费/重复 409、逾期、并发 | 35 项测试；API F | **通过** |
| FR-06 大修基金 | 公示平衡、缴存/支出、超额 409、对账、并发 | 26 项测试；API G | **通过** |
| FR-07 通知与推送 | 站内消息全流程；订阅消息 mock；真实订阅消息 | 测试 + API H + harness | **部分**：站内消息通过；真实微信订阅未联调 |
| FR-08 数据看板 | 口径/恒等式/过滤/校验/OWNER 403；图表真实渲染 | 11 项测试；API I；admin-core Playwright（12 图） | **通过**（核心看板）；业务页面待合入 |
| FR-09 操作审计 | 关键操作审计、失败登录脱敏、OWNER/STAFF 403 | Foundation + API H + 各模块审计断言 | 后端/API **通过**；审计页面待 task-11 合入 |

### 8.2 性能与容量

| 判据 | 目标 | 证据 | 状态 |
|---|---|---|---|
| 基础页面响应/跳转 | 97.5% ≤ 2 秒 | §6.1（待 Lead） | **未执行，待补充** |
| 业务高峰期 | ≤ 5 秒 | §6.1 / §6.2（待 Lead） | **未执行，待补充** |
| 并发容量 | 支持 500 并发用户操作 | §6.2（待 Lead） | 脚本与独立 perf 库就绪；**结果待补充** |

### 8.3 工程化与交付

| 判据 | 证据 | 状态 |
|---|---|---|
| 后端测试全绿 | 167/167（本次 `478e1f5` 复跑） | ✅ |
| 跨模块 API 验收全绿 | 107/107、2233 断言（QA `66ee287`；本次 `478e1f5` 复跑） | ✅ |
| 管理端构建（type-check/build） | PR #11 通过；业务页面待合入后重跑 | 核心 ✅ / 页面待补 |
| 小程序静态校验 | `validate-miniprogram.mjs` 通过（16/8/27/33/24/25/10） | ✅ |
| E2E 通过 | §6.1 待 Lead | ⏳ |
| 500 并发压测达标 | §6.2 待 Lead | ⏳ |
| 多小 PR + CI + `gh` 自动审批合并 | PR #1–#15 全部 CI 3/3 SUCCESS；#2–#15 `APPROVED`；自动门禁合并 | ✅（详见 [COLLABORATION.md](COLLABORATION.md)） |
| 文档/截图/协作记录完备 | 本 PR 新增 TEST_REPORT / DEMO / MINIPROGRAM / COLLABORATION；截图由 QA UI 归档；E2E/性能数据待 Lead | 部分（待 §6 与 QA UI） |
| 全栈 Compose 部署可运行 | PR #14 已合入脚本；实际运行结果 §6.3 待 Lead | ⏳ |

**总体结论（截至本文档定稿）**：后端 167 项集成测试、跨模块 API 验收 107 场景/2233 断言、小程序静态校验与页面级 harness、管理端核心构建与真实浏览器验证均通过；已关闭 `BuildingRef` 阻塞缺陷。**UI E2E、500 并发压测、全栈 Compose 实测、管理端业务页面、小程序 DevTools 编译级验证尚未完成**，在补齐前不宣称整体验收通过；待这些项完成后由 Lead 复核并签收。

---

## 9. 复现命令速查

```bash
# 0) 前置：MySQL 容器（podman，3307）
bash scripts/start-db.sh

# 1) 后端全量集成测试（独立测试库；会 clean+migrate 该库，勿指向演示库）
cd backend && DB_NAME=property_services_test_docs mvn -B -ntp test

# 2) 跨模块 API 验收（独立 e2e 库 + 18082 端口；每次重置 e2e 库；勿指向演示库）
bash scripts/acceptance-api.sh
#   可选：E2E_PORT=18083 bash scripts/acceptance-api.sh

# 3) 小程序静态校验（CI 同款）
node miniprogram/scripts/validate-miniprogram.mjs

# 4) 管理端构建（需先 npm ci）
cd admin-web && npm run type-check && npm run build
#   本地预览：npm run preview -- --port 4173（/api 代理到 8080）

# 5) 500 并发性能压测（独立 perf 库 + 18081；结果在 tests/performance/results/，已 gitignore）
bash scripts/perf-test.sh

# 6) 演示库重置（步骤与注意事项见 DEMO.md；DROP 后重启后端，Flyway 重建 21 表 + 种子）
podman exec property-services-mysql mysql -h127.0.0.1 -udbadmin -pdbadmin -e \
  "DROP DATABASE property_services; CREATE DATABASE property_services CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci; GRANT ALL PRIVILEGES ON property_services.* TO 'prop'@'%'; FLUSH PRIVILEGES;"
```

---

## 10. 参考

- [需求规格与验收矩阵](REQUIREMENTS.md) · [系统架构与数据库设计](ARCHITECTURE.md) · [API 契约](API.md)
- [API 验收测试说明](../tests/api/README.md) · [500 并发压测说明](../tests/performance/README.md)
- [微信小程序开发与调试指南](MINIPROGRAM.md) · [小程序 README](../miniprogram/README.md) · [管理端 README](../admin-web/README.md)
- [演示脚本与验收清单](DEMO.md) · [多代理协作记录](COLLABORATION.md) · [部署运维手册](DEPLOYMENT.md)
- PR：#10（别名修复）、#11（管理端核心）、#12（小程序）、#13（API 验收）、#14（部署/压测脚本）、#15（CI 触发 CD 修复，已合并）

> 数据来源：本次 `mvn test` 实测、`bash scripts/acceptance-api.sh` 实测、`node miniprogram/scripts/validate-miniprogram.mjs` 实测；管理端部分引用 `admin-web/README.md` 与 PR #11；小程序页面级联调引用 PR #12；API 验收首轮结果引用 PR #13。E2E/性能/全栈 Compose 留待 Lead 执行后更新。
