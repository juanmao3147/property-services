#!/usr/bin/env bash
# =============================================================================
# 小区物业便民服务系统 · 管理端 Playwright E2E 一键验收
# -----------------------------------------------------------------------------
#  1) 重置独立 UI 库（默认 property_services_ui，绝不影响 property_services 演示库）
#  2) 启动独立后端（默认 18084；APP_SCHEDULING_ENABLED=false、WECHAT_MOCK_ENABLED=true）
#  3) 构建/启动 admin-web production preview（默认 4184，/api 代理到 18084；非 dev server）
#  4) 运行 Playwright（Google Chrome，1440×900，单 worker 串行）并产出截图 / 耗时 / 结果
#  5) trap 清理本次启动的后端与 preview；任何失败都会如实返回非零退出码
#
# 用法：
#   bash tests/e2e/run-e2e.sh                       # 全量（推荐）
#   bash tests/e2e/run-e2e.sh specs/01-login.spec.ts # 只跑某 spec（环境仍完整准备）
#   E2E_BUILD=always E2E_WEB_BUILD=always bash tests/e2e/run-e2e.sh  # 强制重构建
#   E2E_KEEP_RUNNING=1 bash tests/e2e/run-e2e.sh     # 调试：保留后端/preview 供查看
#
# 可调环境变量：
#   E2E_PORT=18084           独立后端端口（禁止 8080）
#   E2E_UI_PORT=4184         admin preview 端口（禁止 5173/4173/5181/5182）
#   E2E_DB_NAME=property_services_ui   独立库名（禁止 property_services / property_services_test*）
#   E2E_DB_PORT=3307         MySQL 宿主机端口
#   E2E_BUILD=auto|always|never     后端 jar 构建策略（auto：缺失或源码更新时 mvn package）
#   E2E_WEB_BUILD=auto|always|never admin-web 构建策略（auto：缺失或源码更新时 npm run build）
#   E2E_RESET_DB=true        schema + seed 全量重置
#   E2E_KEEP_RUNNING=0       1 = 结束不清理进程
#   E2E_RUN_ID=xxx           可选：固定运行 ID（用于数据标题唯一后缀）
# =============================================================================
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/../.." && pwd)"
E2E_DIR="$SCRIPT_DIR"
RESULTS_DIR="$E2E_DIR/results"
BACKEND_DIR="$ROOT_DIR/backend"
ADMIN_WEB_DIR="$ROOT_DIR/admin-web"
JAR="$BACKEND_DIR/target/property-services-backend.jar"

E2E_PORT="${E2E_PORT:-18084}"
E2E_UI_PORT="${E2E_UI_PORT:-4184}"
E2E_DB_NAME="${E2E_DB_NAME:-property_services_ui}"
E2E_DB_PORT="${E2E_DB_PORT:-3307}"
E2E_DB_USER="${E2E_DB_USER:-dbadmin}"
E2E_DB_PASSWORD="${E2E_DB_PASSWORD:-dbadmin}"
MYSQL_CONTAINER="${MYSQL_CONTAINER:-property-services-mysql}"
E2E_BUILD="${E2E_BUILD:-auto}"
E2E_WEB_BUILD="${E2E_WEB_BUILD:-auto}"
E2E_RESET_DB="${E2E_RESET_DB:-true}"
E2E_KEEP_RUNNING="${E2E_KEEP_RUNNING:-0}"
E2E_RUN_ID="${E2E_RUN_ID:-}"

BACKEND_LOG="$RESULTS_DIR/backend-${E2E_PORT}.log"
PREVIEW_LOG="$RESULTS_DIR/admin-preview-${E2E_UI_PORT}.log"
PREVIEW_PID_FILE="$RESULTS_DIR/preview-${E2E_UI_PORT}.pid"
BACKEND_PID=""
PREVIEW_PID=""

log()  { printf '[e2e-ui] %s\n' "$*"; }
warn() { printf '[e2e-ui][warn] %s\n' "$*" >&2; }
die()  { printf '[e2e-ui][error] %s\n' "$*" >&2; exit 1; }

cleanup() {
  if [[ "$E2E_KEEP_RUNNING" == "1" ]]; then
    log "E2E_KEEP_RUNNING=1，保留后端/preview 进程（后端 :$E2E_PORT / preview :${E2E_UI_PORT}）"
    return 0
  fi
  if [[ -n "$PREVIEW_PID" ]] && kill -0 "$PREVIEW_PID" 2>/dev/null; then
    log "清理 admin-web preview pid=$PREVIEW_PID ..."
    kill "$PREVIEW_PID" 2>/dev/null || true
    for _ in $(seq 1 25); do kill -0 "$PREVIEW_PID" 2>/dev/null || break; sleep 0.2; done
    kill -9 "$PREVIEW_PID" 2>/dev/null || true
    wait "$PREVIEW_PID" 2>/dev/null || true
  fi
  if [[ -n "$BACKEND_PID" ]] && kill -0 "$BACKEND_PID" 2>/dev/null; then
    log "清理独立后端 pid=$BACKEND_PID ..."
    kill "$BACKEND_PID" 2>/dev/null || true
    for _ in $(seq 1 50); do kill -0 "$BACKEND_PID" 2>/dev/null || break; sleep 0.2; done
    if kill -0 "$BACKEND_PID" 2>/dev/null; then
      warn "后端未在 10s 内优雅退出，发送 SIGKILL"
      kill -9 "$BACKEND_PID" 2>/dev/null || true
    fi
    wait "$BACKEND_PID" 2>/dev/null || true
  fi
  rm -f "$PREVIEW_PID_FILE"
  return 0
}
trap cleanup EXIT
trap 'exit 130' INT TERM

# ---------------------------------------------------------------------------
# 0. 参数与环境自检
# ---------------------------------------------------------------------------
[[ "$E2E_PORT" =~ ^[0-9]+$ ]] || die "E2E_PORT 必须是数字：$E2E_PORT"
[[ "$E2E_UI_PORT" =~ ^[0-9]+$ ]] || die "E2E_UI_PORT 必须是数字：$E2E_UI_PORT"
for forbidden in 8080 5173 4173 5181 5182 3307; do
  if [[ "$E2E_PORT" == "$forbidden" || "$E2E_UI_PORT" == "$forbidden" ]]; then
    die "端口 $forbidden 属于演示/其他代理，禁止占用；请用 18084 / 4184 或其他独立端口"
  fi
done
[[ "$E2E_PORT" != "$E2E_UI_PORT" ]] || die "E2E_PORT 与 E2E_UI_PORT 不能相同"
[[ "$E2E_DB_NAME" =~ ^[A-Za-z0-9_]+$ ]] || die "E2E_DB_NAME 只允许字母/数字/下划线：$E2E_DB_NAME"
if [[ "$E2E_DB_NAME" == "property_services" || "$E2E_DB_NAME" == property_services_test* || "$E2E_DB_NAME" == "property_services_perf" ]]; then
  die "拒绝重置受保护数据库 '$E2E_DB_NAME'；请使用独立 UI 库（默认 property_services_ui）"
fi

for bin in node npm java podman curl lsof; do
  command -v "$bin" >/dev/null 2>&1 || die "未找到 ${bin}，请先安装/加入 PATH"
done
[[ -f "$ADMIN_WEB_DIR/node_modules/vite/bin/vite.js" || -d "$ADMIN_WEB_DIR/node_modules" ]] || die "admin-web 依赖未安装；请先在 admin-web 执行 npm ci"

CHROME_PATH="/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"
[[ -x "$CHROME_PATH" ]] || die "未找到 Google Chrome（Playwright 使用 channel: 'chrome'）：$CHROME_PATH"

mkdir -p "$RESULTS_DIR"

log "worktree : $ROOT_DIR"
log "独立后端 : http://127.0.0.1:${E2E_PORT}   库 ${E2E_DB_NAME} @ 127.0.0.1:${E2E_DB_PORT}"
log "admin UI : http://127.0.0.1:${E2E_UI_PORT}（production preview，/api → 18084）"
log "日志目录 : $RESULTS_DIR"

# 端口占用检查（避免误连/误杀演示后端 8080 或其他代理）
for port in "$E2E_PORT" "$E2E_UI_PORT"; do
  if lsof -nP -iTCP:"$port" -sTCP:LISTEN >/dev/null 2>&1; then
    warn "端口 $port 已被占用："
    lsof -nP -iTCP:"$port" -sTCP:LISTEN | sed -n '1,5p' >&2 || true
    die "请释放端口或设置 E2E_PORT / E2E_UI_PORT 为其他空闲端口后重试"
  fi
done

# ---------------------------------------------------------------------------
# 1. MySQL 容器 + 重置独立 UI 库
# ---------------------------------------------------------------------------
if ! podman exec "$MYSQL_CONTAINER" true >/dev/null 2>&1; then
  warn "MySQL 容器 $MYSQL_CONTAINER 未运行，尝试通过 scripts/start-db.sh 启动 ..."
  MYSQL_PORT="$E2E_DB_PORT" bash "$ROOT_DIR/scripts/start-db.sh" >/dev/null || die "无法启动 MySQL 容器 $MYSQL_CONTAINER"
fi
mysql_exec() {
  podman exec -e MYSQL_PWD="$E2E_DB_PASSWORD" "$MYSQL_CONTAINER" \
    mysql -h127.0.0.1 -u"$E2E_DB_USER" -N -B -e "$1"
}
mysql_exec "SELECT 1;" >/dev/null 2>&1 || die "无法连接 MySQL（容器 ${MYSQL_CONTAINER}，用户 ${E2E_DB_USER}）"

if [[ "$E2E_RESET_DB" == "true" ]]; then
  log "重置 UI 数据库 ${E2E_DB_NAME}（DROP + CREATE；仅影响该库）..."
  mysql_exec "DROP DATABASE IF EXISTS \`$E2E_DB_NAME\`; CREATE DATABASE \`$E2E_DB_NAME\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci; GRANT ALL PRIVILEGES ON \`$E2E_DB_NAME\`.* TO 'prop'@'%'; FLUSH PRIVILEGES;"
else
  log "E2E_RESET_DB=false：保留已有 UI 库 ${E2E_DB_NAME}"
  mysql_exec "CREATE DATABASE IF NOT EXISTS \`$E2E_DB_NAME\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
fi
log "UI 数据库就绪（Flyway 将在后端启动时 V1/V2 建表 + 种子）"

# ---------------------------------------------------------------------------
# 2. 后端 jar：缺失或源码更新时构建
# ---------------------------------------------------------------------------
needs_backend_build=0
case "$E2E_BUILD" in
  always) needs_backend_build=1 ;;
  never) needs_backend_build=0 ;;
  auto)
    if [[ ! -f "$JAR" ]]; then
      needs_backend_build=1
    elif find "$BACKEND_DIR/src" "$BACKEND_DIR/pom.xml" -newer "$JAR" -print -quit 2>/dev/null | grep -q .; then
      needs_backend_build=1
    fi
    ;;
  *) die "E2E_BUILD 只能是 auto|always|never：$E2E_BUILD" ;;
esac
if [[ "$needs_backend_build" == "1" ]]; then
  log "构建后端 jar（mvn -B -ntp -DskipTests package）..."
  (cd "$BACKEND_DIR" && mvn -B -ntp -DskipTests package) > "$RESULTS_DIR/backend-build.log" 2>&1 || {
    tail -40 "$RESULTS_DIR/backend-build.log" >&2 || true
    die "后端构建失败，详见 $RESULTS_DIR/backend-build.log"
  }
  [[ -f "$JAR" ]] || die "构建完成但未找到 $JAR"
fi
log "后端 jar：$(ls -lh "$JAR" | awk '{print $5, $6, $7, $8}')"

# ---------------------------------------------------------------------------
# 3. admin-web：缺失依赖时 npm ci；源码更新时 npm run build（含 type-check）
# ---------------------------------------------------------------------------
if [[ ! -d "$ADMIN_WEB_DIR/node_modules" ]]; then
  log "安装 admin-web 依赖（npm ci）..."
  (cd "$ADMIN_WEB_DIR" && npm ci) > "$RESULTS_DIR/admin-web-npm-ci.log" 2>&1 || {
    tail -30 "$RESULTS_DIR/admin-web-npm-ci.log" >&2 || true
    die "admin-web npm ci 失败"
  }
fi

needs_web_build=0
case "$E2E_WEB_BUILD" in
  always) needs_web_build=1 ;;
  never) needs_web_build=0 ;;
  auto)
    if [[ ! -f "$ADMIN_WEB_DIR/dist/index.html" ]]; then
      needs_web_build=1
    elif find "$ADMIN_WEB_DIR/src" "$ADMIN_WEB_DIR/index.html" "$ADMIN_WEB_DIR/vite.config.ts" "$ADMIN_WEB_DIR/package.json" \
      -newer "$ADMIN_WEB_DIR/dist/index.html" -print -quit 2>/dev/null | grep -q .; then
      needs_web_build=1
    fi
    ;;
  *) die "E2E_WEB_BUILD 只能是 auto|always|never：$E2E_WEB_BUILD" ;;
esac
if [[ "$needs_web_build" == "1" ]]; then
  log "构建 admin-web（npm run build，含 vue-tsc type-check）..."
  (cd "$ADMIN_WEB_DIR" && npm run build) > "$RESULTS_DIR/admin-web-build.log" 2>&1 || {
    tail -40 "$RESULTS_DIR/admin-web-build.log" >&2 || true
    die "admin-web 构建失败，详见 $RESULTS_DIR/admin-web-build.log"
  }
fi
log "admin-web dist：$ADMIN_WEB_DIR/dist/index.html"

# ---------------------------------------------------------------------------
# 4. 启动独立后端 18084（关闭调度、开启微信 mock）
# ---------------------------------------------------------------------------
: > "$BACKEND_LOG"
DB_URL="jdbc:mysql://127.0.0.1:${E2E_DB_PORT}/${E2E_DB_NAME}?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true&rewriteBatchedStatements=true" \
DB_USERNAME=prop DB_PASSWORD=proppass \
SERVER_PORT="$E2E_PORT" \
APP_SCHEDULING_ENABLED=false \
WECHAT_MOCK_ENABLED=true \
JWT_SECRET="property-services-ui-e2e-jwt-secret-2026" \
  nohup java -jar "$JAR" > "$BACKEND_LOG" 2>&1 &
BACKEND_PID=$!
log "启动独立后端 pid=${BACKEND_PID}（日志 ${BACKEND_LOG}）"

BACKEND_READY=0
for _ in $(seq 1 120); do
  if curl -fsS "http://127.0.0.1:${E2E_PORT}/api/health" >/dev/null 2>&1; then BACKEND_READY=1; break; fi
  if ! kill -0 "$BACKEND_PID" 2>/dev/null; then
    tail -40 "$BACKEND_LOG" >&2 || true
    die "后端启动失败（进程已退出），详见 $BACKEND_LOG"
  fi
  sleep 0.5
done
[[ "$BACKEND_READY" == "1" ]] || { tail -40 "$BACKEND_LOG" >&2 || true; die "后端在 60s 内未就绪"; }
log "后端就绪：http://127.0.0.1:${E2E_PORT}/api/health"

# ---------------------------------------------------------------------------
# 5. 启动 admin-web production preview（VITE_API_PROXY_TARGET → 18084）
# ---------------------------------------------------------------------------
: > "$PREVIEW_LOG"
cd "$ADMIN_WEB_DIR"
VITE_API_PROXY_TARGET="http://127.0.0.1:${E2E_PORT}" \
  nohup node node_modules/vite/bin/vite.js preview --port "$E2E_UI_PORT" --strictPort --host 127.0.0.1 > "$PREVIEW_LOG" 2>&1 &
PREVIEW_PID=$!
echo "$PREVIEW_PID" > "$PREVIEW_PID_FILE"
cd "$ROOT_DIR"
log "启动 admin preview pid=${PREVIEW_PID}（日志 ${PREVIEW_LOG}）"

PREVIEW_READY=0
for _ in $(seq 1 60); do
  if curl -fsS "http://127.0.0.1:${E2E_UI_PORT}/" >/dev/null 2>&1; then PREVIEW_READY=1; break; fi
  if ! kill -0 "$PREVIEW_PID" 2>/dev/null; then
    tail -30 "$PREVIEW_LOG" >&2 || true
    die "admin preview 启动失败，详见 $PREVIEW_LOG"
  fi
  sleep 0.5
done
[[ "$PREVIEW_READY" == "1" ]] || { tail -30 "$PREVIEW_LOG" >&2 || true; die "admin preview 在 30s 内未就绪"; }

# 验证 preview 的 /api 代理确实指到 18084 独立后端（而不是 8080 演示后端）
PROXY_HEALTH="$(curl -fsS "http://127.0.0.1:${E2E_UI_PORT}/api/health")"
printf '%s' "$PROXY_HEALTH" | grep -q '"status":"UP"' || die "preview /api 代理未生效：$PROXY_HEALTH"
log "admin preview 就绪：http://127.0.0.1:${E2E_UI_PORT}/（/api 代理 → 18084 验证通过）"

# ---------------------------------------------------------------------------
# 6. 运行 Playwright（Google Chrome / 1440×900 / 单 worker 串行）
# ---------------------------------------------------------------------------
cd "$E2E_DIR"
set +e
E2E_BASE_URL="http://127.0.0.1:${E2E_UI_PORT}" \
E2E_API_URL="http://127.0.0.1:${E2E_PORT}" \
E2E_RUN_ID="$E2E_RUN_ID" \
  npx playwright test "$@"
TEST_EXIT=$?
set -e
cd "$ROOT_DIR"

# 汇总结果（即使有失败也生成 run-summary.json，便于排查）
node "$E2E_DIR/summarize-run.mjs" --test-exit-code "$TEST_EXIT" || true

if [[ "$TEST_EXIT" -ne 0 ]]; then
  warn "E2E 存在失败用例（exit=${TEST_EXIT}）；查看 $E2E_DIR/playwright-report 或 results/run-summary.json"
else
  log "E2E 全部通过 ✅"
fi
exit "$TEST_EXIT"
