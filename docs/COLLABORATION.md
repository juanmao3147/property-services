# 多代理协作记录

> 本文记录本项目如何用 **Lead + 多子代理 + 独立 git worktree + 任务看板 + 接口契约冻结 + 小 PR + CI/自动门禁** 完成「小区物业便民服务系统」。
> 定稿基线：`main` @ `4945b9b`（2026-12-25，PR #1–#23 已合入：全部后端模块、管理端核心与业务页面、小程序、QA API/E2E、性能优化、部署/CD、截图与最终验收证据）；本 PR #24 为 `docs/devtools-verification`，补充微信开发者工具编译级验收记录。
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
| admin-community | task-10 | 管理端公告、小区/楼栋/房屋、住户页面（5 页面 + 自测 57 项） | `feat/admin-community-pages` · #20 | ✅ 已合并（02:32） |
| admin-ops | task-11 | 管理端报修、诉求、费用、基金、审计页面（5 页面 + 4 Tab） | `feat/admin-ops-pages` · #21 | ✅ 已合并（02:33） |
| miniprogram | task-8 | 微信原生小程序（16 页面 / 8 组件） | `feat/miniprogram-owner` · #12 | ✅ 已合并 |
| qa-api | task-9 | 跨模块 API 验收（107 场景 / 2233 断言） | `test/api-acceptance` · #13 | ✅ 已合并 |
| qa-ui | task-13 | 管理端 Playwright E2E（19 条）+ 19 张截图 + 页面耗时 | `test/ui-e2e-screenshots` · #22 | ✅ 已合并（02:43） |
| docs-final | task-12 | TEST_REPORT、DEMO、MINIPROGRAM、COLLABORATION、API §10 修正、README | `docs/acceptance-and-collaboration` · #16 | ✅ 已合并 |
| Lead（部署） | — | podman 全栈部署、CD、500 并发压测脚本 | `chore/podman-deploy` · #14 | ✅ 已合并 |
| Lead（CI 修复） | — | PR 门禁合并后显式触发 CD | `fix/pr-gate-trigger-cd` · #15 | ✅ 已合并 |
| Lead（性能） | — | Dashboard 短 TTL 缓存 + SWR；500 并发尾延迟优化 | `perf/dashboard-cache` · #17 | ✅ 已合并 |
| Lead（部署加固） | — | compose 独立数据卷 | `fix/compose-volume-isolation` · #18 | ✅ 已合并 |
| Lead（门禁修复） | — | 放行 `perf/*`、`ci/*` 分支 | `fix/pr-gate-allow-perf` · #19 | ✅ 已合并 |
| Lead（最终验收） | — | E2E/性能/Compose 证据、TEST_REPORT/README/协作记录最终更新 | `docs/final-evidence` · #23 | ✅ 已合并（02:46） |
| Lead（DevTools 验收） | — | 用户登录 DevTools/授权屏幕录制后，以「测试号」+ `miniprogram-automator` 完成 16 页/3 角色编译级验收、20 张截图与报告 | `docs/devtools-verification` · 本 PR #24 | 本 PR |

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
| docs-final | `.worktrees/docs-final` | `docs/acceptance-and-collaboration` · #16 | 只读代码与测试结果；测试复跑用 `property_services_test_docs` |
| qa-ui | `.worktrees/qa-ui` | `test/ui-e2e-screenshots` · #22 | `property_services_ui` / 18084 后端 + 4184 preview（独立，不碰演示库） |
| 性能（Lead） | `.worktrees/lead-perf` | `perf/dashboard-cache` · #17 | `property_services_perf` / 18081 |
| Lead 收尾 | `.worktrees/lead-*` | #18 #19 等 | 文档/部署/集成验证 |

- **禁止跨 worktree 写冲突**：`docs/DEVELOPMENT.md` §7 明确每个工作线的文件归属；如需改他人文件，先在 PR 描述说明并由 Lead 协调。
- **独立测试库**：test profile 会 Flyway `clean + migrate`，共享库会互相清库；各后端工作线一律用 `DB_NAME=<自己的库>` 跑测试。Lead/QA 使用 `property_services_test_qa` / `property_services_e2e`。
- **不占用演示端口**：子代理不占 8080 / 5173 / 4173；本地自测用 5180+ 或 18082 等独立端口，测完停止。
- **演示库保护**：演示库 `property_services` 的写入式联调（小程序 harness 等）在 PR 中明确记录，演示前需重置（[DEMO.md](DEMO.md) §1.2）。

### 1.2 任务看板

- 共享任务看板共 13 个任务：`task-1` … `task-13`（含 QA UI task-13）；包含 `subject`、`description`（目标、交付、测试库、验收）、`writeScopes`、`owner`、`blockedBy` 等。
- 流程：`team_task_get` → 以 revision `claim` → 在 worktree 执行 → 本地自测 → 提交/推送/开 PR → 报告 Lead → `complete`。Lead 创建任务并分派；未认领的 ready 任务可由子代理认领。
- 任务 → PR 对应关系见 §1 表：task-1→#7、task-2→#9、task-3→#4、task-4→#8/#10、task-5→#6、task-6→#5、task-7→#11、task-8→#12、task-9→#13、task-10→#20、task-11→#21、task-12→#16、task-13→#22；Lead 收尾工作对应 #17–#19、#23 与本 PR #24。全部任务已 complete。
- 依赖顺序：基础平台（PR #1）→ 契约/架构（#3）→ 各后端模块并行；管理端 core（#11）合并后，admin-community/admin-ops 再基于最新 main 创建分支替换占位页；QA API 验收等 billing/repair 等合并后在最新 main 上跑（#13 晚于 #8/#9）。

## 2. 接口契约与并行约定

1. **契约先冻结**：PR #1 冻结 `docs/API.md` v1.0（统一响应、错误码、分页、日期金额、各模块路径/字段/状态机/权限）；所有后端/管理端/小程序/测试以 `docs/API.md` 为准。
2. **不私改契约**：字段/路径/权限有疑问先反馈 Lead；模块实现与契约的偏差（如可选参数、`buildings` 过滤口径）在 PR 描述中列明，并由 Lead 决定是否同步文档。PR #6 `POST /api/fund/reconcile` 增加可选 `communityId`（向后兼容）、PR #7 `/api/users/options` 仅返回启用用户，均在当时 PR 说明；docs #16 在 API.md 对应位置补充了备注。
3. **API 第 10 节示例口径**：PR #5 发现示例与 V2 seed 不一致；docs #16 按真实 seed 重写 §10 示例并加注“示例为 seed 快照，业务操作后会变化”；后端实现（PR #5）本来就是按 seed + 公式计算，未改实现。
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
| 16 | docs: 测试报告、演示脚本、小程序指南与协作记录 | `docs/acceptance-and-collaboration` | TEST_REPORT/DEMO/MINIPROGRAM/COLLABORATION/API §10/README（6 文件） | 3/3 · APPROVED | 02:27 · `8dc66c3` |
| 17 | perf(dashboard): 短 TTL 缓存与异步刷新保障 500 并发尾延迟 | `perf/dashboard-cache` | Dashboard 3s TTL + single-flight + SWR；p97.5 812ms / max 2575ms | 3/3 · APPROVED（#19 放行后） | 02:33 · `10743ac` |
| 18 | fix(deploy): 全栈 compose 使用独立数据卷避免影响开发库 | `fix/compose-volume-isolation` | compose 独立卷 `property-services-compose-mysql-data` | 3/3 · APPROVED | 02:28 · `0ca106d` |
| 19 | fix(ci): PR 门禁放行 perf/ci 分支并补充规范说明 | `fix/pr-gate-allow-perf` | allowlist + GIT_WORKFLOW | 3/3 · APPROVED | 02:31 · `bfd660d` |
| 20 | feat: 管理端公告、基础信息与住户账号页面 | `feat/admin-community-pages` | 5 页面 + api/types；自测 57 项 | 3/3 · APPROVED | 02:32 · `37a7410` |
| 21 | feat: 管理端报修、诉求、费用、基金与审计页面 | `feat/admin-ops-pages` | 5 页面 + 4 Tab + api/types；自测全链路 | 3/3 · APPROVED | 02:33 · `a1c1946` |
| 22 | test: 管理端 Playwright 端到端验收与页面截图 | `test/ui-e2e-screenshots` | tests/e2e 19 条 + docs/screenshots 19 张 + 耗时/汇总脚本 | 3/3 · APPROVED | 02:43 · `d8bb6f2` |
| 23 | docs: 最终验收证据（E2E、500 并发、Compose、CD）与文档定稿 | `docs/final-evidence` | TEST_REPORT/README/COLLABORATION/REQUIREMENTS/ARCHITECTURE/DEPLOYMENT + docs/performance | 3/3 · APPROVED | 02:46 · `4945b9b` |
| 24 | docs: 微信开发者工具编译级验收与小程序截图 | `docs/devtools-verification` | 16 页/3 角色验收报告 + 20 张小程序截图 + README/TEST_REPORT/MINIPROGRAM/协作记录更新 | CI + 门禁 | — |

- **已合并 PR #1–#23**（本 PR #24 为 DevTools 验收证据）：CI 启用 job 均为 **Backend · Maven test / Admin Web · Build / Miniprogram · Static check 三项 SUCCESS**；#2–#23 共 22 个 PR 均经 PR Gate 自动 `APPROVED` 并合并（#1 为初始 PR，人工合并；#17 因 allowlist 先被跳过，#19 修复后重跑 CI 由门禁合并；#23 在 02:46 自动合并为 `4945b9b`）。
- 提交历史形态：`#1` 为初始合并；`#2–#14` 的 squash 提交信息为 `merge: PR #n ...`；#14 修改门禁后，自 **#15** 起 squash 标题沿用 PR 标题（如 `fix(ci): PR 门禁合并后显式触发 CD 工作流 (#15)`）；`#16–#22` 全部为 Conventional Commits 风格（如 `perf(dashboard): ... (#17)`、`feat: 管理端... (#20)`）。
- **全部交付工作线已合入**：管理端业务页面（#20/#21）、E2E 与截图（#22）、性能优化（#17）、Compose 卷隔离（#18）、门禁修复（#19）、文档（#16）均在最终 main；无“占位页/进行中”遗留。

### 3.1 自动审批门禁实测证据

实现见 [`.github/workflows/pr-gate.yml`](../.github/workflows/pr-gate.yml) 与 [GIT_WORKFLOW.md](GIT_WORKFLOW.md) §4：

- 触发：`workflow_run`（CI 完成）；条件：PR 来自本仓库、base=main、非草稿、CI 结论 success、分支命名合规（`feat/fix/chore/docs/test/refactor/perf/ci`）、无 `do-not-merge` 标签。
- 动作：`gh pr review <n> --approve` → `gh pr merge <n> --squash --delete-branch --match-head-commit <sha>` → `gh workflow run cd.yml --ref main`；使用 `GITHUB_TOKEN` 的 `github-actions[bot]` 实现“审批人与作者分离”；仓库已开启 `can_approve_pull_request_reviews=true`。
- 实测：
  - **PR #2** 首次验证自动审批合并；**#4–#16、#18、#20–#22** 连续由门禁自动审批并 squash 合并；最终 #22 合并提交 `d8bb6f2`（02:43 +08）。
  - **#17（perf/dashboard-cache）**：CI 全绿，但分支前缀 `perf/` 不在旧 allowlist，Gate 跳过；**#19** 放行 `perf/*`、`ci/*` 后重跑 #17 CI（attempt 2）→ 新门禁自动 `APPROVED` 并合并（`10743ac`）。该案例验证了门禁分支规则与可恢复性。
  - **#10（BuildingRef 阻塞修复）**、**#18（Compose 卷隔离）**、**#19（门禁修复）** 等修复型 PR 同样通过门禁自动合并并触发 CD。
  - **审批证据**：`gh pr view 2..22 --json reviewDecision` → 全部 `APPROVED`（#1 初始 PR 无 reviewDecision，手动合并）。
  - **门禁增强链**：`#14` squash 标题改为 PR 标题；`#15` 合并后显式 `gh workflow run cd.yml` + `actions: write`；`#19` 放行 `perf/*`、`ci/*`；#15 后合并的 #16/#18/#20/#21/#22 均由新门禁自动触发 CD 并 success。
  - **注意**：`#15` 自身合并仍由旧门禁工作流执行，其新触发逻辑从下一次门禁合并（#16）起生效（#16 合并后 CD run `51643766067` success）。`do-not-merge` 标签仍可人工暂停门禁。

### 3.2 CI / CD 工作流

| 工作流 | 触发 | 内容 | 状态 / 证据 |
|---|---|---|---|
| `ci.yml` | `pull_request`、`push main`、手动 | Backend：MySQL 8.4 service → `mvn -B -ntp test` → 打包上传；Admin Web：`npm ci` → type-check → build（目录未交付时跳过）；Miniprogram：`validate-miniprogram.mjs`（未交付时跳过） | #1–#22 全部 PR 启用 job SUCCESS；最终 main 全量 167 测试（本地复跑） |
| `pr-gate.yml` | `workflow_run`（CI 完成后） | 条件校验 → `gh pr review --approve` → `gh pr merge --squash --delete-branch --match-head-commit` → #15 起合并后 `gh workflow run cd.yml` | #2 起自动审批合并；#17 经 #19 allowlist 修复后合并；#22 自动合并 `d8bb6f2`；见 §3.1 |
| `cd.yml` | `workflow_dispatch`（PR Gate 合并后触发；人工 push main 仍为 push 触发） | 构建/校验 jar、dist、小程序、deploy 交付物；构建并推送后端/管理端镜像到 GHCR（latest/main/sha）；配置 `DEPLOY_*` 时可扩展 SSH 部署 | 最终 main `a1c1946` run `51644714107` 三 job 全绿（release bundle + 两镜像）；#16/#18/#20/#21/#22 自动触发链 success；镜像 tag `:latest/:main/:sha-a1c1946` |

- 权限/设置（按 GIT_WORKFLOW）：`default_workflow_permissions=write`、`can_approve_pull_request_reviews=true`、`allow_auto_merge=true`、`allow_squash_merge=true`、`delete_branch_on_merge=true`；“`do-not-merge` 标签会跳过门禁”。CI 不自动运行 `tests/api` 与 `tests/e2e`（独立库/Chrome 环境，本地一键脚本验收）；CD 的最后一步为 GHCR 交付物，真实主机 SSH 部署未配置。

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
| 管理端 core 与页面代理的依赖 | core（#11）先交付路由、占位页、布局与共享 API/组件，admin-community / admin-ops 直接从占位文件替换；`admin-web/README.md` 写清接续约定 | core #11 已合入；页面 #20/#21 随后合入，QA UI E2E 复验通过 |
| 小程序 DevTools 曾无法无人值守编译 | 先前无人值守会话无法完成登录/授权 → 如实记录并先用静态校验 + 页面级 harness；**用户登录并授予屏幕录制后**（02:56–03:02）以「测试号」导入 + `cli auto` + `miniprogram-automator` 完成 16/16 页面、3 角色编译级验收（0 error/0 exception；2 类非阻塞 warning） | **已关闭**；报告 [MINIPROGRAM_DEVTOOLS_VERIFICATION.md](MINIPROGRAM_DEVTOOLS_VERIFICATION.md)，20 张截图 |
| 文档/种子数字不一致 | PR #5 发现 API §10 示例与 V2 seed 不符；#3 修正表数量（21 张）；docs #16 按 seed 重写 §10 示例并加注“操作后变化” | 文档与实现/种子对齐 |
| 截图与演示数据 | QA UI 统一生成并联调真实页面，归档 19 张到 `docs/screenshots/`；截图来自独立 UI 库（含验收新增数据）；联调写入演示库需重置 | 截图由 QA UI 归档；DEMO 提供重置流程 |
| #14 合并后 CD 未触发 | 平台限制：GITHUB_TOKEN 合并的 push 不触发 push 类 workflow；#15 显式 `gh workflow run cd.yml` | #15 已合并；#16/#18/#20/#21/#22 合并后 CD 自动触发并 success；最终 run `51644714107` 三 job 全绿 |
| QA UI E2E 首轮 4 失败（05/07/08/10） | 断言文案/空格、waitForResponse 时序、非 filterable select 点击方式、手动 newContext 缺 baseURL；均为测试脚本问题，非产品缺陷 | 修复后 19/19 通过、0 console error（runId `e2emy1wmttu`） |
| 首轮 500 并发 max 7414ms 未达高峰 ≤5s | 定位 Dashboard 24 条聚合 SQL；#17 短 TTL + single-flight + SWR；#19 放行 perf 分支 | 复测 p97.5 812.34ms / max 2575.48ms / 0 错误；高峰场景通过 |
| 全栈 Compose 原与开发库共用卷名 | #18 独立卷 `property-services-compose-mysql-data`；最终 main 复测 3 容器/代理/登录/看板通过 | 已关闭 |
| 汇总数字与文档漂移 | 文档以 seed 快照为基线并标注“操作后变化”；测试/验收以实际库状态为准 | 验收人先重置再对照 §1.3 快照 |

## 6. 质量结果摘要（定稿）

| 维度 | 结果 | 来源 |
|---|---|---|
| 后端集成测试 | **167 / 167**（0 failures / 0 errors，BUILD SUCCESS） | TEST_REPORT §2 |
| 跨模块 API 验收 | **107 / 107 场景，2233 断言，0 失败**；395 响应包装校验 | QA `66ee287`、`a1c1946` 前复跑；TEST_REPORT §3 |
| 小程序静态校验 | 通过：16 页面 · 8 组件 · 27 JSON · 33 JS · 24 WXML · 25 WXSS · 10 图标 | TEST_REPORT §4 |
| 小程序页面级 harness | 110 项 + 14 项分页/工作台专项通过 | PR #12；`miniprogram/README.md` |
| 管理端核心 | type-check/build 通过；真实登录/看板 12 图/权限/响应式 Playwright 通过 | PR #11；`admin-web/README.md` |
| 管理端业务页面 | 5 + 5 页面/4 Tab 全部合入；admin-community 57 项、admin-ops 全链路自测；build/CI 通过 | PR #20/#21；TEST_REPORT §5.2 |
| UI E2E（Playwright） | **19/19 通过**，0 console error，81.7s；页面跳转 p97.5 **344.5ms** / max 362ms；登录→看板 p50 390.2ms；19 张截图 | PR #22；`tests/e2e/`；TEST_REPORT §6.1 |
| 500 并发压测 | **通过**：p97.5 812.34ms / p99 1062.29ms / max 2575.48ms / 0 错误 / 1439.18 req/s；高峰场景 p97.5 854.38ms / max 2044.19ms | Lead；`docs/performance/`；TEST_REPORT §6.2 |
| 全栈 Compose + CD | 3 容器运行，Nginx/API/登录/看板 200；CD run `51644714107` 三 job success；GHCR 镜像 | TEST_REPORT §6.3 |
| 微信开发者工具编译级验收 | **通过**：16/16 页面、owner1/staff1/admin 三角色、0 error/0 exception、2 类非阻塞 warning；20 张截图 | PR #24；[MINIPROGRAM_DEVTOOLS_VERIFICATION.md](MINIPROGRAM_DEVTOOLS_VERIFICATION.md) |
| 缺陷 | 1 个阻塞缺陷（`BuildingRef`）已修复并回归；首轮 perf 尾延迟通过 #17 优化达标；无未关闭阻塞缺陷 | TEST_REPORT §7 |

## 7. 复盘与后续改进

**做得好的**

1. **契约先行**（PR #1 冻结 API）让 6 个后端、管理端、小程序、QA、文档 13 个工作线真正并行，字段/状态机/权限矩阵对齐成本低。
2. **worktree + 独立分支 + 独立测试库 + 写作用域** 避免了同文件覆盖和 Flyway clean 互踩；任务看板让 owner、验收点、测试库一目了然。
3. **小 PR + 提交规范 + 自动门禁**：PR #1–#23 全部经 CI 与 `gh` 自动审批合并（#1 初始 PR 除外），#15 起自动触发 CD，最终 main 可追溯到每个工作线；#17 的 allowlist 问题也通过 #19 修复验证了可恢复性。
4. **QA 跨模块真实 HTTP 验收 + UI E2E** 与后端 MockMvc 测试互补：覆盖 Dashboard 一致性、通知/审计、并发缴费、真实页面交互与页面耗时；发现的问题均为测试/口径问题，无产品缺陷。
5. **性能优化以实测驱动**：首轮 500 并发发现 Dashboard 尾延迟 7.4s，定位 24 条聚合 SQL；PR #17 用 3 秒 TTL + single-flight + SWR 将 p97.5 降到 812ms、max 2575ms，吞吐 770.9→1439.2 req/s。
6. **如实记录限制**：先如实记录 DevTools 编译未完成并用静态校验+页面 harness 兜底；用户登录授权后补齐编译级验收（16 页/3 角色、0 error/0 exception、2 类非阻塞 warning）。真实微信登录/订阅未联调、图片上传/真实支付未接入等仍明确写入报告与 README，未包装成“全部通过”。

**收尾时已落实的改进**

- 合并后集成回归：`BuildingRef` 事件后建立了合并后全量测试与简单类名校验；#17 后全量 167 测试复跑。
- 验收测试落库：`tests/api`（107 场景）、`tests/e2e`（19 条 + 截图 + 耗时）与 `tests/performance` 均可一键复跑；CI 保持后端/构建/静态检查，E2E/API/性能以独立库本地执行。
- 部署自动化：PR Gate 合并后自动触发 CD；compose 独立数据卷；全栈 Compose 与 GHCR 镜像交付均已实测。
- 文档数值一致性：API §10 示例按 seed 修正；README/TEST_REPORT/DEMO 标注 seed 与独立验收库/截图数据差异；性能原始 JSON 归档。
- 管理端页面合入：core 合并后两个页面代理并行交付，QA UI 独立 E2E 一次通过（首轮 4 个失败均为测试断言/时序，修复后 19/19）。

**后续建议**

1. **CI 纳入 E2E/API/性能（可选）**：为 `tests/api` 增加独立 MySQL service job；为 `tests/e2e` 配置 Playwright Chromium；为 `tests/performance` 增加定期/手动基准；或使用 merge queue 做合并后全量回归。
2. **微信端真机/真实微信联调**：DevTools 编译级验收（mock）已通过；上线前仍需配置真实 AppID/Secret/订阅模板，验证 `jscode2session`、订阅消息与真机预览。
3. **DevTools 自动化沉淀**：本次用 `cli auto` + `miniprogram-automator` 完成 16 页遍历；可把自动化脚本纳入仓库并作为小程序改动的验收回归（需 IDE 已登录/服务端口）。
4. **真实支付/图片**：接入微信支付、对象存储/图片上传；当前为模拟登记与 URL 字段预留。
5. **安全加固**：修改演示密码/DB 密码/JWT 密钥；HTTPS、生产 CORS 收紧；对公开基金公示的个人信息可按当地规定脱敏；定期备份与监控。
6. **容量复核**：在目标硬件与真实微信链路复测；可对 Dashboard 更长 TTL/Redis 缓存、列表查询进一步压测。
7. **演示库重置脚本**：封装 `scripts/reset-demo-db.sh`（带确认）并作为演示前固定步骤；文档已列手工命令。
8. **响应式与负向 UI 覆盖**：QA UI 当前 1440×900；可补 1280/移动端与空态/409/500 的 UI 断言（API 与页面代理已覆盖负向业务）。

## 8. 参考

- [GIT_WORKFLOW.md](GIT_WORKFLOW.md) · [DEVELOPMENT.md](DEVELOPMENT.md) · [TEST_REPORT.md](TEST_REPORT.md) · [DEMO.md](DEMO.md) · [MINIPROGRAM.md](MINIPROGRAM.md)
- 仓库 PR 列表：<https://github.com/juanmao3147/property-services/pulls?q=is%3Apr>
- Actions：<https://github.com/juanmao3147/property-services/actions>
- 关键 PR：#1 基础平台、#5 看板、#6 基金、#8 账单、#9 报修、#10 别名修复、#11 管理端 core、#12 小程序、#13 API 验收、#14 部署/压测、#15 门禁触发 CD、#16 文档、#17 看板性能、#18 compose 卷隔离、#19 门禁 allowlist、#20/#21 管理端业务页面、#22 E2E/截图、#23 最终验收证据、#24 DevTools 编译级验收（本 PR）。

> 数据截至 2026-12-25（Asia/Shanghai）文档定稿；`task-1`–`task-13` 全部完成；PR #1–#23 已合并，本 PR（#24）为 DevTools 编译级验收与小程序截图。
