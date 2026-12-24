# 多代理协作记录

> 本文记录本项目如何用 **Lead + 多子代理 + 独立 git worktree + 任务看板 + 接口契约冻结 + 小 PR + CI/自动门禁** 完成「小区物业便民服务系统」。
> 定稿基线：`main` @ `9d78c76`（2026-12-25，PR #1–#15 已合入）；`task-10` / `task-11` 页面工作线仍在进行中；本 PR 为 `docs/acceptance-and-collaboration`。
> 关联：[GIT_WORKFLOW.md](GIT_WORKFLOW.md) · [DEVELOPMENT.md](DEVELOPMENT.md) · [TEST_REPORT.md](TEST_REPORT.md) · [DEMO.md](DEMO.md)

## 1. 协作模型

**角色分工**：Lead 负责基础平台、接口契约、CI/CD、工作线拆分、集成与最终验收、文档与 E2E/性能；子代理按模块/页面/端并行交付，各自在独立 worktree 中开发、本地测试、提 PR，**不自行合并**。

| 工作线 | 任务 | 交付范围 | 分支 / PR | 状态 |
|---|---|---|---|---|
| Lead | 集成 / 契约 / CI/CD / 验收 | 基础平台（common/security/audit/notification/system）、Flyway V1/V2、docs 基础、`.github`、`deploy`、`scripts`、`tests/performance`、最终集成 | `main` | 持续 |
| backend-community | task-1 | system 用户/角色、community 小区/楼栋/房屋、announcement 公告通知 | `feat/community-announcements` · #7 | ✅ 已合并 |
| backend-repair | task-2 | repair 报修闭环、SLA 扫描/升级 | `feat/repair-closed-loop` · #9 | ✅ 已合并 |
| backend-appeal | task-3 | appeal 诉求/投诉、督办 | `feat/appeal-supervision` · #4 | ✅ 已合并 |
| backend-billing | task-4 | billing 收费标准、停车位、账单、缴费、逾期；别名修复 | `feat/billing-payments` · #8；`fix/billing-alias-conflict` · #10 | ✅ 已合并 |
| backend-fund | task-5 | fund 大修基金缴存/支出/公示/对账 | `feat/major-fund` · #6 | ✅ 已合并 |
| backend-stats | task-6 | dashboard 统计看板聚合 | `feat/dashboard-stats` · #5 | ✅ 已合并 |
| admin-core | task-7 | 管理端脚手架、登录鉴权、路由/布局、数据看板 | `feat/admin-web-core` · #11 | ✅ 已合并 |
| admin-community | task-10 | 管理端公告、小区/楼栋/房屋、住户页面 | `feat/admin-community-pages` | 🚧 进行中（未合入） |
| admin-ops | task-11 | 管理端报修、诉求、费用、基金、审计页面 | `feat/admin-ops-pages` | 🚧 进行中（未合入） |
| miniprogram | task-8 | 微信原生小程序（16 页面 / 8 组件） | `feat/miniprogram-owner` · #12 | ✅ 已合并 |
| qa-api | task-9 | 跨模块 API 验收（107 场景 / 2233 断言） | `test/api-acceptance` · #13 | ✅ 已合并 |
| docs-final | task-12 | TEST_REPORT、DEMO、MINIPROGRAM、COLLABORATION、API §10 修正、README | `docs/acceptance-and-collaboration` · 本 PR | 本 PR |
| Lead（部署） | — | podman 全栈部署、CD、500 并发压测脚本 | `chore/podman-deploy` · #14 | ✅ 已合并 |
| Lead（CI 修复） | — | PR 门禁合并后显式触发 CD | `fix/pr-gate-trigger-cd` · #15 | ✅ 已合并 |

> 子代理名称即任务看板 owner；每个 owner 只写自己 task 的 `writeScopes`。截图由 QA UI 工作线统一归档到 `docs/screenshots/`（约定文件名 `admin-*.png`）。

### 1.1 工作区、分支与测试库隔离

所有并行工作线使用独立 `git worktree`（`.worktrees/<agent>`，已 gitignore）+ 独立分支 + 独立测试库，互不覆盖：

| 工作线 | worktree | 分支 | 独立测试库 / 环境 |
|---|---|---|---|
| backend-community | `.worktrees/backend-community` | `feat/community-announcements` | `property_services_test_community` |
| backend-repair | `.worktrees/backend-repair` | `feat/repair-closed-loop` | `property_services_test_repair` |
| backend-appeal | `.worktrees/backend-appeal` | `feat/appeal-supervision` | `property_services_test_appeal` |
| backend-billing | `.worktrees/backend-billing` | `feat/billing-payments` → `fix/billing-alias-conflict` | `property_services_test_billing` |
| backend-fund | `.worktrees/backend-fund` | `feat/major-fund` | `property_services_test_fund` |
| backend-stats | `.worktrees/backend-stats` | `feat/dashboard-stats` | `property_services_test_stats` |
| admin-core / community / ops | `.worktrees/admin-*` | `feat/admin-*` | 不直连数据库；dev 5173 之外的 5180/5181/5182 自测端口；真实 8080 后端 |
| miniprogram | `.worktrees/miniprogram` | `feat/miniprogram-owner` | 不直连数据库；真实 8080 后端 |
| qa-api | `.worktrees/qa-api` | `test/api-acceptance` | `property_services_e2e` / 18082（脚本 DROP+CREATE） |
| docs-final | `.worktrees/docs-final` | `docs/acceptance-and-collaboration` | 只读代码与测试结果；测试复跑用 `property_services_test_docs` |
| 性能（Lead） | 主工作区 | — | `property_services_perf` / 18081 |
| 管理端 E2E（QA UI / Lead） | — | — | 真实演示库；执行后按需重置 |

- **禁止跨 worktree 写冲突**：`docs/DEVELOPMENT.md` §7 明确每个工作线的文件归属；如需改他人文件，先在 PR 描述说明并由 Lead 协调。
- **独立测试库**：test profile 会 Flyway `clean + migrate`，共享库会互相清库；各后端工作线一律用 `DB_NAME=<自己的库>` 跑测试。Lead/QA 使用 `property_services_test_qa` / `property_services_e2e`。
- **不占用演示端口**：子代理不占 8080 / 5173 / 4173；本地自测用 5180+ 或 18082 等独立端口，测完停止。
- **演示库保护**：演示库 `property_services` 的写入式联调（小程序 harness 等）在 PR 中明确记录，演示前需重置（[DEMO.md](DEMO.md) §1.2）。

### 1.2 任务看板

- 共享任务看板共 12 个任务：`task-1` … `task-12`；包含 `subject`、`description`（目标、交付、测试库、验收）、`writeScopes`、`owner`、`blockedBy` 等。
- 流程：`team_task_get` → 以 revision `claim` → 在 worktree 执行 → 本地自测 → 提交/推送/开 PR → 报告 Lead → `complete`。Lead 创建任务并分派；未认领的 ready 任务可由子代理认领。
- 任务 → PR 对应关系见 §1 表：task-1→#7、task-2→#9、task-3→#4、task-4→#8/#10、task-5→#6、task-6→#5、task-7→#11、task-8→#12、task-9→#13、task-12→本 PR；task-10/11 进行中。
- 依赖顺序：基础平台（PR #1）→ 契约/架构（#3）→ 各后端模块并行；管理端 core（#11）合并后，admin-community/admin-ops 再基于最新 main 创建分支替换占位页；QA API 验收等 billing/repair 等合并后在最新 main 上跑（#13 晚于 #8/#9）。

## 2. 接口契约与并行约定

1. **契约先冻结**：PR #1 冻结 `docs/API.md` v1.0（统一响应、错误码、分页、日期金额、各模块路径/字段/状态机/权限）；所有后端/管理端/小程序/测试以 `docs/API.md` 为准。
2. **不私改契约**：字段/路径/权限有疑问先反馈 Lead；模块实现与契约的偏差（如可选参数、`buildings` 过滤口径）在 PR 描述中列明，并由 Lead 决定是否同步文档。PR #6 `POST /api/fund/reconcile` 增加可选 `communityId`（向后兼容）、PR #7 `/api/users/options` 仅返回启用用户，均在当时 PR 说明；本 PR 在 API.md 对应位置补充了备注。
3. **API 第 10 节示例口径**：PR #5 发现示例与 V2 seed 不一致；本 PR 按真实 seed 重写 §10 示例并加注“示例为 seed 快照，业务操作后会变化”；后端实现（PR #5）本来就是按 seed + 公式计算，未改实现。
4. **小 PR、单一职责**：一个 PR 一个可独立验收的交付单元（模块 / 页面组 / 文档 / 验收）；不跨工作线混改；PR 描述包含变更内容、验收要点、自测记录、关联任务。
5. **测试先行**：后端 PR 自带集成测试；前端 PR 自带 type-check/build + 自测截图说明；小程序 PR 通过静态校验并附验证记录；QA/Lead 在集成后补跨模块验收。
6. **所有人只开 PR、不自行合并**；CI 通过后由 PR Gate 自动审批/合并，Lead 复核风险并在合并后做集成验证。

## 3. PR 时间线（实际记录）

> 数据来源：`gh pr list --state all`、`gh pr view <n> --json statusCheckRollup,reviewDecision`、`git log origin/main`。时间为 Asia/Shanghai（由 UTC 合并时间 +08 换算）。

| # | 标题 | 分支 | 范围 | CI / 审批 | 合并（+08，commit） |
|---:|---|---|---|---|---|
| 1 | chore: 初始化多端工程基础平台与数据库基线 | `chore/foundation-platform` | 基础平台、V1/V2、CI、API/协作规范；Foundation 10 | CI 3/3 SUCCESS；reviewDecision 为空（初始 PR，非门禁审批） | 12-25 01:46 · `a2f14a5` |
| 2 | docs: 添加 Git 分支规范与 PR 自动门禁说明 | `docs/git-workflow` | GIT_WORKFLOW、CODEOWNERS；验证门禁 | 3/3 · APPROVED | 01:49 · `6867898` |
| 3 | docs: 补充需求验收矩阵与系统架构设计 | `docs/specs-and-architecture` | REQUIREMENTS、ARCHITECTURE、表数量修正 | 3/3 · APPROVED | 01:56 · `e311c13` |
| 4 | feat: 便民诉求与投诉受理督办闭环 | `feat/appeal-supervision` | appeal 模块 + 25 测试 | 3/3 · APPROVED | 01:57 · `d56b6ad` |
| 5 | feat: 可视化统计看板聚合 API | `feat/dashboard-stats` | dashboard 模块 + 11 测试 | 3/3 · APPROVED | 01:57 · `5831a3d` |
| 6 | feat: 大修基金分楼栋公示与平衡校验 | `feat/major-fund` | fund 模块 + 26 测试 | 3/3 · APPROVED | 01:59 · `3825071` |
| 7 | feat: 用户角色、基础信息与公告通知模块 | `feat/community-announcements` | system/community/announcement + 40 测试 | 3/3 · APPROVED | 02:00 · `aba2180` |
| 8 | feat: 月度账单、缴费与欠费逾期管理 | `feat/billing-payments` | billing 模块 + 35 测试（引入 `billing.dto.BuildingRef`） | 3/3 · APPROVED | 02:01 · `955ee04` |
| 9 | feat: 报修工单闭环与 SLA 超时升级 | `feat/repair-closed-loop` | repair 模块 + 20 测试 | 3/3 · APPROVED | 02:02 · `18bfaa2` |
| 10 | fix(billing): 解决 MyBatis 类型别名 BuildingRef 冲突 | `fix/billing-alias-conflict` | billing DTO 重命名；集成回归 167 测试 | 3/3 · APPROVED | 02:05 · `5ab4c1f` |
| 11 | feat: 管理端 Web 核心、登录鉴权与数据看板 | `feat/admin-web-core` | admin-web 脚手架/登录/看板/占位页；Playwright | 3/3 · APPROVED | 02:13 · `76cdeb6` |
| 12 | feat: 微信原生小程序（业主端与物业移动工作台） | `feat/miniprogram-owner` | 16 页面/8 组件/校验脚本；110+14 harness | 3/3 · APPROVED | 02:15 · `4e86610` |
| 13 | test: 跨模块 API 验收测试与闭环证据 | `test/api-acceptance` | tests/api、acceptance-api.sh；107/2233 | 3/3 · APPROVED | 02:15 · `66ee287` |
| 14 | chore(deploy): podman 全栈部署、CD 工作流与 500 并发压测脚本 | `chore/podman-deploy` | deploy、CD、load-test、perf 脚本、DEPLOYMENT | 3/3 · APPROVED | 02:17 · `478e1f5` |
| 15 | fix(ci): PR 门禁合并后显式触发 CD 工作流 | `fix/pr-gate-trigger-cd` | pr-gate 增加 `gh workflow run cd.yml`、`actions: write` | 3/3 · APPROVED | 02:21 · `9d78c76` |
| — | （进行中）admin-community：公告/基础信息/用户页面 | `feat/admin-community-pages` | task-10 | 未开 PR | — |
| — | （进行中）admin-ops：报修/诉求/费用/基金/审计页面 | `feat/admin-ops-pages` | task-11 | 未开 PR | — |
| — | docs: 测试报告、演示脚本、小程序指南与协作记录 | `docs/acceptance-and-collaboration` | 本 PR（task-12） | 待 CI / 门禁 | — |

- 15 个已合并 PR 的 CI 均为 **Backend · Maven test / Admin Web · Build / Miniprogram · Static check 三项 SUCCESS**（`gh pr view` 批量核对）；#2–#15 共 14 个 PR 的 `reviewDecision` 均为 **APPROVED**。
- 提交历史形态：`#1` 为初始合并；`#2–#14` 的 squash 提交信息为 `merge: PR #n ...`（#14 自身仍为 `merge: PR #14 chore/podman-deploy`）；#14 修改门禁后，自 **#15** 起 squash 标题沿用 PR 标题（`fix(ci): PR 门禁合并后显式触发 CD 工作流 (#15)`），更贴合 Conventional Commits。
- 未合入项（截至定稿）：task-10/task-11 页面工作线与本 PR；`main` 上管理端业务页面仍为占位页。

### 3.1 自动审批门禁实测证据

实现见 [`.github/workflows/pr-gate.yml`](../.github/workflows/pr-gate.yml) 与 [GIT_WORKFLOW.md](GIT_WORKFLOW.md) §4：

- 触发：`workflow_run`（CI 完成）；条件：PR 来自本仓库、base=main、非草稿、CI 结论 success、分支命名合规、无 `do-not-merge` 标签。
- 动作：`gh pr review <n> --approve` → `gh pr merge <n> --squash --delete-branch --match-head-commit <sha>`；使用 `GITHUB_TOKEN` 的 `github-actions[bot]` 实现“审批人与作者分离”；仓库已开启 `can_approve_pull_request_reviews=true`。
- 实测：
  - **PR #2** 起验证自动审批合并；**PR #10**（阻塞修复）同样由门禁批准合并；**#11–#15** 连续自动合并。
  - **PR Gate 运行记录**：截至 #15，`success` 运行 14 次（对应 #2–#15），另有 1 次 `skipped`（#1 的初始 PR / 条件不满足）；示例：PR #15 的 Gate run `51642744400` 于 18:20:48Z success → 18:21:01Z 输出 `Merged PR #15.`。
  - **审批证据**：`gh pr view 2..15 --json reviewDecision` → 全部 `APPROVED`；#1 因初始 PR 无 reviewDecision（CI 3/3 通过）。
  - **#14 门禁增强**：squash 提交标题改为 PR 标题（不再写 `merge: PR #n`）；该改动在 #14 合并后才生效（#14 自身仍为 `merge: PR #14 ...`），#15 是首个以 PR 标题作为 squash 提交信息的合并（`fix(ci): ... (#15)`）。
  - **#15 门禁增强**：合并后调用 `gh workflow run cd.yml --repo "$REPO" --ref main`，解决“`GITHUB_TOKEN` 合并 main 产生的 push 不触发 push 类 CD”的问题；并增加 `actions: write` 权限。手动 `gh workflow run cd.yml --ref main` 已验证成功（run `51642458374`）。
  - 注意：**#15 自身的合并运行使用的是合并前的旧门禁工作流**，故 #15 合入后暂时没有自动触发新的 CD run；新逻辑从下一次门禁合并（含本 PR）起生效，最终以 Actions 实际运行结果为准。

### 3.2 CI / CD 工作流

| 工作流 | 触发 | 内容 | 状态 / 证据 |
|---|---|---|---|
| `ci.yml` | `pull_request`、`push main`、手动 | Backend：MySQL 8.4 service → `mvn -B -ntp test` → 打包上传；Admin Web：`npm ci` → type-check → build（目录未交付时跳过）；Miniprogram：`validate-miniprogram.mjs`（未交付时跳过） | 15 个 PR 全部 3/3 SUCCESS；最终 main 全量 167 测试（本地复跑） |
| `pr-gate.yml` | `workflow_run`（CI 完成后） | 条件校验 → `gh pr review --approve` → `gh pr merge --squash --delete-branch --match-head-commit` → #15 起合并后 `gh workflow run cd.yml` | #2–#15 自动审批合并；Gate run 14 次 success；见 §3.1 |
| `cd.yml` | `push main`、`workflow_dispatch` | 构建/校验 jar、dist、小程序、deploy 交付物；构建并推送后端/管理端镜像到 GHCR（latest + sha）；配置 `DEPLOY_*` 时可选 SSH 部署 | 手动 dispatch run `51642458374` success（18:19Z）；全栈 compose 与镜像部署结果待 Lead 在 §6 补录 |

- 权限/设置（按 GIT_WORKFLOW）：`default_workflow_permissions=write`、`can_approve_pull_request_reviews=true`、`allow_auto_merge=true`、`allow_squash_merge=true`、`delete_branch_on_merge=true`；“`do-not-merge` 标签会跳过门禁”。

## 4. 分支与提交规范（实际示例）

```text
<type>(<scope>): <subject>       # Conventional Commits，中文动宾短语

feat(repair): 实现报修闭环状态机、SLA 扫描调度与通知审计
feat(billing): 实现账单查询、缴费登记、月度生成与逾期管理
feat(admin): 实现数据看板与 ECharts 可视化
feat(miniprogram): 实现公告与报修闭环页面
test(api): 新增跨模块 API 验收测试与闭环证据
test(fund): 覆盖大修基金公示、登记、对账与并发安全
fix(billing): 避免与 fund 模块的 MyBatis 类型别名冲突
fix(ci): PR 门禁合并后显式触发 CD 工作流
docs: 补充需求验收矩阵与系统架构设计
docs: 补充 Git 分支规范与 PR 自动门禁说明
chore(deploy): 增加 podman 全栈部署与性能压测脚本
```

- 分支命名：`feat/<scope>-<desc>`、`fix/<scope>-<desc>`、`docs/<scope>-<desc>`、`test/<scope>-<desc>`、`chore/<scope>-<desc>`。
- 每个 PR 2–6 个原子提交（示例：#9 repair 为 3 个提交；#11 admin-core 为 4 个；#12 miniprogram 为 5 个；#8 billing 为 3 个）；提交信息可直接映射交付内容。
- 每个 PR 描述都包含：变更内容、验收要点、自测记录、关联任务（`task-n`）；E2E/测试数据引用真实命令与结果。
- 合并策略：squash；合并后远程分支自动删除；`main` 保持线性可追溯（PR 编号 + 标题进提交信息）。

## 5. 关键集成事件与复盘

### 5.1 MyBatis 类型别名 `BuildingRef` 冲突（#6 + #8 → main 红 → #10 修复）

- **时间线**：02:01 #8 billing 合并（新增 `billing.dto.BuildingRef`、`UserRef`）→ 02:02 #9 repair 合并 → 合并后的 main 后端测试启动失败：`The alias 'BuildingRef' is already mapped to the value 'com.community.property.fund.dto.BuildingRef'.`（#6 fund 已有 `fund.dto.BuildingRef`）。
- **为什么 CI 没拦住**：#8 的 CI 基于合并前的 main（尚未含 #6 的 fund 模块），单分支全绿；#6 与 #8 分别通过后，在整合 main 才出现简单类名冲突。是典型的**并行分支集成的“语义合并冲突”**，不是代码文本冲突。
- **修复**：PR #10（`fix/billing-alias-conflict`）仅重命名 billing 侧 `BuildingRef → BillingBuildingRef`、`UserRef → BillingUserRef` 并同步引用；无表/接口/字段变更。修复后全量 **167 tests, 0 failures, 0 errors**（#10 PR 记录；本文档在 `478e1f5` 复跑再次确认）。全仓简单类名重复检查 0 组。
- **教训与改进**：
  1. **模块 CI 绿 ≠ 集成绿**：多个后端 PR 并行合并时，合并后必须立刻跑一次全量 `mvn test`（Lead 负责）；理想做法是 merge queue / 每次合并后自动 post-merge 全量回归。
  2. **MyBatis 自动别名的全局性**：`mybatis.type-aliases-package` 按简单类名注册；新增 DTO 应带模块前缀（如 `Billing*`），或改用显式 `@Alias`/缩小扫描包。
  3. **把“简单类名重复检查”做成 CI 静态检查**（如扫描 `com.community.property` 下同名类），把集成问题左移。
  4. 并行合并需谨慎排序：如果两个 PR 新增同名类风险高，应 rebase 最新 main 后重跑 CI 再合并（本次为凑时间窗口先后 squash，暴露了该缺口）。

### 5.2 QA API 验收首轮 7 个失败（测试脚本口径，不是业务缺陷）

- 首轮 `acceptance.mjs` 有 7 个失败：`processDeadline` 秒级相等被误判未重置、手动升级选了小区 2 的 `#6`（不通知 staff1）、金额 cents 二次换算、误要求业主收到“退回”通知（契约无）、`/actuator/health` 误拼到 `/api` 下等。
- 逐条对照 `docs/API.md` 与种子后修正脚本断言（例如手动升级改用 `#3`、`processDeadline` 改为“≥ 上次 + 距当前约 720 分钟”；`/actuator/health` 在根路径），再跑 107/107 全绿。
- 复盘：**验收脚本的期望应以契约 + 种子为准，而不是任务说明里的口口相传数字**（例如每账期账单实际是 10 张，不是 20）；首轮失败先判定是脚本校准还是业务缺陷，记录证据再改。

### 5.3 其他事件

| 事件 | 处置 | 结果 |
|---|---|---|
| 管理端 core 与页面代理的依赖 | core（#11）先交付路由、占位页、布局与共享 API/组件，admin-community / admin-ops 直接从占位文件替换；`admin-web/README.md` 写清接续约定 | core 已合并；页面 PR 进行中（顺序依赖导致页面晚于其他模块） |
| 小程序 DevTools 无法无人值守编译 | 尝试 CLI/授权失败后，改为静态校验 + 真实 8080 页面级 harness；在 PR/README 明确写“编译级验证未完成”并给人工复验步骤 | 已如实记录，未夸大；人工步骤见 MINIPROGRAM.md |
| 文档/种子数字不一致 | PR #5 发现 API §10 示例与 V2 seed 不符；#3 修正表数量（21 张）；本 PR 按 seed 重写 §10 示例并加注“操作后变化” | 文档与实现/种子对齐 |
| 截图与演示数据 | admin-core 截图在临时目录；QA UI 统一生成 `docs/screenshots/admin-*.png`；联调写入演示库需重置 | 截图由 QA UI 归档；DEMO 提供重置流程 |
| #14 合并后 CD 未触发 | 平台限制：GITHUB_TOKEN 合并的 push 不触发 push 类 workflow；#15 显式 `gh workflow run cd.yml` | #15 已合并；手动 dispatch 成功；新逻辑从下一次门禁合并起生效，待验证 |
| 汇总数字与文档漂移 | 文档以 seed 快照为基线并标注“操作后变化”；测试/验收以实际库状态为准 | 验收人先重置再对照 §1.3 快照 |

## 6. 质量结果摘要（定稿时）

| 维度 | 结果 | 来源 |
|---|---|---|
| 后端集成测试 | **167 / 167**（0 failures / 0 errors，BUILD SUCCESS，28.4 s） | 本文档在 `478e1f5` 复跑；TEST_REPORT §2 |
| 跨模块 API 验收 | **107 / 107 场景，2233 断言，0 失败**；395 响应包装校验 | QA `66ee287`；本次 `478e1f5` 复跑（`MY1W09IBXW`）；TEST_REPORT §3 |
| 小程序静态校验 | 通过：16 页面 · 8 组件 · 27 JSON · 33 JS · 24 WXML · 25 WXSS · 10 图标 | 本次复跑；TEST_REPORT §4 |
| 小程序页面级 harness | 110 项 + 14 项分页/工作台专项通过 | PR #12；`miniprogram/README.md` |
| 管理端核心 | type-check/build 通过；真实登录/看板 12 图/权限/响应式 Playwright 通过 | PR #11；`admin-web/README.md` |
| 管理端业务页面 | 进行中（task-10/11 未合入） | 任务看板；本报告 §5.2 |
| UI E2E / 500 并发 / 全栈 Compose | **待 Lead 执行后补充** | TEST_REPORT §6 |
| 小程序 DevTools 编译 | 未完成（环境限制，人工待办） | PR #12；MINIPROGRAM §8 |
| 缺陷 | 1 个阻塞缺陷（`BuildingRef`）已修复；无未关闭阻塞缺陷 | TEST_REPORT §7 |

## 7. 复盘与后续改进

**做得好的**

1. **契约先行**（PR #1 冻结 API）让 6 个后端、管理端、小程序、QA、文档 10+ 工作线可以真正并行，字段/状态机/权限矩阵对齐成本低。
2. **worktree + 独立分支 + 独立测试库 + 写作用域** 避免了同文件覆盖和 Flyway clean 互踩；任务看板让 owner、验收点、测试库一目了然。
3. **小 PR + 提交规范 + 自动门禁**：15 个 PR 全部 CI 通过并自动审批合并，单个 PR 可回滚/可追溯；`gh` 门禁从 #2 起持续验证。
4. **QA 跨模块真实 HTTP 验收** 与后端 MockMvc 测试互补，覆盖了跨模块一致性（Dashboard 与原始列表、通知/审计、并发缴费）——单模块测试发现不了的集成问题。
5. **如实记录限制**：DevTools 编译未完成、性能待 Lead、页面进行中等问题没有被“包装成通过”，便于 Lead 做最终判断。

**待改进 / 下一步**

1. **合并后集成回归自动化**：合并后跑全量后端测试（merge queue 或 post-merge 工作流）；在 CI 中加“简单类名重复检查”。本次 `BuildingRef` 是真实教训。
2. **把验收测试纳入 CI**：`tests/api` 当前按分工未改 `.github`，由 QA/Lead 本地跑；后续可在 CI 增加独立 job（e2e 库 + 18082）或在 merge 后自动跑。
3. **E2E / 性能 / 全栈 compose 落库**：Lead 执行后补 `TEST_REPORT.md` §6（UI E2E、p95/p97.5、500 并发 p50/p95/p97.5/p99/max、吞吐、错误率、Compose 结果）；把 e2e 脚本纳入 `tests/e2e/`，让结果可复跑。
4. **管理端页面合入与复验**：task-10/11 合入后补页面 Playwright、截图（QA UI `admin-*.png`）与最终验收；后续管理端大模块可在 core 合并前并行开发 API/页面（用 mock 或约定 compose），减少串行等待。
5. **微信开发者工具人工验收**：把 MINIPROGRAM.md §6/§10 作为验收清单；后续可研究 DevTools 自动化 CLI（需服务端口/授权）或 miniprogram-automator。
6. **演示库一键重置脚本**：当前按 DEPLOYMENT §5.1 手工 DROP+重启；可封装 `scripts/reset-demo-db.sh`（注意安全确认），并作为演示前固定步骤。
7. **文档数值单一来源**：Dashboard 示例、截图、测试报告都用“seed 快照 + 生成日期 + 操作后变化”标注；后续可加 `scripts/seed-snapshot` 自动生成快照避免手工漂移。
8. **截图与验收证据**：统一由 QA UI 归档 `docs/screenshots/`，并由 Lead 在最终复核时确认引用文件存在；README/DEMO 只引用已承诺文件名。

---

## 8. 参考

- [GIT_WORKFLOW.md](GIT_WORKFLOW.md) · [DEVELOPMENT.md](DEVELOPMENT.md) · [TEST_REPORT.md](TEST_REPORT.md) · [DEMO.md](DEMO.md) · [MINIPROGRAM.md](MINIPROGRAM.md)
- 仓库 PR 列表：<https://github.com/juanmao3147/property-services/pulls?q=is%3Apr>
- Actions：<https://github.com/juanmao3147/property-services/actions>
- 关键 PR：#1 基础平台、#5 看板、#6 基金、#8 账单、#9 报修、#10 别名修复、#11 管理端 core、#12 小程序、#13 API 验收、#14 部署/压测、#15 门禁触发 CD。

> 数据截至 2026-12-25（Asia/Shanghai）文档定稿；`task-10` / `task-11`、本 PR 与 Lead 的 E2E/性能/Compose 复验在后续完成后由 Lead 更新。
