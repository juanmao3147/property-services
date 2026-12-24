# 管理端页面截图（E2E 验收留档）

> 全部为 `admin-web` **真实页面 + 真实后端（独立 18084 / 独立库 `property_services_ui`）** 在 Playwright E2E 中自动截取，
> 视口 **1440×900**（`animations: 'disabled'`，无 DevTools）；由 `tests/e2e/run-e2e.sh` 一键重跑生成。
> 用例与断言详见 [`tests/e2e/README.md`](../../tests/e2e/README.md)，耗时数据见 `tests/e2e/results/ui-timing.json`。

## 标准清单

| 文件 | 页面 / 状态 | 生成用例 |
|---|---|---|
| `admin-login.png` | 登录页（未登录访问 `/` → `/login`）；空表单 + 演示账号 | 01-login |
| `admin-dashboard.png` | 数据看板（全部小区、近 30 天；KPI 与 12 图表） | 02-dashboard |
| `admin-dashboard-full.png` | 数据看板**整页全高**（1440×3047） | 02-dashboard |
| `admin-announcements.png` | 公告通知列表（含本轮新建并发布的 E2E 公告） | 03-community |
| `admin-buildings.png` | 楼栋管理（阳光花园小区筛选 + 本轮新增楼栋） | 03-community |
| `admin-rooms.png` | 房屋管理（关键字命中本轮新增房屋） | 03-community |
| `admin-users.png` | 住户与账号（关键字命中本轮新增用户） | 03-community |
| `admin-repairs.png` | 报修工单列表（新闭环工单置顶，已评价） | 04-repairs |
| `admin-repair-detail.png` | 报修详情抽屉（待业主确认 + 维修结果 + 时间线） | 04-repairs |
| `admin-appeals.png` | 诉求投诉列表（督办 2 次 · 已办结） | 05-appeals |
| `admin-billing.png` | 费用管理 · 账单列表（新生成历史账期 2026-09，逾期/已缴清） | 06-billing |
| `admin-fund.png` | 大修基金（总览 KPI + 楼栋平衡表 + 缴存/支出流水） | 07-fund |
| `admin-audit.png` | 操作日志（ADMIN；本轮最新操作） | 08-audit |
| `admin-403.png` | STAFF 直接访问 `/audit` → 无权限页面（403） | 09-rbac |

## 可选补充

| 文件 | 页面 / 状态 | 生成用例 |
|---|---|---|
| `admin-login-owner-blocked.png` | OWNER 登录被拒：「业主账号请使用微信小程序登录」 | 01-login |
| `admin-repair-timeline.png` | 报修详情时间线滚动视图（提交/受理/开始/完工/确认/评价） | 04-repairs |
| `admin-billing-generate.png` | 生成月度账单后的 created / skipped / totalAmount 提示条 | 06-billing |
| `admin-fund-reconcile.png` | 重新对账弹窗（对账通过 / balanced / 差额 ¥0.00） | 07-fund |
| `admin-users-readonly.png` | STAFF 只读的住户与账号页（无新增/编辑/重置按钮） | 09-rbac |

## 说明

- 截图反映**当次运行**的数据状态：每轮 `run-e2e.sh` 会重置 `property_services_ui`，随后按用例顺序写入公告/楼栋/房屋/用户/报修/诉求/账单/基金/审计数据；`admin-dashboard.png` 在业务写入前截取（种子 + 登录审计状态）。
- 目录中不包含浏览器开发者工具或 mock 数据；`admin-billing.png` / `admin-fund.png` 含本轮真实生成的流水与状态。
- 视口图尺寸：`sips -g pixelWidth -g pixelHeight docs/screenshots/*.png` → 1440×900；`admin-dashboard-full.png` → 1440×3047。
