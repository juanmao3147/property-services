# 微信开发者工具编译级验收记录

> 验收时间：2026-12-25 02:56–03:02（Asia/Shanghai） · 基线：`main` @ `4945b9b`（代码与 `a1c1946` 一致，后续仅测试/文档） · 关联：[MINIPROGRAM.md](MINIPROGRAM.md) · [TEST_REPORT.md](TEST_REPORT.md) §4.3 · [miniprogram/README.md](../miniprogram/README.md) §8
>
> 验收方式：**真实微信开发者工具 2.02.2612010 Stable 编译 + 模拟器运行 + `miniprogram-automator` 自动化**；后端为真实 `http://127.0.0.1:8080`（podman MySQL 8.4，种子库 `property_services`）。本报告补齐了此前“DevTools 编译级验证未完成”的一项。

## 1. 结论

- **编译通过**：项目以测试号 AppID 成功导入、编译并在模拟器运行（登录页 → 首页），无编译报错/白屏。
- **页面覆盖 16 / 16**：`app.json` 注册的 16 个页面全部在模拟器中打开并渲染真实后端数据（含公告/报修/诉求/账单的列表、详情、新建页）。
- **角色覆盖**：以 `owner1`（陈晨）、`staff1`（张敏）、`admin`（系统管理员，ADMIN+STAFF）三个真实身份登录；验证了业主首页/工作台首页与角色化内容；最后恢复为 `owner1`。
- **运行期**：自动化期间 **0 个 `error` 日志、0 个 `exception` 事件**；仅有 2 类非阻塞组件 warning（`status-tag` 的 `text`/`tone` 收到 `null`，见 §6）。
- **截图**：20 张小程序模拟器/开发者工具截图归档于 [`docs/screenshots/miniprogram-*.png`](screenshots/)（16 页面 + 3 角色/详情补充 + 1 张 DevTools 窗口）。
- **仍未覆盖**：真实微信登录 `jscode2session` 与订阅消息（需真实 AppID/Secret/模板）、真机预览、模拟器内完整写流程（由页面级 harness、API 验收与后端测试覆盖；本轮以编译、登录、角色切换与逐页渲染为主）。

## 2. 环境与入口

| 项 | 值 |
|---|---|
| 宿主 | macOS 26.5.1（arm64） |
| 微信开发者工具 | **2.02.2612010 Stable**（`/Applications/wechatwebdevtools.app`） |
| 登录态 | 已由用户手动登录；屏幕录制/辅助功能权限已授予（`cua.getCapabilities()`：`screenRecording=true`, `accessibility=true`） |
| 项目 | `/Users/zzm/property-services/miniprogram`（v2.02.2612010；`libVersion 3.7.12`；`urlCheck:false`） |
| AppID | 在导入页点击「测试号」自动分配（`wx48de…` 开头；仅本机该登录账号有效；未写入仓库） |
| 后端 | `http://127.0.0.1:8080`（真实种子库 `property_services`，podman MySQL 3307） |
| 模拟器 | iPhone 12/13 系列（375×812，截图为 624×1352 像素） |
| 自动化 | DevTools 服务端口 31518（设置 → 安全 → 服务端口已开启）；`cli auto --auto-port 9420`；`miniprogram-automator` connect `ws://127.0.0.1:9420` |

> **导入注意（本次实际遇到的差异）**：DevTools 2.02.2612010 的导入页对 `project.config.json` 里的 `touristappid` 显示红字「游客 AppID 无法使用此功能」且 AppID 输入框禁用。点击 AppID 旁的 **「测试号」** 后自动填入测试 AppID，再点「创建」→ 信任提示选「信任并运行」即可编译。DevTools 会把测试 AppID 写回 `miniprogram/project.config.json`（本机本地改动，**不提交**；仓库保留 `touristappid`）。重新导入时按同样步骤点「测试号」。

## 3. 操作步骤

1. 用户登录微信开发者工具并授予屏幕录制；在「设置 → 安全」确认 **服务端口** 已开启（端口 31518）。
2. 启动后端：`bash scripts/start-db.sh` 后 `cd backend && java -jar target/property-services-backend.jar`（`/api/health` → `status: UP`）。
3. DevTools「项目列表 → 导入」选择 `miniprogram/` → 点「测试号」→ AppID 自动填充 →「创建」→「信任并运行」；模拟器显示登录页。
4. 自动化（CLI 与 automator 通过本地端口通信，无需再点鼠标）：
   ```bash
   CLI=/Applications/wechatwebdevtools.app/Contents/MacOS/cli
   "$CLI" auto --project /Users/zzm/property-services/miniprogram --auto-port 9420 --trust-project --port 31518
   # 另建临时 Node 项目：npm i miniprogram-automator
   node -e "const a=require('miniprogram-automator');(async()=>{const mp=await a.connect({wsEndpoint:'ws://127.0.0.1:9420'});const p=await mp.currentPage();console.log(p.path);await mp.disconnect()})()"
   ```
5. 自动化流程：登录页点 `demo-owner` 卡片 → 首页 → 逐页导航（tab 页用 `switchTab`，其余 `navigateTo`）→ 详情/新建页 → 返回；随后清 storage 并分别以 `demo-staff`、`demo-admin` 登录验证工作台；最后恢复 `demo-owner`。
6. 截图：`mp.screenshot({path})`（模拟器 624×1352 PNG）与 CUA 窗口截图（DevTools 全窗口 1708×1002，展示编译后首页与页面路径栏）。
7. 验收结束后将 `project.config.json` 的 `appid` 恢复为 `touristappid`（本 PR 未包含测试 AppID）。

## 4. 页面覆盖（`app.json` 全部 16 页）

| # | 页面路径 | 模拟器结果 / 观察 | 截图 |
|---:|---|---|---|
| 1 | `pages/login/login` | 登录页：5 个演示身份卡片、演示模式提示（OWNER 登录入口） | [`miniprogram-login.png`](screenshots/miniprogram-login.png) |
| 2 | `pages/home/home` | 业主首页：待缴 2 笔 ¥672.00、进行中报修 1、未读 2；快捷入口/最近公告（owner1 陈晨（阳光花园）） | [`miniprogram-home.png`](screenshots/miniprogram-home.png) |
| 3 | `pages/announcements/list` | 公告列表：总 3 条，置顶/分类/时间/浏览量（owner1） | [`miniprogram-announcements.png`](screenshots/miniprogram-announcements.png) |
| 4 | `pages/announcements/detail?id=7` | 公告详情：标题/正文/置顶/分类/浏览量，浏览数 64→65（owner1） | [`miniprogram-announcement-detail.png`](screenshots/miniprogram-announcement-detail.png) |
| 5 | `pages/repairs/list` | 报修列表：总 3 条（本人），状态标签/详情入口（owner1） | [`miniprogram-repairs.png`](screenshots/miniprogram-repairs.png) |
| 6 | `pages/repairs/detail?id=3` | 报修详情：维修中、时间线、工单信息；6 节点（owner1） | [`miniprogram-repair-detail.png`](screenshots/miniprogram-repair-detail.png) |
| 7 | `pages/repairs/create` | 报修表单：房屋/分类/紧急程度/标题/描述/联系方式（owner1） | [`miniprogram-repair-create.png`](screenshots/miniprogram-repair-create.png) |
| 8 | `pages/appeals/list` | 诉求列表：总 2 条（本人），督办次数/状态（owner1） | [`miniprogram-appeals.png`](screenshots/miniprogram-appeals.png) |
| 9 | `pages/appeals/detail?id=3` | 诉求详情：处理中、时间线、督办记录（owner1） | [`miniprogram-appeal-detail.png`](screenshots/miniprogram-appeal-detail.png) |
| 10 | `pages/appeals/create` | 诉求表单：类型/分类/标题/内容/联系电话（owner1） | [`miniprogram-appeal-create.png`](screenshots/miniprogram-appeal-create.png) |
| 11 | `pages/bills/list` | 费用列表：总 8 条（本人），待缴 2 笔 ¥672.00、已缴 6 笔（owner1） | [`miniprogram-bills.png`](screenshots/miniprogram-bills.png) |
| 12 | `pages/bills/detail?id=21` | 账单详情：2026-11 停车费 ¥150.00，状态/缴费入口（owner1） | [`miniprogram-bill-detail.png`](screenshots/miniprogram-bill-detail.png) |
| 13 | `pages/fund/index` | 大修基金公示：阳光花园 500,000 − 133,000 = 367,000，差额 0，台账平衡；分楼栋列表（owner1（登录态）） | [`miniprogram-fund.png`](screenshots/miniprogram-fund.png) |
| 14 | `pages/notifications/index` | 消息中心：3 条，未读 2，类型筛选/全部已读（owner1） | [`miniprogram-notifications.png`](screenshots/miniprogram-notifications.png) |
| 15 | `pages/profile/index` | 我的：账号信息、角色标签、菜单、退出登录（owner1） | [`miniprogram-profile.png`](screenshots/miniprogram-profile.png) |
| 16 | `pages/about/index` | 关于：版本/配置/功能/角色/演示步骤/FAQ（owner1） | [`miniprogram-about.png`](screenshots/miniprogram-about.png) |

- 说明：列表页的 `list/total/error` 与详情页 `loading/error/errorMessage` 均完成真实 API 回填（`loading:false, error:false`）；详情页 id 取自 owner1 种子数据：公告 #7、报修 #3、诉求 #3、账单 #21。
- 列表/详情/新建页均无空白页或异常占位；`repair-detail` 的 6 节点时间线、`appeal-detail` 的督办记录、`fund` 的分楼栋台账均可见。

## 5. 角色与真实数据

| 身份 | 登录方式 | 关键验证 | 截图 |
|---|---|---|---|
| 业主 `owner1` 陈晨 | 登录页点 `demo-owner` 卡片 → 首页 | 首页待缴 2 笔 **¥672.00**、进行中报修 1、未读 2；业主仅见本人 3 条报修、2 条诉求、8 条账单；阳光花园基金 500,000 − 133,000 = 367,000 平衡；快捷入口/消息/我的 | `miniprogram-home.png`、`miniprogram-*.png` |
| 物业 `staff1` 张敏 | 清 storage → 登录页点 `demo-staff` | 工作台：待受理 2、处理中 3、超时 1、待受理诉求 2；超时横幅「有 1 张报修工单已超时」；报修详情 #2 为 `staff-accept` 操作栏；工单/诉求列表正常 | `miniprogram-staff-home.png`、`miniprogram-staff-repair-detail.png` |
| 管理员 `admin` | 清 storage → 登录页点 `demo-admin` | 角色 ADMIN+STAFF，`全部小区`，全域工作台/待办/统计；报修列表正常 | `miniprogram-admin-home.png` |

> 验证完成后已重新以 `owner1` 登录并停在首页。登录会更新 `lastLoginAt` 与登录审计；公告详情浏览使浏览数 64→65（真实业务行为）。未在模拟器内提交新的报修/诉求/缴费/基金流水，避免污染演示库；写流程由页面级 harness（110+14 项）、API 验收（107 场景/2233 断言）与后端测试覆盖。

## 6. 运行期日志（0 error / 0 exception / 2 类 warning）

自动化通过 `mp.on('console')` 与 `mp.on('exception')` 收集日志（覆盖 3 轮逐页遍历）：

| 指标 | 结果 |
|---|---|
| `error` 日志 | **0** |
| `exception` 事件 | **0** |
| warning 唯一种类 | **2**：`components/status-tag/status-tag` 的 `text` 属性 / `tone` 属性收到 `null`（`expected <String> but get null value. Use empty string instead.`） |
| 影响 | 非阻塞：页面渲染与交互正常；由真实接口字段为空时（如未督办/未返工）传入 `status-tag` 的 `null` 属性触发；建议后续在 WXML 表达式或组件层统一用 `''` 兜底 |

> 日志证据在临时目录（`/tmp/wx-automator/verify/walk{1,2,3}.json`），未随仓库提交；本次遍历统计：walk1 46 条 warning、walk2 8 条、walk3 228 条，全部为上述 2 类，0 error/exception。

## 7. 截图

截图共 **20 张**（`docs/screenshots/miniprogram-*.png`，624×1352 PNG；`miniprogram-devtools.png` 为 1708×1002 全窗口，右上角用户头像已遮挡）：

- 16 页面：`miniprogram-login`、`miniprogram-home`、`miniprogram-announcements`、`miniprogram-announcement-detail`、`miniprogram-repairs`、`miniprogram-repair-detail`、`miniprogram-repair-create`、`miniprogram-appeals`、`miniprogram-appeal-detail`、`miniprogram-appeal-create`、`miniprogram-bills`、`miniprogram-bill-detail`、`miniprogram-fund`、`miniprogram-notifications`、`miniprogram-profile`、`miniprogram-about`。
- 角色/环境补充：`miniprogram-staff-home`、`miniprogram-staff-repair-detail`、`miniprogram-admin-home`、`miniprogram-devtools`。

![微信开发者工具 2.02.2612010 编译后首页（全窗口）](screenshots/miniprogram-devtools.png)

![小程序业主首页（owner1 陈晨）](screenshots/miniprogram-home.png)

![小程序大修基金公示（owner1 阳光花园）](screenshots/miniprogram-fund.png)

## 8. 复现与机器可读记录

- 机器可读摘要：[devtools-verification.json](devtools-verification.json)（环境、16 页、角色、日志统计、截图清单）。
- 自动化依赖（仅验收临时目录）：`miniprogram-automator`（npm），未加入项目 `package.json`；无新增 runtime 依赖。
- 复跑要点：后端 8080 + `scripts/start-db.sh` 就绪；DevTools 已登录且项目已打开；服务端口开启；`cli auto --auto-port 9420`；automator connect；之后按 §3 的流程遍历页面。
- 若服务端口未开启：设置 → 安全 → 打开「服务端口」并复制/确认端口；无自动化时也可按 [MINIPROGRAM.md](MINIPROGRAM.md) §6 手动导入、编译、逐页点击。

## 9. 未覆盖与限制

1. **真实微信登录/订阅消息**：仍为 mock 登录（`config/index.js useMockLogin=true`）；`jscode2session` 与真实订阅消息需真实 AppID/Secret/模板，未联调。
2. **真机预览**：未扫码真机/未上传体验版；模拟器 375×812 下的渲染已通过，真机字体/机型差异需上线前复核。
3. **写流程**：本轮在模拟器内为登录 + 逐页渲染 + 详情/新建页渲染，未重复执行提交报修/缴费/督办等写入（已由既有自动化覆盖）；因此 `docs/screenshots` 小程序截图为 seed/浏览后快照（公告浏览量 +1、登录时间更新）。
4. **warning（非阻塞）**：`status-tag` 两条 warning 尚存（见 §6），不影响页面渲染或业务。
5. **轮次差异**：上述为 2026-12-25 当次实测；如后续页面改动，请重新执行（或按 TEST_REPORT 的 E2E/页面 harness 回归）。
