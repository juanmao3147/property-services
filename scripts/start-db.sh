#!/usr/bin/env bash
# 启动小区物业便民服务系统的 MySQL 8.4 容器（podman）。
# - 宿主机默认 3307 端口（避免与本机已有 3306 冲突）；可用 MYSQL_PORT 覆盖
# - 容器 / 数据卷 / 库名/账号保持一致；已有容器则直接启动，不破坏数据
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CONTAINER="${MYSQL_CONTAINER:-property-services-mysql}"
VOLUME="${MYSQL_VOLUME:-property-services-mysql-data}"
IMAGE="${MYSQL_IMAGE:-docker.io/library/mysql:8.4}"
PORT="${MYSQL_PORT:-3307}"
ROOT_PASSWORD="${MYSQL_ROOT_PASSWORD:-proppass}"
DB_NAME="${MYSQL_DATABASE:-property_services}"
APP_USER="${MYSQL_USER:-prop}"
APP_PASSWORD="${MYSQL_PASSWORD:-proppass}"

if ! command -v podman >/dev/null 2>&1; then
  echo "未找到 podman，请先安装 podman。" >&2
  exit 1
fi

if ! podman info >/dev/null 2>&1; then
  echo "[db] podman machine 未就绪，尝试启动已有 machine..."
  MACHINE="$(podman machine list --format '{{.Name}}' 2>/dev/null | head -1 || true)"
  if [ -z "$MACHINE" ]; then
    echo "未找到 podman machine，请先执行: podman machine init --now" >&2
    exit 1
  fi
  podman machine start "$MACHINE" >/dev/null 2>&1 || true
  for _ in $(seq 1 30); do
    podman info >/dev/null 2>&1 && break
    sleep 2
  done
fi

if podman container exists "$CONTAINER"; then
  if ! podman ps --format '{{.Names}}' | grep -qx "$CONTAINER"; then
    echo "[db] 启动已存在的容器 $CONTAINER ..."
    podman start "$CONTAINER" >/dev/null
  else
    echo "[db] 容器 $CONTAINER 已在运行。"
  fi
else
  echo "[db] 创建并启动 MySQL 容器 $CONTAINER（端口 ${PORT} -> 3306）..."
  podman volume create "$VOLUME" >/dev/null
  podman run -d --name "$CONTAINER" \
    -e TZ=Asia/Shanghai \
    -e MYSQL_ROOT_PASSWORD="$ROOT_PASSWORD" \
    -e MYSQL_ROOT_HOST=% \
    -e MYSQL_DATABASE="$DB_NAME" \
    -e MYSQL_USER="$APP_USER" \
    -e MYSQL_PASSWORD="$APP_PASSWORD" \
    -p "${PORT}:3306" \
    -v "${VOLUME}:/var/lib/mysql" \
    -v "${ROOT_DIR}/deploy/mysql/init:/docker-entrypoint-initdb.d:ro,Z" \
    "$IMAGE" \
    --character-set-server=utf8mb4 \
    --collation-server=utf8mb4_unicode_ci \
    --default-time-zone=+08:00 >/dev/null
fi

echo "[db] 等待 MySQL 就绪..."
READY=0
for _ in $(seq 1 60); do
  if podman exec "$CONTAINER" mysqladmin ping -h 127.0.0.1 -u"$APP_USER" -p"$APP_PASSWORD" --silent >/dev/null 2>&1; then
    READY=1
    break
  fi
  sleep 2
done
if [ "$READY" -ne 1 ]; then
  echo "[db] MySQL 在预期时间内未就绪，请查看: podman logs $CONTAINER" >&2
  exit 1
fi

echo "[db] MySQL 已就绪：127.0.0.1:${PORT} / 数据库 ${DB_NAME} / 用户 ${APP_USER}"
echo "[db] 应用库连接: jdbc:mysql://127.0.0.1:${PORT}/${DB_NAME}"
