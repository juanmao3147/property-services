#!/usr/bin/env bash
# 小区物业便民服务系统 · podman 全栈部署脚本（MySQL + 后端 + 管理端 Nginx）
#
# 用法：
#   bash scripts/deploy-podman.sh up        # 构建镜像并启动全部容器（默认）
#   bash scripts/deploy-podman.sh down      # 停止并移除容器（保留 MySQL 数据卷）
#   bash scripts/deploy-podman.sh restart   # 重启
#   bash scripts/deploy-podman.sh logs [服务] # 查看日志
#   bash scripts/deploy-podman.sh status    # 查看容器与访问地址
#   bash scripts/deploy-podman.sh reset     # ⚠ 删除容器 + 数据卷（清空全部数据）
#
# 前置：podman 及 podman-compose（macOS: brew install podman-compose；Linux: pipx install podman-compose）
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
COMPOSE_FILE="${ROOT_DIR}/deploy/podman-compose.yaml"
ACTION="${1:-up}"
shift || true

if ! command -v podman >/dev/null 2>&1; then
  echo "未找到 podman，请先安装 podman。" >&2
  exit 1
fi
if ! command -v podman-compose >/dev/null 2>&1 && ! podman compose version >/dev/null 2>&1; then
  echo "未找到 podman-compose。macOS: brew install podman-compose；Linux: pipx install podman-compose" >&2
  exit 1
fi

COMPOSE_CMD=(podman-compose)
if ! command -v podman-compose >/dev/null 2>&1; then
  COMPOSE_CMD=(podman compose)
fi

cd "$ROOT_DIR"

# 加载 deploy/.env（若存在）
if [ -f deploy/.env ]; then
  set -a
  # shellcheck disable=SC1091
  source deploy/.env
  set +a
fi
ADMIN_PORT="${ADMIN_PORT:-8088}"
BACKEND_PORT="${BACKEND_PORT:-18080}"

case "$ACTION" in
  up)
    echo "[deploy] 构建并启动全栈（podman-compose）..."
    "${COMPOSE_CMD[@]}" -f "$COMPOSE_FILE" up -d --build
    echo "[deploy] 等待管理端就绪..."
    for _ in $(seq 1 45); do
      if curl -fsS "http://127.0.0.1:${ADMIN_PORT}/" >/dev/null 2>&1; then
        break
      fi
      sleep 2
    done
    echo "[deploy] 管理端:  http://127.0.0.1:${ADMIN_PORT}  (admin / Prop@123)"
    echo "[deploy] 后端健康: http://127.0.0.1:${BACKEND_PORT}/api/health"
    curl -fsS "http://127.0.0.1:${BACKEND_PORT}/api/health" || true
    echo
    ;;
  down)
    "${COMPOSE_CMD[@]}" -f "$COMPOSE_FILE" down
    ;;
  restart)
    "${COMPOSE_CMD[@]}" -f "$COMPOSE_FILE" restart
    ;;
  logs)
    "${COMPOSE_CMD[@]}" -f "$COMPOSE_FILE" logs -f --tail=100 "$@"
    ;;
  status)
    "${COMPOSE_CMD[@]}" -f "$COMPOSE_FILE" ps
    echo "管理端: http://127.0.0.1:${ADMIN_PORT}   后端: http://127.0.0.1:${BACKEND_PORT}/api/health"
    ;;
  reset)
    echo "⚠ 即将删除全部容器与 MySQL 数据卷 property-services-compose-mysql-data。"
    read -r -p "确认清空数据请输入 YES: " confirm
    if [ "$confirm" = "YES" ]; then
      "${COMPOSE_CMD[@]}" -f "$COMPOSE_FILE" down -v
      podman volume rm property-services-compose-mysql-data >/dev/null 2>&1 || true
      echo "已清空。"
    else
      echo "已取消。"
    fi
    ;;
  *)
    echo "用法: bash scripts/deploy-podman.sh {up|down|restart|logs [service]|status|reset}" >&2
    exit 1
    ;;
esac
