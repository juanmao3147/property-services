# 部署运维手册

> 适用版本：v1.0（Spring Boot 3.3 / Vue 3 / 微信原生小程序 / MySQL 8.4）。
> 关联：[ARCHITECTURE.md](ARCHITECTURE.md)、[GIT_WORKFLOW.md](GIT_WORKFLOW.md)、[MINIPROGRAM.md](MINIPROGRAM.md)。

## 1. 环境要求

| 组件 | 版本建议 | 说明 |
|---|---|---|
| 操作系统 | macOS 13+ / Linux x86_64/arm64 | 本仓库在 macOS arm64 上完成全链路验证 |
| podman | 5.x / 6.x | 数据库与全栈部署容器运行时；macOS 需 `podman machine` |
| podman-compose | 1.6+ | 全栈部署；macOS `brew install podman-compose`，Linux `pipx install podman-compose` |
| JDK / Maven | JDK 17 / Maven 3.9+ | 后端本地运行/构建 |
| Node.js / npm | Node 22+ / npm 10+ | 管理端构建、小程序校验脚本、E2E/压测 |
| 微信开发者工具 | 最新稳定版 | 导入 `miniprogram/` 调试与真机预览 |

> **端口约定**：本地开发 MySQL 使用宿主机 **3307**（容器内 3306），因为 macOS 上 3306 可能已被其他 MySQL 占用；如 3307 冲突可用 `MYSQL_PORT` 覆盖。管理端开发端口 5173，生产预览 4173，全栈 Compose 管理端 8088 / 后端调试 18080。

## 2. 方式一：本地开发/演示（推荐验收使用）

### 2.1 启动 MySQL（podman 容器）

```bash
bash scripts/start-db.sh
```

- 容器名 `property-services-mysql`；镜像 `docker.io/library/mysql:8.4`；端口 `3307:3306`；数据卷 `property-services-mysql-data`；时区 `Asia/Shanghai`。
- 首次启动自动创建数据库 `property_services`、应用账号 `prop / proppass`、管理账号 `dbadmin / dbadmin` 与测试库 `property_services_test`（见 `deploy/mysql/init/01-init.sql`）。
- 脚本幂等：容器已存在则启动，不覆盖数据。
- 检查：`podman ps`、`podman logs property-services-mysql`。

### 2.2 启动后端

```bash
cd backend
mvn -B -DskipTests package
java -jar target/property-services-backend.jar
# 或：mvn spring-boot:run
```

- 启动时 Flyway 自动执行 `V1__init_schema.sql`（21 张表）与 `V2__seed_demo.sql`（相对当前日期的演示数据）。
- 健康检查：`curl http://127.0.0.1:8080/api/health` / `http://127.0.0.1:8080/actuator/health`。
- 默认连接 `127.0.0.1:3307/property_services`，账号 `prop / proppass`；可用 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD` 覆盖。

### 2.3 启动管理端

```bash
cd admin-web
npm ci
npm run dev -- --port 5173
# 生产构建预览（带 /api 代理）：
npm run build
npm run preview -- --port 4173
```

- 浏览器打开 `http://127.0.0.1:5173`（开发）或 `http://127.0.0.1:4173`（预览）；账号 `admin / Prop@123`（管理员）或 `staff1 / Prop@123`（工作人员）。
- Vite 的 `server.proxy` 与 `preview.proxy` 将 `/api` 代理到 `http://127.0.0.1:8080`。

### 2.4 打开微信小程序

用微信开发者工具导入 `miniprogram/`（`appid` 为 `touristappid`，已关闭域名校验），详见 [MINIPROGRAM.md](MINIPROGRAM.md)。默认 mock 登录可选演示身份；接口基地址在 `miniprogram/config/index.js`（默认 `http://127.0.0.1:8080/api`）。

### 2.5 演示账号

| 账号 | 密码 | 角色 | 小区 |
|---|---|---|---|
| `admin` | `Prop@123` | ADMIN, STAFF | —（全局） |
| `staff1` | `Prop@123` | STAFF | 阳光花园小区 |
| `staff2` | `Prop@123` | STAFF | 翠湖雅苑 |
| `owner1` | `Prop@123` | OWNER | 阳光花园小区（3 套房） |
| `owner2` | `Prop@123` | OWNER | 阳光花园小区（2 套房 / 1 车位） |
| `owner3` | `Prop@123` | OWNER | 翠湖雅苑（2 套房 / 1 车位） |

小程序 mock 身份：`demo-owner`（陈晨）、`demo-owner2`（林悦）、`demo-owner3`（周舟）、`demo-staff`（张敏）、`demo-staff2`（李强）、`demo-admin`（管理员）。

> 演示账号/密码/JWT 默认密钥仅用于本地验收；生产部署必须修改。

## 3. 方式二：podman 全栈容器部署（podman-compose）

仓库提供 `deploy/podman-compose.yaml`：MySQL 8.4 + 后端（非 root JRE 镜像）+ 管理端（Nginx，同源代理 `/api`）。

```bash
# 前置：podman machine 已启动；已安装 podman-compose
cp deploy/.env.example deploy/.env     # 按需修改密码/端口/微信配置（不要提交）
bash scripts/deploy-podman.sh up       # 构建镜像并启动
# 管理端：http://127.0.0.1:8088 （账号 admin / Prop@123）
# 后端调试：http://127.0.0.1:18080/api/health
bash scripts/deploy-podman.sh status
bash scripts/deploy-podman.sh logs backend
bash scripts/deploy-podman.sh down     # 停止（保留数据卷）
```

- MySQL 不映射宿主机端口（只在 compose 网络内可达）；查看/操作数据库：
  `podman exec -it property-services-mysql-compose mysql -uprop -pproppass property_services`
- 数据持久化：独立命名卷 `property-services-compose-mysql-data`（与 `scripts/start-db.sh` 的开发库卷 `property-services-mysql-data` 隔离）；`down` 不删除数据，`reset` 会提示确认后清空。
- 首次启动时后端等待 MySQL 健康检查后启动，Flyway 自动建表与种子；管理端等待后端启动。
- 端口冲突时可在 `deploy/.env` 修改 `ADMIN_PORT` / `BACKEND_PORT`。
- 两种方式可并存：全栈 Compose 使用独立数据卷与 8088/18080 端口，本地开发使用 3307/8080/5173；注意 8080 等端口不要冲突，并区分数据源（演示库 vs 开发库）。本地演示默认使用方式一。

### 3.1 镜像构建（独立步骤）

```bash
# 构建上下文必须是仓库根目录
podman build -f deploy/backend.Dockerfile -t property-services-backend:local .
podman build -f deploy/admin-web.Dockerfile -t property-services-admin:local .
```

- 后端镜像：Maven 多阶段构建 → `eclipse-temurin:17-jre`，非 root 运行，`JAVA_OPTS` 可配。
- 管理端镜像：Node 22 构建 → `nginx:1.27-alpine`，SPA history 回退 + `/api/` 反向代理 + gzip + 静态缓存。
- 生产建议推送到私有镜像仓库（CD 自动推 GHCR，见第 6 节）。

## 4. 配置项（环境变量）

| 变量 | 默认（本地） | 说明 |
|---|---|---|
| `MYSQL_PORT` | `3307` | `start-db.sh` 宿主机端口 |
| `DB_URL` | `jdbc:mysql://127.0.0.1:3307/property_services?...` | 后端 JDBC URL（compose 中使用 `mysql:3306`） |
| `DB_USERNAME` / `DB_PASSWORD` | `prop` / `proppass` | 应用数据库账号（生产最小权限） |
| `DB_POOL_MAX` / `DB_POOL_MIN` | `40` / `10` | Hikari 连接池 |
| `TOMCAT_MAX_THREADS` / `TOMCAT_ACCEPT_COUNT` | `300` / `300` | Tomcat 并发参数 |
| `JWT_SECRET` | 开发默认值 | **生产必须替换**为至少 32 字节随机串 |
| `JWT_EXPIRATION_SECONDS` | `86400` | JWT 有效期 |
| `WECHAT_MOCK_ENABLED` | `true` | 生产设 `false` |
| `WECHAT_APP_ID` / `WECHAT_APP_SECRET` | 空 | 小程序真实登录凭据 |
| `WECHAT_DEFAULT_COMMUNITY_ID` | `1` | 真实微信首次登录自动注册的默认小区 |
| `WECHAT_SUBSCRIBE_TEMPLATE_ID` | 空 | 订阅消息模板 ID（模板字段：`thing1` 标题、`thing2` 内容、`time3` 时间；按实际模板调整 `WeChatPushService` 字段映射） |
| `APP_SCHEDULING_ENABLED` | `true` | 是否启用 SLA/账单定时任务（测试 profile 强制 false） |
| `REPAIR_ACCEPT_SLA_MINUTES` | `120` | 接单时限 |
| `REPAIR_HANDLE_SLA_MINUTES` | `720` | 处理时限 |
| `REPAIR_ESCALATE_AFTER_MINUTES` | `60` | 超期多久自动升级 |
| `REPAIR_SCAN_FIXED_DELAY_MS` | `60000` | SLA 扫描间隔 |
| `BILLING_SCAN_CRON` / `BILLING_GENERATE_CRON` | `0 5 0 * * *` / `0 15 0 1 * *` | 每日逾期扫描 / 每月账单生成 |
| `CORS_ALLOWED_ORIGIN_PATTERNS` | `http://localhost:*,http://127.0.0.1:*` | 前后端分离时允许来源（生产同源可收紧） |
| `SERVER_PORT` | `8080` | 后端端口 |

完整配置见 `backend/src/main/resources/application.yml`、`deploy/.env.example`、`miniprogram/config/index.js`。

## 5. 数据库运维

### 5.1 迁移与种子

- Flyway 迁移位于 `backend/src/main/resources/db/migration/`；启动自动校验/迁移。
- **禁止修改已应用的 V1/V2**；表/种子变更新增 `V3__...sql` 并同步 API 文档与测试。
- 全新数据库：启动后端即自动完成建表 + 种子（无需手工 SQL）。
- 重置演示数据（方式一）：

```bash
podman exec property-services-mysql mysql -h127.0.0.1 -udbadmin -pdbadmin -e \
  "DROP DATABASE property_services; CREATE DATABASE property_services CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci; GRANT ALL PRIVILEGES ON property_services.* TO 'prop'@'%'; FLUSH PRIVILEGES;"
# 重启后端，Flyway 重新建表 + 种子
```

> 也可以删除/重建数据卷，但会清空全部数据。

### 5.2 备份与恢复

```bash
# 逻辑备份
podman exec property-services-mysql mysqldump -uprop -pproppass --single-transaction --routines --triggers property_services > backup_$(date +%Y%m%d_%H%M).sql

# 恢复（空库/确认后）
podman exec -i property-services-mysql mysql -uprop -pproppass property_services < backup_YYYYMMDD_HHMM.sql
```

生产建议：定时备份 MySQL 数据卷/逻辑备份并异地保存；升级前先备份；备份文件加密保存。

## 6. CI/CD 与发布

### 6.1 CI（`.github/workflows/ci.yml`）

- 触发：PR、push main、手动。
- Backend：MySQL 8.4 service → `mvn -B -ntp test` → `mvn -B -ntp -DskipTests package` → 上传 jar 与测试摘要。
- Admin Web：`npm ci` → `npm run type-check` → `npm run build` → 上传 dist。
- Miniprogram：`node miniprogram/scripts/validate-miniprogram.mjs`。
- 目录尚未交付时对应 job 自动跳过（基础 PR 可绿灯）。

### 6.2 PR 自动审批门禁（`.github/workflows/pr-gate.yml`）

- CI 成功后由 `github-actions[bot]` 使用 `gh pr review --approve` 审批，再 `gh pr merge --squash --delete-branch --match-head-commit` 合并。
- 仓库需开启：`can_approve_pull_request_reviews=true`、`allow_auto_merge=true`、`delete_branch_on_merge=true`；设置命令见 [GIT_WORKFLOW.md](GIT_WORKFLOW.md)。
- 失败/非规范分支/`do-not-merge` 标签不会自动合并。

### 6.3 CD（`.github/workflows/cd.yml`）

- 触发：手动 `workflow_dispatch`；以及 **PR Gate 合并成功后显式调用 `gh workflow run cd.yml --ref main`**（`GITHUB_TOKEN` 合并 main 的 push 不会自动触发 push 类工作流）。直接人工 push main 仍可由 `push` 触发。
- 实测：PR #15 修复触发逻辑后，合并 #16/#18/#20/#21 等均自动触发 CD；最终 main `a1c1946` 的 CD run `51644714107` 三个 job 全部 success，镜像 tag `ghcr.io/juanmao3147/property-services-{backend,admin}:{latest,main,sha-a1c1946}`。
- 构建并校验后端 jar、管理端 dist、小程序校验；上传交付物。
- 构建后端与管理端容器镜像，推送 GHCR（`ghcr.io/juanmao3147/property-services-backend`、`-admin`；tag 含 `latest` 与 commit sha）。
- 可选部署 job：配置 `DEPLOY_HOST` / `DEPLOY_USER` / `DEPLOY_SSH_KEY` / `DEPLOY_PATH` 后，通过 SSH 将 Compose 文件同步到目标主机并执行 `podman-compose up -d`（若未配置则跳过部署步骤，仅交付镜像）。
- 详细工作流以仓库 `.github/workflows/cd.yml` 为准；运行结果见 Actions 页面。

### 6.4 手工发布/回滚（生产建议）

1. 合并 PR 到 main → CI/CD 通过 → 镜像带 commit sha 推送 GHCR。
2. 目标主机：更新 `deploy/.env` 中镜像 tag（或 `podman pull` 对应 sha 镜像）→ `podman-compose up -d` → 健康检查 `/api/health`、`/actuator/health`。
3. 回滚：切回上一个镜像 tag 重新 `up -d`；若涉及迁移，使用备份恢复数据库并回退应用版本。
4. 首次上线前：修改演示账号密码/管理员账号、MySQL 密码、JWT 密钥；关闭 mock；配置 HTTPS 域名与微信后台 request 合法域名、业务域名；配置订阅消息模板；备份验证。

## 7. 微信小程序上线配置

1. 在微信公众平台注册小程序，获取 AppID/AppSecret；替换 `miniprogram/project.config.json` 的 `appid`（勿提交私有配置）。
2. 小程序后台 → 开发管理 → 开发设置 → 服务器域名：将后端 HTTPS 域名加入 `request` 合法域名。
3. 部署 HTTPS 反向代理（Nginx）并将 `miniprogram/config/index.js` 的 `baseUrl` 改为 `https://api.example.com/api`，`useMockLogin` 改为 `false`。
4. 后端设置 `WECHAT_MOCK_ENABLED=false`、`WECHAT_APP_ID`、`WECHAT_APP_SECRET`、`WECHAT_DEFAULT_COMMUNITY_ID`、`WECHAT_SUBSCRIBE_TEMPLATE_ID`，重启。
5. 小程序后台申请订阅消息模板，字段需与 `WeChatPushService` 的 `thing1/thing2/time3` 一致（或按模板调整代码）；`miniprogram/config/index.js` 配置模板 ID 列表，用户授权后推送。
6. 真机调试：打开调试模式或配置合法域名；开发期可在开发者工具中勾选“不校验合法域名、web-view（业务域名）、TLS 版本以及 HTTPS 证书”。

## 8. 健康检查与监控

- 后端存活：`GET /api/health`（统一 JSON）、`GET /actuator/health`（Spring Actuator）。
- 管理端：`GET /` Nginx 静态页；`GET /api/health` 经代理到后端。
- 日志：`podman logs <container>`；应用控制台结构化时间/级别/线程/类名；建议生产接入日志收集。
- 定时任务：观察日志与 `audit_logs`（系统任务）、`repair_events`（REMINDER/ESCALATED）、`notifications.push_status`。
- 建议监控：HTTP 5xx、P95 延迟、Hikari 活跃连接、MySQL 连接数、磁盘/卷使用率、SLA 超时未升级数量。

## 9. 常见问题排查

| 现象 | 排查/解决 |
|---|---|
| `Cannot connect to Podman` | `podman machine init --now` 或 `podman machine start`；macOS 首次需初始化 machine |
| 本地 3306 连接失败/连到别的库 | 本机 3306 可能被其他 MySQL 占用；本项目用 **3307**。`lsof -nP -iTCP:3306 -sTCP:LISTEN` 确认；`scripts/start-db.sh` 输出端口 |
| `Access denied for user 'prop'` | 确认连的是 3307 的容器库（不是宿主其他 MySQL）；重新执行 `scripts/start-db.sh` / 检查 `DB_URL`；初始化账号见 `deploy/mysql/init/01-init.sql` |
| 后端启动 Flyway 失败 | 查看错误行；从空库重启或 `podman exec` 重置应用库；不要修改已应用迁移，新增 V3 |
| 管理端登录请求 404/跨域 | 确认后端 8080 已启动；Vite `server.proxy`/`preview.proxy` 或 Nginx `/api` 配置；生产同源 |
| Dashboard 404/500 | 确认 backend-stats 已合并、后端已重启；查看后端日志与 `/api/admin/dashboard` 权限（STAFF/ADMIN） |
| 小程序请求失败 | 开发者工具勾选不校验域名；`miniprogram/config/index.js` baseUrl 是否指向本机 8080（模拟器可访问 127.0.0.1）；真机需 HTTPS 合法域名 |
| 微信登录 mock 无效 | `config.useMockLogin=true` 时使用 `demo-owner` 等；登录页选演示身份；真实 AppID 凭据缺失会返回 500 |
| 订阅消息不推送 | 默认 mock 返回 `MOCK`；真实模式检查 AppID/Secret/templateId、openid、微信接口响应日志；`notifications.push_status` |
| 端口 8080/8088/3307 被占用 | 修改 `SERVER_PORT`、`ADMIN_PORT`、`BACKEND_PORT`/`MYSQL_PORT` 或停止占用进程 |
| podman-compose 未找到 | macOS `brew install podman-compose`；或使用 `podman machine` + 本地 jar/vite 方式（方式一） |

## 10. 验收/销毁

- 保留数据停止：`scripts/deploy-podman.sh down` 或 `podman stop property-services-mysql`（按实际方式）。
- 彻底清理演示环境：停止后端/前端，`podman rm -f property-services-mysql` + `podman volume rm property-services-mysql-data`（先确认；会清空演示数据）。
- 验收步骤与演示脚本见 [DEMO.md](DEMO.md)。
