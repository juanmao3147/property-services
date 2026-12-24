# 演示脚本与验收清单（10–15 分钟）

> 适用版本：`main` @ `d8bb6f2`（PR #1–#22 已合入：后端全部模块、管理端核心与全部业务页面、小程序、部署/CD、看板性能优化、E2E/截图）。配套 [TEST_REPORT.md](TEST_REPORT.md)。
> **前置说明**：管理端业务页面（公告、小区/楼栋/房屋、住户与账号、报修、诉求、费用、基金、审计）均已合入并通过 QA UI Playwright E2E（见 [TEST_REPORT.md](TEST_REPORT.md) §5.2、§6.1）；无需再合入页面 PR。
> **截图说明**：本文引用的 `docs/screenshots/admin-*.png` 由 QA UI 工作线基于真实 8080 后端归档（1440×900，seed 快照；业务操作后页面数值会变化）。完整清单见 [TEST_REPORT.md](TEST_REPORT.md) §6.4。

---

## 1. 演示前准备

### 1.1 启动依赖与服务

```bash
# 0) MySQL（podman，宿主机 3307）
bash scripts/start-db.sh

# 1) 后端（8080）——演示推荐用 APP_SCHEDULING_ENABLED=false 保证 SLA 手动扫描可复现（见 1.3）
cd backend
mvn -B -DskipTests package
APP_SCHEDULING_ENABLED=false java -jar target/property-services-backend.jar
#   或：APP_SCHEDULING_ENABLED=false mvn spring-boot:run
#   等健康检查：curl -s http://127.0.0.1:8080/api/health

# 2) 管理端（另开终端；开发 5173 / 生产预览 4173）
cd admin-web
npm ci
npm run dev -- --port 5173
# 打开 http://127.0.0.1:5173 （或 npm run build && npm run preview -- --port 4173）

# 3) 小程序：微信开发者工具导入 miniprogram/（touristappid、urlCheck:false；baseUrl 默认 8080）
#    详见 docs/MINIPROGRAM.md 与 miniprogram/README.md
```

- 端口：后端 **8080**；管理端开发 **5173** / 预览 **4173**；podman 全栈 Compose 管理端 **8088**（后端调试 18080）；MySQL **3307**。
- 全栈方式：`bash scripts/deploy-podman.sh up` → `http://127.0.0.1:8088`（详见 [DEPLOYMENT.md](DEPLOYMENT.md)）。全栈 Compose 使用独立数据卷 `property-services-compose-mysql-data` 与 8088/18080 端口，可与本地 5173/4173 + 8080 并存（注意端口不冲突）；本地演示推荐先按上面的本地方式。
- 小程序 mock 身份由后端 `WECHAT_MOCK_ENABLED=true`（默认）支持；管理端账号密码登录。

### 1.2 重置演示库（演示前建议执行）

联调/验收（小程序 harness、管理端 E2E 等）可能已向演示库写入数据；若要展示干净的 seed 快照，按顺序重置：

```bash
# 1) 停掉正在运行的后端（Ctrl+C 或 kill 进程）；确保没有其它写入演示库的进程
# 2) 清空并重建演示库（保留账号与授权）
podman exec property-services-mysql mysql -h127.0.0.1 -udbadmin -pdbadmin -e \
  "DROP DATABASE property_services; CREATE DATABASE property_services CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci; GRANT ALL PRIVILEGES ON property_services.* TO 'prop'@'%'; FLUSH PRIVILEGES;"
# 3) 重启后端（Flyway 启动时自动执行 V1 建 21 张表 + V2 种子）
cd backend && APP_SCHEDULING_ENABLED=false java -jar target/property-services-backend.jar
# 4) 等待健康检查
curl -s http://127.0.0.1:8080/api/health
```

- 重置后无需手工执行 SQL；种子按**当天日期**相对生成（账期、到期日、时间线随执行日变化，下文以 2026-12-25 为例）。
- 重置会清空你在演示库中的所有新增/修改数据，请先确认无需保留。
- `scripts/acceptance-api.sh`、`scripts/perf-test.sh` 使用各自独立库（`property_services_e2e` / `property_services_perf`），**不会**触碰演示库；但**不要**把 API 验收指向演示库。
- 若使用默认启动（`APP_SCHEDULING_ENABLED=true`）：启动后约 15–60 秒 SLA 调度器会自动扫描种子 `#2`，将其置为提醒 + 升级（`reminderCount=1`、`escalated=true`）；此时管理员手动扫描返回 `reminded=0, escalated=0`（可用来演示幂等）。**想现场看到 `reminded=1, escalated=1`，请用 `APP_SCHEDULING_ENABLED=false` 启动后端并先重置演示库，然后按 §1.3 的 SLA 步骤尽早扫描。** 当前演示环境（若 Lead 以默认配置启动）中 `#2` 可能已被自动提醒/升级，可直接在详情时间线查看 `REMINDER`、`ESCALATED` 事件与通知；管理员点击「SLA 扫描」应显示 `0/0`（幂等）。

### 1.3 重置后种子快照（验收期待值）

| 对象 | 数量与关键状态 |
|---|---|
| 小区 / 楼栋 / 房屋 / 车位 / 收费标准 | 2 小区 · 5 楼栋 · 10 房屋 · 3 个 ACTIVE 有主车位 · 4 条收费标准 |
| 账号 | 6 个：`admin`（ADMIN+STAFF）、`staff1` 张敏（阳光花园）、`staff2` 李强（翠湖雅苑）、`owner1` 陈晨（阳光花园 3 套）、`owner2` 林悦（阳光花园 2 套 + 1 车位）、`owner3` 周舟（翠湖雅苑 2 套 + 1 车位）；密码统一 `Prop@123` |
| 报修 | **9**：PENDING 2、ASSIGNED 1、PROCESSING 1、PENDING_CONFIRM 1、REWORK 1、CONFIRMED 1、EVALUATED 2；超时 1 单（`#2 卫生间下水道堵塞`，URGENT，已超接单时限）；均分 4.50 |
| 诉求 | **6**：PENDING 2、ACCEPTED 1、PROCESSING 1、REPLIED 1、COMPLETED 1；督办次数合计 2 |
| 账单 | **20**：2026-12（当月）10 张（PAID 2 / UNPAID 8）、2026-11（上月）10 张（PAID 7 / OVERDUE 3）；应收 5352.40 / 实收 2344.40 / 欠费 3008.00 / 收缴率 43.80% / 逾期 3 笔 732.40 |
| 公告 | **7**：已发布 6、草稿 1（`#5 元旦假期安全温馨提示`）、浏览总量 266 |
| 大修基金 | **5 栋**台账：缴存 755000.00 / 支出 203000.00 / 余额 552000.00，`balanced=true`；9 笔缴存、5 笔支出；c1 500000/133000/367000、c2 255000/70000/185000 |
| 站内消息 | **12** 条 |
| Dashboard（全量、近 30 天） | 报修 9（待处理 7 / 超时 1 / 均分 4.50）· 诉求 6（未办结 5 / 已办结 1 / 督办 2）· 费用 2344.40/5352.40（43.80%，逾期 3 笔 732.40）· 公告 7/6/266 · 基金 755000/203000/552000 · 基础底数 2/5/10/3 |

> 当筛选「阳光花园小区」时：报修 6（4/1/2）、诉求 4（3/1）、账单 14 张（3610.00 / 1473.20 / 2136.80 / 40.81% / 逾期 3）、公告 4（3 发布 / 182 浏览）、基金 500000/133000/367000。翠湖雅苑：报修 3、诉求 2、账单 6（1742.40 / 871.20 / 871.20 / 50.00% / 0 逾期）、公告 3（3 发布 / 84 浏览）、基金 255000/70000/185000。
> 以上数字以重置后的 seed 为准；演示中任何发布、缴费、报修、浏览都会改变对应数值，请以页面实时数据为准。

### 1.4 演示账号与身份

| 端 | 身份 / 账号 | 密码 / mock code | 用途 |
|---|---|---|---|
| 管理端 | `admin` 系统管理员（ADMIN+STAFF） | `Prop@123` | 全部菜单、审计、小区/用户管理、SLA 扫描、升级督办 |
| 管理端 | `staff1` 张敏（STAFF，阳光花园） | `Prop@123` | 公告、楼栋/房屋、报修受理/维修、诉求处理、账单/基金 |
| 管理端 | `staff2` 李强（STAFF，翠湖雅苑） | `Prop@123` | 翠湖雅苑数据；跨小区验证 |
| 管理端 | `owner1` 陈晨（OWNER） | `Prop@123` | 仅用于验证“业主请使用小程序登录”拦截，不进后台 |
| 小程序 | 陈晨 `demo-owner`；林悦 `demo-owner2`；周舟 `demo-owner3` | 登录页点卡片 | 业主端：报修确认/重办/评价、诉求督办/办结、缴费、基金、消息 |
| 小程序 | 张敏 `demo-staff`；系统管理员 `demo-admin` | 登录页点卡片 | 移动工作台：接单/完工、诉求处理、升级督办 |

> 小程序登录页展示 5 个演示身份（陈晨 / 林悦 / 周舟 / 张敏 / 系统管理员）；`demo-staff2` 为后端种子 mock code，但不在登录页卡片中，演示移动工作台用 `demo-staff` 即可。管理端 `owner1` 登录会被拒绝（提示使用小程序）。

### 1.5 演示前检查清单

- [ ] MySQL 容器 Up，3307 可连；后端 8080 `/api/health` 200；管理端 5173/4173 可打开。
- [ ] 已按 §1.2 重置演示库（如距离上次操作已久）；确认 `APP_SCHEDULING_ENABLED` 口径（见 §1.2）。
- [ ] 浏览器打开管理端，`admin / Prop@123` 可登录；STAFF 账号可登录。
- [ ] 微信开发者工具已导入 `miniprogram/`，`baseUrl` 指向 8080，模拟器可登录 `demo-owner2`（若 DevTools 编译受限，见 [MINIPROGRAM.md](MINIPROGRAM.md) 与 §6 备用路径）。
- [ ] 准备一个备用终端，便于查询 `/api/health` 或复查接口。

---

## 2. 10–15 分钟演示脚本

**一句话主线**：登录看板 → 发公告 → 看基础信息 → 报修闭环（含退回重办）→ SLA 与诉求督办 → 账单生成/缴费/逾期 → 大修基金 → 审计。每一步都给出**操作 → 预期结果 → 截图**。

| 时间 | 环节 | 端 | 关键证据 |
|---|---|---|---|
| 0:00–1:30 | 管理端登录 → 数据看板 | 管理端 | `admin-login.png`、`admin-dashboard.png`、`admin-dashboard-full.png` |
| 1:30–3:00 | 公告新建/发布 → 业主可见 | 管理端 + 小程序 | `admin-announcements.png` |
| 3:00–4:00 | 基础信息与账号 | 管理端 | `admin-buildings.png`、`admin-rooms.png`、`admin-users.png` |
| 4:00–6:30 | 报修闭环：接单 → 完工 → 确认/评价；**退回重办** | 管理端 + 小程序 | `admin-repairs.png`、`admin-repair-detail.png` |
| 6:30–8:00 | SLA 扫描/升级 + 诉求督办 | 管理端 + 小程序 | `admin-repairs.png`、`admin-appeals.png` |
| 8:00–10:00 | 账单生成 / 缴费 / 逾期 | 管理端 + 小程序 | `admin-billing.png` |
| 10:00–11:30 | 大修基金登记 / 对账 / 公示 | 管理端 + 小程序 | `admin-fund.png` |
| 11:30–13:00 | 操作审计与 403 权限 | 管理端 | `admin-audit.png`、`admin-403.png` |
| 13:00–15:00 | 可选：消息中心 / 免登录基金 / 跨小区隔离 | 小程序 | — |

### 步骤 1｜管理端登录与数据看板（约 1.5 分钟）

1. 打开 `http://127.0.0.1:5173`，用 **`admin / Prop@123`** 登录（或点“演示账号”卡片一键填充）。预期：跳转 `/dashboard`；侧栏含「数据看板 / 公告通知 / 楼栋管理 / 房屋管理 / 住户与账号 / 报修工单 / 诉求投诉 / 费用管理 / 大修基金 / 操作日志」；右上角显示“系统管理员”。
2. 核对 KPI（重置后）：**报修工单 9**（待处理 7、超时 1、平均满意度 4.50）、**诉求投诉 6**（未办结 5、已办结 1、督办 2）、**费用收缴实收 ¥2,344.40**（应收 ¥5,352.40、欠费 ¥3,008.00、收缴率 43.80%、逾期 3 笔 ¥732.40、账单 20 笔）、**公告 7**（已发布 6、草稿 1、浏览 266）、**大修基金余额 ¥552,000.00**（缴存 ¥755,000.00 / 支出 ¥203,000.00，账实平衡）、基础底数 **2 小区 / 5 楼栋 / 10 房屋 / 3 业主**。
3. 向下滚动：12 个 ECharts 图表（报修趋势/状态/分类、诉求类型/状态/趋势、费用类型/状态/账期、按小区报修/公告/费用对比）正常渲染。
4. 可选：筛选「阳光花园小区」→ 报修总数 6、费用实收 1,473.20 / 收缴率 40.81% / 逾期 3、公告 4（浏览 182）、基金 367,000；点「重置」恢复全部小区。

**预期 / 证据**：看板即真实 `GET /api/admin/dashboard` 数据，无 mock；数值与 seed 快照一致（截图时点可能因浏览/操作略有变化）。
**截图**：`docs/screenshots/admin-login.png`、`admin-dashboard.png`、`admin-dashboard-full.png`。

### 步骤 2｜公告新建→草稿→发布→业主可见（约 1.5 分钟）

1. 管理端进入「公告通知」→「新建公告」：分类选「小区公告」，填写标题（如“【演示】本周六下午消防演练通知”）与正文，先保存为草稿。预期：列表出现草稿；**业主端看不到草稿**。
2. 对该草稿点「发布」（或在编辑中发布）。预期：状态变为「已发布」，记录发布时间/发布人；该小区（阳光花园）业主收到站内消息（未读 +1）；重复发布/编辑已发布公告不会重复通知。
3. 小程序用 **林悦 `demo-owner2`** 进入公告列表：能看到刚发布的公告；打开详情 → 浏览量 +1；返回管理端刷新，公告已发布数与浏览数同步 +1。
4. 快捷替代：种子已有草稿 `#5 元旦假期安全温馨提示`，直接点「发布」即可观察已发布数 6→7 与业主通知；再执行上面的新建步骤。

**预期**：OWNER 仅本小区已发布公告；草稿/他小区详情 404；发布触发通知一次且幂等；审计记录「发布公告」。Dashboard 公告已发布数、浏览数随之更新。
**截图**：`docs/screenshots/admin-announcements.png`。

### 步骤 3｜基础信息与账号（约 1 分钟）

1. 「楼栋管理」：5 栋（阳光花园 1/2/3 号楼、翠湖雅苑 1/2 号楼），支持按小区/关键词筛选；可新增/编辑（STAFF 可写）。
2. 「房屋管理」：10 套房屋，按小区/楼栋/业主筛选；展示业主绑定、入住状态（自住/空置/装修中）；可编辑。
3. 「住户与账号」：6 个账号，按角色/小区/状态筛选；**ADMIN** 可新建、编辑角色/状态、重置密码；**STAFF 只读**（写按钮隐藏）；“最后一个启用管理员”受保护。
4. 可选：`/community/communities` 仅 ADMIN 可维护小区；STAFF 访问只读（菜单不显示，但直连路由仍可只读查看）。

**预期**：唯一性/引用删除冲突返回 409 并有中文提示；写操作记录审计。
**截图**：`docs/screenshots/admin-buildings.png`、`admin-rooms.png`、`admin-users.png`。

### 步骤 4｜报修闭环 + 退回重办（约 2.5 分钟）

> 先确认重置后种子：`#4 入户门锁损坏` 为 **PENDING_CONFIRM**（业主林悦，阳光花园）、`#2 卫生间下水道堵塞` 为 **PENDING**（超时，业主林悦）、`#3 客厅照明线路故障` 为 **PROCESSING**（业主陈晨）。

**A. 退回重办（推荐主流程，业主端）**

1. 小程序用 **林悦 `demo-owner2`**：报修列表 → 待确认 → 「入户门锁损坏」→ 点「申请重办」，填写原因（如“门锁仍有卡顿，请重新检查锁芯”）。预期：状态变为 **REWORK**，`reworkCount=1`，时间线新增 **REJECTED** 事件，`processDeadline` 重置为 now + 720 分钟；通知 STAFF+ADMIN 与受理人（不发业主）。
2. 管理端用 **`staff1 / Prop@123`**（或小程序 `demo-staff`）：报修工单 → 打开该工单 → 「开始维修」→「提交完工」，填写维修结果（如“重新更换锁芯并调试正常”）。预期：状态 `REWORK → PROCESSING → PENDING_CONFIRM`，时间线追加 STARTED、COMPLETED；保留上次维修结果，事件完整有序。
3. 小程序 **林悦**：待确认 → 「确认完成」→ 打 **4 星** 并填写评价 → 提交。预期：状态 `CONFIRMED → EVALUATED`；时间线 **9 条事件**有序（SUBMITTED→ACCEPTED→STARTED→COMPLETED→REJECTED→STARTED→COMPLETED→CONFIRMED→EVALUATED）；`reworkCount` 仍为 1。

**B. 正常接单闭环（可与 SLA 合并）**

1. 管理端用 `staff1`（或小程序 `demo-staff`）打开 `#2 卫生间下水道堵塞`（PENDING）：接单派工（填写维修人员“张敏”）→ 开始维修 → 提交完工（填写维修结果）。
2. 小程序 **林悦**：待确认 → 确认完成 → 5 星评价。预期：`PENDING → ASSIGNED → PROCESSING → PENDING_CONFIRM → CONFIRMED → EVALUATED`，6 条事件；各节点通知与 6 项审计（提交/受理/开始/完工/确认/评价）可查。

**预期 / 证据**：状态机严格校验（非法迁移 409）、OWNER 仅本人可确认/退回/评价；数据变更后 Dashboard 报修状态分布与满意度变化；`#2` 若已先做步骤 5 的 SLA 扫描，仍可正常接单。
**截图**：`docs/screenshots/admin-repairs.png`、`admin-repair-detail.png`。

### 步骤 5｜SLA 扫描/升级与诉求督办（约 1.5 分钟）

**A. SLA 超时扫描与升级**

1. 管理端用 **`admin`** 进入「报修工单」→ 点「SLA 扫描」。
   - **推荐口径**：后端以 `APP_SCHEDULING_ENABLED=false` 启动并刚重置库 → 预期返回 **`reminded=1, escalated=1`**：只有种子 `#2` 超时；`#2` 的 `reminderCount=1`、`escalated=true`、`escalationLevel=1`，时间线出现 **REMINDER + ESCALATED** 事件；`staff1`/`admin` 收到提醒/升级通知，`owner2` 收到升级通知。
   - 若用默认调度（未关）：启动约 15–60 s 后已自动扫描 `#2`，此时手动扫描返回 **`reminded=0, escalated=0`**，正好演示**幂等**（事件/通知不重复）。
2. 再次点「SLA 扫描」→ 预期 `0/0`（幂等）。
3. 选一张未超时活跃工单 `#3 客厅照明线路故障`（PROCESSING，阳光花园）→ 手动「升级督办」→ 成功并通知 staff/admin/owner1；再点一次 → **409**。`#2` 已升级再升级同样 409。
4. 查看 `#2` 详情：超时标记、提醒次数、升级级别、REMINDER/ESCALATED 事件、通知与审计。

**B. 诉求提交→督办→反馈→办结**

1. 小程序 **林悦 `demo-owner2`**：诉求 → 进入种子 `#6 希望增设儿童游乐设施`（PENDING）→ 点「督办」填写原因（如“希望本周内给出方案”）。预期：`superviseCount=1`、时间线出现 **SUPERVISED**，staff1/admin 收到督办提醒。
2. 管理端 `staff1`（或小程序 `demo-staff`）打开该诉求：「受理」→「开始处理」→「反馈处理结果」（填写 result）→ `REPLIED`。
3. 小程序 **林悦**：查看处理结果 →「确认办结」→ `COMPLETED`；时间线在原有 SUBMITTED 基础上新增 SUPERVISED→ACCEPTED→PROCESSING→REPLIED→COMPLETED（一次督办共 6 条；若督办两次则为 7 条）。办结后再督办/受理 → **409**。
4. 可重复督办：在未办结前再督办一次，`superviseCount` 累计、督办记录 2 条（`appeal_supervisions` 与时间线一致）。

**预期**：SLA 与督办均幂等、通知接收人正确（提醒/升级 → STAFF+ADMIN；升级 → 业主；督办 → STAFF+ADMIN）、审计可查（`执行报修SLA超时扫描`、`升级报修工单`、`督办诉求` 等）。
**截图**：`docs/screenshots/admin-repairs.png`、`admin-appeals.png`。

### 步骤 6｜账单生成 / 缴费 / 逾期（约 2 分钟）

1. 管理端「费用管理」→ 账单列表：共 **20** 张（当月 10：PAID 2 / UNPAID 8；上月 10：PAID 7 / OVERDUE 3）；可按状态/费用类型/账期/小区筛选。
2. 生成账单：
   - 选**当前月**（如 2026-12）→「生成月度账单」→ 预期 `created=0, skipped=10`（种子已有当月账单，**幂等**，不重复通知）。
   - 想演示真实生成：选**未被种子覆盖的历史账期**（如当前月 −2，2026-10）→ 预期 `created=10, skipped=0, totalAmount=2676.20`（7 套有主住房 + 3 个有主车位）；再生成一次 → `0/10`。
   - 点「标记逾期」：若刚生成了 2026-10 账期 → `affected=10`，新账期全部 OVERDUE、业主收到逾期提醒；重复调用 → `affected=0` 不重复通知。**只演示 seed 时 `affected=0`**（当月未到期、上月已逾期）。
3. 缴费（业主端）：小程序 **林悦 `demo-owner2`** → 费用 → 选一张 **OVERDUE** 账单（如 2026-11 物业费 313.60 / 停车费 150.00）→ 立即缴费 → 选「微信支付 / 支付宝 / 银行卡」→ 确认。预期：状态 `OVERDUE → PAID`，生成缴费记录（流水号、支付方式、时间），业主未读 +1；再次进入该账单按钮禁用（后端重复缴费 409）。
4. 管理端「缴费记录」核对：新增一条记录；缴费归属仍为业主；可筛选。返回 Dashboard，实收/欠费/收缴率随缴费变化（以页面实时为准）。

**预期 / 证据**：金额=面积×单价（2.80 / 3.20）或车位标准（150 / 180）、到期日=月末；账单生成幂等、重复缴费 409、越权 403/404、并发支付只成功一次（API 验收/集成测试覆盖）。
**截图**：`docs/screenshots/admin-billing.png`。

### 步骤 7｜大修基金登记 / 对账 / 公示（约 1.5 分钟）

1. 管理端「大修基金」：总览 **缴存 ¥755,000.00 / 支出 ¥203,000.00 / 余额 ¥552,000.00**、`账实平衡`；5 栋台账（1 号楼 270000/93000/177000、2 号楼 150000/40000/110000、3 号楼 80000/0/80000、翠湖 1 号楼 180000/52000/128000、翠湖 2 号楼 75000/18000/57000）；9 笔缴存、5 笔支出。
2. 登记缴存：选 **3 号楼**，缴存人“演示业主”，金额 **1234.56**，日期选今天，凭证号可填 → 提交。预期：3 号楼余额 80,000 → **81,234.56**；总缴存 **756,234.56**、总余额 **553,234.56**，仍平衡、`balanced=true`。
3. 登记支出：选 **1 号楼**，项目“单元门禁维修”，金额 **500.25** → 提交。预期：1 号楼余额 177,000 → **176,499.75**；总支出 **203,500.25**、总余额 **552,734.31**，仍平衡。
4. 对账：点「重新对账」→ `balanced=true, differenceTotal=0, 5 栋平衡`（不自动改账；篡改台账可被发现——由单测覆盖）。
5. 超额支出保护（可选）：对 3 号楼录入大于当前余额的支出 → **409 余额不足**，余额与流水笔数不变。
6. 公示：小程序登录页「免登录查看大修基金公示」→ 5 栋汇总、公式 `缴存合计 − 支出合计 = 余额`、逐栋明细与流水；如刚才登记过，应看到最新合计。

**预期**：`communityId` 由楼栋推导（不信任前端）；登记后 Dashboard 基金当前时点余额同步变化；审计记录「登记大修基金缴存 / 支出 / 校验大修基金账目」。
**截图**：`docs/screenshots/admin-fund.png`。

### 步骤 8｜操作审计与权限（约 1 分钟）

1. 管理端 `admin` 进入「操作日志」：分页列表展示刚才操作的审计（发布公告、受理/完工、SLA 扫描、升级、督办、生成账单、缴费、基金登记等）；按动作筛选（如「发布公告」「登记大修基金缴存」「执行报修SLA超时扫描」），点详情查看 JSON。
2. 演示失败审计与脱敏：用错误密码尝试登录一次（或看已有记录）→ `result=FAILURE`，`detail.request.password="***"`，无明文密码。
3. 权限：用 `staff1` 登录管理端 → 菜单无「操作日志」；直接访问 `/audit` → 跳转 `/403` 无权限页。用 `owner1` 登录管理端 → 被拒并提示“业主账号请使用微信小程序登录”。
4. 可选：在「操作日志」的动作下拉可看到 18+ 个关键 action（提交/受理/开始/完工/确认/评价/退回/公告/缴费/基金/SLA/升级/督办/用户等）。

**预期**：敏感字段脱敏、审计仅 ADMIN 可读、失败操作同样留痕（`resourceId` 对失败操作可为空）。
**截图**：`docs/screenshots/admin-audit.png`、`admin-403.png`。

### 步骤 9｜收尾（可选，1–2 分钟）

- 小程序「消息」：查看未读（公告/报修/诉求/账单/督办通知）、点击按 link 跳转、全部已读后未读归零。
- 小程序首页：业主/工作人员两种视角的统计与快捷入口；切换 `demo-owner3` 周舟验证翠湖雅苑数据隔离。
- 大修基金免登录入口 + 公告浏览 + 我的/关于。
- 回到 Dashboard 刷新：概览随操作变化（如缴费后实收上升、公告发布后已发布数 +1）。

---

## 3. 需求验收对照（演示者速查）

| 需求 | 现场看什么 | 自动化证据 |
|---|---|---|
| FR-01 登录与多角色 | `admin` 多角色、OWNER 拦截、STAFF 无审计菜单、403 | 后端 Foundation + 用户测试；API A；管理端 Playwright |
| FR-02 公告与基础信息 | 草稿不可见→发布通知→浏览 +1；楼栋/房屋/住户 CRUD | 40 项后端测试；API B |
| FR-03 报修闭环与 SLA | 接单→完工→确认评价；退回重办；SLA 扫描/升级；时间线 | 20 项后端测试；API C/D |
| FR-04 诉求与督办 | 督办累计、受理→反馈→办结、办结后 409 | 25 项后端测试；API E |
| FR-05 账单与缴费 | 生成幂等、缴费、逾期、重复 409 | 35 项后端测试；API F |
| FR-06 大修基金 | 登记 → 余额平衡；对账；公示 | 26 项后端测试；API G |
| FR-07 通知推送 | 消息中心未读/已读、通知到达 | API H；小程序 harness；真实订阅消息未联调 |
| FR-08 数据看板 | KPI 与 12 图表、小区/日期筛选 | 11 项后端测试；API I；admin-core Playwright |
| FR-09 操作审计 | 审计列表/详情/脱敏/403 | API H；各模块审计断言 |

---

## 4. 快速验收命令（可选）

```bash
# 后端全量集成测试（独立测试库；勿指向演示库）
cd backend && DB_NAME=property_services_test_docs mvn -B -ntp test

# 跨模块 API 验收（独立 e2e 库 property_services_e2e + 18082 端口；会重置 e2e 库）
bash scripts/acceptance-api.sh

# 小程序静态校验（CI 同款）
node miniprogram/scripts/validate-miniprogram.mjs

# 管理端构建
cd admin-web && npm run type-check && npm run build

# 500 并发压测（独立 perf 库 property_services_perf + 18081；结果见 TEST_REPORT §6.2 与 docs/performance/）
bash scripts/perf-test.sh
```

- 上述脚本中，`acceptance-api.sh` 与 `perf-test.sh` 会**重建各自独立库**，不会动 `property_services` 演示库；但请不要把它们的库名/端口改指向演示库。
- 完整测试数据与边界见 [TEST_REPORT.md](TEST_REPORT.md)；API 验收口径见 [tests/api/README.md](../tests/api/README.md)。

## 5. 最小重置流程（速记）

1. 停后端 → 2. `DROP/CREATE property_services` + 授权（§1.2 的 `podman exec ...` 命令）→ 3. 重启后端（Flyway 自动 V1 21 表 + V2 种子）→ 4. `curl /api/health` → 5. 刷新管理端并重新登录。

**重置后即回到 §1.3 的 seed 快照**：9 报修、6 诉求、20 账单、7 公告、5 栋基金、12 通知；Dashboard 数值回到 2344.40 / 5352.40 / 552000 / 266 等。

## 6. 常见演示问题

| 现象 | 处理 |
|---|---|
| 数字与文档不一致 | 演示库已被操作（发布/缴费/报修/浏览）；按 §1.2 重置，或按“数据随操作变化”解释；以页面实时数据为准 |
| SLA 扫描返回 0/0 | 默认调度已自动扫描过 `#2`（幂等）；要现场看 1/1，用 `APP_SCHEDULING_ENABLED=false` 启动并重置后立即扫描 |
| 管理端业务页面显示“占位页面” | 仅可能出现在旧提交；`main` @ `a1c1946` 起已全部为真实页面，请 `git pull` 并重新 `npm run build` / 重启预览 |
| owner 登录管理端被拒 | 预期行为：业主使用小程序；管理员/工作人员用管理端 |
| 小程序请求失败 | 后端 8080 未启动 / baseUrl 或域名校验；检查 `miniprogram/config/index.js` 与开发者工具「不校验合法域名」 |
| 后台登录 404/跨域 | 后端 8080 未就绪；Vite 代理 `/api` → 8080；检查 5173/4173 与端口 |
| 端口占用 | 8080/5173/4173/3307 被占；停旧进程或改端口（`SERVER_PORT`、`--port`、`MYSQL_PORT`） |
| 截图文件尚未出现 | 由 QA UI 工作线归档到 `docs/screenshots/`；以 QA UI PR 合入后的最终目录为准 |
| 管理员无法登录/忘记重置后账号 | 种子账号 `admin / Prop@123`；重置后必为默认密码；生产部署必须修改 |

---

> 关联文档：[TEST_REPORT.md](TEST_REPORT.md) · [MINIPROGRAM.md](MINIPROGRAM.md) · [COLLABORATION.md](COLLABORATION.md) · [API.md](API.md) · [DEPLOYMENT.md](DEPLOYMENT.md) · [REQUIREMENTS.md](REQUIREMENTS.md)
