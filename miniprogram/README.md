# 邻里家 · 小区物业便民服务小程序

面向 **业主** 与 **物业工作人员 / 管理员** 的微信原生小程序（WXML / WXSS / JS / JSON），**不使用任何 npm 包或跨端框架**。  
与 `docs/API.md` 契约对齐，覆盖报修闭环、诉求督办、费用缴纳、大修基金公示、公告通知、消息中心等核心业务。

> 管理端专属能力（公告发布与编辑、收费标准、账单生成、楼栋/用户管理、统计看板、操作审计）由管理端 Web 提供，小程序专注 **业主端** 与 **物业移动工作台**。

---

## 1. 快速开始

### 1.1 前置条件

1. 启动后端（默认 `http://127.0.0.1:8080`），并确保数据库已执行 `V1/V2` 迁移与种子数据；
2. 安装 [微信开发者工具](https://developers.weixin.qq.com/miniprogram/dev/devtools/download.html)（本机：`/Applications/wechatwebdevtools.app`）；
3. 无需 `npm install`，直接导入即用。

### 1.2 导入微信开发者工具

1. 打开微信开发者工具 → **导入项目**；
2. 项目目录选择仓库中的 **`miniprogram/`**（即本 README 所在目录，内含 `project.config.json` / `app.json`）；
3. AppID：`project.config.json` 默认 `touristappid`；DevTools 2.02.2612010 实测导入页会禁用游客 AppID（红字「游客 AppID 无法使用此功能」），请点 AppID 旁 **「测试号」** 自动填入测试 AppID 后「创建」；DevTools 会把测试 AppID 写回 `project.config.json`（本机改动，验证后恢复 `touristappid`，不提交）。正式发布请替换为真实 AppID；
4. 本地联调已开启 `setting.urlCheck = false`（不校验合法域名），无需配置域名白名单；
5. 编译后默认进入登录页，点击演示身份卡片即可登录体验（见下方演示账号）。

> 也可以使用 CLI 打开：
> ```bash
> "/Applications/wechatwebdevtools.app/Contents/MacOS/cli" open --project "$(pwd)/miniprogram"
> ```
> 若 IDE 需要扫码登录 / 无法自动完成编译，请手动在开发者工具中导入并查看编译面板 —— 静态校验与构建级检查不依赖 IDE。自动化验收（已验证）：IDE 设置 → 安全开启服务端口 → `cli auto --project ... --auto-port 9420 --trust-project` → 在临时 Node 项目 `npm i miniprogram-automator` 后 `connect({wsEndpoint:'ws://127.0.0.1:9420'})`；详见 [docs/MINIPROGRAM_DEVTOOLS_VERIFICATION.md](../docs/MINIPROGRAM_DEVTOOLS_VERIFICATION.md)。

### 1.3 后端与数据

- 基础平台（认证、消息、个人资料）位于 `http://127.0.0.1:8080`；
- 报修 / 诉求 / 账单 / 基金 / 公告等接口由后端业务模块提供，契约见 `docs/API.md`；
- 首页、报修、诉求、账单等页面均调用真实 API，**没有本地假数据层**；
- 后端尚未启动或接口不可用时，页面会展示可重试的错误态并给出 Toast 提示。

---

## 2. 演示账号（mock 登录）

`config/index.js` 中 `useMockLogin: true` 时，登录页展示演示身份卡片，点击后调用 `POST /api/auth/wechat-login`，`code` 为后端种子账号的 mock code：

| 身份 | 姓名 | 角色 | 小区 | mock code |
|---|---|---|---|---|
| 业主 | 陈晨 | OWNER | 阳光花园小区 | `demo-owner` |
| 业主 | 林悦 | OWNER | 阳光花园小区 | `demo-owner2` |
| 业主 | 周舟 | OWNER | 翠湖雅苑 | `demo-owner3` |
| 物业工作人员 | 张敏 | STAFF | 阳光花园小区 | `demo-staff` |
| 管理员 | 系统管理员 | ADMIN + STAFF | 全部小区 | `demo-admin` |

- 种子账号密码均为 `Prop@123`（管理端 Web 使用）；小程序不需要输入密码。
- 后端需保持 `WECHAT_MOCK_ENABLED=true`（默认）。mock code 无效时登录接口返回 400，登录页会提示错误信息。
- 登录页底部提供 **「免登录查看大修基金公示」** 入口，公开公示无需登录即可查看。

推荐体验路径：

1. **业主 · 陈晨（demo-owner）**：首页查看待缴账单 / 进行中报修 / 待确认工单 → 提交报修 → 查看时间线；待确认工单可「确认完成」或「申请重办」；已确认工单可 1–5 星评价；诉求可「督办」与「确认办结」；费用中心可筛选账期并「立即缴费」。
2. **业主 · 林悦（demo-owner2）**：有待确认工单、待确认办结的投诉（可确认办结）、逾期账单等数据，适合演示异议重办 / 督办 / 逾期缴费。
3. **业主 · 周舟（demo-owner3）**：翠湖雅苑数据，可验证跨小区数据隔离（只能看到自己的房屋、报修、诉求、账单与所属小区公告）。
4. **物业 · 张敏（demo-staff）**：移动工作台：待受理 / 处理中 / 超时工单统计 → 接单派工（可自定义维修人员）→ 开始维修 → 提交完工；诉求受理 → 开始处理 → 反馈结果 → 确认办结。
5. **管理员 · 系统管理员（demo-admin）**：跨小区查看；报修工单可「升级督办」（仅 ADMIN 可见），诉求可发起督办。
6. **未登录**：登录页 → 大修基金公示（公开数据）；登录后优先展示所属小区数据。

---

## 3. 页面清单

| # | 页面 | 路径 | 说明 |
|---|---|---|---|
| 1 | 登录 | `pages/login/login` | 品牌视觉 / mock 身份卡片 / 真实 `wx.login` 模式 / 自动校验 `/auth/me` / 过期提示 / 免登录基金入口 |
| 2 | 首页 | `pages/home/home` | 问候 + 小区 + 角色标签；业主费用概览与报修待办；工作人员工作台统计（待受理 / 处理中 / 超时 / 待受理诉求）；6 个快捷入口（报修、诉求、费用、公告、大修基金、消息，带角标）；最近 3 条公告；待处理报修；下拉刷新、`onShow` 刷新 |
| 3 | 公告列表 | `pages/announcements/list` | 分类（全部 / 小区公告 / 装修通知）；工作人员额外可按状态筛草稿；分页加载、下拉刷新、置顶标记 |
| 4 | 公告详情 | `pages/announcements/detail` | 标题 / 分类 / 发布时间 / 发布人 / 浏览量 / 正文保留换行；调用详情接口增加浏览；分享 |
| 5 | 报修列表 | `pages/repairs/list` | 状态筛选（全部 / 待受理 / 已派工 / 维修中 / 待确认 / 返工中 / 已确认 / 已评价）；工作人员「仅看超时」；超时 / 升级 / 返工标记；业主悬浮「我要报修」 |
| 6 | 提交报修 | `pages/repairs/create` | 房屋（`/rooms/mine`）/ 分类 / 紧急度 / 标题 / 描述 / 联系人 / 电话；校验；成功跳详情 |
| 7 | 报修详情 | `pages/repairs/detail` | 状态进度与完整时间线（含 REMINDER / ESCALATED）；工单信息；维修结果；评价；业主确认 / 申请重办 / 1–5 星评价；工作人员接单派工 / 开始维修 / 提交完工；ADMIN 升级督办；10 秒轮询 + `onShow` 刷新 |
| 8 | 诉求列表 | `pages/appeals/list` | 类型切换（全部 / 便民诉求 / 投诉）+ 状态筛选；督办次数 / 状态标签；业主悬浮「提交诉求」 |
| 9 | 提交诉求 | `pages/appeals/create` | 房屋 / 类型 / 分类（7 项）/ 标题 / 内容 / 联系电话；校验；成功跳详情 |
| 10 | 诉求详情 | `pages/appeals/detail` | 时间线（含督办记录）/ 处理结果 / 督办历史；业主督办 / 确认办结；工作人员受理 → 开始处理 → 反馈结果 → 办结；ADMIN 可督办；10 秒轮询 + `onShow` 刷新 |
| 11 | 费用列表 | `pages/bills/list` | 费用汇总（待缴 / 逾期金额与笔数）；状态 / 费用类型 / 账期筛选；业主仅本人，工作人员可见全部（标注业主）；分页、下拉刷新 |
| 12 | 账单详情 | `pages/bills/detail` | 费用明细、缴费状态、支付记录；「立即缴费」/「登记缴费」弹层选择微信支付 / 支付宝 / 银行卡并确认后调用 `/bills/{id}/pay`；成功刷新支付方式 / 时间 / 流水号 |
| 13 | 大修基金公示 | `pages/fund/index` | 汇总（缴存 / 支出 / 余额 + 平衡徽标 + 公式 + 差额）；楼栋卡片（余额、缴存 / 支出、平衡状态）；点击楼栋加载明细；缴存 / 支出流水；「公示信息」说明；免登录可看；下拉刷新 |
| 14 | 消息中心 | `pages/notifications/index` | 全部 / 未读筛选；未读标记；点击标已读并按 `link` 跳转（tabBar 页面 `switchTab`，其他 `navigateTo`）；全部已读；空态；下拉刷新；分页 |
| 15 | 我的 | `pages/profile/index` | 头像 / 姓名 / 角色 / 小区 / 手机；我的公告、大修基金公示、消息中心、关于与使用说明；演示账号提示与切换身份；退出登录 |
| 16 | 关于与使用说明 | `pages/about/index` | 功能一览、角色说明、使用指引、演示账号、常见问题、技术信息 |

底部 tabBar（5 项）：**首页 / 报修 / 诉求 / 费用 / 我的**（`images/tab/` 下 10 个 81×81 PNG，正常色 + 品牌选中色）。

---

## 4. 角色权限与界面差异

| 能力 | 业主 OWNER | 物业 STAFF | 管理员 ADMIN |
|---|---|---|---|
| 登录（mock / 微信） | ✅ | ✅ | ✅ |
| 首页费用概览、进行中报修、待确认工单 | ✅ | —（工作台视角） | —（工作台视角） |
| 首页待受理 / 处理中 / 超时 / 待受理诉求统计 | — | ✅ | ✅ |
| 提交报修、确认 / 申请重办 / 评价 | ✅ | —（只读 / 处理） | —（只读 / 处理） |
| 接单派工、开始维修、提交完工 | — | ✅ | ✅ |
| 升级督办报修工单（`/admin/repairs/{id}/escalate`） | — | — | ✅ |
| 提交诉求、督办、确认办结 | ✅ | — | 督办 ✅ |
| 受理 → 开始处理 → 反馈结果 → 办结诉求 | — | ✅ | ✅ |
| 查看本人房屋、报修、诉求、账单 | ✅（仅本人） | — | — |
| 查看全部报修 / 诉求 / 账单（标注业主） | — | ✅ | ✅ |
| 查看本小区已发布公告 | ✅ | ✅（全部，含草稿） | ✅（全部，含草稿） |
| 缴费 / 代业主登记缴费 | ✅ 本人 | ✅ 任意 | ✅ 任意 |
| 大修基金公示 | ✅（优先本小区） | ✅ | ✅（全部小区） |
| 消息中心 / 我的 / 关于 | ✅ | ✅ | ✅ |

角色判断集中在 `utils/auth.js`（`isOwner` / `isStaff` / `isAdmin` / `hasRole`）；按钮显隐按 **角色 + 当前状态** 双重判断。  
管理端专属能力不在小程序重复实现，首页为工作人员提供了「移动工作台」提示。

---

## 5. 配置说明（`config/index.js`）

| 配置 | 默认值 | 说明 |
|---|---|---|
| `baseUrl` | `http://127.0.0.1:8080/api` | 接口基地址，末尾不带 `/`；真机 / 生产改为 HTTPS 域名 |
| `useMockLogin` | `true` | `true`：登录页展示演示身份卡片（mock code）；`false`：调用 `wx.login()` 走真实微信登录 |
| `mockCodes` | `demo-owner` 等 | 与后端种子账号对应的 mock code |
| `demoAccounts` | 5 个演示身份 | 登录页卡片 & 关于页演示账号列表 |
| `subscribeTemplateIds` | `[]` | 订阅消息模板 ID；为空时不会调用 `wx.requestSubscribeMessage`，失败静默 |
| `requestTimeout` | `15000` | 单次请求超时（毫秒） |
| `maxConcurrentRequests` | `8` | 请求并发上限（微信限制 10，留出余量） |
| `pageSize` | `10` | 列表分页大小（页面内使用） |
| `repairCategories` | 8 项 | 报修分类（与种子数据一致，可扩展） |
| `appealCategories` | 7 项 | 诉求分类（`docs/API.md` 建议值） |
| `payMethods` | WECHAT / ALIPAY / BANK | 缴费方式选项 |
| `tabPages` | 5 个 tab 路径 | 消息 `link` 跳转时判断用 `switchTab` 还是 `navigateTo` |

### 5.1 mock 登录 ↔ 真实微信登录

**mock 模式（本地演示默认）**

- `config/index.js`：`useMockLogin: true`；
- 后端：`WECHAT_MOCK_ENABLED=true`（默认）；
- 登录页点击演示身份 → `POST /api/auth/wechat-login { code: "demo-owner" }`。

**真实模式**

1. 后端设置 `WECHAT_MOCK_ENABLED=false`，配置 `WECHAT_APP_ID` / `WECHAT_APP_SECRET`；
2. `project.config.json` 将 `appid` 替换为真实小程序 AppID（建议同时修改 `projectname`）；
3. `config/index.js` 将 `useMockLogin` 改为 `false`，`baseUrl` 改为已备案的 HTTPS 域名（如 `https://your-domain.com/api`）；
4. 微信公众平台 → 开发管理 → 开发设置 → 服务器域名：把 `https://your-domain.com` 加入 **request 合法域名**；
5. 登录页变为「微信一键登录」：`wx.login()` 取 `code` → `POST /api/auth/wechat-login`，首次登录后端按 `WECHAT_DEFAULT_COMMUNITY_ID` 自动注册业主；
6. 真机调试请关闭开发者工具的「不校验合法域名」并确认域名已备案 / 证书有效。

> **真机 / 局域网提示**：`127.0.0.1` 只适用于开发者工具模拟器或同一台机器的调试；真机预览请把 `baseUrl` 改为电脑的局域网 IP（如 `http://192.168.x.x:8080/api`，同样需要 `urlCheck=false` 才可用），或使用已备案的 HTTPS 域名。  
> **域名校验**：`project.config.json` 已设置 `setting.urlCheck=false` 方便本地 http 联调；正式发布前请配置合法域名并在开发者工具中重新打开合法域名校验。

### 5.2 订阅消息

- 在 `config/index.js` 的 `subscribeTemplateIds` 中填入模板 ID（最多 3 个），提交报修 / 诉求、缴费前会自动尝试 `wx.requestSubscribeMessage`；
- 用户拒绝、模板未配置或接口不可用时静默跳过，不影响主流程；
- 后端 `WeChatPushService` 负责真正的订阅消息推送（`mock` 模式标记 `MOCK`）。

---

## 6. 目录结构

```
miniprogram/
├── app.js                  # 全局 globalData / 启动静默校验 / 未读数与 tabBar 角标
├── app.json                # 页面注册、tabBar、全局组件、window
├── app.wxss                # 设计变量 + 通用卡片 / 按钮 / 表单 / 弹层 / chips / 骨架
├── project.config.json     # touristappid、urlCheck:false、libVersion 3.7.12、packOptions
├── sitemap.json
├── config/index.js         # baseUrl、mock 登录、演示账号、分类、缴费方式、订阅模板
├── utils/
│   ├── request.js          # wx.request Promise 封装：token / 统一错误 / 401 / 并发队列
│   ├── auth.js             # token & user（storage）、角色判断、ensureLogin
│   ├── format.js           # 金额 / 日期 / 状态映射 / 时间线 / 预计算展示字段
│   ├── subscribe.js        # 订阅消息（模板为空时静默）
│   ├── nav.js              # 消息 link 跳转（tabBar / 普通页面）+ 首页 → 列表筛选意图
│   └── ui.js               # wx.showModal Promise 封装 / toast
├── components/
│   ├── status-tag/         # 状态 / 分类 / 优先级标签（统一配色）
│   ├── empty-state/        # 空态 / 错误重试态（含 action 按钮）
│   ├── loading-state/      # 加载态
│   ├── load-more/          # 列表底部：加载中 / 到底 / 加载失败重试 / 上拉加载
│   ├── timeline/           # 报修 & 诉求进度时间线
│   ├── repair-card/        # 报修工单卡片
│   ├── appeal-card/        # 诉求卡片
│   └── bill-card/          # 账单卡片
├── pages/                  # 16 个页面（每个含 .js/.json/.wxml/.wxss）
├── images/tab/             # 10 个 tabBar PNG 图标（81×81，正常 + 选中）
├── scripts/
│   └── validate-miniprogram.mjs  # 静态校验（CI 执行）
└── README.md
```

> 图标由 Pillow 脚本绘制后提交为 PNG（非外网图片）；小程序运行时不依赖任何外部字体 / 图片资源。  
> `scripts/` 与 `README.md` 通过 `packOptions.ignore` 排除，不会打包进小程序包。

---

## 7. 关键实现说明

### 7.1 `utils/request.js`

- Promise 封装 `wx.request`；自动拼接 `baseUrl`、序列化 query 对象（跳过 `undefined/null/''`，数组展开为重复 key）；
- 自动添加 `Authorization: Bearer <token>`（`auth: false` 可关闭，公开接口与登录接口使用）；
- 统一处理 HTTP 状态码与业务 `code`：`code !== 0` / 4xx / 5xx 抛错并 `wx.showToast`（`silent: true` 由页面自行展示）；
- **401**：清 token / user → 防重复 `reLaunch` 到 `/pages/login/login?expired=1`；登录页已做去重；`skipAuthRedirect` 用于启动静默校验；
- 网络异常 / 超时给出中文提示；内置简单并发队列（上限 8），避免触发微信 10 个并发请求限制；
- 额外提供 `buildUrl` / `buildQuery` 便于测试。

### 7.2 登录态与自动登录

- `app.js` `onLaunch`：读取缓存用户并静默调用 `GET /auth/me`（`skipAuthRedirect`），不强制跳转；
- 登录页 `bootstrap()`：若存在 token，等待启动校验或再次 `/auth/me`，成功则 `wx.switchTab` 首页，失败清理残留登录态并停留登录页；
- 各需登录页面在 `onShow` 调用 `auth.ensureLogin()`，无 token 时 `reLaunch` 登录页；
- 退出登录：`POST /auth/logout`（失败也继续）→ 清 storage / globalData / tabBar 角标 → `reLaunch` 登录页；
- 大修基金公示页为公开页面：不携带 Authorization 调用 `/fund/public`，未登录也可查看；有登录态时优先传当前用户 `communityId`。

### 7.3 状态映射与预计算

- WXML 不调用 JS 方法：所有 `statusText / statusTone / createdText / amountText / roomText / timeline` 等均在 `utils/format.js` 中预计算；
- 后端 `xxxLabel` 优先、本地映射兜底（报修 7 态、诉求 5 态、账单 3 态、紧急度、诉求类型、公告分类、缴费方式、消息类型、事件类型）；
- 金额统一按「分」累加避免浮点误差，展示千分位 + 两位小数；
- 时间线：`events` 按 `createdAt` 升序（相同按 id），含 `REMINDER / ESCALATED / MANUAL_ESCALATED / REJECTED` 等全部事件；每个事件带图标、标题、描述、操作人、时间。

### 7.4 实时进度

- 报修详情、诉求详情：`onShow` 刷新 + **每 10 秒轮询**（页面可见且无弹层 / 无操作进行中时）；`onHide` / `onUnload` 清理定时器；到达终态（报修 `EVALUATED` / 诉求 `COMPLETED`）自动停止轮询；
- 列表页、首页、账单列表、消息中心、我的：`onShow` 刷新；`enablePullDownRefresh` 下拉刷新；
- 列表分页：`onReachBottom` 加载更多 + `load-more` 底部加载失败重试。

### 7.5 操作与防重复

- 所有写操作（接单、开始维修、提交完工、确认、重办、评价、督办、升级、受理、处理、反馈、办结、缴费、全部已读）都有 `acting / submitting / paying` 等 loading 状态，按钮 `loading + disabled` 且方法入口再次拦截，防止重复点击；
- 简单确认用 `wx.showModal`（`ui.confirm` Promise 封装）；需要输入的场景使用底部弹层（接单派工、提交完工、申请重办、升级督办、反馈结果、督办、缴费方式选择）；
- 成功提示 + 重新拉取详情 / 列表；`409` 状态冲突时自动刷新最新数据并提示后端错误信息；
- 表单必填校验与 11 位手机号校验；提交失败保留用户输入；错误后页面可重试。

### 7.6 样式

- 主色 `#0f8a6c`（青绿），辅助暖橙 `#f08a3c`；浅绿背景 `#f5f7f6`；深绿 `#0a6b53`；
- `app.wxss` 定义 CSS 变量、通用卡片 / 按钮（primary / outline / ghost / danger / danger-ghost / 小号 / 块级 / 禁用）、chips、表单、提示条、弹层、骨架、加载 spinner、悬浮按钮、标签组；
- 状态标签统一由 `components/status-tag` 输出：primary / success / warning / danger / info / muted；
- 卡片化、圆角、留白；使用 `rpx` 与 `env(safe-area-inset-bottom)` 处理安全区；不依赖外网字体或图片；
- 空态 / 加载态 / 错误重试态 / 按钮禁用态 / 下拉刷新全部覆盖。

---

## 8. 静态校验（CI）

CI 的 `Miniprogram · Static check` 会运行：

```bash
node miniprogram/scripts/validate-miniprogram.mjs
```

脚本自身定位小程序根目录（`import.meta.url`），不依赖当前工作目录；不依赖任何 npm 包；不会执行 wx API。

校验项：

1. 必需文件（`app.js/json/wxss`、`project.config.json`、`sitemap.json`、`config`、`utils`、`README.md`、校验脚本）；
2. 所有 JSON 可解析；
3. 所有 JS / MJS 通过 `node --check`；
4. `app.json` 注册页面四件套（`.js/.json/.wxml/.wxss`）齐全且不重复；
5. tabBar：页面已注册、正常态 / 选中态 PNG 存在、合法 PNG、≤ 40KB、推荐 81×81；
6. `usingComponents`（app.json / 页面 / 组件）引用的自定义组件四件套与 `component: true`；
7. 所有 WXML：标签配对（扫描器支持属性内引号与 `{{ }}`）、`wx:for` 必带 `wx:key`、事件处理函数存在于同名 JS、`{{ }}` 配对；
8. 所有 WXSS 花括号配对；`project.config.json` 关键配置检查。

当前结果（本地运行）：

```text
🧭 小区物业便民服务 · 小程序静态校验
   根目录：/Users/zzm/property-services/.worktrees/miniprogram/miniprogram
   统计：页面 16 · 组件 8 · JSON 27 · JS 33 · WXML 24 · WXSS 25 · tab 图标 10
...
✅ 校验通过（16 个页面，8 个组件，10 个 tab 图标）
```

支持单独做 JS 语法复核：

```bash
# 示例：对全部 JS 执行 node --check
find miniprogram -name '*.js' -not -path '*/node_modules/*' -print0 | xargs -0 -n1 node --check
```

### 替代验证：真实后端 + 页面逻辑 harness

除静态校验与微信开发者工具编译级验收（见下节）外，另在本地 8080 完整后端上做了真实接口联调（临时 Node 脚本，未纳入仓库）：

- **utils 集成检查**（mock `wx` + 真实 `fetch`）：请求封装 / query 序列化 / 并发队列（≤ 8）/ 401 清 token 并 reLaunch `/pages/login/login?expired=1` / 404 统一 toast 与 `silent` / auth 角色判断 / format 预计算 / nav 跳转 / subscribe 静默 —— 全部通过；
- **页面级 harness**（mock `Page / App / wx`，直接驱动页面 JS 方法与真实后端接口）：**110 项断言全部通过**，覆盖：
  - 登录页 mock 身份登录 → token 落库 → `switchTab` 首页；过期参数与自动登录校验；
  - 首页角色化数据、快捷入口、未读同步 / tabBar 角标、下拉刷新、筛选意图；
  - 公告分类筛选、详情浏览计数、正文换行保留；
  - 报修：提交（校验 / 成功跳详情）→ 接单派工（自定义维修人员）→ 开始维修 → 提交完工 → 业主申请重办 → 再次维修完工 → 确认完成 → 1–5 星评价；管理员升级督办 + 重复升级 409；
  - 诉求：提交 → 受理 → 处理 → 反馈 → 业主督办 → 确认办结；督办历史与时间线；
  - 费用：列表汇总 / 状态 / 类型 / 账期筛选 → 详情 → 支付方式弹层 → 缴费成功 → 支付记录 → 已缴清后禁止重复缴费；
  - 大修基金：登录业主按小区汇总 → 楼栋切换 → 明细过滤；免登录公开视图；
  - 消息中心：点击标已读 + 按 link 跳转（tabBar → `switchTab` / 普通页 → `navigateTo`）→ 全部已读 → 未读筛选空态；
  - 我的：用户信息 / 角色标签 / 入口 / 退出登录；关于页内容；
- **分页 / 工作台专项**：工作人员全部工单 10 条/页 + 上拉加载、仅看超时、状态筛选；公告草稿筛选；通知 / 账单分页；工作人员查看全部业主账单等 **14 项断言全部通过**；
- **接口契约联调**（curl / Node fetch）：报修（含重办）、管理员升级督办、诉求（含督办）、账单缴费（重复缴费 409）、基金 / 公告 / 消息接口的响应字段与 `docs/API.md` 一致。

### 微信开发者工具编译级验收记录（2026-12-25 已完成）

- **环境**：微信开发者工具 **2.02.2612010 Stable**（用户登录 + 屏幕录制权限）；macOS 26.5.1；后端 `http://127.0.0.1:8080` 真实种子库；项目 `miniprogram/`，导入时点「测试号」自动分配 AppID（本机临时，未提交）。
- **方式**：IDE 设置 → 安全开启服务端口（本机 31518）；`cli auto --project ... --auto-port 9420 --trust-project`；`miniprogram-automator` 连接 `ws://127.0.0.1:9420`，驱动登录、角色切换、16 页遍历、导航截图。
- **结果**：
  - 编译成功；**16 / 16 个页面**全部打开并回填真实数据（登录、首页、公告列表/详情、报修列表/详情/新建、诉求列表/详情/新建、账单列表/详情、基金公示、消息、我的、关于）；
  - **owner1 陈晨**、**staff1 张敏**、**admin**（ADMIN+STAFF）三角色登录与角色化首页/工作台通过；验证后恢复 owner1；
  - **0 error / 0 exception**；仅 2 类非阻塞 `status-tag` 属性 null warning（真实接口空字段触发，页面渲染正常）；
  - 20 张截图归档：`docs/screenshots/miniprogram-*.png`（16 页面 + staff/admin 补充 + DevTools 全窗口 `miniprogram-devtools.png`）。
- **未覆盖**：真实微信 `jscode2session` 登录、订阅消息（仍 mock）、真机预览；模拟器内未重复执行写流程（由页面级 harness 110+14 项、API 107 场景/2233 断言、后端 167 测试覆盖）。
- **完整报告**：[docs/MINIPROGRAM_DEVTOOLS_VERIFICATION.md](../docs/MINIPROGRAM_DEVTOOLS_VERIFICATION.md)；机器可读摘要 [docs/devtools-verification.json](../docs/devtools-verification.json)。
- **复验步骤**：微信开发者工具 → 导入 `miniprogram/` → 点「测试号」→ 创建 → 信任并运行 → 编译后逐页验收；或按上述 CLI 自动化流程复跑。

---

## 9. 已知限制与后续联调注意点

1. **图片上传未实现**：`docs/API.md` 未定义通用上传接口，报修 / 完工图片字段（`images`、`completeImages`）仅作展示（若接口返回 URL 会渲染并可预览）；提交报修 / 完工默认不传图片。若后续提供上传接口，可在 `pages/repairs/create` 与完工弹层接入 `wx.chooseMedia` + 上传。
2. **真实支付为模拟**：`POST /api/bills/{id}/pay` 直接登记缴费；小程序不接入微信支付 SDK，弹层选择支付方式后调用登记接口。真实支付接入需后端提供预支付 / 回调能力。
3. **首页 & 费用汇总为客户端汇总**：首页统计与账单页费用汇总按当前角色可见账单的前 100 条计算（与种子数据规模匹配）；若单用户 / 全量账单超过 100 条，汇总可能不是全量口径（列表分页本身不受影响）。如需精确全量统计，建议后端提供汇总接口。
4. **列表筛选为单状态**：报修 / 诉求状态筛选按 API 单状态参数筛选（未做多状态组合）；工作人员可额外用「仅看超时工单」（`overdueOnly=true`）。
5. **工作人员公告**：列表可查看全部小区公告及草稿；草稿有「草稿」标记。发布 / 编辑请前往管理端。
6. **管理端专属功能**：用户与角色、楼栋房屋、收费标准、账单生成、公告发布、统计看板、审计日志不在小程序实现（首页与关于页有提示）。
7. **订阅消息模板**：默认 `subscribeTemplateIds: []`，订阅调用静默跳过；接入真实模板后需在后端配置同一模板并完成微信订阅消息配置。
8. **大修基金公开数据范围**：未登录 / 无小区用户展示全部小区（公开数据）；登录业主按所属小区过滤；管理员（`communityId=null`）展示全部。若希望限制未登录范围，请由后端或产品确认。
9. **报修 / 诉求的轮询频率**：详情页可见时 10 秒轮询；如后端负载敏感可调整为 `onShow` + 下拉刷新（`POLL_INTERVAL` 常量位于详情页 JS 顶部）。
10. **`touristappid`**：`project.config.json` 使用游客 AppID，仅适合本地工具预览；DevTools 2.02.2612010 导入时需点「测试号」才能创建（会把测试 AppID 写入本机 `project.config.json`，不提交）；真实预览 / 发布请换真实 AppID 并配置合法域名。
11. **`project.private.config.json`** 属于开发者工具本地私有配置，已在根 `.gitignore` 忽略，不随仓库提交。

---

## 10. 契约对照速查（小程序调用的接口）

| 模块 | 方法与路径 |
|---|---|
| 认证 | `POST /auth/wechat-login`、`GET /auth/me`、`POST /auth/logout` |
| 房屋 | `GET /rooms/mine` |
| 公告 | `GET /announcements`、`GET /announcements/{id}` |
| 报修 | `GET /repairs`、`GET /repairs/{id}`、`POST /repairs`、`POST /repairs/{id}/accept|start|complete|confirm|evaluate|reject`、`POST /admin/repairs/{id}/escalate` |
| 诉求 | `GET /appeals`、`GET /appeals/{id}`、`POST /appeals`、`POST /appeals/{id}/accept|process|reply|complete|supervise` |
| 账单 | `GET /bills`、`GET /bills/{id}`、`POST /bills/{id}/pay` |
| 基金 | `GET /fund/public`（公开） |
| 消息 | `GET /notifications`、`GET /notifications/unread-count`、`POST /notifications/{id}/read`、`POST /notifications/read-all` |

完整字段与状态机见 `docs/API.md`；`GET /api/admin/dashboard`、用户管理、公告写接口等管理端接口不在小程序调用范围内。
