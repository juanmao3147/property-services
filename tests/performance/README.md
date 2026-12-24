# 500 并发性能压测

## 目标

对应性能需求：

- 97.5% 的基础页面请求与跳转 ≤ 2 秒；
- 业务高峰期 ≤ 5 秒；
- 系统容量支持 **500 个并发用户操作**。

本压测使用零依赖 Node 脚本，模拟 500 个并发虚拟用户（默认 70% 业主、25% 物业、5% 管理员）循环访问真实页面接口，记录吞吐、错误率与 P50/P90/P95/P97.5/P99/Max 延迟。

## 运行

前置：MySQL 容器已启动（`bash scripts/start-db.sh`）；后端依赖已安装；Node 18+。

```bash
# 推荐：独立性能库 property_services_perf + 后端 18081 端口；不动演示库
bash scripts/perf-test.sh

# 自定义参数
CONCURRENCY=500 DURATION_SECONDS=60 THINK_MS=120 bash scripts/perf-test.sh

# 更激进的高峰场景（更低思考时间、更高吞吐压力）
THINK_MS=30 DURATION_SECONDS=30 bash scripts/perf-test.sh
```

也可以对已运行的后端直接压测（注意会向该后端写入登录审计）：

```bash
BASE_URL=http://127.0.0.1:8080/api CONCURRENCY=500 DURATION_SECONDS=60 THINK_MS=120 \
  node tests/performance/load-test.mjs
```

结果 JSON 写入 `tests/performance/results/`（已 gitignore），终端打印摘要与判定；压测后端日志写入 `tests/performance/results/perf-backend.log`。

## 负载模型（只读，模拟页面浏览/切换）

| 角色（占比） | 接口组合（权重） |
|---|---|
| 业主 70% | 公告 20、报修 15、诉求 10、账单 20、基金公示 15、消息 10、我的房屋 5、未读数 5 |
| 物业 25% | 报修 25、诉求 20、账单 15、公告 10、看板 10、基金 10、消息 5、未读数 5 |
| 管理员 5% | 看板 25、审计日志 15、报修 15、诉求 15、账单 10、公告 10、消息 10 |

- 每个虚拟用户循环：随机选接口 → 请求 → 随机思考 120ms（±40%）。预热 8 秒后开始记录，正式记录 60 秒。
- 写操作（缴费、接单、评价、基金登记等）的正确性/并发安全由后端集成测试与 Playwright E2E 覆盖；本压测聚焦“500 并发用户操作”的读路径容量。
- 登录只发生在压测开始时（3 个种子账号各一次）；请求复用 HTTP keep-alive 连接。

## 判定标准

- `overall.p97_5Ms <= 2000`（97.5% 请求 ≤ 2 秒）
- `overall.maxMs <= 5000`（峰值 ≤ 5 秒）
- `errorRatePct < 1%`
- 脚本在未达标时退出码 1。

> 实测结果、环境与调优记录归档于 [docs/TEST_REPORT.md](../../docs/TEST_REPORT.md)。运行环境为本地 podman 虚拟机（4 vCPU / 4GiB）+ 本机 Spring Boot / MySQL 容器，属于单机基准；生产环境可水平扩展后端实例。
