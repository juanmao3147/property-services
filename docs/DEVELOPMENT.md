# 开发协作指南（多子代理 / 多分支并行）

> 所有协作者必须先读 `docs/API.md`、本文件与 `README.md`。接口字段、路径、角色权限以 `docs/API.md` 为准；不可单方面修改契约。

## 1. 分支、提交与 PR 规范

- 主分支：`main`，禁止直接提交；所有变更通过 PR 合入。
- 分支命名：`feat/<scope>-<short-desc>`、`fix/<scope>-<short-desc>`、`chore/<scope>-<short-desc>`、`docs/<scope>-<short-desc>`、`test/<scope>-<short-desc>`。
  - 示例：`feat/repair-closed-loop`、`feat/admin-dashboard`、`feat/miniprogram-owner`、`feat/billing-fund`、`docs/acceptance`。
- 提交信息遵循 Conventional Commits，建议中文摘要：
  - `feat(repair): 实现报修闭环状态机与业主确认评价`
  - `feat(admin): 新增报修工单管理页与时间线`
  - `test(repair): 覆盖超时提醒与升级扫描`
  - `docs: 补充部署与验收说明`
- 每个 PR 尽量小且可独立交付：一个模块 / 一组页面 / 一份文档。一个 PR 建议 ≤ 30 个文件；大功能拆分为多个提交、多个 PR。
- PR 描述必须包含：变更内容、验收要点、自测记录、关联需求/任务编号。
- 所有 PR 由 CI 校验；CI 通过后由自动门禁（`.github/workflows/pr-gate.yml`，使用 `gh pr review --approve` + `gh pr merge`）审批并合并。禁止绕过门禁强推。
- 工作分支基于最新 `origin/main`。并行任务使用独立 `git worktree`（位于 `.worktrees/<agent>`，已 gitignore），不要在主工作区切分支。

## 2. 环境与数据库

- 工作区：`/Users/zzm/property-services`；子代理 worktree 由 Lead 创建于 `.worktrees/<name>`，每个 worktree 对应一个独立分支。
- MySQL 容器（podman）：容器名 `property-services-mysql`，**宿主机端口 3307**（宿主 3306 被其他服务占用，禁止使用），映射容器 3306。本地连接：`127.0.0.1:3307`。
  - 应用库：`property_services`，账号 `prop / proppass`。
  - 测试库：`dbadmin / dbadmin` 有全部权限；`prop` 也拥有各测试库权限。
- 每个工作线使用独立测试库，避免并行测试 Flyway clean 相互干扰：

| 工作线 | DB_NAME |
|---|---|
| 基础平台 / QA | `property_services_test_qa` |
| backend-community | `property_services_test_community` |
| backend-repair | `property_services_test_repair` |
| backend-appeal | `property_services_test_appeal`（若不存在请用 `property_services_test_repair` 以外的新库、运行前建库，或告知 Lead） |
| backend-billing | `property_services_test_billing` |
| backend-fund | `property_services_test_fund` |
| backend-stats | `property_services_test_stats` |
| frontend / miniprogram | 不直接连数据库 |

- 启动/重启本地 MySQL（Lead 负责；若连接失败先检查 `podman ps` 与 3307 端口）：

```bash
podman ps --format '{{.Names}} {{.Status}} {{.Ports}}'
podman exec property-services-mysql mysql -h127.0.0.1 -udbadmin -pdbadmin -e 'SELECT NOW();'
```

- 测试 profile 会执行 Flyway `clean + migrate`（仅 test profile）；不要在生产/演示库跑测试。
- **禁止修改已冻结的迁移文件 `V1__init_schema.sql`、`V2__seed_demo.sql`**（改动会破坏 Flyway 校验与并行分支）；若确需变更表/种子，新建 `V3__...sql` 并在 PR 中说明。
- 表结构与种子见 `backend/src/main/resources/db/migration/`；演示账号密码统一 `Prop@123`。

### 常用命令

后端（在 `backend/` 下）：

```bash
DB_NAME=property_services_test_repair mvn -B -ntp test          # 跑全部后端测试（独立库）
DB_NAME=property_services_test_repair mvn -B -ntp -Dtest=XxxTest test
mvn -B -ntp -DskipTests package                                 # 打 jar
mvn -B -ntp spring-boot:run                                     # 本地启动（默认 8080 端口，需应用库）
```

> 各子代理只在测试中运行应用，不要占用 8080 / 4173 / 5173 等 Lead 的演示端口。如确需起服务，使用不冲突的端口（如 18081）并尽快停止。

管理端 Web（在 `admin-web/` 下）：

```bash
npm ci                # 首次或 lockfile 变化
npm run dev -- --port 5175
npm run build
npm run type-check
```

微信小程序（在 `miniprogram/` 下）：由小程序任务自建 `scripts/validate-miniprogram.mjs` 静态校验并用本机微信开发者工具手动验证；在 PR 中写明结果。

## 3. 后端基础平台（已在 main）

包根：`com.community.property`

| 组件 | 位置 | 说明 |
|---|---|---|
| 统一响应 | `common.api.ApiResponse` / `PageResult` | `ApiResponse.ok(data)`、`ApiResponse.ok()`；错误由异常处理器包装 |
| 业务异常 | `common.exception.BusinessException` | `badRequest/forbidden/notFound/conflict`；HTTP 状态与 code 一致 |
| 全局异常 | `common.exception.GlobalExceptionHandler` | 参数校验、重复键、403、500 统一 JSON |
| 标签映射 | `common.constant.LabelMaps` | 报修/诉求/账单/公告等中文标签 |
| 认证 | `security.AuthController/AuthService` | `/api/auth/login`、`/wechat-login`、`/me`、`/logout` |
| 当前用户 | `security.SecurityUtils` / `LoginUser` | `SecurityUtils.currentUser()`、`currentUserId()`、`hasRole("ADMIN")`；`LoginUser` 有 id/username/realName/communityId/roles |
| 权限 | `@PreAuthorize("hasRole('ADMIN')")`、`hasAnyRole('STAFF','ADMIN')` | 已在 `SecurityConfig` 启用方法级安全；无权限返回 403 JSON |
| 审计 | `audit.annotation.Audit` + `audit.aspect.AuditAspect` + `audit.service.AuditService` | Controller 写方法加 `@Audit(action="…", resourceType="…", summary="…")`；定时任务用 `auditService.recordSystem(...)` |
| 消息 | `notification.service.NotificationService` | `sendToUser/sendToUsers/sendToRole/sendToRoles/sendToOwners/sendToStaffAndAdmins` |
| 微信推送 | `notification.service.WeChatPushService` | 由 NotificationService 自动调用；mock 返回 `MOCK`，真实配置见 API 文档 |
| 日期格式 | `common.config.JacksonConfig` | 全局 `LocalDateTime` → `yyyy-MM-dd HH:mm:ss`，`LocalDate` → `yyyy-MM-dd`，无需手写格式注解 |
| 测试基类 | `src/test/.../support/IntegrationTestSupport` | `extends IntegrationTestSupport`；`tokenFor("admin")`、`bearer("owner1")`、`mockMvc`、`objectMapper`、`body(result)` |
| 集成测试配置 | `src/test/resources/application-test.yml` | 读取 `DB_NAME`（默认 `property_services_test`）；Flyway clean+migrate；关闭调度 |
| 数据库迁移 | `resources/db/migration/V1,V2` | 21 张业务表 + 种子；禁止直接改 V1/V2 |
| 定时任务开关 | `app.scheduling.enabled` | 测试 profile=false；业务调度器加 `@ConditionalOnProperty(name="app.scheduling.enabled", havingValue="true", matchIfMissing=true)` |

### 后端编码约定

1. 包结构：`com.community.property.<module>.{controller,service,mapper,entity,dto}`；Mapper 接口加 `@Mapper`，XML 放 `resources/mapper/<module>/`。MyBatis 已配置 `map-underscore-to-camel-case` 与 `classpath*:mapper/**/*.xml`。
2. Controller：`@RestController`，返回 `ApiResponse<T>`；请求体 `@Valid`；写方法加 `@Audit`。不要在 Controller 里写业务逻辑。
3. 业务错误：`throw BusinessException.badRequest/forbidden/notFound/conflict("中文提示")`；不要吞异常或用 200 包装失败。
4. 分页：入参 `page`（默认 1）、`size`（默认 10，限制 ≤100）；SQL `LIMIT #{offset}, #{size}`；返回 `PageResult.of(list, total, page, size)`。
5. 数据归属：OWNER 的列表/详情/操作必须在 Service 显式校验 `ownerUserId == 当前用户`；OWNER 列表查询必须带 owner 条件（或公告按本小区+已发布）。STAFF/ADMIN 可跨小区。
6. 金额：`BigDecimal`，`setScale(2, RoundingMode.HALF_UP)`；金额比较用 `compareTo`。
7. 事务：涉及多表写入（状态迁移 + 事件 + 通知可选、账单缴费、大修基金台账）加 `@Transactional(rollbackFor = Exception.class)`；状态更新使用条件 SQL 防并发（`UPDATE ... WHERE id=? AND status=?`，影响行数为 0 则 409）。
8. JSON 数组字段（报修图片）：用 `ObjectMapper` 序列化/反序列化文本列；VO 对外始终是 `List<String>`。
9. 通知消息：`bizType` 使用 `REPAIR/APPEAL/BILL/ANNOUNCEMENT/FUND/SYSTEM`；小程序跳转 `link` 约定：
   - 报修：`/pages/repairs/detail?id={id}`
   - 诉求：`/pages/appeals/detail?id={id}`
   - 公告：`/pages/announcements/detail?id={id}`
   - 账单：`/pages/bills/list` 或 `/pages/bills/detail?id={id}`
   - 首页：`/pages/home/home`
10. 可参考 `FoundationIntegrationTest` 与现有 mapper XML 风格；保持与基础平台风格一致。

### 必测场景（各后端模块至少覆盖）

- 正常主流程 + 非法状态迁移 409 + 无权限 403 + 资源不存在/非本人 404/403。
- 分页/筛选/统计口径正确。
- 写操作产生 `audit_logs`（用接口查询或 JdbcTemplate 验证）与站内消息。
- 测试加 `@Transactional` 自动回滚（除非专门验证提交/调度；注意别污染其他测试数据）。
- 跑测试：`DB_NAME=<本工作线测试库> mvn -B -ntp test`；在 PR 中写明测试数量与结果。

## 4. 管理端 Web 约定（admin-web）

- 技术栈：Vue 3（`<script setup lang="ts">`）+ TypeScript + Vite + Vue Router 4 + Pinia + Element Plus + ECharts + Axios。包管理器 npm。
- 目录建议：`src/{api,assets,components,layouts,router,stores,styles,types,utils,views}`。
- 后端统一响应：Axios 响应拦截器返回 `data.data`；401 清 token 并跳转 `/login`；403 提示无权限；其他错误用 `ElMessage.error(message)`。
- Token 持久化 `localStorage`（key：`property_admin_token`）；路由守卫校验登录 + 角色 `STAFF/ADMIN`；OWNER 登录提示“业主请使用微信小程序”。
- 布局：左侧导航 + 顶部栏 + 主内容区；菜单基于角色/权限显示（ADMIN 才显示“操作日志”“用户与角色”管理写操作等；STAFF 隐藏）。页面风格统一、响应式（宽屏为主，最小 1280 支持）。中文界面。
- 权限：仅 `STAFF/ADMIN` 可进入后台；`ADMIN` 专属页面（审计日志、用户新增/编辑等）对 STAFF 隐藏或只读。
- 图表：ECharts 5，按需引入或全量引入；响应式 resize；空数据占位。
- API 模块与页面文件按任务划分，避免并行代理修改同一文件（Lead 会在派工时明确文件归属）。
- 开发代理可先写 mock 数据，但合并前必须切到真实 API；如 API 字段有疑问，直接读 `docs/API.md` 并在 PR 中说明；不得修改后端契约。
- 构建要求：`npm run build` 0 error；建议 `vue-tsc --noEmit` 通过；所有 `import` 资源存在。

## 5. 微信小程序约定（miniprogram）

- 原生微信小程序（WXML/WXSS/JS/JSON），不使用跨端框架；兼容主流微信客户端基础库（建议最低基础库 3.0.0+，`project.config.json` 设置 libVersion 3.7.x 左右）。
- 目录：`pages/`、`components/`、`utils/`、`config/`、`images/`；`project.config.json` 放根目录，`appid` 用 `touristappid`（文档说明替换真实 AppID），关闭 `urlCheck` 便于本地调试。
- 接口基地址集中在 `config/index.js`（默认 `http://127.0.0.1:8080/api`）；封装 `utils/request.js`（token、统一错误提示、401 跳登录）。
- 登录：`pages/login/login`；mock 模式可选择演示身份（业主/物业/管理员）调用 `/api/auth/wechat-login`；真实模式 `wx.login` 获取 code。token 存 storage。
- 角色：OWNER 可见报修/诉求/费用/消息/基金/公告；STAFF/ADMIN 可见工单/诉求处理工作台；按角色显示操作按钮。
- 页面覆盖（详见任务说明与 API 文档）：登录、首页、公告列表/详情、报修列表/提交/详情（含确认/评价/退回、工作人员受理/开始/完工）、诉求列表/提交/详情（含受理/处理/反馈/办结/督办）、账单列表/详情缴费、大修基金公示、消息中心、我的/资料。
- 样式：统一绿色/青色物业便民视觉，卡片化、留白、圆角；使用 rpx；状态标签统一配色；加载/空状态/错误提示齐全；下拉刷新。
- 不引入 npm 依赖（保持原生）；可添加本地图标（用 PIL 生成 PNG 或纯 CSS/emoji）。`wx.requestSubscribeMessage` 在提交报修/诉求/缴费前可选调用（配置了模板 ID 时）；消息中心必须可用。
- 提交前运行静态校验（JSON 可解析、页面文件齐全、JS 语法检查），并用本机 `/Applications/wechatwebdevtools.app` 打开项目验证（若需扫码登录，记录到 PR 说明；可先用 CLI 校验配置）。
- PR 说明需列出页面清单、演示路径、DevTools 验证结果。

## 6. 每个工作线的交付要求

- 在指定 worktree/分支完成代码与测试/文档，不改其他工作线文件。
- 运行本地测试/构建，确认通过。
- 规范提交（可多个小提交），`git push -u origin <branch>`，用 `gh pr create --base main --head <branch> --title ... --body ...` 创建 PR；确保 PR 描述含自测结果。
- **完成并将 PR 链接报告给 Lead 后结束**；不要自行 `gh pr merge`（由 Lead 的自动门禁/Lead 处理）。
- 若你发现契约/基础平台缺陷，先通过消息告知 Lead，不要在其他模块里打补丁或改公共文件。
- 不提交 `.env`、测试库数据、node_modules、target、构建产物、个人配置、私有密钥。

## 7. 并行文件归属与冲突预防

- Lead：根配置、`docs/`、`.github/`、`deploy/`、`scripts/`、`tests/`、基础平台（`common/security/audit/notification/system` 的既有文件）、最终集成。
- backend-community：`system` 用户/角色管理扩展 + `community/` + `announcement/` + 对应 mapper/test；可扩展 `UserMapper*`，不得修改认证接口行为。
- backend-repair：`repair/` + 对应 mapper/test。
- backend-appeal：`appeal/` + 对应 mapper/test。
- backend-billing：`billing/` + 对应 mapper/test。
- backend-fund：`fund/` + 对应 mapper/test。
- backend-stats：`dashboard/` + 对应 mapper/test。
- frontend-admin-core：`admin-web/` 脚手架、布局、登录、路由、Dashboard、占位视图、共享样式/组件。
- frontend-admin-community：`admin-web/src/views/community|announcements|users` 等指定页面、api 模块；不得改 router 结构（由 core 预置路由）。
- frontend-admin-ops：`admin-web/src/views/repairs|appeals|billing|fund|audit` 等指定页面、api 模块。
- miniprogram：`miniprogram/` 全部。
- QA/docs：`docs/` 中归属其任务的文件、`tests/e2e`、`tests/performance`。

> 冲突处理：若必须修改其他工作线文件，先在 PR 描述中说明，并由 Lead 协调；不要覆盖/回退他人改动。
