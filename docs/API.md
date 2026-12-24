# 小区物业便民服务系统 · API 契约

> 版本：v1.0（基础平台 PR 冻结）。后端各业务模块、管理端 Web、微信小程序均以本文档为准。
> 基础路径：`/api`；本地开发：`http://127.0.0.1:8080/api`；前端开发服务器通过 Vite 代理 `/api` 到后端。

## 1. 通用约定

### 1.1 响应包装

成功：

```json
{ "code": 0, "message": "success", "data": {}, "timestamp": 1798134013592 }
```

失败使用 HTTP 4xx/5xx 状态码，响应体：

```json
{ "code": 400, "message": "请求参数校验失败", "data": null, "timestamp": 1798134013592 }
```

- `code = 0` 表示成功；失败时 `code` 与 HTTP 状态码一致。
- 常用状态码：`400` 参数/业务校验失败；`401` 未登录/令牌失效；`403` 无权限；`404` 资源不存在；`409` 状态冲突/重复；`500` 服务器异常；`502` 微信服务不可用。

### 1.2 登录与鉴权

- 登录接口返回 `token`，后续请求携带 `Authorization: Bearer <token>`。JWT 无状态，默认 24 小时有效。
- 角色编码（`roles`）：`ADMIN` 系统管理员、`STAFF` 物业工作人员、`OWNER` 小区业主。
- 一个账号可拥有多个角色（`user_roles` 多对多），每次请求从数据库实时加载角色。
- 权限矩阵（接口级 `@PreAuthorize` 必须与本节一致）：

| 能力 | OWNER | STAFF | ADMIN |
|---|---|---|---|
| 小程序：报修提交/确认/评价/退回、诉求提交/督办/确认办结、本人账单缴费、查看公告/基金公示、消息 | ✅ | — | — |
| 查看公告、基金公示、本人资料/房屋/账单/报修/诉求 | ✅（仅本人/本小区） | ✅ | ✅ |
| 公告与装修通知管理 | — | ✅ | ✅ |
| 楼栋/房屋维护 | — | ✅ | ✅ |
| 小区维护 | — | — | ✅ |
| 用户/角色管理、重置密码 | — | 仅列表/选项只读 | ✅ |
| 报修接单/派工/维修/完工/升级 | — | ✅ | ✅ |
| 报修 SLA 扫描 | — | — | ✅ |
| 诉求受理/处理/反馈/办结 | — | ✅ | ✅ |
| 收费标准、停车位、账单生成、逾期扫描、缴费登记 | — | ✅ | ✅ |
| 大修基金登记与对账 | — | ✅ | ✅ |
| 统计看板 | — | ✅ | ✅ |
| 操作审计日志 | — | — | ✅ |

> 业主仅能访问本人报修/诉求/账单、本人房屋、所属小区已发布公告及公开基金公示；STAFF/ADMIN 可跨小区查看与处理业务。公告/基金公开信息按 `communityId` 过滤。

### 1.3 分页

- 请求参数：`page`（默认 1，从 1 开始）、`size`（默认 10，最大 100）。
- 响应 `PageResult<T>`：`{ "list": [], "total": 0, "page": 1, "size": 10, "pages": 0 }`。
- 所有列表默认按创建时间倒序（统计趋势、基金按日期等另行说明）。

### 1.4 日期与金额

- 日期：`yyyy-MM-dd`；日期时间：`yyyy-MM-dd HH:mm:ss`（Asia/Shanghai）。
- 金额：JSON 数字，保留 2 位小数（后端使用 `BigDecimal`）。
- 账期：`yyyy-MM`。
- VO 中 `xxxLabel` 为中文字段，由后端 `LabelMaps` 统一生成；前端仍可做兜底映射。

### 1.5 登录账号与微信 mock

所有种子账号密码均为 `Prop@123`：

| 用户名 | 姓名 | 角色 | 小区 | 微信 mock code / openid |
|---|---|---|---|---|
| `admin` | 系统管理员 | ADMIN, STAFF | — | `demo-admin` / `mock-admin` |
| `staff1` | 张敏 | STAFF | 阳光花园小区 | `demo-staff` / `mock-staff` |
| `staff2` | 李强 | STAFF | 翠湖雅苑 | `demo-staff2` / `mock-staff2` |
| `owner1` | 陈晨 | OWNER | 阳光花园小区 | `demo-owner` / `mock-owner` |
| `owner2` | 林悦 | OWNER | 阳光花园小区 | `demo-owner2` / `mock-owner2` |
| `owner3` | 周舟 | OWNER | 翠湖雅苑 | `demo-owner3` / `mock-owner3` |

- `WECHAT_MOCK_ENABLED=true`（默认）时，`POST /api/auth/wechat-login` 的 `code` 接收上表 mock code（如 `demo-owner`），也接受对应 openid。
- 生产环境设置 `WECHAT_MOCK_ENABLED=false`、`WECHAT_APP_ID`、`WECHAT_APP_SECRET` 后，`code` 为 `wx.login()` 返回的临时凭证；首次登录自动注册为该小区业主（可配置 `WECHAT_DEFAULT_COMMUNITY_ID`）。

---

## 2. 认证与个人资料

### `POST /api/auth/login`（公开）

请求：`{ "username": "admin", "password": "Prop@123" }`

响应 `data`：`AuthResponse`

```json
{
  "token": "eyJ...",
  "tokenType": "Bearer",
  "expiresIn": 86400,
  "user": { "id": 1, "username": "admin", "realName": "系统管理员", "nickname": "管理员", "phone": "13800000000", "email": "admin@demo.local", "avatarUrl": null, "communityId": null, "communityName": null, "roles": ["ADMIN", "STAFF"], "roleNames": ["系统管理员", "物业工作人员"], "status": 1, "lastLoginAt": "2026-12-25 01:40:16", "createdAt": "2026-12-25 01:40:11" }
}
```

- 任意角色均可调用 `login`；管理端 Web 登录页会拒绝仅 OWNER 角色进入后台（提示使用微信小程序）。
- 失败：401 `用户名或密码错误`；停用账号 403。

### `POST /api/auth/wechat-login`（公开）

请求：`{ "code": "demo-owner", "nickname": "可选", "avatarUrl": "可选" }` → 同 `AuthResponse`。mock code 无效返回 400；真实模式微信失败返回 400/502。

### `GET /api/auth/me`（任意登录用户）

响应 `data`：`UserVO`（字段同上方 `user`）。

### `POST /api/auth/logout`（任意登录用户）

无状态注销，响应 `data: null`；前端清除本地 token。

### `PUT /api/users/me`（任意登录用户）

请求：`{ "realName": "陈晨", "nickname": "晨晨", "phone": "138...", "email": "...", "avatarUrl": "..." }`（均可选，仅更新提供字段）→ `UserVO`。不允许修改角色/小区/状态。

---

## 3. 用户与角色（system 模块）

`UserVO` 字段见 2 节。`RoleVO`：`{ id, code, name, description }`。

| 方法与路径 | 权限 | 说明 |
|---|---|---|
| `GET /api/users?page&size&keyword&role&communityId&status` | STAFF, ADMIN | 分页查询用户；`keyword` 匹配用户名/姓名/手机号；`role` 为角色编码；`status` 为 0/1。返回 `PageResult<UserVO>` |
| `GET /api/users/options?role=OWNER&communityId=` | STAFF, ADMIN | 下拉选项：`[{ id, username, realName, phone, communityId, communityName }]`；`role` 可选，默认全部；**仅返回启用状态（status=1）用户** |
| `GET /api/roles` | STAFF, ADMIN | 全部角色 `RoleVO[]` |
| `POST /api/users` | ADMIN | 创建用户，返回 `UserVO` |
| `PUT /api/users/{id}` | ADMIN | 更新用户资料/角色/状态，返回 `UserVO` |
| `POST /api/users/{id}/reset-password` | ADMIN | 重置密码，`{ newPassword }`（6–50 位），返回 `data: null` |

创建请求 `POST /api/users`：

```json
{ "username": "owner4", "password": "Prop@123", "realName": "新业主", "nickname": "可选", "phone": "13800000014", "email": "可选", "avatarUrl": "可选", "communityId": 1, "roleCodes": ["OWNER"], "status": 1 }
```

更新请求 `PUT /api/users/{id}`（全部字段可选但 `roleCodes` 建议传完整列表）：
`{ "realName", "nickname", "phone", "email", "avatarUrl", "communityId", "roleCodes": ["STAFF"], "status": 1 }`。
`username`、`password` 不可通过此接口修改。

业务约束：
- 用户名唯一；密码至少 6 位；`roleCodes` 必须非空且全部存在。
- 不得停用当前登录的管理员自己；不得移除自己身上的 `ADMIN` 角色；系统必须至少保留一名启用状态的 ADMIN。
- 新建/修改用户、重置密码必须 `@Audit`：`创建用户`、`修改用户`、`重置用户密码`。

---

## 4. 小区、楼栋与房屋（community 模块）

### 4.1 小区 `CommunityVO`

`{ id, code, name, address, propertyCompany, contactPhone, buildingCount, roomCount, createdAt, updatedAt }`

| 方法与路径 | 权限 | 说明 |
|---|---|---|
| `GET /api/communities` | 任意登录 | 全量列表（按 id 升序），含楼栋/房间统计 |
| `POST /api/communities` | ADMIN | `{ code, name, address, propertyCompany, contactPhone }` → `CommunityVO` |
| `PUT /api/communities/{id}` | ADMIN | 同上字段 → `CommunityVO` |
| `DELETE /api/communities/{id}` | ADMIN | 存在楼栋时 409；成功 `data: null` |

### 4.2 楼栋 `BuildingVO`

`{ id, communityId, communityName, code, name, floors, totalUnits, roomCount, createdAt, updatedAt }`

| 方法与路径 | 权限 | 说明 |
|---|---|---|
| `GET /api/buildings?communityId=&keyword=` | 任意登录 | 不分页列表，按小区 id、楼栋 id 升序 |
| `POST /api/buildings` | STAFF, ADMIN | `{ communityId, code, name, floors, totalUnits }` → `BuildingVO` |
| `PUT /api/buildings/{id}` | STAFF, ADMIN | 同上 → `BuildingVO` |
| `DELETE /api/buildings/{id}` | STAFF, ADMIN | 存在房屋时 409；成功 `data: null` |

- 同一小区内 `code`、`name` 唯一；`floors >= 1`，`totalUnits >= 0`。
- 楼栋改名/换小区时，需保持 rooms 的冗余 `community_id` 一致（建议禁止修改 communityId，或同步更新）。

### 4.3 房屋 `RoomVO`

`{ id, communityId, communityName, buildingId, buildingName, roomNo, area, ownerUserId, ownerName, ownerPhone, occupancyStatus, occupancyLabel, createdAt, updatedAt }`

- `occupancyStatus`：`OCCUPIED` 已入住 / `VACANT` 空置 / `RENOVATING` 装修中；`occupancyLabel` 中文。
- `ownerUserId` 可为 `null`；非空时必须是启用的用户。

| 方法与路径 | 权限 | 说明 |
|---|---|---|
| `GET /api/rooms?page&size&communityId&buildingId&keyword&ownerUserId&occupancyStatus` | STAFF, ADMIN | 分页，`keyword` 匹配 roomNo/业主姓名/手机号；返回 `PageResult<RoomVO>` |
| `GET /api/rooms/mine` | 任意登录 | 当前账号作为业主的房屋列表 `RoomVO[]`（按 id 升序） |
| `POST /api/rooms` | STAFF, ADMIN | `{ buildingId, roomNo, area, ownerUserId?, occupancyStatus? }`；community 由楼栋推导，返回 `RoomVO` |
| `PUT /api/rooms/{id}` | STAFF, ADMIN | `{ buildingId, roomNo, area, ownerUserId, occupancyStatus }` → `RoomVO` |
| `DELETE /api/rooms/{id}` | STAFF, ADMIN | 存在报修/诉求/账单时 409；成功 `data: null` |

- 同一楼栋内 `roomNo` 唯一；`area > 0`；`occupancyStatus` 默认 `OCCUPIED`。
- 当前登录业主提交报修/诉求时，后端必须校验房屋 `owner_user_id == 当前用户 id`，否则 403。

---

## 5. 公告与装修通知（announcement 模块）

`AnnouncementVO`：

```json
{ "id": 1, "communityId": 1, "communityName": "阳光花园小区", "category": "NOTICE", "categoryLabel": "小区公告", "title": "…", "content": "…", "isPinned": true, "status": "PUBLISHED", "statusLabel": "已发布", "publishedAt": "2026-12-23 01:40:11", "publisherId": 2, "publisherName": "张敏", "viewCount": 86, "createdAt": "…", "updatedAt": "…" }
```

- `category`：`NOTICE` 小区公告 / `RENOVATION` 装修通知；`status`：`DRAFT` 草稿 / `PUBLISHED` 已发布。
- `isPinned` 布尔值。

| 方法与路径 | 权限 | 说明 |
|---|---|---|
| `GET /api/announcements?page&size&communityId&category&keyword&status` | 任意登录 | OWNER 强制仅本小区 + PUBLISHED；STAFF/ADMIN 可按条件筛选全部。按置顶、发布时间倒序（置顶优先） |
| `GET /api/announcements/{id}` | 任意登录 | 详情；OWNER 不可看草稿/他小区（404）。已发布公告每次读取 `viewCount + 1` 并返回最新值 |
| `POST /api/announcements` | STAFF, ADMIN | `{ communityId, category, title, content, isPinned, status }`；`status` 默认 `DRAFT`；返回 VO |
| `PUT /api/announcements/{id}` | STAFF, ADMIN | 同上字段；若由草稿改为 PUBLISHED，设置 `publishedAt` 并触发一次通知；已发布再编辑不重复通知 |
| `POST /api/announcements/{id}/publish` | STAFF, ADMIN | 发布草稿并触发通知；已发布则幂等返回，不重复通知 |
| `DELETE /api/announcements/{id}` | STAFF, ADMIN | 返回 `data: null` |

发布时通知：调用 `NotificationService.sendToOwners(communityId, NotificationTypes.ANNOUNCEMENT, "小区公告：" + title（装修通知用 "装修通知："）, 内容摘要, "ANNOUNCEMENT", id, "/pages/announcements/detail?id=" + id)`。标题/内容截断由通知服务处理。

`@Audit`：`发布公告` / `新建公告` / `编辑公告` / `删除公告`，`resourceType="小区公告"`。

---

## 6. 报修工单闭环（repair 模块）

### 6.1 状态机

```
PENDING(待受理) --accept--> ASSIGNED(已派工) --start--> PROCESSING(维修中) --complete--> PENDING_CONFIRM(待业主确认)
PENDING_CONFIRM --confirm--> CONFIRMED(已确认) --evaluate--> EVALUATED(已评价，闭环完成)
PENDING_CONFIRM --reject--> REWORK(重新处理中) --start--> PROCESSING --complete--> PENDING_CONFIRM
```

- 状态值：`PENDING / ASSIGNED / PROCESSING / PENDING_CONFIRM / REWORK / CONFIRMED / EVALUATED`。
- `urgency`：`NORMAL` 普通 / `URGENT` 紧急。
- 工单号 `orderNo`：`RP` + 日期 + 序号/时间随机串，唯一；种子格式如 `RP20261217-0001`。
- 图片字段 `images`、`completeImages` 为 URL 数组；DB 中用 JSON 文本保存（种子为 `[]`）。

### 6.2 `RepairVO` 字段

`id, orderNo, communityId, communityName, buildingId, buildingName, roomId, roomNo, ownerUserId, ownerName, ownerPhone, category, title, description, contactName, contactPhone, urgency, urgencyLabel, status, statusLabel, images[], acceptorId, acceptorName, workerName, assignedAt, acceptedAt, startedAt, completedAt, repairResult, completeImages[], confirmedAt, evaluationScore, evaluationComment, evaluatedAt, reworkCount, reworkReason, acceptDeadline, processDeadline, reminderCount, escalated(boolean), escalatedAt, escalationLevel, overdue(boolean), createdAt, updatedAt, events[]`

- `events` 仅详情返回完整时间线；列表可返回空数组。`RepairEventVO`：`{ id, eventType, description, operatorId, operatorName, operatorRole, createdAt }`。
- `eventType`：`SUBMITTED / ACCEPTED / STARTED / COMPLETED / CONFIRMED / EVALUATED / REJECTED / REMINDER / ESCALATED`。
- `overdue` 计算：`PENDING` 且 `acceptDeadline < now`，或 `ASSIGNED/PROCESSING/REWORK` 且 `processDeadline < now`；其它状态 `false`。

### 6.3 SLA 规则（application.yml 已配置）

- `app.repair.accept-sla-minutes=120`：提交后 120 分钟内必须接单。
- `app.repair.handle-sla-minutes=720`：接单/返工后 720 分钟内须完成维修。
- `app.repair.escalate-after-minutes=60`：超过期限 60 分钟仍未处理 → 自动升级。
- 提交时设置 `acceptDeadline = now + acceptSla`；`accept` 时设置 `processDeadline = now + handleSla`；`reject` 进入 REWORK 时重置 `processDeadline = now + handleSla`；`start`（来自 REWORK）也重置 `processDeadline = now + handleSla`。
- 定时扫描：`@Scheduled(fixedDelayString = "${app.repair.scan-fixed-delay-ms:60000}", initialDelayString = "${app.repair.scan-initial-delay-ms:15000}")`，仅 `app.scheduling.enabled=true` 时启用（`@ConditionalOnProperty`，测试 profile 为 false）。
- 扫描逻辑（幂等、可并发重入）：
  1. 对超时且 `reminderCount == 0` 的活跃工单：`reminderCount=1`，写入 `REMINDER` 事件，通知 STAFF+ADMIN（以及业主可选），返回 reminders 数量；
  2. 对超时超过 `escalateAfter` 分钟且 `escalationLevel == 0` 的：`escalated=true, escalationLevel=1, escalatedAt=now`，写入 `ESCALATED` 事件，通知 STAFF+ADMIN（升级督办）和业主；
  3. 合法状态中只有 `PENDING/ASSIGNED/PROCESSING/REWORK` 参与超时。
  - 扫描不得重复提醒/重复升级；可用条件 UPDATE 保证原子性。
- 自动扫描时由调度器记录系统审计（`AuditService.recordSystem("报修SLA超时扫描", "报修工单", null, "...", data)`）；手动扫描端点由 `@Audit` 记录，不重复记录。

### 6.4 接口

| 方法与路径 | 权限 | 说明 |
|---|---|---|
| `GET /api/repairs?page&size&status&urgency&keyword&communityId&overdueOnly` | 任意登录 | OWNER 仅本人；STAFF/ADMIN 全部。`keyword` 匹配 orderNo/title/业主姓名/房号；`overdueOnly=true` 仅超时活跃工单。按创建时间倒序。返回 `PageResult<RepairVO>` |
| `GET /api/repairs/{id}` | 任意登录 | 本人或 STAFF/ADMIN；含 `events` 时间线 |
| `POST /api/repairs` | OWNER | `{ roomId, category, title, description, contactName, contactPhone, urgency?, images? }`；校验 room 属于当前用户（403）；写入 SUBMITTED 事件；通知 STAFF+ADMIN；返回 VO |
| `POST /api/repairs/{id}/accept` | STAFF, ADMIN | 请求 `{ workerName? }`；仅 PENDING。`acceptorId/acceptorName=当前用户`，`workerName=请求值或当前用户 realName`，`assignedAt=acceptedAt=now`，`processDeadline=now+handleSla`，状态→ASSIGNED；事件 ACCEPTED；通知业主 |
| `POST /api/repairs/{id}/start` | STAFF, ADMIN | 仅 ASSIGNED/REWORK。状态→PROCESSING，`startedAt=now`；REWORK 场景重置 `processDeadline=now+handleSla`；事件 STARTED；通知业主 |
| `POST /api/repairs/{id}/complete` | STAFF, ADMIN | `{ repairResult, completeImages? }`；仅 PROCESSING。状态→PENDING_CONFIRM，写入结果、图片、`completedAt=now`；事件 COMPLETED；通知业主确认 |
| `POST /api/repairs/{id}/confirm` | OWNER（本人） | 仅 PENDING_CONFIRM。状态→CONFIRMED，`confirmedAt=now`；事件 CONFIRMED；通知受理人 |
| `POST /api/repairs/{id}/evaluate` | OWNER（本人） | `{ score: 1..5, comment? }`；仅 CONFIRMED。状态→EVALUATED，写 `evaluationScore/evaluationComment/evaluatedAt`；事件 EVALUATED；通知受理人 |
| `POST /api/repairs/{id}/reject` | OWNER（本人） | `{ reason }`；仅 PENDING_CONFIRM。状态→REWORK，`reworkCount+1`，`reworkReason=reason`，`processDeadline=now+handleSla`；保留上次 `repairResult/completeImages` 供参考；事件 REJECTED；通知 STAFF+ADMIN 与受理人 |
| `POST /api/admin/repairs/{id}/escalate` | ADMIN | `{ reason? }`；仅 PENDING/ASSIGNED/PROCESSING/REWORK；若已是升级状态返回 409。设置升级字段、事件 ESCALATED（或 MANUAL_ESCALATED）、通知 STAFF+ADMIN 与业主 |
| `POST /api/admin/repairs/sla-scan` | ADMIN | 手动触发一次 SLA 扫描，返回 `{ reminded, escalated, scannedAt }` |

- 所有状态迁移均须校验当前状态，不合法返回 409；非本人业主访问/操作返回 403/404；受理人/worker 均为当前操作人（派工可自定义 `workerName`）。
- 所有写操作必须 `@Audit`（`resourceType="报修工单"`）：`提交报修工单`、`受理并派工报修`、`开始维修`、`提交维修完成`、`确认报修结果`、`提交服务评价`、`业主申请重新处理`、`升级报修工单`、`执行报修SLA超时扫描`。
- 通知 `type=REPAIR`，`link="/pages/repairs/detail?id=" + id`，`bizType="REPAIR"`，`bizId=id`。

---

## 7. 便民诉求与投诉（appeal 模块）

### 7.1 状态机与分类

```
PENDING(待受理) --accept--> ACCEPTED(已受理) --process--> PROCESSING(处理中) --reply--> REPLIED(待确认办结) --complete--> COMPLETED(已办结)
```

- `type`：`APPEAL` 便民诉求 / `COMPLAINT` 投诉；`typeLabel` 中文。
- `category`（建议值，后端仅校验非空与长度）：`环境卫生`、`设施设备`、`停车管理`、`噪音扰民`、`物业服务`、`邻里纠纷`、`其他`。
- 未办结 = `status != COMPLETED`（含 PENDING/ACCEPTED/PROCESSING/REPLIED）。

### 7.2 `AppealVO` 字段

`id, appealNo, communityId, communityName, buildingId, buildingName, roomId, roomNo, ownerUserId, ownerName, ownerPhone, contactPhone, type, typeLabel, category, title, content, status, statusLabel, handlerId, handlerName, result, repliedAt, completedAt, superviseCount, lastSupervisedAt, createdAt, updatedAt, events[], supervisions[]`

- `AppealEventVO`：`{ id, eventType, description, operatorId, operatorName, operatorRole, createdAt }`；`eventType`：`SUBMITTED/ACCEPTED/PROCESSING/SUPERVISED/REPLIED/COMPLETED`。
- `AppealSupervisionVO`：`{ id, userId, userName, userRole, reason, createdAt }`。
- 列表可不返回 `events/supervisions`；详情必返回。
- `appealNo`：`AP` + 日期 + 序号，唯一。

### 7.3 接口

| 方法与路径 | 权限 | 说明 |
|---|---|---|
| `GET /api/appeals?page&size&type&category&status&keyword&communityId` | 任意登录 | OWNER 仅本人；STAFF/ADMIN 全部。`keyword` 匹配 appealNo/title/业主姓名；按创建时间倒序；返回 `PageResult<AppealVO>` |
| `GET /api/appeals/{id}` | 任意登录 | 本人或 STAFF/ADMIN；含事件与督办记录 |
| `POST /api/appeals` | OWNER | `{ roomId, type, category, title, content, contactPhone }`；校验 room 属于当前用户（403）；写入 SUBMITTED；通知 STAFF+ADMIN |
| `POST /api/appeals/{id}/accept` | STAFF, ADMIN | 仅 PENDING→ACCEPTED；`handlerId/handlerName=当前用户`；事件 ACCEPTED；通知业主 |
| `POST /api/appeals/{id}/process` | STAFF, ADMIN | 仅 ACCEPTED→PROCESSING；事件 PROCESSING；通知业主 |
| `POST /api/appeals/{id}/reply` | STAFF, ADMIN | `{ result }`；仅 PROCESSING→REPLIED；写 `result/repliedAt`；事件 REPLIED；通知业主确认办结 |
| `POST /api/appeals/{id}/complete` | OWNER（本人）或 STAFF/ADMIN | 仅 REPLIED→COMPLETED；`completedAt=now`；事件 COMPLETED（描述区分“业主确认办结”/“物业确认办结”）；通知业主 |
| `POST /api/appeals/{id}/supervise` | OWNER（本人）或 ADMIN | `{ reason? }`；非 COMPLETED 均可督办；插入 `appeal_supervisions`、`superviseCount+1`、`lastSupervisedAt=now`；事件 SUPERVISED；通知 STAFF+ADMIN（ADMIN 督办也通知业主可选） |

- 状态非法 409；非本人 403/404。
- 所有写操作 `@Audit`（`resourceType="便民诉求"`/或统一“诉求投诉”）：`提交诉求/投诉`、`受理诉求`、`开始处理诉求`、`反馈诉求处理结果`、`办结诉求`、`督办诉求`。
- 通知 `type=APPEAL`，`link="/pages/appeals/detail?id=" + id`，`bizType="APPEAL"`，`bizId=id`。

---

## 8. 费用与缴费（billing 模块）

### 8.1 收费标准 `FeeStandardVO`

`{ id, communityId, communityName, feeType, feeTypeLabel, name, unitPrice, unit, effectiveDate, status, createdAt, updatedAt }`

- `feeType`：`PROPERTY` 物业费 / `PARKING` 停车费；`status`：`ACTIVE` / `INACTIVE`。
- 每个小区 + 收费类型唯一一条。

| 方法与路径 | 权限 | 说明 |
|---|---|---|
| `GET /api/fee-standards?communityId=` | STAFF, ADMIN | 列表 |
| `POST /api/fee-standards` | STAFF, ADMIN | `{ communityId, feeType, name, unitPrice, unit, effectiveDate, status? }` → VO；同小区同类型已存在返回 409 |
| `PUT /api/fee-standards/{id}` | STAFF, ADMIN | `{ name, unitPrice, unit, effectiveDate, status }` → VO |

### 8.2 停车位 `ParkingSpaceVO`

`{ id, communityId, communityName, buildingId, buildingName, spaceNo, ownerUserId, ownerName, plateNumber, status, createdAt, updatedAt }`

| 方法与路径 | 权限 | 说明 |
|---|---|---|
| `GET /api/parking-spaces?communityId=&keyword=` | STAFF, ADMIN | 不分页列表；`keyword` 匹配 spaceNo/车牌/业主姓名 |
| `POST /api/parking-spaces` | STAFF, ADMIN | `{ communityId, buildingId?, spaceNo, ownerUserId?, plateNumber?, status? }` → VO |
| `PUT /api/parking-spaces/{id}` | STAFF, ADMIN | 同上全量字段 → VO |
| `DELETE /api/parking-spaces/{id}` | STAFF, ADMIN | 存在账单时 409；成功 `data: null` |

- 同小区 `spaceNo` 唯一；`status` 默认 `ACTIVE`。只有 `ACTIVE` 且有 `ownerUserId` 的停车位参与账单生成。

### 8.3 账单 `BillVO` 与缴费 `PaymentVO`

`BillVO`：

`id, billNo, communityId, communityName, ownerUserId, ownerName, roomId, buildingName, roomNo, parkingSpaceId, spaceNo, plateNumber, feeType, feeTypeLabel, period, amount, dueDate, status, statusLabel, paidAt, description, generatedAt, createdAt, updatedAt, payment`

- 物业费账单：`roomId/buildingName/roomNo` 非空，`parkingSpaceId/spaceNo/plateNumber` 为空；停车费相反。
- `status`：`UNPAID` 待缴费 / `PAID` 已缴清 / `OVERDUE` 已逾期；`statusLabel` 中文。
- `payment`：已缴清时为 `PaymentVO`，否则 `null`（列表可返回 null，详情/缴费后返回）。
- `dueDate = 账期当月最后一天`（`LAST_DAY`）。

`PaymentVO`：

`id, paymentNo, billId, billNo, communityId, communityName, ownerUserId, ownerName, feeType, feeTypeLabel, period, amount, payMethod, payMethodLabel, status, paidAt, remark, createdAt`

- `payMethod`：`WECHAT` 微信支付 / `ALIPAY` 支付宝 / `BANK` 银行卡；`status`：`SUCCESS`。

| 方法与路径 | 权限 | 说明 |
|---|---|---|
| `GET /api/bills?page&size&communityId&feeType&period&status&keyword&ownerUserId` | 任意登录 | OWNER 强制仅本人；STAFF/ADMIN 全部。`keyword` 匹配 billNo/业主姓名/房号/车位号；按创建时间倒序；返回 `PageResult<BillVO>` |
| `GET /api/bills/{id}` | 任意登录 | 本人或 STAFF/ADMIN；含 `payment` |
| `POST /api/bills/{id}/pay` | 任意登录 | `{ payMethod, remark? }`；OWNER 仅可缴本人账单，STAFF/ADMIN 可登记任意账单；`UNPAID/OVERDUE`→`PAID` 并写 `paidAt=now`；已缴清 409；生成 `PaymentVO`、通知业主、审计 |
| `GET /api/payments?page&size&communityId&feeType&period&keyword&ownerUserId` | 任意登录 | 缴费记录；OWNER 仅本人；STAFF/ADMIN 全部；按 `paidAt` 倒序；返回 `PageResult<PaymentVO>` |
| `POST /api/bills/generate` | STAFF, ADMIN | `{ period: "YYYY-MM", communityId?: number }`；幂等生成月度账单；返回 `{ period, created, skipped, totalAmount }` |
| `POST /api/bills/mark-overdue` | STAFF, ADMIN | 无请求体；将 `dueDate < 今日` 的 UNPAID 账单置为 OVERDUE，返回 `{ affected }` |

账单生成规则：

- `period` 必须是合法 `yyyy-MM`，不能晚于当前月份（否则 400）。
- 物业费：所有 `rooms.owner_user_id IS NOT NULL` 的房屋，`amount = ROUND(area * fee_standards.unitPrice, 2)`；停车费：所有 `parking_spaces.status='ACTIVE' AND owner_user_id IS NOT NULL`，`amount = fee_standards.unitPrice`；仅使用 `status='ACTIVE'` 的收费标准，无有效标准的社区跳过。
- `source_key = "PROPERTY:{roomId}:{period}"` 或 `"PARKING:{spaceId}:{period}"`，唯一键保证幂等；已存在的跳过。
- `bill_no`：`BL` + `yyyyMM` + `P`/`K` + 至少 4 位源 id（如 `BL202612P0001`）；`source_key` 唯一。
- 生成成功后，对每个有新账单的业主发送一条 BILL 通知（标题“新的费用账单已生成”，内容含账单数量、合计金额；`link="/pages/bills/list"`）；同一账期重复生成不重复通知。
- 逾期标记只处理 `UNPAID` 且 `dueDate < CURDATE()`，置为 OVERDUE，并对受影响业主发送 BILL 逾期提醒通知；重复执行 `affected=0`，不重复通知。
- 定时任务（仅 `app.scheduling.enabled=true`）：
  - 每日 `app.billing.scan-cron`（默认 `0 5 0 * * *`）执行逾期扫描；
  - 每月 1 日 00:15 自动生成当月账单（cron 可用 `0 15 0 1 * *`）；
  - 应用启动完成后（`ApplicationReadyEvent`）执行一次“补齐当前月账单 + 逾期扫描”（幂等）；测试 profile 下不启用；
  - 系统操作记录 `AuditService.recordSystem(...)`（如“生成月度账单”“标记逾期账单”）。

### 8.4 权限与审计

- 所有写操作 `@Audit`：`生成月度账单`、`标记逾期账单`、`登记缴费`、`新增收费标准`、`修改收费标准`、`新增停车位`、`修改停车位`、`删除停车位`。
- 缴费：`POST /api/bills/{id}/pay` 对 OWNER 校验账单归属；STAFF/ADMIN 可代登记，`payment.owner_user_id` 仍为账单业主。
- 并发缴费：同一账单只能成功一次（唯一键 + 状态条件更新，冲突返回 409）。

---

## 9. 大修基金（fund 模块）

### 9.1 数据与公示口径

- 分楼栋维护：`fund_deposits`（缴存）、`fund_expenditures`（项目支出）、`fund_accounts`（楼栋余额台账：`deposit_total`、`expenditure_total`、`balance`）。
- 每次登记必须在一个事务中：锁定/初始化 `fund_accounts` 行 → 写流水 → 更新台账；支出不得超过当前余额（409 `大修基金余额不足`）。
- 核心校验口径：`缴存合计 - 支出合计 = 余额`。`balance` 取台账值；`difference = depositTotal - expenditureTotal - balance`；`balanced = |difference| < 0.005`。
- 公共公示无需登录：`GET /api/fund/public`。所有业主可查看。

### 9.2 返回结构

`GET /api/fund/public?communityId=&buildingId=` → `FundPublicVO`：

```json
{
  "summary": { "depositTotal": 755000.00, "expenditureTotal": 203000.00, "balance": 552000.00, "difference": 0.00, "balanced": true, "depositCount": 9, "expenditureCount": 5 },
  "checkedAt": "2026-12-25 01:45:00",
  "buildings": [ { "buildingId": 1, "buildingName": "1号楼", "communityId": 1, "communityName": "阳光花园小区", "depositTotal": 270000.00, "expenditureTotal": 93000.00, "balance": 177000.00, "difference": 0.00, "balanced": true, "depositCount": 3, "expenditureCount": 2, "updatedAt": "2026-12-25 01:40:12" } ],
  "deposits": [ { "id": 1, "communityId": 1, "communityName": "阳光花园小区", "buildingId": 1, "buildingName": "1号楼", "depositorName": "陈晨", "roomNo": "1-101", "amount": 120000.00, "depositDate": "2026-08-27", "voucherNo": "FD-2026-001", "remark": "…", "createdByName": "张敏", "createdAt": "…" } ],
  "expenditures": [ { "id": 1, "communityId": 1, "communityName": "阳光花园小区", "buildingId": 1, "buildingName": "1号楼", "projectName": "1号楼电梯钢丝绳更换及年检", "amount": 68000.00, "expenseDate": "2026-11-10", "supplier": "…", "description": "…", "voucherNo": "FE-2026-001", "createdByName": "张敏", "createdAt": "…" } ]
}
```

- `summary` 随 `communityId` / `buildingId` 过滤变化：未传则全小区汇总；传 `communityId` 汇总该小区；传 `buildingId` 时 `summary` 仅统计该楼栋，`deposits/expenditures` 仅返回该楼栋流水。
- `buildings` 始终返回 `communityId` 范围内的全部楼栋（未传 communityId 则全部）；每栋均含平衡校验字段。无台账流水的楼栋按 0 处理（`balanced=true`）。
- `checkedAt` 为本次校验时间。
- 列表排序：`deposits` 按 `depositDate DESC, id DESC`；`expenditures` 按 `expenseDate DESC, id DESC`；`buildings` 按 communityId, buildingId 升序。

### 9.3 接口

| 方法与路径 | 权限 | 说明 |
|---|---|---|
| `GET /api/fund/public?communityId=&buildingId=` | 公开（permitAll） | 公示汇总、楼栋平衡、流水明细 |
| `GET /api/fund/deposits?page&size&communityId&buildingId&keyword` | STAFF, ADMIN | 缴存流水分页；`keyword` 匹配缴存人/凭证号/房号；按日期倒序；`PageResult<FundDepositVO>` |
| `GET /api/fund/expenditures?page&size&communityId&buildingId&keyword` | STAFF, ADMIN | 支出流水分页；`keyword` 匹配项目名/供应商/凭证号；`PageResult<FundExpenditureVO>` |
| `POST /api/fund/deposits` | STAFF, ADMIN | `{ buildingId, depositorName, roomNo?, amount, depositDate, voucherNo?, remark? }` → `FundDepositVO`；初始化台账并累加 |
| `POST /api/fund/expenditures` | STAFF, ADMIN | `{ buildingId, projectName, amount, expenseDate, supplier?, description?, voucherNo? }` → `FundExpenditureVO`；余额不足 409；更新台账 |
| `POST /api/fund/reconcile?communityId=` | STAFF, ADMIN | 重新计算各楼栋流水合计并与台账比对；返回 `{ balanced, differenceTotal, checkedAt, buildings:[BuildingFundVO] }`；不自动修改台账。`communityId` 为**可选** query（不传对全部楼栋；传入仅对该小区楼栋对账） |

- 金额必须 `> 0`，最多 2 位小数；日期必填。`communityId` 由 `buildingId` 推导，不信任前端传值。
- `FundDepositVO` = 上方 deposits 元素；`FundExpenditureVO` = 上方 expenditures 元素。
- 新增/校验写操作 `@Audit`：`登记大修基金缴存`、`登记大修基金支出`、`校验大修基金账目`，`resourceType="大修基金"`。
- 可选：新增支出后可向小区业主发送 `FUND` 通知（非强制，不阻塞主流程）。

---

## 10. 统计看板（dashboard 模块）

`GET /api/admin/dashboard?communityId=&startDate=&endDate=`（STAFF, ADMIN）

- `startDate/endDate` 格式 `yyyy-MM-dd`，默认最近 30 天（含今天）；`startDate <= endDate`，跨度最长 366 天，否则 400。
- 过滤口径：
  - 报修、诉求、公告：按 `created_at` 落在 `[startDate 00:00:00, endDate+1天)`；
  - 费用：按 `period` 在 `[startDate 所在月, endDate 所在月]`（含首尾月）的账单；
  - 基础量（小区/楼栋/房屋/业主数）及大修基金汇总：当前时点全量口径（受 communityId 影响，不受日期影响）。
  - 共用 `communityId` 时只统计该小区。
- `communityId` 为 null 时 `repairByCommunity/appealByCommunity/feeByCommunity/announcementByCommunity` 返回所有小区（无数据补 0）。

响应 `DashboardVO`：

> **示例为 V2 seed 快照**：重置演示库后、尚未执行业务操作时的真实返回（示例日期 2026-12-25，取默认近 30 天 `2026-11-26 ~ 2026-12-25`）。**业务操作（发布公告、报修、缴费、浏览等）后会变化**，验收请以页面/接口实时数据为准；`repairTrend` / `appealTrend` 实际返回范围内**每一天**（30 个点），为控制篇幅以下用 `…` 省略中间元素（`…` 为说明性占位，非合法 JSON）。

```json
{
  "filters": { "communityId": null, "startDate": "2026-11-26", "endDate": "2026-12-25" },
  "overview": {
    "communityCount": 2, "buildingCount": 5, "roomCount": 10, "ownerCount": 3,
    "repairTotal": 9, "repairOpen": 7, "repairOverdue": 1, "repairEvaluated": 2, "avgEvaluationScore": 4.50,
    "appealTotal": 6, "appealOpen": 5, "appealCompleted": 1, "appealSuperviseTotal": 2,
    "billTotal": 20, "billAmountTotal": 5352.40, "billAmountPaid": 2344.40, "billAmountUnpaid": 3008.00,
    "collectionRate": 43.80, "overdueBillCount": 3, "overdueAmount": 732.40,
    "announcementTotal": 7, "announcementPublished": 6, "announcementViewTotal": 266,
    "fundDepositTotal": 755000.00, "fundExpenditureTotal": 203000.00, "fundBalance": 552000.00, "fundBalanced": true
  },
  "repairStatusDistribution": [
    { "status": "PENDING", "label": "待受理", "count": 2 },
    { "status": "ASSIGNED", "label": "已派工", "count": 1 },
    { "status": "PROCESSING", "label": "维修中", "count": 1 },
    { "status": "PENDING_CONFIRM", "label": "待业主确认", "count": 1 },
    { "status": "REWORK", "label": "重新处理中", "count": 1 },
    { "status": "CONFIRMED", "label": "已确认", "count": 1 },
    { "status": "EVALUATED", "label": "已评价", "count": 2 }
  ],
  "repairTrend": [ { "date": "2026-11-26", "created": 0, "completed": 0 }, … ],
  "repairCategoryDistribution": [
    { "category": "水电维修", "count": 2 },
    { "category": "公共设施", "count": 1 },
    { "category": "供暖设施", "count": 1 },
    { "category": "家电维修", "count": 1 },
    { "category": "电路照明", "count": 1 },
    { "category": "管道疏通", "count": 1 },
    { "category": "门窗维修", "count": 1 },
    { "category": "门窗锁具", "count": 1 }
  ],
  "appealStatusDistribution": [
    { "status": "PENDING", "label": "待受理", "count": 2 },
    { "status": "ACCEPTED", "label": "已受理", "count": 1 },
    { "status": "PROCESSING", "label": "处理中", "count": 1 },
    { "status": "REPLIED", "label": "待确认办结", "count": 1 },
    { "status": "COMPLETED", "label": "已办结", "count": 1 }
  ],
  "appealTypeDistribution": [
    { "type": "APPEAL", "label": "便民诉求", "count": 4 },
    { "type": "COMPLAINT", "label": "投诉", "count": 2 }
  ],
  "appealTrend": [ { "date": "2026-11-26", "created": 0, "completed": 0 }, … ],
  "feeCollectionByPeriod": [
    { "period": "2026-11", "billCount": 10, "totalAmount": 2676.20, "paidAmount": 1943.80, "unpaidAmount": 732.40, "collectionRate": 72.63 },
    { "period": "2026-12", "billCount": 10, "totalAmount": 2676.20, "paidAmount": 400.60, "unpaidAmount": 2275.60, "collectionRate": 14.97 }
  ],
  "feeStatusDistribution": [
    { "status": "UNPAID", "label": "待缴费", "count": 8, "amount": 2275.60 },
    { "status": "PAID", "label": "已缴清", "count": 9, "amount": 2344.40 },
    { "status": "OVERDUE", "label": "已逾期", "count": 3, "amount": 732.40 }
  ],
  "feeTypeDistribution": [
    { "feeType": "PROPERTY", "label": "物业费", "count": 14, "amount": 4392.40 },
    { "feeType": "PARKING", "label": "停车费", "count": 6, "amount": 960.00 }
  ],
  "announcementByCommunity": [
    { "communityId": 1, "communityName": "阳光花园小区", "total": 4, "published": 3, "viewCount": 182 },
    { "communityId": 2, "communityName": "翠湖雅苑", "total": 3, "published": 3, "viewCount": 84 }
  ],
  "repairByCommunity": [
    { "communityId": 1, "communityName": "阳光花园小区", "total": 6, "open": 4, "overdue": 1, "evaluated": 2 },
    { "communityId": 2, "communityName": "翠湖雅苑", "total": 3, "open": 3, "overdue": 0, "evaluated": 0 }
  ],
  "appealByCommunity": [
    { "communityId": 1, "communityName": "阳光花园小区", "total": 4, "open": 3, "completed": 1 },
    { "communityId": 2, "communityName": "翠湖雅苑", "total": 2, "open": 2, "completed": 0 }
  ],
  "feeByCommunity": [
    { "communityId": 1, "communityName": "阳光花园小区", "billCount": 14, "totalAmount": 3610.00, "paidAmount": 1473.20, "unpaidAmount": 2136.80, "collectionRate": 40.81, "overdueCount": 3 },
    { "communityId": 2, "communityName": "翠湖雅苑", "billCount": 6, "totalAmount": 1742.40, "paidAmount": 871.20, "unpaidAmount": 871.20, "collectionRate": 50.00, "overdueCount": 0 }
  ]
}
```

> 以上口径已与 V2 seed、`DashboardIntegrationTest`（PR #5）一致；旧示例中 `billAmountTotal 12270.40 / paid 6845.50` 等数字与 seed 不符且自身不自洽（paid 6845.50 ≠ 分小区 6000+1200），已按真实 seed 修正。种子随执行日期相对生成；`filters` 的日期、账期 `2026-11`/`2026-12` 会随运行日期变化。

计算说明（必须一致）：
- `repairOpen = total - EVALUATED 数`；`repairEvaluated = EVALUATED 数`；`repairOverdue` 按第 6 节超时口径统计；`avgEvaluationScore` 为有评分工单均值，保留 2 位，无评分=0。
- `appealOpen = total - COMPLETED`；`appealSuperviseTotal` 为 `supervise_count` 合计。
- `billAmountPaid` 为 `PAID` 账单金额合计；`billAmountUnpaid = billAmountTotal - billAmountPaid`；`collectionRate = billAmountPaid / billAmountTotal * 100`（保留 2 位，分母 0 时 0）；`overdueBillCount/Amount` 为 `OVERDUE` 状态统计。
- `repairStatusDistribution` / `appealStatusDistribution` / `feeStatusDistribution` 仅返回 count>0 的状态（前端需容忍空数组）；`feeStatusDistribution.amount` 为该状态账单金额合计。
- `repairTrend`、`appealTrend` 覆盖日期范围内每一天（含无数据的 0 值），按日期升序；`repairTrend.created` 按 `created_at`，`completed` 按 `completed_at` 落在当天；`appealTrend` 同理。
- `feeCollectionByPeriod` 按 period 升序；`totalAmount`、`paidAmount`、`unpaidAmount`、`collectionRate`；`unpaidAmount = totalAmount - paidAmount`。
- `feeTypeDistribution` 按 feeType 分组，`amount` 为账单金额合计。
- `repairByCommunity` 的 `open/overdue/evaluated` 同 overview 口径；`appealByCommunity` 同理；`feeByCommunity` 的 `overdueCount` 为该小区 `OVERDUE` 账单数。
- 金额合计用 `BigDecimal`，比率四舍五入保留 2 位。
- 排序：`repairStatusDistribution` 按报修状态机顺序（PENDING→ASSIGNED→PROCESSING→PENDING_CONFIRM→REWORK→CONFIRMED→EVALUATED）、`appealStatusDistribution` 按诉求状态机顺序（PENDING→ACCEPTED→PROCESSING→REPLIED→COMPLETED）且仅返回 `count>0`；`repairCategoryDistribution` 按 count 降序、名称升序；`appealTypeDistribution` 按 APPEAL→COMPLAINT；`feeTypeDistribution` 按 PROPERTY→PARKING；`feeStatusDistribution` 按 UNPAID→PAID→OVERDUE；按小区数组按 communityId 升序。
- 权限：STAFF/ADMIN；OWNER 调用返回 403。测试需覆盖：seed 数据口径、communityId 过滤、日期范围校验、按小区统计与总额一致性。
- **数据时点**：`overview` 与分布/趋势是“查询时点”的实时聚合；seed 快照仅用于文档示例与验收基线，业务操作后数值会变化。

**seed 快照按小区口径**（与上方示例同一次查询；`communityId=1/2` 时 overview 与各分小区条目对应）：

| 口径 | 报修 total/open/overdue/evaluated | 诉求 total/open/completed | 账单 张数/应收/实收/欠费/收缴率/逾期 | 公告 total/published/浏览 | 基金 缴存/支出/余额 |
|---|---|---|---|---|---|
| 全部小区 | 9 / 7 / 1 / 2 | 6 / 5 / 1 | 20 / 5352.40 / 2344.40 / 3008.00 / 43.80% / 3 | 7 / 6 / 266 | 755000.00 / 203000.00 / 552000.00 |
| 阳光花园（c1） | 6 / 4 / 1 / 2 | 4 / 3 / 1 | 14 / 3610.00 / 1473.20 / 2136.80 / 40.81% / 3 | 4 / 3 / 182 | 500000.00 / 133000.00 / 367000.00 |
| 翠湖雅苑（c2） | 3 / 3 / 0 / 0 | 2 / 2 / 0 | 6 / 1742.40 / 871.20 / 871.20 / 50.00% / 0 | 3 / 3 / 84 | 255000.00 / 70000.00 / 185000.00 |

> 基金汇总是**当前时点全量口径**，受 `communityId` 影响、不受日期范围影响；`repairStatusDistribution`（2/1/1/1/1/1/2）、`appealStatusDistribution`（2/1/1/1/1）、`appealTypeDistribution`（APPEAL 4 / COMPLAINT 2）与 `repairCategoryDistribution`（水电维修 2，其余 7 类各 1）见上方示例。种子随执行日期相对生成；账期与 `filters` 日期以实际运行日为准。

---

## 11. 站内消息与小程序推送（基础平台已实现）

`NotificationVO`：`{ id, type, title, content, bizType, bizId, link, isRead(boolean), readAt, pushStatus, createdAt }`

- `type`：`REPAIR/APPEAL/BILL/ANNOUNCEMENT/FUND/SYSTEM`；`pushStatus`：`PENDING/MOCK/SENT/FAILED/SKIPPED`。

| 方法与路径 | 权限 | 说明 |
|---|---|---|
| `GET /api/notifications?page&size&unreadOnly=false` | 任意登录 | 当前用户消息分页，按创建时间倒序 |
| `GET /api/notifications/unread-count` | 任意登录 | `{ "count": 2 }` |
| `POST /api/notifications/{id}/read` | 任意登录 | 仅本人消息；不存在/非本人 404；已读幂等 |
| `POST /api/notifications/read-all` | 任意登录 | 返回 `{ "updated": 2 }` |

业务模块通过 `NotificationService` 发送：
`sendToUser` / `sendToUsers` / `sendToRole` / `sendToRoles` / `sendToOwners` / `sendToStaffAndAdmins`。
消息写入后触发 `WeChatPushService`：mock 模式标记 `MOCK`；真实模式调用小程序订阅消息接口并标记 `SENT/FAILED/SKIPPED`；push 失败不影响业务。

---

## 12. 操作审计（基础平台已实现）

`AuditLogVO` 字段：`id, userId, username, operatorName, userRole, action, resourceType, resourceId, summary, detail(JSON 字符串), result(SUCCESS/FAILURE), method, path, ip, userAgent, createdAt`。

| 方法与路径 | 权限 | 说明 |
|---|---|---|
| `GET /api/admin/audit-logs?page&size&keyword&action&resourceType&result&userId&startDate&endDate` | ADMIN | 分页；`keyword` 匹配 summary/username/operatorName/resourceId；`startDate/endDate` 为 yyyy-MM-dd；按时间倒序 |
| `GET /api/admin/audit-logs/actions` | ADMIN | 去重操作动作列表 `string[]`，用于筛选 |

- 业务 Controller 写方法使用 `@Audit(action = "…", resourceType = "…", summary = "…")`，由 `AuditAspect` 自动记录操作者、请求、脱敏参数、成功/失败结果；禁止在标注了 `@Audit` 的方法内重复手工记录。
- 定时任务等无登录上下文的操作使用 `AuditService.recordSystem(...)`。
- 密码/Token/Secret 字段由切面自动脱敏。

---

## 13. 健康检查与其他

- `GET /api/health`（公开）→ `{ "status": "UP", "service": "property-services", "time": "…" }`
- `GET /actuator/health`（公开）

## 14. 新增业务模块约定

1. 包结构：`com.community.property.<module>.{controller,service,mapper,entity,dto}`；Mapper 接口加 `@Mapper`，XML 放 `resources/mapper/<module>/`。
2. Controller 返回 `ApiResponse<T>`；抛 `BusinessException`（400/403/404/409）表达业务错误；参数用 `@Valid` + jakarta validation。
3. 分页用 `PageResult.of(...)`；分页参数统一 `page/size`，页大小限制 100。
4. 鉴权用 `@PreAuthorize("hasRole('...')")` 或 `hasAnyRole(...)`；当前用户用 `SecurityUtils.currentUser()`；OWNER 的数据归属校验必须在 Service 层显式完成。
5. 写操作加 `@Audit`；跨模块通知注入 `NotificationService`；定时任务审计用 `AuditService.recordSystem`。
6. 金额用 `BigDecimal`；数据库金额字段为 `DECIMAL`；状态枚举使用字符串常量并映射中文 label。
7. 日期时间统一 `LocalDateTime` / `LocalDate`，序列化格式由全局 Jackson 配置处理。
8. 新增数据库表/种子数据必须写 Flyway 迁移（`V3__...sql` 起）并保证可重复从空库执行；本 PR 冻结的 V1/V2 不得修改（若要改种子，经协调后新增 V3）。
