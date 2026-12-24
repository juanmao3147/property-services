# 微信小程序开发与调试指南

> 对应工程：`miniprogram/`（原生 WXML / WXSS / JS / JSON，**零 npm 依赖、零跨端框架**）。
> 更细的源码级说明、验证记录与契约对照见 [miniprogram/README.md](../miniprogram/README.md)；本文面向“如何导入、演示、验收与排障”。
> 关联：[API 契约](API.md)、[演示脚本](DEMO.md)、[测试报告](TEST_REPORT.md)。

## 1. 概览

小程序 = **业主端** + **物业移动工作台**：

- 业主（OWNER）：公告、报修提交/确认/退回重办/评价、诉求提交/督办/办结、账单查看/缴费、大修基金公示、消息；
- 物业（STAFF）/ 管理员（ADMIN）：移动工作台（待受理/处理中/超时/待受理诉求统计）、报修接单派工/开始维修/提交完工、诉求受理/处理/反馈/办结；ADMIN 可升级督办、督办诉求；
- 管理端专属能力（公告发布/编辑、收费标准、账单生成、用户/楼栋/房屋管理、统计看板、操作审计）**不在小程序重复实现**，首页与「关于」页有提示，请使用 [管理端 Web](../admin-web/README.md)。

小程序调用真实后端接口（无本地假数据层），基地址在 `miniprogram/config/index.js`（默认 `http://127.0.0.1:8080/api`）。页面不可用/未启动后端时展示可重试错误态并 Toast 提示。

## 2. 目录结构

```text
miniprogram/
├── project.config.json       # 微信开发者工具工程配置（touristappid / urlCheck:false）
├── app.js / app.json / app.wxss / sitemap.json
├── config/index.js          # baseUrl、useMockLogin、mockCodes、demoAccounts、subscribeTemplateIds 等
├── utils/                   # request.js、auth.js、format.js、subscribe.js、nav.js、ui.js
├── pages/                   # 16 个页面（见 §3）
├── components/              # 8 个共享组件（见 §3）
├── images/                  # 品牌图 + tabBar 10 个 81×81 PNG 图标（无外网资源）
├── scripts/validate-miniprogram.mjs   # 零依赖静态校验（CI 执行）
└── README.md                # 工程级说明与验证记录
```

## 3. 页面与组件清单

### 3.1 页面（16 个）

| # | 页面 | 路径 | 关键能力 |
|---:|---|---|---|
| 1 | 登录 | `pages/login/login` | 品牌视觉；mock 演示身份卡片（5 个）/ 真实 `wx.login`；token 落 localStorage（storage）；自动校验 `/auth/me`；过期提示；免登录基金入口 |
| 2 | 首页 | `pages/home/home` | 角色化统计（业主：待缴账单/进行中报修/待确认；员工：待受理/处理中/超时/待受理诉求）；6 快捷入口 + 角标；最近公告；待处理报修；下拉/`onShow` 刷新 |
| 3 | 公告列表 | `pages/announcements/list` | 全部/小区公告/装修通知；工作人员可按草稿/已发布筛选；置顶、分页、下拉刷新 |
| 4 | 公告详情 | `pages/announcements/detail` | 标题/分类/发布人/浏览量/正文换行；浏览计数 +1；分享 |
| 5 | 报修列表 | `pages/repairs/list` | 状态筛选（全部/待受理/已派工/维修中/待确认/返工中/已确认/已评价）；工作人员「仅看超时」；超时/升级/返工标记；业主悬浮「我要报修」 |
| 6 | 提交报修 | `pages/repairs/create` | `/rooms/mine` 房屋选择、分类、紧急度、标题、描述、联系人、电话；必填/手机号校验；成功跳详情 |
| 7 | 报修详情 | `pages/repairs/detail` | 完整时间线（含 REMINDER/ESCALATED/REJECTED）；维修结果/评价；业主确认/退回重办/1–5 星评价；工作人员接单派工/开始维修/提交完工；ADMIN 升级督办；10 s 轮询 + `onShow` |
| 8 | 诉求列表 | `pages/appeals/list` | 类型（便民诉求/投诉）+ 状态筛选；督办次数/状态标签；业主悬浮「提交诉求」 |
| 9 | 提交诉求 | `pages/appeals/create` | 房屋、类型、7 类分类、标题、内容、联系电话；校验 |
| 10 | 诉求详情 | `pages/appeals/detail` | 时间线（含督办记录）、处理结果、督办历史；业主督办/确认办结；工作人员受理→处理→反馈→办结；ADMIN 督办；10 s 轮询 + `onShow` |
| 11 | 费用列表 | `pages/bills/list` | 待缴/逾期汇总；状态/费用类型/账期筛选；分页、下拉刷新 |
| 12 | 账单详情 | `pages/bills/detail` | 费用明细、缴费状态、支付记录；立即缴费/登记缴费弹层（微信支付/支付宝/银行卡）→ `/bills/{id}/pay` |
| 13 | 大修基金公示 | `pages/fund/index` | 总缴存/总支出/余额、平衡徽标、公式与差额；楼栋卡片切换 + 明细过滤；缴存/支出流水；**免登录可看** |
| 14 | 消息中心 | `pages/notifications/index` | 全部/未读；标已读；按 `link` 跳转（tab → `switchTab`，其他 → `navigateTo`）；全部已读；分页、下拉刷新 |
| 15 | 我的 | `pages/profile/index` | 头像/姓名/角色/小区/手机；我的公告、大修基金、消息、关于；切换演示身份；退出登录 |
| 16 | 关于与使用说明 | `pages/about/index` | 功能一览、角色说明、使用指引、演示账号、FAQ、技术信息 |

**tabBar（5 项）**：首页 / 报修 / 诉求 / 费用 / 我的（`images/tab/` 下 10 个 81×81 PNG，正常 + 选中态）。

### 3.2 共享组件（8 个）

`status-tag`（统一状态配色）、`empty-state`（空态/错误重试）、`loading-state`、`load-more`、`timeline`、`repair-card`、`appeal-card`、`bill-card`。`app.json` 全局注册，页面按需引用。

## 4. 登录模式与演示身份

### 4.1 mock 登录（默认，本地演示）

- `miniprogram/config/index.js`：`useMockLogin: true`；登录页显示 5 个演示身份卡片，点击后调用 `POST /api/auth/wechat-login`，`code` 为后端种子 mock code。
- 后端需 `WECHAT_MOCK_ENABLED=true`（默认），并已执行 V1/V2 迁移与种子。

| 身份 | 姓名 | 角色 | 小区 | mock code | 适合演示 |
|---|---|---|---|---|---|
| 业主 | 陈晨 | OWNER | 阳光花园 | `demo-owner` | 我的报修/账单/诉求，提交与评价 |
| 业主 | 林悦 | OWNER | 阳光花园 | `demo-owner2` | 退回重办、督办、逾期缴费（种子待确认工单 `#4`、待确认诉求、逾期账单） |
| 业主 | 周舟 | OWNER | 翠湖雅苑 | `demo-owner3` | 跨小区隔离 |
| 物业工作人员 | 张敏 | STAFF | 阳光花园 | `demo-staff` | 接单派工、开始维修、完工；诉求处理 |
| 管理员 | 系统管理员 | ADMIN+STAFF | 全部小区 | `demo-admin` | 升级督办、跨小区工作台 |

> 后端种子还有 `demo-staff2`（李强，翠湖雅苑）与 `demo-owner3`（周舟）等 mock code；**登录页卡片只展示上表 5 个身份**，`demo-staff2` 未列入卡片（可在管理端用 `staff2 / Prop@123` 或直接调接口验证）。小程序不需要密码；种子账号密码均为 `Prop@123` 仅供管理端使用。

### 4.2 真实微信登录

1. 在微信公众平台注册小程序，获取 AppID/AppSecret；
2. 替换 `miniprogram/project.config.json` 的 `appid`（默认 `touristappid`，游客模式仅适合本地）；
3. `miniprogram/config/index.js` 设 `useMockLogin: false`，`baseUrl` 改为 HTTPS 域名（如 `https://api.example.com/api`）；
4. 后端设置 `WECHAT_MOCK_ENABLED=false`、`WECHAT_APP_ID`、`WECHAT_APP_SECRET`、`WECHAT_DEFAULT_COMMUNITY_ID`（首次登录自动注册为默认小区业主）、`WECHAT_SUBSCRIBE_TEMPLATE_ID`，重启；
5. 小程序后台「开发管理 → 开发设置 → 服务器域名」加入 request 合法域名；本地开发期也可在开发者工具勾选「不校验合法域名」；
6. 真机调试/发布需 HTTPS 合法域名，不能用 `http://127.0.0.1`。

> 本次交付仅验证了 mock 登录链路；真实 AppID/Secret 的 `jscode2session` 与订阅消息未做真实联调（见 §8）。

## 5. 角色权限与界面差异

| 能力 | OWNER | STAFF | ADMIN |
|---|---|---|---|
| 查看公告/大修基金公示/消息/个人资料 | ✅（本小区已发布 / 公开） | ✅ | ✅ |
| 提交报修/诉求；确认/退回重办/评价；督办/确认办结 | ✅（仅本人） | — | 督办诉求 |
| 查看报修/诉求/账单 | 仅本人 | 全部（可跨小区） | 全部 |
| 报修接单派工/开始维修/提交完工 | — | ✅ | ✅ |
| 报修升级督办 | — | — | ✅ |
| 诉求受理/处理/反馈/办结/督办 | 仅本人督办/确认办结 | 受理/处理/反馈/办结 | 可督办/处理 |
| 账单缴费/代登记 | 本人账单缴费 | 全部账单查看 + 代登记缴费 | 同 STAFF |

- 角色判定在 `utils/auth.js`，按钮层用 `isOwner` / `isStaff` / `isAdmin` 控制显隐；**后端仍会做接口级 RBAC 与归属校验**（前端隐藏不是安全边界）。
- 业主只能看到本人报修/诉求/账单、所属小区已发布公告；工作人员/管理员可跨小区；大修基金未登录展示全部公开数据，登录业主按所属小区过滤。
- 管理端专属功能（公告发布、用户/楼栋管理、收费标准、账单生成、统计、审计）不在小程序实现。

## 6. 导入微信开发者工具（人工步骤）

1. 打开微信开发者工具 → **导入项目** → 目录选择仓库中的 **`miniprogram/`**（内含 `project.config.json` / `app.json`）。
2. AppID：`project.config.json` 默认 **`touristappid`**；但 DevTools 2.02.2612010 实测导入页会禁用游客 AppID 并提示「游客 AppID 无法使用此功能」，请点输入框旁 **「测试号」**（自动分配测试 AppID）→「创建」；正式发布替换为真实 AppID。DevTools 会把测试 AppID 写回 `miniprogram/project.config.json`（本机本地改动，验证后恢复 `touristappid`，不要提交）。
3. `project.config.json` 已设 **`setting.urlCheck: false`**（不校验合法域名），本地无需配置域名白名单；`libVersion` 为 3.7.12。
4. 确认后端起在 `http://127.0.0.1:8080`，`config/index.js` 的 `baseUrl` 为 `http://127.0.0.1:8080/api`，`useMockLogin: true`。
5. 编译后进入登录页 → 点演示身份卡片（如「业主 · 陈晨」）→ 首页。
6. 依次体验：首页 → 公告 → 报修提交/详情（确认/退回/评价）→ 诉求（督办/办结）→ 费用（缴费）→ 基金公示 → 消息 → 我的/关于。

> 也可用 CLI / 自动化（需先在 IDE 登录并在「设置 → 安全」开启服务端口）：
> ```bash
> CLI="/Applications/wechatwebdevtools.app/Contents/MacOS/cli"
> "$CLI" open --project "$(pwd)/miniprogram"
> "$CLI" auto --project "$(pwd)/miniprogram" --auto-port 9420 --trust-project --port 31518
> # 再在临时 Node 项目 npm i miniprogram-automator 后 connect({wsEndpoint:'ws://127.0.0.1:9420'})
> ```
> **本机编译级验证已完成（2026-12-25 02:56–03:02）**：用户登录 DevTools 2.02.2612010 并授予屏幕录制后，以「测试号」导入、编译成功；`miniprogram-automator` 自动化覆盖 16/16 页面、owner1/staff1/admin 三角色，0 error/0 exception、2 类非阻塞 `status-tag` warning，20 张截图见 `docs/screenshots/miniprogram-*.png`。完整记录见 [MINIPROGRAM_DEVTOOLS_VERIFICATION.md](MINIPROGRAM_DEVTOOLS_VERIFICATION.md)。

## 7. 静态校验与已完成的验证

### 7.1 静态校验（CI 执行）

```bash
node miniprogram/scripts/validate-miniprogram.mjs
```

当前结果（2026-12-25 实测）：

```text
统计：页面 16 · 组件 8 · JSON 27 · JS 33 · WXML 24 · WXSS 25 · tab 图标 10
✅ 校验通过（16 个页面，8 个组件，10 个 tab 图标）
```

校验覆盖：必需文件、全部 JSON 可解析、全部 JS/MJS `node --check`、`app.json` 页面四件套齐全不重复、tabBar PNG 合法（≤40KB / 81×81）、`usingComponents` 四件套 + `component:true`、WXML 标签配对/`wx:for` 带 `wx:key`/事件函数存在/`{{ }}` 配对、WXSS 花括号配对、`project.config.json` 关键配置。脚本零依赖，不执行 `wx` API。

### 7.2 已完成的联调（PR #12）

- 真实 8080 后端 + 本地临时 Node harness（mock `wx`/`Page`/`App`，直接执行页面 JS；**未纳入仓库**）：
  - 页面级 harness **110 项断言通过**；分页/工作台专项 **14 项断言通过**；
  - 覆盖登录、首页、公告、报修闭环（含退回重办）、诉求督办、费用缴费、基金、消息、我的/关于、分页与工作人员工作台。
- 结论：静态校验 + 页面逻辑/真实接口联调通过；**DevTools 编译级验证已于 2026-12-25 补充完成**（16/16 页面、3 角色、0 error/0 exception，见 §11 与 [MINIPROGRAM_DEVTOOLS_VERIFICATION.md](MINIPROGRAM_DEVTOOLS_VERIFICATION.md)）。

## 8. 已知限制与风险

1. **DevTools 编译级验收已完成（mock 模式），真机/真实微信未验证**：2026-12-25 在 DevTools 2.02.2612010 完成编译、三角色登录与 16/16 页面渲染验收（0 error/0 exception，20 张截图；见 §11 与 [MINIPROGRAM_DEVTOOLS_VERIFICATION.md](MINIPROGRAM_DEVTOOLS_VERIFICATION.md)）。仍有 2 类非阻塞 `status-tag` null 属性 warning；真实 `jscode2session`/订阅消息/真机预览仍需真实 AppID、Secret、模板并人工复验。
2. **报修图片上传未实现**：后端无通用上传接口；`images` / `completeImages` 仅展示 URL（若接口返回会渲染/预览），提交默认不传图；后续可接 `wx.chooseMedia` + 上传。
3. **缴费为模拟登记**：选支付方式后调用 `/bills/{id}/pay`，不接入微信支付 SDK，无真实资金流。
4. **首页 / 费用汇总为客户端前 100 条汇总**：与种子规模匹配；账单数量大时汇总可能非全量（列表分页不受影响）。
5. **报修/诉求筛选为单状态**：不做多状态组合；工作人员可用「仅看超时」。
6. **管理端专属功能不在小程序**：用户/楼栋/收费/账单生成/公告发布/统计/审计请用管理端。
7. **订阅消息默认关闭**：`subscribeTemplateIds: []`，静默跳过；真实模板需后端同模板配置并人工联调。
8. **大修基金公开范围**：未登录/无小区用户展示全部小区公开数据；登录业主按所属小区过滤；管理员展示全部。
9. **轮询频率**：报修/诉求详情可见时 10 秒轮询；后端负载敏感可改 `POLL_INTERVAL` 或改用 `onShow` + 下拉刷新。
10. **`touristappid` / `urlCheck:false` 仅本地**：真实发布替换 AppID、HTTPS `baseUrl` 与 request 合法域名；`project.private.config.json` 已在 `.gitignore`，不要提交。
11. **真实微信能力未联调**：`jscode2session` 真实登录、订阅消息发送、真机预览均需真实 AppID/Secret/模板，未验证。

## 9. 常见问题（FAQ）

| 现象 | 排查 / 解决 |
|---|---|
| 页面请求失败 / 网络错误 | 后端 8080 是否启动；`curl http://127.0.0.1:8080/api/health`；`config/index.js` 的 `baseUrl` 是否为 `http://127.0.0.1:8080/api`（末尾不要带 `/`）；开发者工具是否关闭域名校验 |
| 登录页 mock 登录报错 | 后端 `WECHAT_MOCK_ENABLED=true`；`code` 是否为 `demo-owner` 等有效 mock code；种子库是否已初始化（重置演示库后重启后端） |
| 登录后 401 / 掉登录 | token 过期（默认 24h）或被清；重新点演示身份登录；`request.js` 对 401 会清 token 并 `reLaunch` 登录页 `?expired=1` |
| 首页/列表为空 | 当前身份是否本小区/本人数据（如 owner3 是翠湖雅苑）；是否已重置种子；筛选是否过窄 |
| 报修详情没有“确认/评价/重办”按钮 | 当前身份须为工单业主且状态为 `PENDING_CONFIRM`（确认/重办）或 `CONFIRMED`（评价）；工作人员看到的是受理/开始/完工按钮 |
| 工作台看不到“升级督办” | 仅 ADMIN 角色显示；请用登录页「系统管理员」或管理端 `admin` |
| 缴费后状态没变 | 是否被 409 拦截（重复缴费/已缴清）；重新进入详情刷新；确认后端返回 payment |
| 大修基金空白 | 未登录也能看；可点登录页“免登录查看大修基金公示”；登录业主按所属小区过滤 |
| 订阅消息未弹窗/未发送 | 默认 `subscribeTemplateIds: []` 不订阅；真实模板需在微信后台申请、配置前后端同模板 ID 并授权 |
| 开发者工具卡在登录/授权，CLI 报服务端口关闭 | 在 IDE「设置 → 安全」开启服务端口并人工确认授权/扫码；否则直接按 §6 手动导入即可，编译不依赖 CLI |
| 修改代码后校验失败 | 运行 `node miniprogram/scripts/validate-miniprogram.mjs`，按报错补齐页面四件套/JSON/JS 语法/WXML 绑定 |

## 10. 人工复验路径（DevTools，可选）

> 本机已完成编译级验收（§11）；以下为后续改动或换机后的人工复验路径。

1. 导入 `miniprogram/`（导入页点「测试号」；`urlCheck:false` / `libVersion 3.7.12`），确认 8080 后端就绪；
2. 登录页点 **业主 · 陈晨 `demo-owner`** → 首页看统计/快捷入口/最近公告 → 报修列表 → 待确认工单「确认完成」/「申请重办」/评价 → 提交一条报修；
3. 退出或切换身份 → **物业 · 张敏 `demo-staff`** → 首页工作台 → 待受理工单接单派工 → 开始维修 → 提交完工 → 诉求受理/处理/反馈/办结；
4. **管理员 · 系统管理员 `demo-admin`** → 报修详情「升级督办」；
5. **业主 · 林悦 `demo-owner2`** → 费用中心（待缴/逾期、账期筛选）→ 立即缴费；**业主 · 周舟 `demo-owner3`** 验证翠湖雅苑隔离；
6. 登录页「免登录查看大修基金公示」→ 楼栋切换/流水/平衡徽标；首页「消息」→ 未读筛选 → 点击 → 全部已读；
7. 静态校验：`node miniprogram/scripts/validate-miniprogram.mjs`。

## 11. 微信开发者工具验收记录（2026-12-25 已完成）

- **环境**：DevTools **2.02.2612010 Stable**（用户登录 + 屏幕录制权限）；macOS 26.5.1；项目 `miniprogram/`；导入时点击「测试号」自动分配 `wx48de268f8b852a5f`（本机临时，不提交）；后端 8080 + podman MySQL 8.4 种子库。
- **自动化**：设置 → 安全 → 服务端口 31518（已开启）；`cli auto --project ... --auto-port 9420 --trust-project`；`miniprogram-automator` 连接 `ws://127.0.0.1:9420`。
- **结果**：
  - 编译成功，登录页 → 首页正常渲染；**16 / 16 页面**全部打开（登录/首页/公告列表+详情/报修列表+详情+新建/诉求列表+详情+新建/账单列表+详情/基金公示/消息/我的/关于），真实 API 数据回填正常；
  - **owner1 陈晨**（待缴 2 笔 ¥672.00、进行中报修 1、未读 2）、**staff1 张敏**（待受理 2、处理中 3、超时 1、待受理诉求 2；工单 #2 为 `staff-accept`）、**admin**（ADMIN+STAFF，全部小区）三角色登录与工作台均通过；验证后恢复 owner1；
  - 运行期 **0 个 error、0 个 exception**；仅 2 类非阻塞 warning：`status-tag` 的 `text`/`tone` 收到 `null`（真实接口空字段触发，页面渲染正常）；
  - 截图 20 张：`docs/screenshots/miniprogram-*.png`（16 页面 + staff/admin 补充 + DevTools 全窗口 `miniprogram-devtools.png`）。
- **未覆盖**：真实微信登录 `jscode2session` 与订阅消息（仍 mock）、真机预览、模拟器内完整写流程（由页面级 harness 110+14、API 107 场景/2233 断言与后端 167 测试覆盖）。
- 完整报告：[MINIPROGRAM_DEVTOOLS_VERIFICATION.md](MINIPROGRAM_DEVTOOLS_VERIFICATION.md)；机器可读摘要：[devtools-verification.json](devtools-verification.json)。

---

> 更多实现细节、页面 JS 方法、验证记录与契约对照见 [miniprogram/README.md](../miniprogram/README.md)。
