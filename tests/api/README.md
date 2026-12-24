# 跨模块 API 验收测试（真实 HTTP）

本目录是「小区物业便民服务系统」的**跨模块黑盒 API 验收测试**：不 mock、不依赖后端测试框架，
用 Node 18+ 原生 `fetch` 对**真实启动的后端 + 真实 MySQL 种子库**发起 HTTP 请求，覆盖认证/RBAC、
公告与基础信息、报修闭环与 SLA、诉求督办、账单缴费与逾期、大修基金、通知审计、Dashboard
一致性、基础安全与并发保护。

- `tests/api/acceptance.mjs`：验收脚本，**零 npm 依赖**（Node 18+ 内置 `fetch` / `URLSearchParams` / `Intl`）。
- `scripts/acceptance-api.sh`：一键脚本 —— 重置独立 e2e 库 → 必要时构建 jar → 独立端口启动后端 →
  等 `/api/health` → 跑验收 → `trap` 清理后端进程。
- 不改业务代码、不改 `docs/`、不改 `.github/`、不改 V1/V2 迁移；只新增 `tests/api/**` 与
  `scripts/acceptance-api.sh`。

> ⚠️ 验收测试会**写入并消耗**数据（新建报修/诉求/公告、生成账单并缴费、登记基金流水、标记逾期等），
> 只能对一次性 e2e 库（默认 `property_services_e2e`）运行，**不要**指向演示库 `property_services` 或其他测试库。

---

## 1. 运行方式

### 1.1 一键运行（推荐）

前置：本机 podman MySQL 容器 `property-services-mysql`（`127.0.0.1:3307`，`dbadmin/dbadmin`）可用、
JDK 17+、Maven 3.9+（需要构建时）、Node 18+。容器未启动时脚本会尝试 `scripts/start-db.sh`。

```bash
# 在 worktree 根目录（或主仓库根目录）执行
bash scripts/acceptance-api.sh
```

脚本流程（全部自动）：

1. 校验端口（默认 **18082**，绝不复用 8080）、库名（拒绝 `property_services` 与 `property_services_test*`）；
2. 通过 `podman exec property-services-mysql mysql ...` **DROP + CREATE** `property_services_e2e`；
3. `backend/target/property-services-backend.jar` 不存在、或 `backend/src/main` / `pom.xml` 比 jar 新时，
   执行 `mvn -B -ntp -DskipTests package`（可用 `E2E_BUILD=never` 复用已有 jar）；
4. 以独立环境变量启动后端：
   `SERVER_PORT=18082`、独立库 `property_services_e2e`、`APP_SCHEDULING_ENABLED=false`
   （关闭定时 SLA/账单调度，保证手动扫描结果确定）、`WECHAT_MOCK_ENABLED=true`、
   `TZ=Asia/Shanghai`；
5. 轮询 `GET http://127.0.0.1:18082/api/health` 就绪（最长 120s；启动失败时直接打印后端日志末尾）；
6. 运行 `node tests/api/acceptance.mjs`（`API_BASE=http://127.0.0.1:18082/api`）；
7. **无论成功/失败/中断，`trap` 都会终止并回收本次启动的后端进程**（只 kill 自己启动的 pid，不触碰 8080）。

退出码：`0` 全部通过；`1` 有场景失败（失败明细会打印「步骤 / 期望 / 实际」）；`2` 预检无法连接后端。
后端日志默认在 `tests/api/.artifacts/backend-<端口>.log`（`.gitignore` 已忽略）。

### 1.2 已有独立验收后端时直接跑脚本

```bash
# 后端需指向全新/已重置的 e2e 库，例如：
#   SERVER_PORT=18082 DB_URL='jdbc:mysql://127.0.0.1:3307/property_services_e2e?...' \
#   DB_USERNAME=dbadmin DB_PASSWORD=dbadmin APP_SCHEDULING_ENABLED=false WECHAT_MOCK_ENABLED=true \
#   WECHAT_MOCK_ENABLED=true java -Duser.timezone=Asia/Shanghai -jar backend/target/property-services-backend.jar
API_BASE=http://127.0.0.1:18082/api node tests/api/acceptance.mjs
```

> 直接运行时请自己保证 e2e 库是干净的（脚本启动前会重置库；`node` 单独跑不会重置）。
> 建议使用一键脚本，避免历史遗留数据导致 `created` 期望不成立。

### 1.3 环境变量

| 变量 | 默认值 | 说明 |
|---|---|---|
| `E2E_PORT` | `18082` | 验收后端端口；禁止 8080 / 3307 |
| `E2E_DB_NAME` | `property_services_e2e` | 独立 e2e 库；脚本拒绝重置 `property_services`、`property_services_test*` |
| `E2E_DB_HOST` / `E2E_DB_PORT` | `127.0.0.1` / `3307` | MySQL 连接地址 |
| `E2E_DB_USER` / `E2E_DB_PASSWORD` | `dbadmin` / `dbadmin` | 建库与应用连接账号 |
| `MYSQL_CONTAINER` | `property-services-mysql` | podman 容器名 |
| `E2E_BUILD` | `auto` | `auto`=缺失或源码更新则构建；`always`；`never`（复用 jar） |
| `E2E_RESET_DB` | `true` | 运行前 DROP + CREATE e2e 库（保证可重复运行；`false` 仅保证库存在） |
| `E2E_JAR` | `backend/target/property-services-backend.jar` | 指定 jar |
| `E2E_RUN_ID` | 时间戳+随机 | 固定运行标识（标题/凭证号用，默认自动生成） |
| `API_BASE` | `http://127.0.0.1:18082/api` | 仅 `acceptance.mjs` 使用：被测后端 API 根 |
| `E2E_PASSWORD` | `Prop@123` | 种子账号统一密码 |

示例：

```bash
E2E_PORT=18083 bash scripts/acceptance-api.sh
# 强制重新打包
E2E_BUILD=always bash scripts/acceptance-api.sh
```

---

## 2. 覆盖矩阵（107 个场景 / 2233 条断言）

| 章节 | 场景数 | 用例编号 | 覆盖要点 |
|---|---:|---|---|
| **A 认证与 RBAC** | 8 | A1–A8 | admin 登录含 `ADMIN+STAFF`；staff1/owner1/owner2/owner3 登录与角色/小区；错误密码 401；无/非法 token 401；审计日志 OWNER/STAFF 403、ADMIN 200；OWNER 报修/诉求/账单列表仅本人（含伪造 `ownerUserId` 被忽略）；OWNER 不可读他人详情（403/404）；OWNER 调员工/管理接口 403 |
| **B 公告与基础信息** | 10 | B1–B10 | 小区 2 个（楼栋/房屋计数）；楼栋 5 栋/按小区过滤；`/rooms/mine`（owner1=3 套、owner2=2、owner3=2）；公告列表 OWNER 仅本小区 `PUBLISHED`（越权 `communityId/status` 被忽略）；草稿/他小区详情 404；种子公告详情浏览量每次 +1；admin 新建草稿 → owner 不可见 → 发布 → owner1 未读 +1 且收到站内消息、列表可见、详情浏览量 1→2；重复发布幂等不重复通知；新建/发布公告审计 |
| **C 报修完整闭环** | 21 | C1–C21 | 完整闭环：提交 PENDING → staff1 接单（workerName）ASSIGNED → 开始 PROCESSING → 完工 PENDING_CONFIRM（repairResult/completeImages）→ 确认 CONFIRMED → 5 星评价 EVALUATED，事件序列精确为 6 项；**退回重办**：提交→接单→开始→完工→owner1 退回 REWORK（`reworkCount=1`、REJECTED 事件、`processDeadline` 重置为 now+720min）→ 返工 STARTED（第二次）→ 完工 → 确认 → 4 星评价 EVALUATED（`reworkCount` 仍 1，9 事件有序）；非法迁移 409、评价 0/6 分 400、非本人/越权 403/404；通知与 6 项审计（提交/受理/开始/完工/确认/评价）可查；`keyword`/`overdueOnly` 筛选 |
| **D SLA 自动提醒与升级** | 10 | D1–D10 | 种子 #2 为超时 PENDING（`overdue=true`、`reminderCount=0`、未升级）；非 ADMIN 调扫描/升级 403；首次 `POST /api/admin/repairs/sla-scan` → `reminded=1, escalated=1`；#2 `reminderCount=1`、`escalated=true`、`escalationLevel=1`、events `REMINDER`+`ESCALATED`；staff1/admin 收到「超时提醒」+「超时升级督办」、owner2 收到升级通知、未读增量精确；再次扫描 0/0 且事件/通知不重复；admin 手动升级另一活跃工单 **#3**（阳光花园 PROCESSING，未超时）成功、已升级再调 409（#3/#2）；升级后扫描仍 0/0 幂等；`overdueOnly` 仅 #2 |
| **E 诉求与督办** | 11 | E1–E11 | owner1 提交 APPEAL → PENDING；督办（`superviseCount=1`、supervisions 含原因/操作者、SUPERVISED 事件、staff/admin 收到「便民诉求督办提醒」）→ staff1 受理 ACCEPTED（handler 张敏）→ 处理 PROCESSING → 反馈 REPLIED（owner1 可见 result）→ **再次督办累计**（count=2、2 条记录）→ owner1 确认办结 COMPLETED；事件序列精确 7 项含 SUPERVISED/REPLIED/COMPLETED；COMPLETED 后督办等 409；owner2 详情/督办 403/404、staff1 督办 403；关键词/类型/状态筛选与列表可见性 |
| **F 账单 / 缴费 / 逾期** | 15 | F1–F15 | 动态取**当前月往前 2 个月**为目标历史账期（未被种子覆盖）；`POST /api/bills/generate` → `created=10`（7 套有主房屋 + 3 个有主车位，**按 `/api/rooms`、`/api/parking-spaces` 实时推导**）、`skipped=0`、`totalAmount=2676.20`；再生成同账期 `created=0, skipped=10`；逐张校验物业费=面积×单价（2.80/3.20）、停车费=150/180、`dueDate=月末`、物业费/停车费字段与 billNo 规则；`mark-overdue` → `affected=10`、新账期全 OVERDUE、owner 收到逾期提醒、当月未到期账单不受影响、重复调用 `affected=0` 不重复通知；owner1 4 张账单仅本人；WECHAT 缴费 → PAID + payment + 详情一致（250.60，未读+1）；重复缴费 409；owner2 代付 owner1 账单 403/404 且状态不变；staff1 代登记 owner2 账单（payment 归属仍业主）；`/api/payments` OWNER 仅本人 / staff 全部；**并发支付**（同一账单 `Promise.all` 两次）恰好 1 成功 1 个 409、仅 1 笔 payment；最终 PAID=3 / OVERDUE=7 / 已缴 922.60；未来账期/非法格式/空账期 400 |
| **G 大修基金** | 9 | G1–G9 | 匿名 `GET /api/fund/public`：种子汇总 755000/203000/552000、`balanced=true`、5 栋全平衡、分栋合计=汇总、9 笔缴存/5 笔支出；按 `communityId` 过滤（c1=500000/133000/367000、6/3 笔）；按 `buildingId` 过滤 summary/流水（building1=270000/93000/177000）；staff1 向 3 号楼缴存 1234.56（`communityId` 由楼栋推导、忽略前端伪造）→ 楼栋 81234.56、总 756234.56/203000/553234.56；向 1 号楼支出 500.25 → 楼栋 176499.75、总 756234.56/203500.25/552734.31；超额支出（余额+0.01 → 176499.76）409 且余额/笔数不变、无残留流水；`POST /api/fund/reconcile` balanced=true/differenceTotal=0/5 栋平衡；OWNER 登记/支出/对账 403；关键词查新流水 |
| **H 通知与审计** | 10 | H1–H10 | 业务流程后 owner1/staff1/admin 未读数均较基线增长；`unread-count` == `unreadOnly` total；列表时间倒序；单条已读（他人 404、本人幂等、未读递减）；`read-all`（updated=未读数→归零→重复 0）；owner1 四类通知（公告/报修/诉求/账单）与 link 内容；staff/admin 关键通知（新工单、评价、退回、SLA 提醒/升级、手动升级、督办）；`audit-logs/actions` 覆盖 18 个关键 action；按 action 过滤 15 组关键动作有 SUCCESS 记录且 `username/resourceId/result/summary/detail` 完整、RUN_ID 可佐证请求参数；失败审计：错误密码登录 FAILURE 且 `detail.request.password="***"`（全字段无明文密码）、重复/越权缴费 FAILURE；审计筛选（resourceType/userId/keyword/result）、分页、size 上限 100 |
| **I Dashboard 一致性** | 7 | I1–I7 | STAFF 默认看板 200、默认最近 30 天、趋势 30 天；全量范围（目标账期月初→今天）`repairTotal=repairOpen+repairEvaluated`、`appealTotal=appealOpen+appealCompleted`、`billAmountTotal=paid+unpaid`、`collectionRate` 按公式、`fundDepositTotal-fundExpenditureTotal=fundBalance`、`fundBalanced=true`；overview 与原始报修/诉求/账单/公告/基金列表逐项一致（含 overdue、avgEvaluationScore、superviseTotal、viewTotal）；状态/分类/类型分布与趋势/账期聚合恒等；全量按小区数组之和=overview；`communityId=1` 过滤仅小区 1、overview 与全量中小区 1 条目一致、基金=公示 c1 汇总；非法日期/start>end/跨度>366 天 400；OWNER 403；基础量（2/5/10/3）与两小区合计 |
| **J 基础安全与分页** | 6 | J1–J6 | `/api/health` 公开且包装 code=0；根路径 `/actuator/health` 公开 200；不存在资源读/写 404（报修/诉求/账单/公告/升级/缴费）；非法 JSON、空 body、缺必填 400；非法 `payMethod` 400 且账单状态不变、非法分页类型 400；分页 `page/size` 不重叠、pages 正确、`size=1000` 被截为 100、越界页空；并发缴费最终复核（PAID + 仅 1 笔 payment + 金额一致） |

**通用断言**：每个 HTTP 响应都校验统一包装 —— 2xx 必须 `code=0` 且含 `message/data/timestamp`；
4xx/5xx 必须 `code === HTTP 状态` 且 `data=null`（本次共校验 395 次）。

---

## 3. 动态日期与数据口径（跨月/跨年可运行）

脚本只依赖 `Asia/Shanghai` 的“今天”，不使用硬编码日期：

- `TODAY`：`Intl.DateTimeFormat` 按 `Asia/Shanghai` 取 `YYYY-MM-DD`；
- `CURRENT_PERIOD` = 当前月；`TARGET_PERIOD` = 当前月 −2（历史账期，避开种子覆盖的当月/上月）；
  `NEXT_PERIOD` = 当前月 +1（用于验证未来账期 400）；
- `TARGET_DUE` = `TARGET_PERIOD` 当月最后一天（验证 `dueDate`）；
- Dashboard 全量范围 = `TARGET_PERIOD` 月初 → `TODAY`（覆盖目标账期 + 上月 + 当月全部数据，且 ≤366 天）；
- 唯一运行标识 `RUN_ID` 写入公告标题、报修标题、缴存人、项目名、凭证号等，避免历史遗留/重名；
- 每个 2xx 响应/关键字段都即时校验，不依赖固定 id（种子 id 仅用于明确的种子断言）。

### 与任务说明的差异说明（以实际种子/契约为准）

1. **每账期账单数 = 10，不是 20**：V2 种子实际为 **7 套有主房屋 + 3 个有主 ACTIVE 车位 = 10 张/账期**
   （`BillGenerateIntegrationTest` 也断言 `created=10`）。脚本按 API 实时推导 `expectedCount`
   （当前=10）并断言 10；任务说明中的「20」应为笔误。
2. **基金公示的 `buildings` 只随 `communityId` 过滤**（`docs/API.md` §9 明确“buildings 始终返回
   communityId 范围内全部楼栋”，`buildingId` 只过滤 summary/流水）。测试按契约断言：
   `?buildingId=1` 时 `buildings` 仍为 5 栋（`?communityId=1&buildingId=1` 时为 3 栋）；
   summary/deposits/expenditures 按 `buildingId` 过滤。
3. **退回重办只通知 STAFF+ADMIN 与受理人**（`docs/API.md` §6.4），不给业主发“退回”通知；
   因此不要求 owner1 有“报修被退回”消息（owner1 会收到后续“返工维修已开始”等）。
4. **手动升级使用工单 #3 而非 #6**：按“通知 STAFF+ADMIN”口径，`#6` 属于小区 2，
   只通知 `staff2`/`admin`/`owner3`，不会通知 `staff1`；`#3` 属小区 1 且为 PROCESSING 未超时活跃工单，
   可同时验证 `staff1`/`admin`/`owner1` 三方通知与未读 +1。种子 #2 仍用于 SLA 自动扫描。
5. `/actuator/health` 位于**根路径**（不在 `/api` 下）；`/api/health` 才是 API 包装的健康检查。
6. 失败类审计（`result=FAILURE`）的 `resourceId` 可以缺失（审计切面只在成功路径回填资源 id），
   因此失败审计按 `username/result/detail` 校验；成功业务审计校验 `resourceId`。

---

## 4. 结果说明

### 4.1 最近一次本地验收（最新 main）

- 基线：`main` = `5ab4c1f`（含 PR #10 别名修复、#9 repair、#8 billing、#8 之前的全部后端模块）
- 日期：2026-12-25（Asia/Shanghai），目标历史账期 `2026-10`
- 命令：`bash scripts/acceptance-api.sh`
- 运行标识：`MY1VQRP877`
- **结果：107 / 107 场景通过，0 失败；2233 条断言全部通过；响应包装校验 395 次；HTTP 请求 395 次
  + 并发原始请求 2 次；测试耗时 3.6s（不含后端启动/构建）**
- 后端日志无 `ERROR` / 未捕获异常；结束后端口 18082、18083 均释放、无残留 java 进程
- 可重复性：`E2E_PORT=18083 bash scripts/acceptance-api.sh` 再跑一次 → **107/107、2233 断言全通过**
  （运行标识 `MY1VPJQ7GO`）；失败后直接重跑同样成立（脚本每次 DROP+CREATE e2e 库）

> 首次编写后的首轮运行遇到 7 个失败，均为**测试脚本自身的口径/精度问题**（非业务缺陷），已修正：
> `processDeadline` 秒级相等被误判「未重置」→ 改为「≥ 上次 + 距当前约 720 分钟」；手动升级 #6 属
> 小区 2 不通知 staff1 → 改用 #3；重复对 cents 取 cents 导致金额翻 100 倍；H5 误要求 owner 收到
> 退回通知（契约无）；`/actuator/health` 误拼到 `/api` 下（401 是正确行为）。
> 修正后在最新 main 上全绿，未发现业务缺陷。

### 4.2 结果怎么读

- 每个场景一行：`✓` 通过 / `✗` 失败；失败时末尾「失败明细」给出 **步骤（用例 id+标题）/ 期望 / 实际**，
  并打印响应片段或样本；脚本以非 0 退出（一键脚本同样返回非 0）。
- 失败不会让后续用例中断（逐场景捕获），但依赖失败步骤状态的用例会报「前置步骤未完成」；
  请先修复/排查最上面的失败。
- 产物：`tests/api/.artifacts/backend-<端口>.log`（被 gitignore）；失败时一键脚本会提示日志路径。
- 全量耗时：冷启动构建（`mvn -DskipTests package`，约 10s）+ 后端启动（约 7s）+ 测试（约 4s）。

### 4.3 本次未覆盖 / 边界

- 不覆盖管理端 Web / 小程序页面、E2E 浏览器、压测（属其他工作线）；
- 不覆盖微信真实订阅消息（仅验证 `WECHAT_MOCK_ENABLED=true` 时 `pushStatus=MOCK`）；
- 未做“篡改台账 → reconcile 报不平衡”（需要直接写 SQL；G 已覆盖 reconcile 正常路径与超额 409）；
- 不验证真实资金渠道/短信/邮件；
- 测试依赖**刚执行 V2 种子**的数据（SLA 超时 #2、账单当月/上月、基金台账等）。一键脚本默认
  `E2E_RESET_DB=true` 每次重建库；`E2E_RESET_DB=false` 或直接 `node` 重跑时，种子相对日期与
  历史已变更数据可能使个别断言不成立，请重置后运行。
- CI 未自动执行本验收（按任务要求不改 `.github`）；合并前请本地/由 Lead 执行
  `bash scripts/acceptance-api.sh` 复核。后端 `mvn test` 不受本目录影响。
