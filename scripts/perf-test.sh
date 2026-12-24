#!/usr/bin/env bash
# 500 并发性能验收脚本：在独立性能库（property_services_perf）上启动后端 18081 端口并执行压测。
# 不会污染演示库 property_services；默认 500 并发、60 秒记录、8 秒预热、平均思考 120ms。
#
# 用法：
#   bash scripts/perf-test.sh
#   CONCURRENCY=500 DURATION_SECONDS=60 THINK_MS=120 bash scripts/perf-test.sh
#   THINK_MS=30 DURATION_SECONDS=30 bash scripts/perf-test.sh    # 高峰期/更激进场景
#
# 环境：MySQL（podman，scripts/start-db.sh）已运行；Maven / Node 已安装。
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

CONTAINER="${MYSQL_CONTAINER:-property-services-mysql}"
PERF_DB="${PERF_DB:-property_services_perf}"
PERF_PORT="${PERF_PORT:-18081}"
JAR="${ROOT_DIR}/backend/target/property-services-backend.jar"
LOG="${ROOT_DIR}/tests/performance/results/perf-backend.log"
mkdir -p "$(dirname "$LOG")"

if ! podman ps --format '{{.Names}}' | grep -qx "$CONTAINER"; then
  echo "[perf] MySQL 容器 $CONTAINER 未运行，请先执行 bash scripts/start-db.sh" >&2
  exit 1
fi

if [ ! -f "$JAR" ]; then
  echo "[perf] 未找到后端 jar，先执行打包..."
  (cd backend && mvn -B -ntp -DskipTests package)
fi

echo "[perf] 准备独立性能库 ${PERF_DB}（清空旧数据）..."
podman exec "$CONTAINER" mysql -h127.0.0.1 -udbadmin -pdbadmin -e \
  "DROP DATABASE IF EXISTS ${PERF_DB}; CREATE DATABASE ${PERF_DB} CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci; GRANT ALL PRIVILEGES ON ${PERF_DB}.* TO 'prop'@'%'; FLUSH PRIVILEGES;" 2>/dev/null

echo "[perf] 启动后端 :${PERF_PORT}（性能库，Flyway 自动建表+种子）..."
DB_URL="jdbc:mysql://127.0.0.1:3307/${PERF_DB}?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true&rewriteBatchedStatements=true" \
DB_USERNAME=prop DB_PASSWORD=proppass \
SERVER_PORT="$PERF_PORT" \
APP_SCHEDULING_ENABLED="${APP_SCHEDULING_ENABLED:-true}" \
DB_POOL_MAX="${DB_POOL_MAX:-40}" TOMCAT_MAX_THREADS="${TOMCAT_MAX_THREADS:-300}" \
  java -jar "$JAR" > "$LOG" 2>&1 &
BACKEND_PID=$!
cleanup() {
  if kill -0 "$BACKEND_PID" 2>/dev/null; then
    kill "$BACKEND_PID" 2>/dev/null || true
    wait "$BACKEND_PID" 2>/dev/null || true
  fi
}
trap cleanup EXIT

READY=0
for _ in $(seq 1 60); do
  if curl -fsS "http://127.0.0.1:${PERF_PORT}/api/health" >/dev/null 2>&1; then
    READY=1
    break
  fi
  if ! kill -0 "$BACKEND_PID" 2>/dev/null; then
    echo "[perf] 后端启动失败，日志：" >&2
    tail -30 "$LOG" >&2
    exit 1
  fi
  sleep 2
done
if [ "$READY" -ne 1 ]; then
  echo "[perf] 后端在预期时间内未就绪，日志：" >&2
  tail -30 "$LOG" >&2
  exit 1
fi
echo "[perf] 后端已就绪，开始压测..."

BASE_URL="http://127.0.0.1:${PERF_PORT}/api" \
CONCURRENCY="${CONCURRENCY:-500}" \
DURATION_SECONDS="${DURATION_SECONDS:-60}" \
WARMUP_SECONDS="${WARMUP_SECONDS:-8}" \
THINK_MS="${THINK_MS:-120}" \
OUTPUT_DIR="${OUTPUT_DIR:-${ROOT_DIR}/tests/performance/results}" \
  node tests/performance/load-test.mjs

RESULT=$?
echo "[perf] 后端日志：${LOG}"
exit $RESULT
