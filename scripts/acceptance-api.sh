#!/usr/bin/env bash
# =============================================================================
# 小区物业便民服务系统 · 跨模块 API 验收测试一键脚本
# -----------------------------------------------------------------------------
# 功能：
#   1) 重置独立 e2e 数据库（默认 property_services_e2e），不影响演示库/其他测试库；
#   2) 如 backend/target/property-services-backend.jar 不存在或源码有更新则构建；
#   3) 在独立端口（默认 18082）启动后端（关闭定时任务，开启微信 mock）；
#   4) 等待 /api/health 就绪后运行 tests/api/acceptance.mjs（真实 HTTP 验收）；
#   5) 无论成功失败，通过 trap 清理本次启动的后端进程（绝不触碰 8080 演示服务）。
#
# 用法：
#   bash scripts/acceptance-api.sh
#
# 常用环境变量：
#   E2E_PORT=18082                   验收后端端口（不要用 8080）
#   E2E_DB_NAME=property_services_e2e 独立 e2e 库名（禁止 property_services / property_services_test*）
#   E2E_DB_PORT=3307                 MySQL 宿主机端口
#   E2E_BUILD=auto|always|never      是否需要构建 jar（auto：缺失或源码更新时构建）
#   E2E_RESET_DB=true                运行前 DROP + CREATE e2e 库（保证可重复运行）
#   E2E_RUN_ID=XXXX                  可选：固定运行标识（默认时间戳+随机）
#   MYSQL_CONTAINER=property-services-mysql
# =============================================================================
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BACKEND_DIR="$ROOT_DIR/backend"
TEST_SCRIPT="$ROOT_DIR/tests/api/acceptance.mjs"
JAR="${E2E_JAR:-$BACKEND_DIR/target/property-services-backend.jar}"
LOG_DIR="$ROOT_DIR/tests/api/.artifacts"

E2E_PORT="${E2E_PORT:-18082}"
LOG_FILE="$LOG_DIR/backend-${E2E_PORT}.log"
DB_NAME="${E2E_DB_NAME:-property_services_e2e}"
DB_HOST="${E2E_DB_HOST:-127.0.0.1}"
DB_PORT="${E2E_DB_PORT:-3307}"
DB_USER="${E2E_DB_USER:-dbadmin}"
DB_PASSWORD="${E2E_DB_PASSWORD:-dbadmin}"
MYSQL_CONTAINER="${MYSQL_CONTAINER:-property-services-mysql}"
BUILD_MODE="${E2E_BUILD:-auto}"
RESET_DB="${E2E_RESET_DB:-true}"

BACKEND_PID=""

log()  { printf '[e2e] %s\n' "$*"; }
warn() { printf '[e2e][warn] %s\n' "$*" >&2; }
die()  { printf '[e2e][error] %s\n' "$*" >&2; exit 1; }

cleanup() {
  if [[ -n "${BACKEND_PID:-}" ]] && kill -0 "$BACKEND_PID" 2>/dev/null; then
    log "清理验收后端进程 pid=$BACKEND_PID ..."
    kill "$BACKEND_PID" 2>/dev/null || true
    for _ in $(seq 1 30); do
      kill -0 "$BACKEND_PID" 2>/dev/null || break
      sleep 0.2
    done
    if kill -0 "$BACKEND_PID" 2>/dev/null; then
      warn "后端未在 6s 内优雅退出，发送 SIGKILL"
      kill -9 "$BACKEND_PID" 2>/dev/null || true
    fi
    wait "$BACKEND_PID" 2>/dev/null || true
    log "验收后端已清理"
  fi
  return 0
}
trap cleanup EXIT
trap 'exit 130' INT TERM

# ---------------------------------------------------------------------------
# 0. 参数与环境自检
# ---------------------------------------------------------------------------
[[ "$E2E_PORT" =~ ^[0-9]+$ ]] || die "E2E_PORT 必须是数字：$E2E_PORT"
[[ "$E2E_PORT" != "8080" ]] || die "E2E_PORT 不能是 8080（演示后端端口），请使用如 18082"
[[ "$E2E_PORT" != "3307" ]] || die "E2E_PORT 不能与 MySQL 3307 冲突"
[[ "$DB_NAME" =~ ^[A-Za-z0-9_]+$ ]] || die "E2E_DB_NAME 只允许字母/数字/下划线：$DB_NAME"
if [[ "$DB_NAME" == "property_services" || "$DB_NAME" == property_services_test* ]]; then
  die "拒绝重置受保护数据库 '$DB_NAME'；请使用专用 e2e 库（默认 property_services_e2e）"
fi
[[ -f "$TEST_SCRIPT" ]] || die "缺少验收脚本：$TEST_SCRIPT"
command -v node >/dev/null 2>&1 || die "未找到 node（需要 Node 18+）"
command -v java >/dev/null 2>&1 || die "未找到 java（需要 JDK 17+）"

mkdir -p "$LOG_DIR"

log "worktree : $ROOT_DIR"
log "端口     : ${E2E_PORT}（独立验收后端，不使用 8080）"
log "e2e 库   : $DB_NAME @ ${DB_HOST}:${DB_PORT}（容器 ${MYSQL_CONTAINER}）"
log "日志     : $LOG_FILE"

# ---------------------------------------------------------------------------
# 1. 端口占用检查（避免误连/误杀其他进程）
# ---------------------------------------------------------------------------
port_in_use=0
if command -v lsof >/dev/null 2>&1; then
  if lsof -nP -iTCP:"$E2E_PORT" -sTCP:LISTEN >/dev/null 2>&1; then
    port_in_use=1
  fi
else
  if (echo >/dev/tcp/127.0.0.1/"$E2E_PORT") >/dev/null 2>&1; then
    port_in_use=1
  fi
fi
if [[ "$port_in_use" -eq 1 ]]; then
  warn "端口 $E2E_PORT 已被占用："
  (command -v lsof >/dev/null 2>&1 && lsof -nP -iTCP:"$E2E_PORT" -sTCP:LISTEN) || true
  die "请释放端口或设置 E2E_PORT 为其他空闲端口（如 E2E_PORT=18083）后重试"
fi

# ---------------------------------------------------------------------------
# 2. 确认 MySQL 容器可用并创建/重置 e2e 库
# ---------------------------------------------------------------------------
command -v podman >/dev/null 2>&1 || die "未找到 podman（需要 property-services-mysql 容器）"

if ! podman exec "$MYSQL_CONTAINER" true >/dev/null 2>&1; then
  warn "MySQL 容器 $MYSQL_CONTAINER 未运行，尝试通过 scripts/start-db.sh 启动 ..."
  MYSQL_PORT="$DB_PORT" bash "$ROOT_DIR/scripts/start-db.sh" >/dev/null || die "无法启动 MySQL 容器 $MYSQL_CONTAINER"
fi

mysql_exec() {
  podman exec -e MYSQL_PWD="$DB_PASSWORD" "$MYSQL_CONTAINER" \
    mysql -h127.0.0.1 -u"$DB_USER" -N -B -e "$1"
}

mysql_exec "SELECT 1;" >/dev/null 2>&1 || die "无法连接 MySQL（容器 ${MYSQL_CONTAINER}，用户 ${DB_USER}）"

if [[ "$RESET_DB" == "true" ]]; then
  log "重置 e2e 数据库 ${DB_NAME}（DROP + CREATE，仅影响该库）..."
  mysql_exec "DROP DATABASE IF EXISTS \`$DB_NAME\`; CREATE DATABASE \`$DB_NAME\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
else
  log "E2E_RESET_DB=false：保留现有库 ${DB_NAME}（仅确保存在）..."
  mysql_exec "CREATE DATABASE IF NOT EXISTS \`$DB_NAME\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
fi
log "e2e 数据库就绪（Flyway 将在后端启动时 V1/V2 建表+种子）"

# ---------------------------------------------------------------------------
# 3. 构建 jar（不存在或源码更新时）
# ---------------------------------------------------------------------------
needs_build=0
case "$BUILD_MODE" in
  always) needs_build=1 ;;
  never)
    [[ -f "$JAR" ]] || die "E2E_BUILD=never 但 jar 不存在：$JAR"
    ;;
  auto)
    if [[ ! -f "$JAR" ]]; then
      needs_build=1
    elif [[ -n "$(find "$BACKEND_DIR/src/main" "$BACKEND_DIR/pom.xml" -type f -newer "$JAR" -print -quit 2>/dev/null || true)" ]]; then
      needs_build=1
      log "检测到 backend 源码比 jar 新，需要重新构建"
    fi
    ;;
  *) die "E2E_BUILD 仅支持 auto|always|never：$BUILD_MODE" ;;
esac

if [[ "$needs_build" -eq 1 ]]; then
  command -v mvn >/dev/null 2>&1 || die "需要构建 jar 但未找到 mvn（可设置 E2E_BUILD=never 复用已有 jar）"
  log "构建后端 jar（mvn -B -ntp -DskipTests package）..."
  ( cd "$BACKEND_DIR" && mvn -B -ntp -DskipTests package )
  [[ -f "$JAR" ]] || die "构建完成但未找到 jar：$JAR"
else
  log "复用已有 jar：${JAR}（$(date -r "$JAR" '+%Y-%m-%d %H:%M:%S')）"
fi

# ---------------------------------------------------------------------------
# 4. 启动独立验收后端（关闭调度，开启微信 mock，独立库）
# ---------------------------------------------------------------------------
DB_URL="jdbc:mysql://${DB_HOST}:${DB_PORT}/${DB_NAME}?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true&rewriteBatchedStatements=true"
E2E_JWT_SECRET="property-services-e2e-acceptance-jwt-secret-2026-must-be-long-enough-for-hs256"

: > "$LOG_FILE"
log "启动独立验收后端：SERVER_PORT=${E2E_PORT}，DB=${DB_NAME}，APP_SCHEDULING_ENABLED=false，WECHAT_MOCK_ENABLED=true"
(
  cd "$BACKEND_DIR"
  exec env \
    SERVER_PORT="$E2E_PORT" \
    DB_URL="$DB_URL" \
    DB_USERNAME="$DB_USER" \
    DB_PASSWORD="$DB_PASSWORD" \
    APP_SCHEDULING_ENABLED=false \
    WECHAT_MOCK_ENABLED=true \
    JWT_SECRET="$E2E_JWT_SECRET" \
    TZ=Asia/Shanghai \
    java -Duser.timezone=Asia/Shanghai -jar "$JAR"
) >>"$LOG_FILE" 2>&1 &
BACKEND_PID=$!
log "验收后端已启动（pid=${BACKEND_PID}），等待 /api/health 就绪 ..."

READY=0
for i in $(seq 1 120); do
  if ! kill -0 "$BACKEND_PID" 2>/dev/null; then
    warn "验收后端进程提前退出（启动失败）！后端日志末尾："
    tail -n 60 "$LOG_FILE" >&2 || true
    die "后端启动失败；完整日志：$LOG_FILE"
  fi
  if curl -fsS --max-time 2 "http://127.0.0.1:${E2E_PORT}/api/health" >/dev/null 2>&1; then
    READY=1
    break
  fi
  sleep 1
done
if [[ "$READY" -ne 1 ]]; then
  warn "等待 120s 后健康检查仍未就绪，后端日志末尾："
  tail -n 60 "$LOG_FILE" >&2 || true
  die "验收后端启动超时"
fi
log "后端健康检查通过：http://127.0.0.1:${E2E_PORT}/api/health"

# ---------------------------------------------------------------------------
# 5. 运行验收测试（真实 HTTP）
# ---------------------------------------------------------------------------
set +e
API_BASE="http://127.0.0.1:${E2E_PORT}/api" \
  E2E_RUN_ID="${E2E_RUN_ID:-}" \
  node "$TEST_SCRIPT"
TEST_EXIT=$?
set -e

if [[ "$TEST_EXIT" -ne 0 ]]; then
  warn "验收测试未通过（退出码 ${TEST_EXIT}）；可查看后端日志：$LOG_FILE"
else
  log "验收测试全部通过"
fi

exit "$TEST_EXIT"
