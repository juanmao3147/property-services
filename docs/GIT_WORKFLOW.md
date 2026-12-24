# Git 工作流、分支规范与 PR 自动门禁

本项目采用 **主干保护 + 短生命周期特性分支 + 小步 PR + CI 门禁 + `gh` 自动审批合并** 的协作方式。多子代理并行开发时，每个工作线使用独立 `git worktree` 与分支，互不干扰。

## 1. 分支模型

| 类型 | 命名 | 用途 | 示例 |
|---|---|---|---|
| 主分支 | `main` | 始终可构建、测试通过、可演示 | — |
| 功能 | `feat/<scope>-<short-desc>` | 一个可独立验收的业务模块/页面组 | `feat/repair-closed-loop`、`feat/admin-web-core` |
| 修复 | `fix/<scope>-<short-desc>` | 缺陷修复 | `fix/bill-overdue-boundary` |
| 工程 | `chore/<scope>-<short-desc>` | 构建、CI、基建 | `chore/foundation-platform` |
| 文档 | `docs/<scope>-<short-desc>` | 文档/验收材料 | `docs/git-workflow` |
| 测试 | `test/<scope>-<short-desc>` | 仅测试/E2E/压测 | `test/e2e-acceptance` |
| 性能 | `perf/<scope>-<short-desc>` | 性能优化专项 | `perf/dashboard-cache` |
| 持续集成 | `ci/<scope>-<short-desc>` | 流水线/门禁调整 | `ci/pr-gate-trigger-cd` |

- `main` 受保护：禁止直接 push；所有变更必须通过 PR 合入（管理员也不直接提交）。
- 分支从最新 `origin/main` 创建，生命周期尽量 ≤ 1–2 天；合并后自动删除远程分支。
- 并行开发使用独立 worktree（位于 `.worktrees/<agent>`，不入库），避免在同一工作区切分支导致未提交改动相互覆盖。

## 2. Commit 规范（Conventional Commits）

```
<type>(<scope>): <subject>

[optional body]
```

- `type`：`feat`、`fix`、`docs`、`test`、`refactor`、`chore`、`ci`、`perf`。
- `scope`：`repair`、`appeal`、`billing`、`fund`、`dashboard`、`community`、`announcement`、`admin`、`miniprogram`、`ci`、`docs` 等。
- `subject` 用中文动宾短语，≤ 72 字符；一个提交只做一件事。
- 示例：
  - `feat(repair): 实现报修工单状态机与时间线`
  - `test(repair): 覆盖 SLA 超时提醒与升级幂等`
  - `feat(admin): 新增报修工单管理页`
  - `ci: 增加管理端构建与小程序静态校验`
  - `docs: 补充部署与验收报告`
- 每个 PR 建议拆成 2–6 个原子提交；禁止 `update`、`fix bug`、`wip` 之类无意义信息。
- 提交前确保不包含密钥、`.env`、`target/`、`node_modules/`、本地数据库/截图临时文件。

## 3. PR 规范

### 拆分原则

- 一个 PR 对应一个可独立验收的交付单元，尽量小；大模块拆多个 PR（如管理端拆为“核心/看板”“基础信息与公告页”“工单/诉求/费用/基金/审计页”）。
- 不跨工作线混改；不提交无关格式化。
- 后端业务 PR 自带集成测试；前端 PR 自带构建/自测截图说明；小程序 PR 通过静态校验。
- PR 变更建议 ≤ 30 个文件；必须包含：变更内容、交付范围、验收要点、自测记录、关联任务。

### PR 标题

与主要提交一致，如：`feat: 报修工单闭环与 SLA 超时升级`、`feat: 管理端 Web 核心、登录鉴权与数据看板`。

### 创建与检查

```bash
# 在 worktree 内，确认分支最新且本地测试通过
git status
git push -u origin <branch>
gh pr create --base main --head <branch> --title "..." --body "..."

# 查看 CI / 审查状态
gh pr checks <number> --watch
gh pr view <number> --json state,mergeable,reviewDecision,statusCheckRollup
```

## 4. CI 与 PR 自动审批门禁

### CI（`.github/workflows/ci.yml`）

在 `pull_request` 与 `push main` 触发：

1. **Backend · Maven test**：MySQL 8.4 service，执行 `mvn -B -ntp test`，打包并上传 jar。
2. **Admin Web · Build**：`npm ci`、`npm run type-check`、`npm run build`（目录尚未交付时自动跳过）。
3. **Miniprogram · Static check**：`node miniprogram/scripts/validate-miniprogram.mjs`（目录尚未交付时自动跳过）。

### 自动审批与合并（`.github/workflows/pr-gate.yml`）

- 触发器：`workflow_run`（CI 完成）。
- 条件：事件为 `pull_request`、CI 结论为 `success`、PR 来自本仓库、非草稿、base 为 `main`、分支符合命名（`feat/fix/chore/docs/test/refactor/perf/ci`）、无 `do-not-merge` 标签。
- 动作：使用 GitHub CLI（`gh`）以 `GITHUB_TOKEN` 执行：
  1. `gh pr review <n> --approve`（自动代码审批，说明 CI 通过 commit）；
  2. `gh pr merge <n> --squash --delete-branch --match-head-commit <sha>`（仅在 CI 通过的同一 head commit 上合并）。
- 依赖仓库 Actions 设置：`can_approve_pull_request_reviews=true`（已通过仓库 API 开启）。
- 如需人工暂停某个 PR：加标签 `do-not-merge`，门禁将跳过；移除后重新触发 CI 即可。
- 合并策略：squash merge；PR 编号与标题写入 main 的提交信息，保持线性、可追溯历史。
- 若 CI 失败：门禁不会审批/合并；提交修复后 CI 重新运行，通过后门禁自动继续。

### 为什么不是本地 `gh pr review`？

GitHub 不允许 PR 作者（同一账号）审批自己的 PR。由 GitHub Actions 的 `github-actions[bot]` 在 CI 通过后调用 `gh pr review --approve`，既满足“使用 gh 自动审批 PR”，也保证审批人与作者分离；随后由 `gh pr merge` 自动合并。仓库已开启 `can_approve_pull_request_reviews`。

### 需要的仓库设置

```bash
gh api --method PUT repos/<owner>/<repo>/actions/permissions/workflow \
  -f default_workflow_permissions=write -F can_approve_pull_request_reviews=true
gh api --method PATCH repos/<owner>/<repo> \
  -f allow_auto_merge=true -f allow_squash_merge=true -f delete_branch_on_merge=true
```

## 5. 多子代理并行协作

1. Lead 在 `main` 冻结基础平台/API 契约并合并基础 PR。
2. Lead 为每个工作线创建 worktree 与分支，并创建 Team 任务（含 write scopes 与测试库）。
3. 子代理在各自 worktree 完成任务、测试、提交、推送、创建 PR；不直接合并。
4. CI 通过与 PR 门禁自动审批/合并；Lead 审查风险、处理失败与契约变更。
5. 需要顺序依赖的页面工作线（管理端页面）在核心 PR 合并后，再从最新 `main` 创建 worktree 与分支。
6. 所有接口字段以 `docs/API.md` 为准；确需变更时由 Lead 更新契约后统一通知，禁止各分支私改。

## 6. 并行测试隔离

- 并行后端测试各自使用独立测试库（`property_services_test_<agent>`）；测试 profile 会 Flyway `clean + migrate`，不可共用同一库。
- 本地 MySQL 容器宿主机端口 3307（避免 3306 冲突）。
- 定时任务在 test profile 关闭，SLA/账单/逾期逻辑通过服务方法直接测试；演示运行环境才开启调度。

## 7. 合并后核对清单

- [ ] CI 所有已启用 job 为绿色（含新增前端/小程序 job）。
- [ ] PR 通过自动门禁审批并 squash 合并，远程分支已删除。
- [ ] `git pull --ff-only origin main` 后本地测试/构建可复现。
- [ ] 如涉及接口/表/种子变更，已同步 `docs/API.md`、迁移脚本与种子说明（不改已冻结 V1/V2）。
- [ ] 关键业务链路补充了 E2E 或集成测试。
- [ ] 验收证据（截图、测试报告）归档到 `docs/`。
