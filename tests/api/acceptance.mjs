#!/usr/bin/env node
/**
 * 小区物业便民服务系统 · 跨模块 API 验收测试
 * ----------------------------------------------------------------------------
 * 目标：通过真实 HTTP 接口 + 种子数据，端到端验收认证/RBAC、公告、报修闭环与
 *      SLA、诉求督办、账单/缴费/逾期、大修基金、通知/审计、Dashboard 一致性
 *      与基础安全（含并发缴费保护）。
 *
 * 设计约束：
 *   - 零第三方依赖（Node 18+ 原生 fetch / URLSearchParams / Intl）；
 *   - 所有日期均按 Asia/Shanghai 动态推导，不写死具体日期，跨月/跨年可运行；
 *   - 断言失败会打印「步骤 / 期望 / 实际」并以非 0 退出；
 *   - 每次运行前由 scripts/acceptance-api.sh 重置独立 e2e 数据库，测试内部再用
 *     唯一 RUN_ID 生成标题/凭证号，所以失败后可直接重跑。
 *
 * 运行方式（推荐）：
 *   bash scripts/acceptance-api.sh
 * 或指定已启动的独立验收后端：
 *   API_BASE=http://127.0.0.1:18082/api node tests/api/acceptance.mjs
 *
 * 注意：该脚本会创建报修/诉求/账单/基金流水并做缴费，仅可用于一次性 e2e 库。
 */

const BASE = (process.env.API_BASE || 'http://127.0.0.1:18082/api').replace(/\/+$/, '');
const PASSWORD = process.env.E2E_PASSWORD || 'Prop@123';
const TZ = 'Asia/Shanghai';
const RUN_ID = (process.env.E2E_RUN_ID || `${Date.now().toString(36)}${Math.floor(Math.random() * 1296).toString(36)}`).toUpperCase();

// ---------------------------------------------------------------------------
// 日期工具（全部以 Asia/Shanghai 为准）
// ---------------------------------------------------------------------------
function shanghaiToday() {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: TZ, year: 'numeric', month: '2-digit', day: '2-digit',
  }).formatToParts(new Date());
  const m = {};
  for (const p of parts) m[p.type] = p.value;
  return `${m.year}-${m.month}-${m.day}`;
}

function pad2(n) {
  return String(n).padStart(2, '0');
}

/** 'YYYY-MM' 加减月份（跨年安全）。 */
function addMonths(period, delta) {
  const [y, mo] = period.split('-').map(Number);
  const d = new Date(Date.UTC(y, mo - 1 + delta, 1));
  return `${d.getUTCFullYear()}-${pad2(d.getUTCMonth() + 1)}`;
}

function lastDayOfPeriod(period) {
  const [y, mo] = period.split('-').map(Number);
  const d = new Date(Date.UTC(y, mo, 0)).getUTCDate();
  return `${period}-${pad2(d)}`;
}

function addDays(dateStr, delta) {
  const [y, m, d] = dateStr.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d + delta));
  return `${dt.getUTCFullYear()}-${pad2(dt.getUTCMonth() + 1)}-${pad2(dt.getUTCDate())}`;
}

function inclusiveDays(startDate, endDate) {
  const a = Date.parse(`${startDate}T00:00:00Z`);
  const b = Date.parse(`${endDate}T00:00:00Z`);
  return Math.round((b - a) / 86400000) + 1;
}

/** 解析后端返回的上海本地时间（'YYYY-MM-DD HH:mm:ss'）为毫秒。 */
function parseShanghai(value) {
  if (!value) return NaN;
  return Date.parse(`${String(value).replace(' ', 'T')}+08:00`);
}

const TODAY = shanghaiToday();
const CURRENT_PERIOD = TODAY.slice(0, 7);
const LAST_PERIOD = addMonths(CURRENT_PERIOD, -1);
const TARGET_PERIOD = addMonths(CURRENT_PERIOD, -2); // 未被种子覆盖的历史账期
const NEXT_PERIOD = addMonths(CURRENT_PERIOD, 1); // 未来账期
const TARGET_DUE = lastDayOfPeriod(TARGET_PERIOD);
const RANGE_START = `${TARGET_PERIOD}-01`; // Dashboard 全量日期范围起点
const YESTERDAY = addDays(TODAY, -1);
const LONG_AGO = addDays(TODAY, -400);

// ---------------------------------------------------------------------------
// 极简测试框架：扁平用例 + 精准断言 + 清晰失败上下文
// ---------------------------------------------------------------------------
class CheckError extends Error {}

const cases = [];
let currentSection = { id: '', title: '' };

function section(id, title) {
  currentSection = { id, title };
}

function test(id, title, fn) {
  cases.push({ secId: currentSection.id, secTitle: currentSection.title, id, title, fn });
}

let assertions = 0;
let failedAssertions = 0;
let envelopeChecks = 0;
let requestCount = 0;
let rawRequestCount = 0;

function fmt(value, max = 600) {
  let s;
  if (typeof value === 'string') s = value;
  else {
    try { s = JSON.stringify(value); } catch { s = String(value); }
  }
  if (s === undefined) s = String(value);
  return s.length > max ? `${s.slice(0, max)}…（共 ${s.length} 字符）` : s;
}

function fail(message) {
  failedAssertions++;
  throw new CheckError(message);
}

function assert(cond, message) {
  assertions++;
  if (!cond) fail(message);
}

function assertEq(actual, expected, label) {
  assertions++;
  if (actual !== expected) {
    fail(`${label}: 期望 ${fmt(expected)}，实际 ${fmt(actual)}`);
  }
}

function assertJsonEq(actual, expected, label) {
  assertions++;
  if (JSON.stringify(actual) !== JSON.stringify(expected)) {
    fail(`${label}: 期望 ${fmt(expected)}，实际 ${fmt(actual)}`);
  }
}

function assertMoney(actual, expected, label) {
  assertions++;
  if (Math.round(Number(actual) * 100) !== Math.round(Number(expected) * 100)) {
    fail(`${label}: 期望金额 ${Number(expected).toFixed(2)}，实际 ${fmt(actual)}`);
  }
}

function assertIncludes(arr, value, label) {
  assertions++;
  if (!Array.isArray(arr) || !arr.includes(value)) {
    fail(`${label}: 期望包含 ${fmt(value)}，实际 ${fmt(arr)}`);
  }
}

function assertAll(list, predicate, label) {
  assertions++;
  if (!Array.isArray(list)) fail(`${label}: 期望数组，实际 ${fmt(list)}`);
  let bad;
  try {
    bad = list.filter((item) => !predicate(item));
  } catch (e) {
    fail(`${label}: 断言遍历异常 ${e.message}`);
  }
  if (bad.length > 0) {
    fail(`${label}: ${bad.length}/${list.length} 条不满足；示例 ${fmt(bad.slice(0, 3))}`);
  }
}

function assertNotif(list, predicate, label) {
  assertions++;
  const hit = list.find(predicate);
  if (!hit) {
    fail(`${label}: 未找到匹配的站内消息（该用户共 ${list.length} 条；近期标题：${fmt(list.slice(0, 8).map((n) => n.title))}）`);
  }
  return hit;
}

const cents = (n) => Math.round(Number(n) * 100);
const yuan = (c) => (c / 100).toFixed(2);
const round2 = (n) => Math.round((Number(n) + Number.EPSILON) * 100) / 100;

/** 校验某个 SLA 截止时间是「当前时刻 + 指定分钟」左右（默认 720 分钟，容差 20 分钟）。 */
function assertDeadlineAroundNow(value, minutes, label) {
  assertions++;
  if (!value) fail(`${label}: deadline 为空`);
  const deltaMin = (parseShanghai(value) - Date.now()) / 60000;
  if (!(deltaMin > minutes - 20 && deltaMin < minutes + 5)) {
    fail(`${label}: 期望距当前约 ${minutes} 分钟（容差 20），实际约 ${Math.round(deltaMin)} 分钟（${value}）`);
  }
}

function sumBy(list, picker) {
  return list.reduce((sum, item) => sum + Number(picker(item) || 0), 0);
}

// ---------------------------------------------------------------------------
// 共享状态（按 A → J 顺序执行；失败后后续用例会因缺少状态而报「前置步骤未完成」）
// ---------------------------------------------------------------------------
const S = {
  tokens: {},
  users: {},
  baselineUnread: {},
  lists: {},
};
const T = {};

function tokenOf(name) {
  const token = S.tokens[name];
  if (!token) throw new CheckError(`前置步骤未完成：缺少 ${name} 的登录 token`);
  return token;
}

function need(value, label) {
  if (value === undefined || value === null) {
    throw new CheckError(`前置步骤未完成：缺少 ${label}`);
  }
  return value;
}

function eventTypes(vo) {
  return (vo.events || []).map((e) => e.eventType);
}

// ---------------------------------------------------------------------------
// HTTP 层：统一响应包装断言（code=0 ↔ 2xx；失败 code 与 HTTP 状态一致）+ 状态断言
// ---------------------------------------------------------------------------
function checkEnvelope(method, path, status, json, text) {
  envelopeChecks++;
  assertions++;
  const label = `${method} ${path}`;
  const bad = (msg) => fail(`响应包装异常 [${label}] HTTP ${status}：${msg}；body=${fmt(text, 500)}`);
  if (!json || typeof json !== 'object' || Array.isArray(json)) bad('响应不是 JSON 对象');
  if (status >= 200 && status < 300) {
    if (json.code !== 0) bad(`成功响应 code 应为 0，实际 ${fmt(json.code)}`);
    if (typeof json.message !== 'string' || !json.message) bad('message 缺失');
    if (!('data' in json)) bad('data 字段缺失');
    if (typeof json.timestamp !== 'number') bad('timestamp 缺失');
  } else {
    if (json.code !== status) bad(`失败响应 code 应与 HTTP ${status} 一致，实际 ${fmt(json.code)}`);
    if (json.data !== null && json.data !== undefined) bad(`失败响应 data 应为 null，实际 ${fmt(json.data, 200)}`);
    if (typeof json.message !== 'string' || !json.message) bad('失败 message 缺失');
    if (typeof json.timestamp !== 'number') bad('timestamp 缺失');
  }
}

function buildRequest(method, path, opts = {}) {
  const headers = { Accept: 'application/json', ...(opts.headers || {}) };
  if (opts.token) headers.Authorization = `Bearer ${opts.token}`;
  let payload;
  if (opts.rawBody !== undefined) payload = opts.rawBody;
  else if (opts.body !== undefined) {
    headers['Content-Type'] = 'application/json';
    payload = JSON.stringify(opts.body);
  }
  return { url: `${BASE}${path}`, init: { method, headers, body: payload } };
}

/** 带统一包装/状态断言的请求。expected 可为数字或数组。 */
async function request(method, path, opts = {}) {
  requestCount++;
  const { expected, label } = opts;
  let res;
  const { url, init } = buildRequest(method, path, opts);
  try {
    res = await fetch(url, init);
  } catch (e) {
    assertions++;
    fail(`请求失败 ${method} ${path}：${e.message}（验收后端是否已启动？）`);
  }
  const text = await res.text();
  let json = null;
  try { json = text ? JSON.parse(text) : null; } catch { /* 交由包装断言报错 */ }
  if (opts.envelope !== false) checkEnvelope(method, path, res.status, json, text);
  if (expected !== undefined) {
    const allowed = Array.isArray(expected) ? expected : [expected];
    assertions++;
    if (!allowed.includes(res.status)) {
      fail(`${label || `${method} ${path}`}: 期望 HTTP ${allowed.join('/')}，实际 ${res.status}；响应 ${fmt(text, 800)}`);
    }
  }
  return {
    status: res.status,
    json,
    data: json && typeof json === 'object' && 'data' in json ? json.data : undefined,
    text,
    label,
  };
}

/** 不做任何断言的原始请求（用于并发场景，避免 Promise.all 中提前 throw 丢失另一个结果）。 */
async function rawRequest(method, path, opts = {}) {
  rawRequestCount++;
  const { url, init } = buildRequest(method, path, opts);
  const res = await fetch(url, init);
  const text = await res.text();
  let json = null;
  try { json = text ? JSON.parse(text) : null; } catch { /* ignore */ }
  return {
    status: res.status,
    json,
    data: json && typeof json === 'object' && 'data' in json ? json.data : undefined,
    text,
  };
}

async function unreadCount(name) {
  const r = await request('GET', '/notifications/unread-count', {
    token: tokenOf(name), expected: 200, label: `未读数(${name})`,
  });
  assertions++;
  if (!r.data || typeof r.data.count !== 'number') {
    fail(`未读计数(${name})：期望 { count: number }，实际 ${fmt(r.data)}`);
  }
  return r.data.count;
}

/** 以 size=100 分页拉全量（服务端 size 上限 100）。 */
async function fetchAllPages(name, path, params = {}) {
  const token = tokenOf(name);
  const first = await request('GET', `${path}${qs({ ...params, page: 1, size: 100 })}`, {
    token, expected: 200, label: `分页查询 ${path}（${name}）`,
  });
  const d = first.data;
  assertions++;
  if (!d || !Array.isArray(d.list)) fail(`分页查询 ${path}：响应 data.list 不是数组：${fmt(d)}`);
  const list = [...d.list];
  const pages = Number(d.pages) || 0;
  for (let p = 2; p <= pages; p++) {
    const r = await request('GET', `${path}${qs({ ...params, page: p, size: 100 })}`, {
      token, expected: 200, label: `分页查询 ${path} 第 ${p} 页（${name}）`,
    });
    if (!r.data || !Array.isArray(r.data.list)) fail(`分页查询 ${path} 第 ${p} 页：data.list 缺失`);
    list.push(...r.data.list);
  }
  assertions++;
  if (list.length !== Number(d.total)) {
    fail(`分页查询 ${path}：累计 list 长度 ${list.length} 与 total ${d.total} 不一致`);
  }
  return { list, total: Number(d.total), page: d.page, size: d.size, pages: d.pages };
}

function qs(params = {}) {
  const sp = new URLSearchParams();
  for (const [k, v] of Object.entries(params)) {
    if (v === undefined || v === null || v === '') continue;
    sp.set(k, String(v));
  }
  const s = sp.toString();
  return s ? `?${s}` : '';
}

async function allNotifications(name) {
  return (await fetchAllPages(name, '/notifications')).list;
}

async function auditQuery(params = {}) {
  const r = await request('GET', `/admin/audit-logs${qs(params)}`, {
    token: tokenOf('admin'), expected: 200, label: '查询审计日志',
  });
  return r.data;
}

async function publicFund(query = '') {
  const r = await request('GET', `/fund/public${query}`, { expected: 200, label: `基金公示${query || '（匿名）'}` });
  return r.data;
}

// ===========================================================================
// A. 认证与 RBAC
// ===========================================================================
section('A', '认证与 RBAC');

test('A1', 'admin 登录返回 ADMIN+STAFF 多角色与 JWT', async () => {
  const r = await request('POST', '/auth/login', {
    body: { username: 'admin', password: PASSWORD }, expected: 200, label: 'admin 登录',
  });
  const d = r.data;
  assert(d && typeof d.token === 'string' && d.token.split('.').length === 3, 'data.token 应为三段式 JWT');
  assertEq(d.tokenType, 'Bearer', 'tokenType');
  assert(typeof d.expiresIn === 'number' && d.expiresIn > 0, 'expiresIn 应为正数');
  assertEq(d.user.username, 'admin', 'user.username');
  assertEq(d.user.realName, '系统管理员', 'user.realName');
  assert(Array.isArray(d.user.roles) && d.user.roles.includes('ADMIN') && d.user.roles.includes('STAFF'),
    `admin 应同时拥有 ADMIN+STAFF，实际 ${fmt(d.user.roles)}`);
  assertEq(d.user.status, 1, 'user.status');
  assert(typeof d.user.id === 'number', 'user.id 应为数字');
  S.tokens.admin = d.token;
  S.users.admin = d.user;
});

test('A2', 'staff1 / owner1 / owner2 / owner3 登录成功且角色/小区正确', async () => {
  const expected = {
    staff1: { roles: ['STAFF'], notRoles: ['ADMIN', 'OWNER'], communityId: 1, realName: '张敏' },
    owner1: { roles: ['OWNER'], notRoles: ['STAFF', 'ADMIN'], communityId: 1, realName: '陈晨' },
    owner2: { roles: ['OWNER'], notRoles: ['STAFF', 'ADMIN'], communityId: 1, realName: '林悦' },
    owner3: { roles: ['OWNER'], notRoles: ['STAFF', 'ADMIN'], communityId: 2, realName: '周舟' },
  };
  for (const [name, exp] of Object.entries(expected)) {
    const r = await request('POST', '/auth/login', {
      body: { username: name, password: PASSWORD }, expected: 200, label: `${name} 登录`,
    });
    const d = r.data;
    assertEq(d.user.username, name, `${name} username`);
    assertEq(d.user.realName, exp.realName, `${name} realName`);
    assertEq(d.user.communityId, exp.communityId, `${name} communityId`);
    for (const role of exp.roles) assertIncludes(d.user.roles, role, `${name} 角色`);
    for (const role of exp.notRoles) assert(!d.user.roles.includes(role), `${name} 不应含角色 ${role}，实际 ${fmt(d.user.roles)}`);
    assert(typeof d.token === 'string' && d.token.length > 20, `${name} token 非空`);
    S.tokens[name] = d.token;
    S.users[name] = d.user;
  }
  // owner 列表的初始基线（供 H 验证未读消息增长）
  for (const name of ['owner1', 'staff1', 'admin']) {
    S.baselineUnread[name] = await unreadCount(name);
  }
  assert(S.baselineUnread.owner1 >= 1, `owner1 初始未读应 >=1，实际 ${S.baselineUnread.owner1}`);
  assert(S.baselineUnread.staff1 >= 1, `staff1 初始未读应 >=1，实际 ${S.baselineUnread.staff1}`);
  assert(S.baselineUnread.admin >= 1, `admin 初始未读应 >=1，实际 ${S.baselineUnread.admin}`);
});

test('A3', '错误密码登录 → 401 且提示统一、不回显密码', async () => {
  const wrong = 'Wrong@Pass-2026!';
  S.wrongPassword = wrong;
  const r = await request('POST', '/auth/login', {
    body: { username: 'owner1', password: wrong }, expected: 401, label: 'owner1 错误密码登录',
  });
  assertEq(r.json.code, 401, '错误响应 code');
  assert(String(r.json.message).includes('用户名或密码错误'), `错误提示应含「用户名或密码错误」，实际 ${fmt(r.json.message)}`);
  assert(!r.text.includes(wrong), '错误响应不应回显明文密码');
  assert(!r.text.includes('passwordHash'), '错误响应不应泄露密码哈希字段');
});

test('A4', '无 token / 非法 token 访问受保护接口 → 401', async () => {
  for (const [path, label] of [['/auth/me', '当前用户'], ['/repairs', '报修列表'], ['/admin/audit-logs', '审计日志']]) {
    const r = await request('GET', path, { expected: 401, label: `无 token 访问${label}` });
    assertEq(r.json.code, 401, `${label} 无 token code`);
  }
  const bad = await request('GET', '/auth/me', {
    token: 'not.a.valid.jwt', expected: 401, label: '非法 token 访问当前用户',
  });
  assert(String(bad.json.message).length > 0, '非法 token 应返回可读 message');
});

test('A5', '审计日志 RBAC：OWNER 403、STAFF 403、ADMIN 200', async () => {
  await request('GET', '/admin/audit-logs', { token: tokenOf('owner1'), expected: 403, label: 'OWNER 访问审计日志' });
  await request('GET', '/admin/audit-logs', { token: tokenOf('staff1'), expected: 403, label: 'STAFF 访问审计日志' });
  const ok = await request('GET', '/admin/audit-logs?page=1&size=5', {
    token: tokenOf('admin'), expected: 200, label: 'ADMIN 访问审计日志',
  });
  const d = ok.data;
  assert(Array.isArray(d.list) && d.list.length <= 5, '审计日志 list 应为数组且不超过 size');
  assert(typeof d.total === 'number' && d.total >= 4, `审计日志 total 应 >= 4（种子），实际 ${fmt(d.total)}`);
  assertEq(d.page, 1, '审计日志 page');
  assertEq(d.size, 5, '审计日志 size');
  assertEq(d.pages, Math.ceil(d.total / 5), '审计日志 pages');
});

test('A6', 'OWNER 列表仅本人：报修 / 诉求 / 账单（含 ownerUserId 越权参数被忽略）', async () => {
  const adminRepairs = await fetchAllPages('admin', '/repairs');
  const o1Repairs = await fetchAllPages('owner1', '/repairs');
  const o2Repairs = await fetchAllPages('owner2', '/repairs');
  assertAll(o1Repairs.list, (r) => r.ownerUserId === 4, 'owner1 报修列表应仅本人');
  assertAll(o2Repairs.list, (r) => r.ownerUserId === 5, 'owner2 报修列表应仅本人');
  assert(o1Repairs.total < adminRepairs.total, 'owner1 报修列表总数应少于管理员全量');
  assert(o1Repairs.list.some((r) => r.id === 1) && o1Repairs.list.some((r) => r.id === 3) && o1Repairs.list.some((r) => r.id === 7),
    'owner1 报修列表应包含种子工单 #1/#3/#7');
  assert(!o1Repairs.list.some((r) => r.id === 2), 'owner1 报修列表不应包含 owner2 的 #2');

  const o1Appeals = await fetchAllPages('owner1', '/appeals');
  const o2Appeals = await fetchAllPages('owner2', '/appeals');
  assertAll(o1Appeals.list, (a) => a.ownerUserId === 4, 'owner1 诉求列表应仅本人');
  assertAll(o2Appeals.list, (a) => a.ownerUserId === 5, 'owner2 诉求列表应仅本人');
  assert(o1Appeals.list.some((a) => a.id === 1) && o1Appeals.list.some((a) => a.id === 3), 'owner1 诉求应含种子 #1/#3');
  assert(!o1Appeals.list.some((a) => a.id === 2), 'owner1 诉求不应含 owner2 的 #2');

  const o1Bills = await fetchAllPages('owner1', '/bills');
  const o2Bills = await fetchAllPages('owner2', '/bills');
  assertAll(o1Bills.list, (b) => b.ownerUserId === 4, 'owner1 账单列表应仅本人');
  assertAll(o2Bills.list, (b) => b.ownerUserId === 5, 'owner2 账单列表应仅本人');
  assert(o1Bills.total > 0 && o2Bills.total > 0, 'owner1/owner2 应能看到自己的种子账单');

  // 伪造 ownerUserId 查询参数：非管理员仍只能拿到本人数据
  const bypassBills = await fetchAllPages('owner2', '/bills', { ownerUserId: 4 });
  assertAll(bypassBills.list, (b) => b.ownerUserId === 5, 'owner2 传 ownerUserId=4 仍应仅返回本人账单');
  assertEq(bypassBills.total, o2Bills.total, 'owner2 传 ownerUserId=4 的 total 应等于本人账单数');
  const bypassRepairs = await fetchAllPages('owner2', '/repairs', { ownerUserId: 4 });
  assertAll(bypassRepairs.list, (r) => r.ownerUserId === 5, 'owner2 传 ownerUserId=4 仍应仅返回本人报修');
  assertEq(bypassRepairs.total, o2Repairs.total, 'owner2 传 ownerUserId=4 的 total 应等于本人报修数');

  S.lists.adminRepairs = adminRepairs;
  S.lists.owner1Repairs = o1Repairs;
  S.lists.owner2Repairs = o2Repairs;
  S.lists.owner1Appeals = o1Appeals;
  S.lists.owner2Appeals = o2Appeals;
  S.lists.owner1Bills = o1Bills;
  S.lists.owner2Bills = o2Bills;
  S.seedOwner1BillId = o1Bills.list[0].id;
});

test('A7', 'OWNER 不能读取他人报修/诉求/账单详情；STAFF 可跨业主读取', async () => {
  const owner1RepairId = S.lists.owner1Repairs.list.find((r) => r.id === 1) ? 1 : S.lists.owner1Repairs.list[0].id;
  const owner1AppealId = S.lists.owner1Appeals.list.find((a) => a.id === 1) ? 1 : S.lists.owner1Appeals.list[0].id;
  const owner1BillId = S.seedOwner1BillId;

  for (const [path, label] of [
    [`/repairs/${owner1RepairId}`, '他人报修详情'],
    [`/appeals/${owner1AppealId}`, '他人诉求详情'],
    [`/bills/${owner1BillId}`, '他人账单详情'],
  ]) {
    await request('GET', path, { token: tokenOf('owner2'), expected: [403, 404], label: `owner2 读取${label}` });
  }
  await request('GET', `/repairs/${owner1RepairId}`, { token: tokenOf('owner3'), expected: [403, 404], label: 'owner3 跨小区读取报修详情' });

  // STAFF/ADMIN 可以跨业主读取
  const staffRepair = await request('GET', `/repairs/${owner1RepairId}`, { token: tokenOf('staff1'), expected: 200, label: 'staff1 读取 owner1 报修详情' });
  assertEq(staffRepair.data.id, owner1RepairId, 'staff 读取报修 id');
  const adminBill = await request('GET', `/bills/${owner1BillId}`, { token: tokenOf('admin'), expected: 200, label: 'admin 读取 owner1 账单详情' });
  assertEq(adminBill.data.id, owner1BillId, 'admin 读取账单 id');
});

test('A8', 'OWNER 不能调用员工/管理接口 → 403', async () => {
  const ops = [
    ['POST', '/repairs/2/accept', undefined, '接单报修'],
    ['POST', '/repairs/2/start', undefined, '开始维修'],
    ['POST', '/appeals/4/accept', undefined, '受理诉求'],
    ['POST', '/announcements', {
      communityId: 1, category: 'NOTICE', title: `越权公告-${RUN_ID}`, content: '不应被创建', isPinned: false, status: 'DRAFT',
    }, '新建公告'],
    ['POST', '/bills/generate', { period: CURRENT_PERIOD }, '生成月度账单'],
    ['POST', '/fund/deposits', { buildingId: 3, depositorName: '越权缴存', amount: 100, depositDate: TODAY }, '登记基金缴存'],
    ['GET', '/admin/dashboard', undefined, '查看统计看板'],
    ['GET', '/users', undefined, '用户管理列表'],
    ['GET', '/rooms', undefined, '房屋管理列表'],
  ];
  for (const [method, path, body, label] of ops) {
    await request(method, path, { token: tokenOf('owner1'), body, expected: 403, label: `OWNER ${label}` });
  }
});

// ===========================================================================
// B. 公告与基础信息
// ===========================================================================
section('B', '公告与基础信息');

test('B1', '小区列表可读且统计字段正确（2 个小区 / 楼栋与房屋计数）', async () => {
  const r = await request('GET', '/communities', { token: tokenOf('owner1'), expected: 200, label: '小区列表' });
  const list = r.data;
  assert(Array.isArray(list) && list.length === 2, `小区列表应返回 2 个种子小区，实际 ${Array.isArray(list) ? list.length : fmt(list)}`);
  assertJsonEq(list.map((c) => c.id), [1, 2], '小区按 id 升序');
  const c1 = list.find((c) => c.id === 1);
  const c2 = list.find((c) => c.id === 2);
  assertEq(c1.code, 'SUNSHINE', '小区1 code');
  assertEq(c1.name, '阳光花园小区', '小区1 name');
  assert(String(c1.address).includes('浦东'), `小区1 address 应含浦东，实际 ${fmt(c1.address)}`);
  assertEq(c1.buildingCount, 3, '小区1 buildingCount');
  assertEq(c1.roomCount, 7, '小区1 roomCount');
  assertEq(c2.name, '翠湖雅苑', '小区2 name');
  assertEq(c2.buildingCount, 2, '小区2 buildingCount');
  assertEq(c2.roomCount, 3, '小区2 roomCount');
});

test('B2', '楼栋列表 / 按小区过滤 / 字段抽查', async () => {
  const all = await request('GET', '/buildings', { token: tokenOf('owner1'), expected: 200, label: '楼栋列表' });
  assert(Array.isArray(all.data) && all.data.length === 5, `楼栋列表应为 5 栋，实际 ${Array.isArray(all.data) ? all.data.length : fmt(all.data)}`);
  assertJsonEq(all.data.map((b) => b.id), [1, 2, 3, 4, 5], '楼栋按小区 id、楼栋 id 升序');
  const b1 = all.data.find((b) => b.id === 1);
  assertEq(b1.communityId, 1, '楼栋1 communityId');
  assertEq(b1.communityName, '阳光花园小区', '楼栋1 communityName');
  assertEq(b1.code, 'B1', '楼栋1 code');
  assertEq(b1.name, '1号楼', '楼栋1 name');
  assertEq(b1.floors, 18, '楼栋1 floors');
  assertEq(b1.totalUnits, 72, '楼栋1 totalUnits');
  assertEq(b1.roomCount, 4, '楼栋1 roomCount');

  const c1 = await request('GET', '/buildings?communityId=1', { token: tokenOf('owner1'), expected: 200, label: '按小区过滤楼栋' });
  assertJsonEq(c1.data.map((b) => b.id), [1, 2, 3], '小区1楼栋 id');
  assertAll(c1.data, (b) => b.communityId === 1, '按小区过滤后 communityId 应均为 1');
});

test('B3', '/api/rooms/mine：owner1 3 套、owner2 2 套、owner3 2 套且字段正确', async () => {
  const o1 = await request('GET', '/rooms/mine', { token: tokenOf('owner1'), expected: 200, label: 'owner1 我的房屋' });
  assertJsonEq(o1.data.map((r) => r.id), [1, 4, 6], 'owner1 房屋 id');
  assertEq(o1.data.length, 3, 'owner1 房屋数量');
  assertAll(o1.data, (r) => r.ownerUserId === 4 && r.ownerName === '陈晨', 'owner1 房屋归属');
  const r1 = o1.data.find((r) => r.id === 1);
  assertEq(r1.roomNo, '1-101', 'room1 roomNo');
  assertMoney(r1.area, 89.5, 'room1 area');
  assertEq(r1.buildingName, '1号楼', 'room1 buildingName');
  assertEq(r1.communityName, '阳光花园小区', 'room1 communityName');
  assertEq(r1.occupancyStatus, 'OCCUPIED', 'room1 occupancyStatus');
  assertEq(r1.occupancyLabel, '已入住', 'room1 occupancyLabel');
  assert(r1.ownerPhone, 'room1 ownerPhone 应存在');

  const o2 = await request('GET', '/rooms/mine', { token: tokenOf('owner2'), expected: 200, label: 'owner2 我的房屋' });
  assertJsonEq(o2.data.map((r) => r.id), [2, 5], 'owner2 房屋 id');
  const o3 = await request('GET', '/rooms/mine', { token: tokenOf('owner3'), expected: 200, label: 'owner3 我的房屋' });
  assertJsonEq(o3.data.map((r) => r.id), [8, 9], 'owner3 房屋 id');
  S.owner1Rooms = o1.data;
});

test('B4', '公告列表：OWNER 仅本小区 PUBLISHED，种子公告可见，越权筛选参数被忽略', async () => {
  const page = await fetchAllPages('owner1', '/announcements');
  const list = page.list;
  assert(page.total >= 3, `owner1 应至少看到 3 条种子已发布公告，实际 ${page.total}`);
  assertAll(list, (a) => a.communityId === 1 && a.status === 'PUBLISHED', 'owner1 公告列表应仅本小区 + PUBLISHED');
  const ids = list.map((a) => a.id);
  for (const id of [1, 2, 7]) assertIncludes(ids, id, `owner1 公告列表应包含种子已发布公告 #${id}`);
  for (const id of [3, 4, 6]) assert(!ids.includes(id), `owner1 公告列表不应包含他小区公告 #${id}`);
  assert(!ids.includes(5), 'owner1 公告列表不应包含本小区草稿 #5');

  const seed1 = list.find((a) => a.id === 1);
  assertEq(seed1.title, '关于冬季供暖设备检修的通知', '种子公告 #1 title');
  assertEq(seed1.category, 'NOTICE', '种子公告 #1 category');
  assertEq(seed1.categoryLabel, '小区公告', '种子公告 #1 categoryLabel');
  assertEq(seed1.isPinned, true, '种子公告 #1 isPinned');
  assertEq(seed1.publisherName, '张敏', '种子公告 #1 publisherName');
  assert(seed1.viewCount >= 86, `种子公告 #1 viewCount 应 >=86，实际 ${seed1.viewCount}`);
  assert(seed1.publishedAt, '种子公告 #1 publishedAt 应存在');
  assert(String(seed1.content).length > 30, '种子公告 #1 content 应非空');
  S.seedAnnouncementView = seed1.viewCount;

  // 越权尝试：传入 communityId=2 与 status=DRAFT，OWNER 仍应只拿到本小区 PUBLISHED
  const bypass = await fetchAllPages('owner1', '/announcements', { communityId: 2, status: 'DRAFT' });
  assertAll(bypass.list, (a) => a.communityId === 1 && a.status === 'PUBLISHED', 'OWNER 传 communityId/status 时仍只能看本小区已发布');
  assertJsonEq(bypass.list.map((a) => a.id).sort((x, y) => x - y), ids.slice().sort((x, y) => x - y), '越权筛选不应改变 owner1 可见集合');
});

test('B5', '公告详情可见性：草稿/他小区 → 404；STAFF 可看草稿', async () => {
  await request('GET', '/announcements/5', { token: tokenOf('owner1'), expected: 404, label: 'owner1 读取本小区草稿 #5' });
  await request('GET', '/announcements/3', { token: tokenOf('owner1'), expected: 404, label: 'owner1 读取他小区已发布 #3' });

  const staffDraft = await request('GET', '/announcements/5', { token: tokenOf('staff1'), expected: 200, label: 'staff1 读取草稿 #5' });
  assertEq(staffDraft.data.status, 'DRAFT', '草稿详情 status');
  const staffDrafts = await fetchAllPages('staff1', '/announcements', { status: 'DRAFT' });
  assert(staffDrafts.list.some((a) => a.id === 5), 'staff1 按 status=DRAFT 应能查到种子里草稿 #5');
  assertAll(staffDrafts.list, (a) => a.status === 'DRAFT', 'status=DRAFT 过滤应仅返回草稿');
});

test('B6', '种子公告详情：浏览量每次读取 +1，字段正常', async () => {
  const before = S.seedAnnouncementView;
  const d1 = await request('GET', '/announcements/1', { token: tokenOf('owner1'), expected: 200, label: 'owner1 读取种子公告 #1' });
  assertEq(d1.data.viewCount, before + 1, '种子公告 #1 首次详情 viewCount 应 +1');
  assertEq(d1.data.status, 'PUBLISHED', '种子公告 #1 status');
  assertEq(d1.data.statusLabel, '已发布', '种子公告 #1 statusLabel');
  assertEq(d1.data.publisherName, '张敏', '种子公告 #1 publisherName');
  assertEq(d1.data.isPinned, true, '种子公告 #1 isPinned');
  assert(String(d1.data.content).length > 30, '种子公告 #1 详情 content 应完整');
  const d2 = await request('GET', '/announcements/1', { token: tokenOf('owner1'), expected: 200, label: 'owner1 再次读取种子公告 #1' });
  assertEq(d2.data.viewCount, before + 2, '种子公告 #1 再次详情 viewCount 应再 +1');
  S.seedAnnouncementView = d2.data.viewCount;
});

test('B7', 'admin 新建公告草稿：owner 不可见、staff 可按关键词查到', async () => {
  S.announcementTitle = `验收公告-${RUN_ID}`;
  const r = await request('POST', '/announcements', {
    token: tokenOf('admin'),
    body: {
      communityId: 1,
      category: 'NOTICE',
      title: S.announcementTitle,
      content: '这是跨模块 API 验收测试创建的公告：用于验证草稿不可见、发布通知、浏览量递增与审计闭环。',
      isPinned: false,
      status: 'DRAFT',
    },
    expected: 200,
    label: 'admin 新建公告草稿',
  });
  const a = r.data;
  assert(typeof a.id === 'number' && a.id > 0, '新建公告应返回 id');
  assertEq(a.status, 'DRAFT', '新建公告 status');
  assertEq(a.statusLabel, '草稿', '新建公告 statusLabel');
  assertEq(a.viewCount, 0, '草稿 viewCount');
  assertEq(a.publishedAt, null, '草稿 publishedAt 应为 null');
  assertEq(a.title, S.announcementTitle, '新建公告 title');
  assertEq(a.communityId, 1, '新建公告 communityId');
  assertEq(a.category, 'NOTICE', '新建公告 category');
  assertEq(a.publisherId, 1, '新建公告 publisherId=admin');
  S.announcementId = a.id;

  const ownerList = await fetchAllPages('owner1', '/announcements');
  assert(!ownerList.list.some((x) => x.id === a.id), '草稿公告不应出现在 owner1 列表');
  await request('GET', `/announcements/${a.id}`, { token: tokenOf('owner1'), expected: 404, label: 'owner1 读取新建草稿' });

  const staffFind = await request('GET', `/announcements?keyword=${encodeURIComponent(S.announcementTitle)}&size=100`, {
    token: tokenOf('staff1'), expected: 200, label: 'staff 关键词查公告草稿',
  });
  assertEq(staffFind.data.total, 1, 'staff1 按唯一标题关键词应查到 1 条草稿');
  assertEq(staffFind.data.list[0].id, a.id, 'staff1 关键词命中新建草稿 id');
  assertEq(staffFind.data.list[0].status, 'DRAFT', 'staff1 命中草稿状态');
});

test('B8', 'admin 发布公告：owner1 收到未读消息、列表可见、详情浏览量 +1', async () => {
  const unreadBefore = await unreadCount('owner1');
  const pub = await request('POST', `/announcements/${S.announcementId}/publish`, {
    token: tokenOf('admin'), expected: 200, label: 'admin 发布公告',
  });
  assertEq(pub.data.status, 'PUBLISHED', '发布后 status');
  assertEq(pub.data.statusLabel, '已发布', '发布后 statusLabel');
  assert(pub.data.publishedAt, '发布后 publishedAt 应非空');
  assertEq(pub.data.viewCount, 0, '发布后 viewCount 应为 0');

  const unreadAfter = await unreadCount('owner1');
  assertEq(unreadAfter, unreadBefore + 1, '发布公告后 owner1 未读数应 +1');

  const notifs = await allNotifications('owner1');
  const n = assertNotif(notifs, (x) => x.type === 'ANNOUNCEMENT' && x.bizId === S.announcementId, 'owner1 发布公告通知');
  assertEq(n.title, `小区公告：${S.announcementTitle}`, '公告通知标题');
  assertEq(n.bizType, 'ANNOUNCEMENT', '公告通知 bizType');
  assertEq(n.link, `/pages/announcements/detail?id=${S.announcementId}`, '公告通知 link');
  assertEq(n.isRead, false, '新公告通知应为未读');
  assertEq(n.pushStatus, 'MOCK', 'WECHAT_MOCK_ENABLED=true 时推送状态应为 MOCK');
  assert(String(n.content).length > 0, '公告通知 content 应非空');

  const ownerList = await fetchAllPages('owner1', '/announcements');
  assert(ownerList.list.some((x) => x.id === S.announcementId), '发布后 owner1 列表应可见新公告');
  assertEq(ownerList.list.find((x) => x.id === S.announcementId).status, 'PUBLISHED', 'owner1 可见状态应为 PUBLISHED');

  const d1 = await request('GET', `/announcements/${S.announcementId}`, { token: tokenOf('owner1'), expected: 200, label: 'owner1 阅读新发布公告' });
  assertEq(d1.data.viewCount, 1, '新公告首次阅读 viewCount');
  const d2 = await request('GET', `/announcements/${S.announcementId}`, { token: tokenOf('owner1'), expected: 200, label: 'owner1 再次阅读新发布公告' });
  assertEq(d2.data.viewCount, 2, '新公告再次阅读 viewCount');
});

test('B9', '重复发布公告幂等：不重复通知', async () => {
  const unreadBefore = await unreadCount('owner1');
  const again = await request('POST', `/announcements/${S.announcementId}/publish`, {
    token: tokenOf('admin'), expected: 200, label: '重复发布公告',
  });
  assertEq(again.data.status, 'PUBLISHED', '重复发布后 status 仍为 PUBLISHED');
  const unreadAfter = await unreadCount('owner1');
  assertEq(unreadAfter, unreadBefore, '重复发布公告不应新增未读通知');
  const notifs = await allNotifications('owner1');
  assertEq(notifs.filter((x) => x.type === 'ANNOUNCEMENT' && x.bizId === S.announcementId).length, 1,
    '同一公告的通知应仅 1 条');
});

test('B10', '公告审计：新建公告 / 发布公告 均可按 action 查到', async () => {
  const createLogs = await auditQuery({ action: '新建公告', size: 100 });
  const createHit = createLogs.list.find((r) => r.resourceId === String(S.announcementId) && r.result === 'SUCCESS');
  assert(createHit, `应能按 action=新建公告 查到 resourceId=${S.announcementId} 的审计记录`);
  assertEq(createHit.username, 'admin', '新建公告审计 username');
  assertEq(createHit.resourceType, '小区公告', '新建公告审计 resourceType');
  assert(String(createHit.detail).includes(RUN_ID), '新建公告审计 detail 应包含请求参数（RUN_ID 标题）');

  const publishLogs = await auditQuery({ action: '发布公告', size: 100 });
  const publishHit = publishLogs.list.find((r) => r.resourceId === String(S.announcementId) && r.result === 'SUCCESS');
  assert(publishHit, `应能按 action=发布公告 查到 resourceId=${S.announcementId} 的审计记录`);
  assertEq(publishHit.username, 'admin', '发布公告审计 username');
  assertEq(publishHit.resourceType, '小区公告', '发布公告审计 resourceType');
});

// ===========================================================================
// C. 报修完整闭环 + 退回重办 + 非法迁移
// ===========================================================================
section('C', '报修完整闭环');

test('C1', '报修提交校验：他人房屋 403、缺必填 400、STAFF 不能提交 403', async () => {
  const base = {
    roomId: 1, category: '水电维修', title: `越权报修-${RUN_ID}`, description: '不应成功',
    contactName: '陈晨', contactPhone: '13800000011', urgency: 'NORMAL', images: [],
  };
  // owner2 的房屋 2：owner1 提交应 403
  await request('POST', '/repairs', {
    token: tokenOf('owner1'), body: { ...base, roomId: 2 }, expected: 403, label: 'owner1 用 owner2 房屋提交报修',
  });
  // 缺 title → 400
  await request('POST', '/repairs', {
    token: tokenOf('owner1'), body: { ...base, title: undefined }, expected: 400, label: '报修缺少标题',
  });
  // STAFF 无 OWNER 角色 → 403
  await request('POST', '/repairs', { token: tokenOf('staff1'), body: base, expected: 403, label: 'STAFF 提交报修' });
});

test('C2', 'owner1 提交报修 → PENDING（SUBMITTED 事件，staff/admin 收到通知且未读 +1）', async () => {
  S.repairFullTitle = `验收报修-完整闭环-${RUN_ID}`;
  const beforeStaff = await unreadCount('staff1');
  const beforeAdmin = await unreadCount('admin');
  const r = await request('POST', '/repairs', {
    token: tokenOf('owner1'),
    body: {
      roomId: 1,
      category: '水电维修',
      title: S.repairFullTitle,
      description: '厨房水龙头接口持续滴水，请安排师傅上门检修（API 验收完整闭环）。',
      contactName: '陈晨',
      contactPhone: '13800000011',
      urgency: 'NORMAL',
      images: [],
    },
    expected: 200,
    label: 'owner1 提交完整闭环报修',
  });
  const vo = r.data;
  assert(typeof vo.id === 'number' && vo.id > 9, `新报修 id 应 >9，实际 ${fmt(vo.id)}`);
  assertEq(vo.status, 'PENDING', '新报修 status');
  assertEq(vo.statusLabel, '待受理', '新报修 statusLabel');
  assertEq(vo.ownerUserId, 4, '新报修 ownerUserId');
  assertEq(vo.communityId, 1, '新报修 communityId');
  assertEq(vo.buildingId, 1, '新报修 buildingId');
  assertEq(vo.roomId, 1, '新报修 roomId');
  assertEq(vo.roomNo, '1-101', '新报修 roomNo');
  assertEq(vo.buildingName, '1号楼', '新报修 buildingName');
  assertEq(vo.ownerName, '陈晨', '新报修 ownerName');
  assertEq(vo.title, S.repairFullTitle, '新报修 title');
  assertEq(vo.urgency, 'NORMAL', '新报修 urgency');
  assertEq(vo.urgencyLabel, '普通', '新报修 urgencyLabel');
  assertEq(vo.reworkCount, 0, '新报修 reworkCount');
  assertEq(vo.reminderCount, 0, '新报修 reminderCount');
  assertEq(vo.escalated, false, '新报修 escalated');
  assertEq(vo.escalationLevel, 0, '新报修 escalationLevel');
  assertEq(vo.overdue, false, '新报修 overdue');
  assert(vo.acceptDeadline, '新报修 acceptDeadline 应非空');
  assertEq(vo.processDeadline, null, '新报修 processDeadline 应为 null');
  assertJsonEq(eventTypes(vo), ['SUBMITTED'], '新报修时间线应仅 SUBMITTED');
  const ev = vo.events[0];
  assert(ev.description && ev.operatorId === 4 && ev.operatorRole === 'OWNER' && ev.createdAt, 'SUBMITTED 事件字段应完整');
  assert(/^RP\d{8}-/.test(vo.orderNo), `orderNo 应以 RP+yyyyMMdd- 开头，实际 ${vo.orderNo}`);

  S.repairFullId = vo.id;
  S.repairFullOrderNo = vo.orderNo;

  const afterStaff = await unreadCount('staff1');
  const afterAdmin = await unreadCount('admin');
  assertEq(afterStaff, beforeStaff + 1, '提交报修后 staff1 未读数应 +1');
  assertEq(afterAdmin, beforeAdmin + 1, '提交报修后 admin 未读数应 +1');

  const staffNotifs = await allNotifications('staff1');
  const sn = assertNotif(staffNotifs, (n) => n.type === 'REPAIR' && n.bizId === S.repairFullId && n.title === '新的报修工单待受理', 'staff1 新报修待受理通知');
  assert((sn.content || '').includes(S.repairFullTitle), '新报修通知内容应包含报修标题');
  const adminNotifs = await allNotifications('admin');
  assertNotif(adminNotifs, (n) => n.type === 'REPAIR' && n.bizId === S.repairFullId && n.title === '新的报修工单待受理', 'admin 新报修待受理通知');
});

test('C3', 'PENDING 非法迁移 → 409；OWNER 接单 403；owner2 不能读详情', async () => {
  const id = need(S.repairFullId, 'repairFullId');
  await request('POST', `/repairs/${id}/start`, { token: tokenOf('staff1'), expected: 409, label: 'PENDING 时开始维修' });
  await request('POST', `/repairs/${id}/complete`, { token: tokenOf('staff1'), body: { repairResult: '非法提前完工' }, expected: 409, label: 'PENDING 时完工' });
  await request('POST', `/repairs/${id}/confirm`, { token: tokenOf('owner1'), expected: 409, label: 'PENDING 时确认' });
  await request('POST', `/repairs/${id}/evaluate`, { token: tokenOf('owner1'), body: { score: 5 }, expected: 409, label: 'PENDING 时评价' });
  await request('POST', `/repairs/${id}/accept`, { token: tokenOf('owner1'), expected: 403, label: 'OWNER 接单' });
  await request('GET', `/repairs/${id}`, { token: tokenOf('owner2'), expected: [403, 404], label: 'owner2 读取 owner1 报修详情' });
});

test('C4', 'staff1 接单（workerName）→ ASSIGNED：受理人/时间/processDeadline 正确，owner1 未读 +1', async () => {
  const id = need(S.repairFullId, 'repairFullId');
  S.workerName = `验收维修工-${RUN_ID}`;
  const unreadBefore = await unreadCount('owner1');
  const r = await request('POST', `/repairs/${id}/accept`, {
    token: tokenOf('staff1'), body: { workerName: S.workerName }, expected: 200, label: 'staff1 接单派工',
  });
  const vo = r.data;
  assertEq(vo.status, 'ASSIGNED', '接单后 status');
  assertEq(vo.statusLabel, '已派工', '接单后 statusLabel');
  assertEq(vo.workerName, S.workerName, 'workerName 应为请求值');
  assertEq(vo.acceptorId, 2, 'acceptorId');
  assertEq(vo.acceptorName, '张敏', 'acceptorName');
  assert(vo.assignedAt, 'assignedAt 应非空');
  assert(vo.acceptedAt, 'acceptedAt 应非空');
  assert(vo.processDeadline, '接单后 processDeadline 应非空');
  assert(parseShanghai(vo.processDeadline) > parseShanghai(vo.acceptDeadline), '接单后 processDeadline 应晚于 acceptDeadline');
  assertJsonEq(eventTypes(vo), ['SUBMITTED', 'ACCEPTED'], '接单后时间线');
  const unreadAfter = await unreadCount('owner1');
  assertEq(unreadAfter, unreadBefore + 1, '接单后 owner1 未读数应 +1');
  const ownerNotifs = await allNotifications('owner1');
  assertNotif(ownerNotifs, (n) => n.title === '报修已受理' && n.bizId === id, 'owner1 报修已受理通知');
});

test('C5', '接单后重复接单 → 409；owner2 读取详情 → 403/404', async () => {
  const id = need(S.repairFullId, 'repairFullId');
  await request('POST', `/repairs/${id}/accept`, { token: tokenOf('staff1'), body: { workerName: '重复接单' }, expected: 409, label: '重复接单' });
  await request('GET', `/repairs/${id}`, { token: tokenOf('owner2'), expected: [403, 404], label: 'owner2 读取 owner1 报修' });
});

test('C6', 'staff1 开始维修 → PROCESSING（startedAt、STARTED 事件）', async () => {
  const id = need(S.repairFullId, 'repairFullId');
  const r = await request('POST', `/repairs/${id}/start`, { token: tokenOf('staff1'), expected: 200, label: 'staff1 开始维修' });
  const vo = r.data;
  assertEq(vo.status, 'PROCESSING', '开始维修后 status');
  assertEq(vo.statusLabel, '维修中', '开始维修后 statusLabel');
  assert(vo.startedAt, 'startedAt 应非空');
  assertJsonEq(eventTypes(vo), ['SUBMITTED', 'ACCEPTED', 'STARTED'], '开始维修后时间线');
});

test('C7', '重复开始 → 409；OWNER 开始维修 → 403', async () => {
  const id = need(S.repairFullId, 'repairFullId');
  await request('POST', `/repairs/${id}/start`, { token: tokenOf('staff1'), expected: 409, label: '重复开始维修' });
  await request('POST', `/repairs/${id}/start`, { token: tokenOf('owner1'), expected: 403, label: 'OWNER 开始维修' });
});

test('C8', 'staff1 完工（repairResult + completeImages）→ PENDING_CONFIRM', async () => {
  const id = need(S.repairFullId, 'repairFullId');
  S.repairFullResult = `已更换水龙头阀芯并重新缠绕生料带，试水 10 分钟无渗漏（验收 ${RUN_ID}）`;
  S.completeImage = 'https://example.test/acceptance/complete.jpg';
  const r = await request('POST', `/repairs/${id}/complete`, {
    token: tokenOf('staff1'),
    body: { repairResult: S.repairFullResult, completeImages: [S.completeImage] },
    expected: 200,
    label: 'staff1 提交完工',
  });
  const vo = r.data;
  assertEq(vo.status, 'PENDING_CONFIRM', '完工后 status');
  assertEq(vo.statusLabel, '待业主确认', '完工后 statusLabel');
  assertEq(vo.repairResult, S.repairFullResult, 'repairResult 应保存');
  assertJsonEq(vo.completeImages, [S.completeImage], 'completeImages 应保存为数组');
  assert(vo.completedAt, 'completedAt 应非空');
  assertJsonEq(eventTypes(vo), ['SUBMITTED', 'ACCEPTED', 'STARTED', 'COMPLETED'], '完工后时间线');
});

test('C9', 'owner2 不能确认；owner1 确认 → CONFIRMED（confirmedAt、CONFIRMED 事件）', async () => {
  const id = need(S.repairFullId, 'repairFullId');
  await request('POST', `/repairs/${id}/confirm`, { token: tokenOf('owner2'), expected: [403, 404], label: 'owner2 确认 owner1 报修' });
  const still = await request('GET', `/repairs/${id}`, { token: tokenOf('owner1'), expected: 200, label: '确认越权失败后读取报修' });
  assertEq(still.data.status, 'PENDING_CONFIRM', 'owner2 确认失败后状态应保持不变');

  const r = await request('POST', `/repairs/${id}/confirm`, { token: tokenOf('owner1'), expected: 200, label: 'owner1 确认维修结果' });
  const vo = r.data;
  assertEq(vo.status, 'CONFIRMED', '确认后 status');
  assertEq(vo.statusLabel, '已确认', '确认后 statusLabel');
  assert(vo.confirmedAt, 'confirmedAt 应非空');
  assertJsonEq(eventTypes(vo), ['SUBMITTED', 'ACCEPTED', 'STARTED', 'COMPLETED', 'CONFIRMED'], '确认后时间线');
});

test('C10', '评价分数边界：0 分 / 6 分 → 400，状态保持 CONFIRMED', async () => {
  const id = need(S.repairFullId, 'repairFullId');
  for (const score of [0, 6]) {
    await request('POST', `/repairs/${id}/evaluate`, {
      token: tokenOf('owner1'), body: { score }, expected: 400, label: `非法评价分数 ${score}`,
    });
  }
  const chk = await request('GET', `/repairs/${id}`, { token: tokenOf('owner1'), expected: 200, label: '非法评分后读取报修' });
  assertEq(chk.data.status, 'CONFIRMED', '非法评分后状态应保持 CONFIRMED');
});

test('C11', 'owner1 5 星评价 → EVALUATED，完整时间线 6 个事件有序', async () => {
  const id = need(S.repairFullId, 'repairFullId');
  const r = await request('POST', `/repairs/${id}/evaluate`, {
    token: tokenOf('owner1'), body: { score: 5, comment: '师傅上门及时，维修专业（API 验收）' }, expected: 200, label: 'owner1 提交 5 星评价',
  });
  const vo = r.data;
  assertEq(vo.status, 'EVALUATED', '评价后 status');
  assertEq(vo.statusLabel, '已评价', '评价后 statusLabel');
  assertEq(vo.evaluationScore, 5, 'evaluationScore');
  assertEq(vo.evaluationComment, '师傅上门及时，维修专业（API 验收）', 'evaluationComment');
  assert(vo.evaluatedAt, 'evaluatedAt 应非空');
  assertEq(vo.reworkCount, 0, '完整闭环 reworkCount 应仍为 0');
  assertJsonEq(eventTypes(vo), ['SUBMITTED', 'ACCEPTED', 'STARTED', 'COMPLETED', 'CONFIRMED', 'EVALUATED'], '完整闭环事件序列');
  assertAll(vo.events, (e) => e.eventType && e.description && e.operatorRole && e.createdAt, '时间线事件字段应完整');
  assertEq(vo.events[0].operatorRole, 'OWNER', 'SUBMITTED 操作者角色');
  assertEq(vo.events[1].operatorRole, 'STAFF', 'ACCEPTED 操作者角色');
  assertEq(vo.events[5].operatorRole, 'OWNER', 'EVALUATED 操作者角色');
  S.repairFull = vo;
});

test('C12', 'EVALUATED 后非法迁移 → 409（接单/开始/确认/退回/再评价）', async () => {
  const id = need(S.repairFullId, 'repairFullId');
  await request('POST', `/repairs/${id}/accept`, { token: tokenOf('staff1'), body: {}, expected: 409, label: 'EVALUATED 后接单' });
  await request('POST', `/repairs/${id}/start`, { token: tokenOf('staff1'), expected: 409, label: 'EVALUATED 后开始维修' });
  await request('POST', `/repairs/${id}/confirm`, { token: tokenOf('owner1'), expected: 409, label: 'EVALUATED 后确认' });
  await request('POST', `/repairs/${id}/reject`, { token: tokenOf('owner1'), body: { reason: '已完成后再退回' }, expected: 409, label: 'EVALUATED 后退回' });
  await request('POST', `/repairs/${id}/evaluate`, { token: tokenOf('owner1'), body: { score: 5 }, expected: 409, label: 'EVALUATED 后再评价' });
  await request('PUT', `/repairs/${id}/confirm`, { token: tokenOf('owner1'), expected: 405, label: '错误方法访问确认接口' });
});

test('C13', '报修闭环通知可查：owner1 / staff1 / admin 关键消息齐全', async () => {
  const id = need(S.repairFullId, 'repairFullId');
  const owner = await allNotifications('owner1');
  for (const title of ['报修已受理', '维修已开始', '报修已完成，请确认']) {
    const n = assertNotif(owner, (x) => x.type === 'REPAIR' && x.bizId === id && x.title === title, `owner1 报修通知「${title}」`);
    assert(String(n.content || '').includes(S.repairFullTitle) || String(n.content || '').length > 10, `owner1 通知「${title}」content 应可读`);
    assertEq(n.link, `/pages/repairs/detail?id=${id}`, `owner1 通知「${title}」link`);
  }
  const staff = await allNotifications('staff1');
  for (const title of ['新的报修工单待受理', '业主已确认维修完成', '业主已完成服务评价']) {
    assertNotif(staff, (x) => x.type === 'REPAIR' && x.bizId === id && x.title === title, `staff1 报修通知「${title}」`);
  }
  const admin = await allNotifications('admin');
  assertNotif(admin, (x) => x.type === 'REPAIR' && x.bizId === id && x.title === '新的报修工单待受理', 'admin 新报修待受理通知');
});

test('C14', '报修闭环审计可查：提交/受理/开始/完工/确认/评价（action + resourceId + username）', async () => {
  const id = need(S.repairFullId, 'repairFullId');
  const expectations = [
    ['提交报修工单', 'owner1'],
    ['受理并派工报修', 'staff1'],
    ['开始维修', 'staff1'],
    ['提交维修完成', 'staff1'],
    ['确认报修结果', 'owner1'],
    ['提交服务评价', 'owner1'],
  ];
  for (const [action, username] of expectations) {
    const data = await auditQuery({ action, size: 100 });
    const hit = data.list.find((r) => r.resourceId === String(id) && r.username === username && r.result === 'SUCCESS');
    assert(hit, `审计 action=${action} 应能查到 resourceId=${id}, username=${username}, result=SUCCESS 的记录`);
    assertEq(hit.resourceType, '报修工单', `action=${action} 审计 resourceType`);
    assert(String(hit.summary || '').length > 0, `action=${action} 审计 summary 应非空`);
    assert(String(hit.detail || '').length > 1, `action=${action} 审计 detail 应非空`);
  }
  const submitLog = (await auditQuery({ action: '提交报修工单', size: 100 })).list.find((r) => r.resourceId === String(id));
  assert(String(submitLog.detail).includes(RUN_ID), '提交报修审计 detail 应包含请求参数（RUN_ID 标题）');
});

test('C15', '退回重办：提交 → 接单 → 开始 → 完工', async () => {
  S.repairReworkTitle = `验收报修-退回重办-${RUN_ID}`;
  const submit = await request('POST', '/repairs', {
    token: tokenOf('owner1'),
    body: {
      roomId: 1,
      category: '门窗锁具',
      title: S.repairReworkTitle,
      description: '入户门锁芯卡死，申请维修（API 验收退回重办流程）。',
      contactName: '陈晨',
      contactPhone: '13800000011',
    },
    expected: 200,
    label: '退回重办报修提交',
  });
  S.repairReworkId = submit.data.id;
  assertEq(submit.data.status, 'PENDING', '退回重办报修初始 status');
  assert(typeof S.repairReworkId === 'number' && S.repairReworkId !== S.repairFullId, '退回重办报修 id 应唯一');

  const accept = await request('POST', `/repairs/${S.repairReworkId}/accept`, {
    token: tokenOf('staff1'), body: { workerName: S.workerName }, expected: 200, label: '退回重办接单',
  });
  assertEq(accept.data.status, 'ASSIGNED', '退回重办接单 status');
  await request('POST', `/repairs/${S.repairReworkId}/start`, { token: tokenOf('staff1'), expected: 200, label: '退回重办开始维修' });
  const complete = await request('POST', `/repairs/${S.repairReworkId}/complete`, {
    token: tokenOf('staff1'), body: { repairResult: `首次维修：已更换锁芯，请业主验收（${RUN_ID}）` }, expected: 200, label: '退回重办首次完工',
  });
  assertEq(complete.data.status, 'PENDING_CONFIRM', '退回重办首次完工 status');
  S.reworkDeadlineBeforeReject = complete.data.processDeadline;
});

test('C16', 'owner1 退回（reason）→ REWORK：reworkCount=1、REJECTED 事件、通知 staff/admin', async () => {
  const id = need(S.repairReworkId, 'repairReworkId');
  await request('POST', `/repairs/${id}/reject`, { token: tokenOf('owner2'), body: { reason: '非本人退回' }, expected: [403, 404], label: 'owner2 退回 owner1 报修' });

  const beforeStaff = await unreadCount('staff1');
  const beforeAdmin = await unreadCount('admin');
  S.reworkReason = `门锁仍有松动，请重新调整并测试（${RUN_ID}）`;
  const r = await request('POST', `/repairs/${id}/reject`, {
    token: tokenOf('owner1'), body: { reason: S.reworkReason }, expected: 200, label: 'owner1 退回重办',
  });
  const vo = r.data;
  assertEq(vo.status, 'REWORK', '退回后 status');
  assertEq(vo.statusLabel, '重新处理中', '退回后 statusLabel');
  assertEq(vo.reworkCount, 1, '退回后 reworkCount');
  assertEq(vo.reworkReason, S.reworkReason, '退回后 reworkReason');
  assert(vo.processDeadline, '退回后 processDeadline 应重置');
  assert(parseShanghai(vo.processDeadline) >= parseShanghai(S.reworkDeadlineBeforeReject), '退回后 processDeadline 应不早于上次');
  assertDeadlineAroundNow(vo.processDeadline, 720, '退回后 processDeadline 应重置为 now+720min');
  assertJsonEq(eventTypes(vo), ['SUBMITTED', 'ACCEPTED', 'STARTED', 'COMPLETED', 'REJECTED'], '退回后时间线应含 REJECTED');
  assertEq(vo.events[vo.events.length - 1].operatorRole, 'OWNER', 'REJECTED 操作者角色');

  const afterStaff = await unreadCount('staff1');
  const afterAdmin = await unreadCount('admin');
  assertEq(afterStaff, beforeStaff + 1, '退回后 staff1 未读数应 +1');
  assertEq(afterAdmin, beforeAdmin + 1, '退回后 admin 未读数应 +1');
  const staffNotifs = await allNotifications('staff1');
  const sn = assertNotif(staffNotifs, (n) => n.type === 'REPAIR' && n.bizId === id && n.title === '报修被退回，需重新处理', 'staff1 退回重办通知');
  assert((sn.content || '').includes(S.reworkReason), '退回通知内容应包含退回原因');
  const adminNotifs = await allNotifications('admin');
  assertNotif(adminNotifs, (n) => n.type === 'REPAIR' && n.bizId === id && n.title === '报修被退回，需重新处理', 'admin 退回重办通知');
});

test('C17', 'REWORK 状态下确认/再次退回/评价 → 409', async () => {
  const id = need(S.repairReworkId, 'repairReworkId');
  await request('POST', `/repairs/${id}/reject`, { token: tokenOf('owner1'), body: { reason: '重复退回' }, expected: 409, label: 'REWORK 再次退回' });
  await request('POST', `/repairs/${id}/confirm`, { token: tokenOf('owner1'), expected: 409, label: 'REWORK 确认' });
  await request('POST', `/repairs/${id}/evaluate`, { token: tokenOf('owner1'), body: { score: 3 }, expected: 409, label: 'REWORK 评价' });
});

test('C18', 'staff1 返工开始 → PROCESSING，STARTED 事件第二次出现且 processDeadline 重置', async () => {
  const id = need(S.repairReworkId, 'repairReworkId');
  const before = await request('GET', `/repairs/${id}`, { token: tokenOf('staff1'), expected: 200, label: '返工开始前读取' });
  const r = await request('POST', `/repairs/${id}/start`, { token: tokenOf('staff1'), expected: 200, label: 'staff1 返工开始' });
  const vo = r.data;
  assertEq(vo.status, 'PROCESSING', '返工开始后 status');
  assert(vo.startedAt, '返工开始后 startedAt 应非空');
  assertEq(eventTypes(vo).filter((t) => t === 'STARTED').length, 2, 'STARTED 事件应出现 2 次');
  assertJsonEq(eventTypes(vo), ['SUBMITTED', 'ACCEPTED', 'STARTED', 'COMPLETED', 'REJECTED', 'STARTED'], '返工开始后时间线');
  assert(before.data.processDeadline, '返工开始前 processDeadline 应存在');
  assert(parseShanghai(vo.processDeadline) >= parseShanghai(before.data.processDeadline), '返工开始后 processDeadline 应重置（不早于之前）');
  assertDeadlineAroundNow(vo.processDeadline, 720, '返工开始后 processDeadline 应重置为 now+720min');
});

test('C19', '返工完工 → PENDING_CONFIRM；owner2 越权确认被拒、owner1 确认 → CONFIRMED', async () => {
  const id = need(S.repairReworkId, 'repairReworkId');
  const done = await request('POST', `/repairs/${id}/complete`, {
    token: tokenOf('staff1'), body: { repairResult: `返工完成：已重新调整锁体并测试开关顺畅（${RUN_ID}）` }, expected: 200, label: '返工完工',
  });
  assertEq(done.data.status, 'PENDING_CONFIRM', '返工完工 status');

  await request('POST', `/repairs/${id}/confirm`, { token: tokenOf('owner2'), expected: [403, 404], label: 'owner2 越权确认返工结果' });
  const still = await request('GET', `/repairs/${id}`, { token: tokenOf('owner1'), expected: 200, label: '越权确认失败后读取' });
  assertEq(still.data.status, 'PENDING_CONFIRM', 'owner2 越权确认后状态应保持 PENDING_CONFIRM');

  const r = await request('POST', `/repairs/${id}/confirm`, { token: tokenOf('owner1'), expected: 200, label: 'owner1 确认返工结果' });
  assertEq(r.data.status, 'CONFIRMED', '返工确认后 status');
});

test('C20', '返工后 4 星评价 → EVALUATED，reworkCount 仍为 1，完整 9 事件序列', async () => {
  const id = need(S.repairReworkId, 'repairReworkId');
  const r = await request('POST', `/repairs/${id}/evaluate`, {
    token: tokenOf('owner1'), body: { score: 4, comment: '返工后已解决，感谢处理（API 验收）' }, expected: 200, label: '返工后评价',
  });
  const vo = r.data;
  assertEq(vo.status, 'EVALUATED', '返工评价后 status');
  assertEq(vo.evaluationScore, 4, '返工评价分数');
  assertEq(vo.reworkCount, 1, '返工评价后 reworkCount 应仍为 1');
  assertEq(vo.reworkReason, S.reworkReason, 'reworkReason 应保留');
  assertJsonEq(eventTypes(vo), ['SUBMITTED', 'ACCEPTED', 'STARTED', 'COMPLETED', 'REJECTED', 'STARTED', 'COMPLETED', 'CONFIRMED', 'EVALUATED'],
    '退回重办完整事件序列');
  assert(eventTypes(vo).includes('REJECTED'), '事件序列应包含 REJECTED');
  S.repairRework = vo;
});

test('C21', '工单列表与筛选：keyword 搜索、overdueOnly 仅超时、新建工单 overdue=false', async () => {
  const full = await request('GET', `/repairs/${need(S.repairFullId, 'repairFullId')}`, { token: tokenOf('owner1'), expected: 200, label: '读取完整闭环工单' });
  assertEq(full.data.overdue, false, '已评价工单 overdue 应为 false');
  assertEq(full.data.escalated, false, '已评价工单 escalated 应为 false');

  const kw = await request('GET', `/repairs?keyword=${encodeURIComponent(S.repairFullOrderNo)}&size=100`, { token: tokenOf('staff1'), expected: 200, label: '按 orderNo 搜索报修' });
  assertEq(kw.data.total, 1, 'orderNo 精确关键词应命中 1 条');
  assertEq(kw.data.list[0].id, S.repairFullId, 'orderNo 搜索结果 id');

  const all = await fetchAllPages('staff1', '/repairs');
  const overdue = await fetchAllPages('staff1', '/repairs', { overdueOnly: true });
  assertAll(overdue.list, (r) => r.overdue === true, 'overdueOnly 列表应均为 overdue=true');
  const expectedIds = all.list.filter((r) => r.overdue).map((r) => r.id).sort((a, b) => a - b);
  assertJsonEq(overdue.list.map((r) => r.id).sort((a, b) => a - b), expectedIds, 'overdueOnly 结果应与全量 overdue 标记一致');
  assert(expectedIds.includes(2), '种子超时工单 #2 应出现在 overdueOnly 中');
  assert(!expectedIds.includes(S.repairFullId) && !expectedIds.includes(S.repairReworkId), '新建并已评价的工单不应出现在 overdueOnly 中');
  assertEq(all.list.find((r) => r.id === S.repairFullId).overdue, false, '全量列表中完整闭环工单 overdue=false');
});

// ===========================================================================
// D. SLA 自动提醒与升级
// ===========================================================================
section('D', 'SLA 自动提醒与升级');

test('D1', '种子 #2 为已超时 PENDING：overdue=true、reminderCount=0、尚未升级', async () => {
  const r = await request('GET', '/repairs/2', { token: tokenOf('admin'), expected: 200, label: '读取种子工单 #2' });
  const vo = r.data;
  assertEq(vo.status, 'PENDING', '#2 status 应为 PENDING');
  assertEq(vo.overdue, true, '#2 overdue 应为 true');
  assertEq(vo.reminderCount, 0, '#2 初始 reminderCount');
  assertEq(vo.escalated, false, '#2 初始 escalated');
  assertEq(vo.escalationLevel, 0, '#2 初始 escalationLevel');
  assertEq(vo.escalatedAt, null, '#2 初始 escalatedAt 应为 null');
  assert(!eventTypes(vo).includes('REMINDER'), '#2 初始不应有 REMINDER 事件');
  assert(!eventTypes(vo).includes('ESCALATED'), '#2 初始不应有 ESCALATED 事件');
});

test('D2', '非 ADMIN 调用 SLA 扫描 / 手动升级 → 403', async () => {
  for (const [name, path, body, label] of [
    ['staff1', '/admin/repairs/sla-scan', undefined, 'STAFF 调用 SLA 扫描'],
    ['owner1', '/admin/repairs/sla-scan', undefined, 'OWNER 调用 SLA 扫描'],
    ['staff1', '/admin/repairs/6/escalate', { reason: '越权升级' }, 'STAFF 手动升级'],
    ['owner1', '/admin/repairs/6/escalate', { reason: '越权升级' }, 'OWNER 手动升级'],
  ]) {
    await request('POST', path, { token: tokenOf(name), body, expected: 403, label });
  }
});

test('D3', 'admin 首次 SLA 扫描 → reminded=1, escalated=1（种子仅 #2 超时）', async () => {
  T.staffBeforeScan = await unreadCount('staff1');
  T.adminBeforeScan = await unreadCount('admin');
  T.owner2BeforeScan = await unreadCount('owner2');
  const r = await request('POST', '/admin/repairs/sla-scan', {
    token: tokenOf('admin'), expected: 200, label: 'admin 首次 SLA 扫描',
  });
  const d = r.data;
  assertEq(d.reminded, 1, '首次 SLA 扫描 reminded');
  assertEq(d.escalated, 1, '首次 SLA 扫描 escalated');
  assert(d.scannedAt, 'SLA 扫描应返回 scannedAt');
  T.scan1 = d;
});

test('D4', '#2 升级状态与事件：reminderCount=1、escalated=true、REMINDER+ESCALATED 事件', async () => {
  const r = await request('GET', '/repairs/2', { token: tokenOf('admin'), expected: 200, label: '扫描后读取 #2' });
  const vo = r.data;
  assertEq(vo.status, 'PENDING', '#2 扫描后 status 应保持 PENDING');
  assert(vo.reminderCount >= 1, `#2 reminderCount 应 >=1，实际 ${vo.reminderCount}`);
  assertEq(vo.reminderCount, 1, '#2 reminderCount 应为 1');
  assertEq(vo.escalated, true, '#2 escalated 应为 true');
  assert(vo.escalationLevel >= 1, `#2 escalationLevel 应 >=1，实际 ${vo.escalationLevel}`);
  assertEq(vo.escalationLevel, 1, '#2 escalationLevel 应为 1');
  assert(vo.escalatedAt, '#2 escalatedAt 应非空');
  const types = eventTypes(vo);
  assertIncludes(types, 'REMINDER', '#2 时间线应含 REMINDER');
  assertIncludes(types, 'ESCALATED', '#2 时间线应含 ESCALATED');
  assertEq(types.filter((t) => t === 'REMINDER').length, 1, '#2 REMINDER 事件应为 1 条');
  assertEq(types.filter((t) => t === 'ESCALATED').length, 1, '#2 ESCALATED 事件应为 1 条');
  assert(vo.events.some((e) => e.eventType === 'REMINDER' && String(e.description).length > 0), 'REMINDER 事件描述应可读');
  assert(vo.events.some((e) => e.eventType === 'ESCALATED' && String(e.description).length > 0), 'ESCALATED 事件描述应可读');
  T.repair2AfterScan = vo;
});

test('D5', 'SLA 通知：staff1/admin 收到提醒+升级，owner2 收到升级；未读数增量正确', async () => {
  const afterStaff = await unreadCount('staff1');
  const afterAdmin = await unreadCount('admin');
  const afterOwner2 = await unreadCount('owner2');
  assertEq(afterStaff, T.staffBeforeScan + 2, '扫描后 staff1 未读数应 +2（提醒 + 升级）');
  assertEq(afterAdmin, T.adminBeforeScan + 2, '扫描后 admin 未读数应 +2（提醒 + 升级）');
  assertEq(afterOwner2, T.owner2BeforeScan + 1, '扫描后 owner2 未读数应 +1（升级通知）');

  const staffNotifs = await allNotifications('staff1');
  const remindS = assertNotif(staffNotifs, (n) => n.type === 'REPAIR' && n.bizId === 2 && n.title === '报修工单超时提醒', 'staff1 SLA 超时提醒');
  assert((remindS.content || '').includes('卫生间下水道堵塞'), 'staff1 超时提醒内容应包含工单标题');
  const escS = assertNotif(staffNotifs, (n) => n.type === 'REPAIR' && n.bizId === 2 && n.title === '报修工单超时升级督办', 'staff1 SLA 升级督办');
  assert((escS.content || '').includes('RP'), 'staff1 升级督办内容应包含工单号');
  T.staffBiz2NotifCount = staffNotifs.filter((n) => n.bizId === 2 && n.type === 'REPAIR').length;

  const adminNotifs = await allNotifications('admin');
  assertNotif(adminNotifs, (n) => n.type === 'REPAIR' && n.bizId === 2 && n.title === '报修工单超时提醒', 'admin SLA 超时提醒');
  assertNotif(adminNotifs, (n) => n.type === 'REPAIR' && n.bizId === 2 && n.title === '报修工单超时升级督办', 'admin SLA 升级督办');
  T.adminBiz2NotifCount = adminNotifs.filter((n) => n.bizId === 2 && n.type === 'REPAIR').length;

  const owner2Notifs = await allNotifications('owner2');
  assertNotif(owner2Notifs, (n) => n.type === 'REPAIR' && n.bizId === 2 && n.title === '报修工单已升级督办', 'owner2 报修升级通知');
  assert(!owner2Notifs.some((n) => n.bizId === 2 && n.title === '报修工单超时提醒'), 'owner2 不应收到仅面向 STAFF+ADMIN 的超时提醒');
});

test('D6', '再次 SLA 扫描幂等：reminded=0, escalated=0；事件/通知数量不变', async () => {
  const beforeStaff = await unreadCount('staff1');
  const beforeAdmin = await unreadCount('admin');
  const r = await request('POST', '/admin/repairs/sla-scan', { token: tokenOf('admin'), expected: 200, label: 'admin 第二次 SLA 扫描' });
  assertEq(r.data.reminded, 0, '第二次 SLA 扫描 reminded');
  assertEq(r.data.escalated, 0, '第二次 SLA 扫描 escalated');
  const afterStaff = await unreadCount('staff1');
  const afterAdmin = await unreadCount('admin');
  assertEq(afterStaff, beforeStaff, '第二次扫描不应新增 staff1 未读');
  assertEq(afterAdmin, beforeAdmin, '第二次扫描不应新增 admin 未读');

  const d = await request('GET', '/repairs/2', { token: tokenOf('admin'), expected: 200, label: '第二次扫描后读取 #2' });
  assertEq(d.data.reminderCount, 1, '第二次扫描后 #2 reminderCount 应仍为 1');
  assertEq(d.data.escalationLevel, 1, '第二次扫描后 #2 escalationLevel 应仍为 1');
  assertEq(eventTypes(d.data).filter((t) => t === 'REMINDER').length, 1, 'REMINDER 事件不应重复');
  assertEq(eventTypes(d.data).filter((t) => t === 'ESCALATED').length, 1, 'ESCALATED 事件不应重复');
  assertEq(d.data.events.length, (T.repair2AfterScan.events || []).length, '第二次扫描不应新增事件');

  const staffNotifs = await allNotifications('staff1');
  assertEq(staffNotifs.filter((n) => n.bizId === 2 && n.type === 'REPAIR').length, T.staffBiz2NotifCount, '第二次扫描不应新增 staff1 #2 通知');
  const adminNotifs = await allNotifications('admin');
  assertEq(adminNotifs.filter((n) => n.bizId === 2 && n.type === 'REPAIR').length, T.adminBiz2NotifCount, '第二次扫描不应新增 admin #2 通知');
});

test('D7', 'admin 手动升级另一活跃工单 #3（阳光花园 PROCESSING）：成功、通知 staff/admin/owner1、未读 +1', async () => {
  // #3 属于小区 1 且为 PROCESSING 活跃状态（未超时，processDeadline 在未来），适合验证手动升级；
  // 种子 #6/#9 属于小区 2，不会通知 staff1。这里用 #3 同时校验 staff/admin/业主三方通知。
  T.staffBeforeEscalate = await unreadCount('staff1');
  T.adminBeforeEscalate = await unreadCount('admin');
  T.owner1BeforeEscalate = await unreadCount('owner1');
  S.escalateReason = `验收-手动升级-${RUN_ID}`;
  const r = await request('POST', '/admin/repairs/3/escalate', {
    token: tokenOf('admin'), body: { reason: S.escalateReason }, expected: 200, label: 'admin 手动升级 #3',
  });
  const vo = r.data;
  assertEq(vo.id, 3, '手动升级返回 id');
  assertEq(vo.status, 'PROCESSING', '手动升级后 #3 状态仍应 PROCESSING');
  assertEq(vo.escalated, true, '手动升级后 #3 escalated');
  assert(vo.escalationLevel >= 1, '手动升级后 #3 escalationLevel >= 1');
  assert(vo.escalatedAt, '手动升级后 #3 escalatedAt 应非空');
  assert(vo.events.some((e) => e.eventType === 'ESCALATED' && String(e.description).includes(S.escalateReason)),
    '手动升级事件描述应包含升级原因');

  const afterStaff = await unreadCount('staff1');
  const afterAdmin = await unreadCount('admin');
  const afterOwner1 = await unreadCount('owner1');
  assertEq(afterStaff, T.staffBeforeEscalate + 1, '手动升级后 staff1 未读 +1');
  assertEq(afterAdmin, T.adminBeforeEscalate + 1, '手动升级后 admin 未读 +1');
  assertEq(afterOwner1, T.owner1BeforeEscalate + 1, '手动升级后 owner1 未读 +1');

  const staffNotifs = await allNotifications('staff1');
  const sn = assertNotif(staffNotifs, (n) => n.bizId === 3 && n.title === '报修工单已升级督办', 'staff1 手动升级通知');
  assert((sn.content || '').includes(S.escalateReason), 'staff1 手动升级通知应含升级原因');
  const adminNotifs = await allNotifications('admin');
  assertNotif(adminNotifs, (n) => n.bizId === 3 && n.title === '报修工单已升级督办', 'admin 手动升级通知');
  const owner1Notifs = await allNotifications('owner1');
  assertNotif(owner1Notifs, (n) => n.bizId === 3 && n.title === '报修工单已升级督办', 'owner1 手动升级通知');
});

test('D8', '已升级工单再次升级 → 409（手动升级的 #3 与自动升级的 #2）', async () => {
  await request('POST', '/admin/repairs/3/escalate', { token: tokenOf('admin'), body: { reason: '重复升级' }, expected: 409, label: '已升级 #3 再次升级' });
  await request('POST', '/admin/repairs/2/escalate', { token: tokenOf('admin'), body: { reason: '已自动升级' }, expected: 409, label: '已自动升级 #2 再次升级' });
});

test('D9', '手动升级后 SLA 扫描仍幂等：reminded=0, escalated=0；#3 未被误提醒', async () => {
  const r = await request('POST', '/admin/repairs/sla-scan', { token: tokenOf('admin'), expected: 200, label: '手动升级后 SLA 扫描' });
  assertEq(r.data.reminded, 0, '手动升级后 SLA 扫描 reminded');
  assertEq(r.data.escalated, 0, '手动升级后 SLA 扫描 escalated');
  const d3 = await request('GET', '/repairs/3', { token: tokenOf('admin'), expected: 200, label: '扫描后读取 #3' });
  assertEq(d3.data.reminderCount, 0, '#3 未超时，reminderCount 应仍为 0');
  assertEq(d3.data.escalationLevel, 1, '#3 escalationLevel 应仍为 1');
});

test('D10', 'overdueOnly 过滤：仅超时活跃工单（#2），不含已升级但未超时的 #3/#6/#9', async () => {
  const all = await fetchAllPages('staff1', '/repairs');
  const overdue = await fetchAllPages('staff1', '/repairs', { overdueOnly: true });
  assert(overdue.total >= 1, 'overdueOnly 应至少返回 #2');
  assert(overdue.list.some((r) => r.id === 2), 'overdueOnly 应包含超时 #2');
  assert(!overdue.list.some((r) => r.id === 3), 'overdueOnly 不应包含未超时的已升级 #3');
  assert(!overdue.list.some((r) => r.id === 6), 'overdueOnly 不应包含未超时的已升级 #6');
  assert(!overdue.list.some((r) => r.id === 9), 'overdueOnly 不应包含未超时的 #9');
  assertAll(overdue.list, (r) => r.overdue === true, 'overdueOnly 结果应均为 overdue=true');
  const expected = all.list.filter((r) => r.overdue).map((r) => r.id).sort((a, b) => a - b);
  assertJsonEq(overdue.list.map((r) => r.id).sort((a, b) => a - b), expected, 'overdueOnly 应与全量 overdue 标记一致');
});

// ===========================================================================
// E. 诉求 / 投诉与督办
// ===========================================================================
section('E', '诉求与督办');

test('E1', 'owner1 提交 APPEAL → PENDING；staff/admin 收到通知且未读 +1', async () => {
  const beforeStaff = await unreadCount('staff1');
  const beforeAdmin = await unreadCount('admin');
  S.appealTitle = `验收诉求-${RUN_ID}`;
  const r = await request('POST', '/appeals', {
    token: tokenOf('owner1'),
    body: {
      roomId: 1,
      type: 'APPEAL',
      category: '环境卫生',
      title: S.appealTitle,
      content: '1号楼东侧垃圾桶清运不及时，请物业协调处理（API 验收诉求闭环）。',
      contactPhone: '13800000011',
    },
    expected: 200,
    label: 'owner1 提交便民诉求',
  });
  const vo = r.data;
  assert(typeof vo.id === 'number' && vo.id > 6, `新诉求 id 应 >6，实际 ${fmt(vo.id)}`);
  assertEq(vo.status, 'PENDING', '新诉求 status');
  assertEq(vo.statusLabel, '待受理', '新诉求 statusLabel');
  assertEq(vo.type, 'APPEAL', '新诉求 type');
  assertEq(vo.typeLabel, '便民诉求', '新诉求 typeLabel');
  assertEq(vo.ownerUserId, 4, '新诉求 ownerUserId');
  assertEq(vo.communityId, 1, '新诉求 communityId');
  assertEq(vo.roomId, 1, '新诉求 roomId');
  assertEq(vo.roomNo, '1-101', '新诉求 roomNo');
  assertEq(vo.superviseCount, 0, '新诉求初始 superviseCount');
  assertEq(vo.handlerId, null, '新诉求初始 handlerId 应为 null');
  assert(/^AP\d{8}-\d{4}$/.test(vo.appealNo), `appealNo 格式应 AP+日期+序号，实际 ${vo.appealNo}`);
  assertJsonEq(eventTypes(vo), ['SUBMITTED'], '新诉求初始事件应仅 SUBMITTED');
  assert(Array.isArray(vo.supervisions) && vo.supervisions.length === 0, '新诉求 supervisions 应为空数组');
  S.appealId = vo.id;
  S.appealNo = vo.appealNo;

  const afterStaff = await unreadCount('staff1');
  const afterAdmin = await unreadCount('admin');
  assertEq(afterStaff, beforeStaff + 1, '提交诉求后 staff1 未读 +1');
  assertEq(afterAdmin, beforeAdmin + 1, '提交诉求后 admin 未读 +1');
  const staffNotifs = await allNotifications('staff1');
  const sn = assertNotif(staffNotifs, (n) => n.type === 'APPEAL' && n.bizId === S.appealId && n.title === '新的便民诉求待受理', 'staff1 新诉求待受理通知');
  assert((sn.content || '').includes(S.appealTitle), '新诉求通知应包含标题');
  const adminNotifs = await allNotifications('admin');
  assertNotif(adminNotifs, (n) => n.bizId === S.appealId && n.title === '新的便民诉求待受理', 'admin 新诉求待受理通知');
});

test('E2', '诉求越权：owner2 读详情/督办 → 403/404；staff1 督办 → 403', async () => {
  const id = need(S.appealId, 'appealId');
  await request('GET', `/appeals/${id}`, { token: tokenOf('owner2'), expected: [403, 404], label: 'owner2 读取 owner1 诉求' });
  await request('POST', `/appeals/${id}/supervise`, { token: tokenOf('owner2'), body: { reason: '越权督办' }, expected: [403, 404], label: 'owner2 督办 owner1 诉求' });
  await request('POST', `/appeals/${id}/supervise`, { token: tokenOf('staff1'), body: { reason: '员工越权督办' }, expected: 403, label: 'staff1 督办诉求' });
});

test('E3', 'owner1 督办 → superviseCount=1、督办记录与原因、SUPERVISED 事件、staff/admin 通知', async () => {
  const id = need(S.appealId, 'appealId');
  const beforeStaff = await unreadCount('staff1');
  const beforeAdmin = await unreadCount('admin');
  S.superviseReason1 = `垃圾已堆积两天，请尽快处理（${RUN_ID}）`;
  const r = await request('POST', `/appeals/${id}/supervise`, {
    token: tokenOf('owner1'), body: { reason: S.superviseReason1 }, expected: 200, label: 'owner1 首次督办诉求',
  });
  const vo = r.data;
  assertEq(vo.superviseCount, 1, '首次督办后 superviseCount');
  assert(vo.lastSupervisedAt, '首次督办后 lastSupervisedAt 应非空');
  assert(Array.isArray(vo.supervisions) && vo.supervisions.length === 1, '首次督办后 supervisions 应为 1 条');
  const sup = vo.supervisions[0];
  assertEq(sup.reason, S.superviseReason1, '督办记录 reason');
  assertEq(sup.userId, 4, '督办记录 userId');
  assertEq(sup.userName, '陈晨', '督办记录 userName');
  assertEq(sup.userRole, 'OWNER', '督办记录 userRole');
  assert(sup.createdAt, '督办记录 createdAt 应非空');
  assert(eventTypes(vo).includes('SUPERVISED'), '督办后事件应含 SUPERVISED');
  assert(vo.events.some((e) => e.eventType === 'SUPERVISED' && String(e.description).includes(S.superviseReason1)), 'SUPERVISED 事件描述应含督办原因');

  const afterStaff = await unreadCount('staff1');
  const afterAdmin = await unreadCount('admin');
  assertEq(afterStaff, beforeStaff + 1, '督办后 staff1 未读 +1');
  assertEq(afterAdmin, beforeAdmin + 1, '督办后 admin 未读 +1');
  const staffNotifs = await allNotifications('staff1');
  const sn = assertNotif(staffNotifs, (n) => n.type === 'APPEAL' && n.bizId === id && n.title === '便民诉求督办提醒', 'staff1 督办提醒');
  assert((sn.content || '').includes(S.superviseReason1), '督办提醒内容应包含原因');
  const adminNotifs = await allNotifications('admin');
  assertNotif(adminNotifs, (n) => n.bizId === id && n.title === '便民诉求督办提醒', 'admin 督办提醒');
});

test('E4', 'staff1 受理 → ACCEPTED（handler 张敏、owner1 未读 +1）', async () => {
  const id = need(S.appealId, 'appealId');
  const beforeOwner = await unreadCount('owner1');
  const r = await request('POST', `/appeals/${id}/accept`, { token: tokenOf('staff1'), expected: 200, label: 'staff1 受理诉求' });
  const vo = r.data;
  assertEq(vo.status, 'ACCEPTED', '受理后 status');
  assertEq(vo.statusLabel, '已受理', '受理后 statusLabel');
  assertEq(vo.handlerId, 2, 'handlerId');
  assertEq(vo.handlerName, '张敏', 'handlerName');
  assert(eventTypes(vo).includes('ACCEPTED'), '受理后事件应含 ACCEPTED');
  const afterOwner = await unreadCount('owner1');
  assertEq(afterOwner, beforeOwner + 1, '受理后 owner1 未读 +1');
  const ownerNotifs = await allNotifications('owner1');
  assertNotif(ownerNotifs, (n) => n.bizId === id && n.title === '便民诉求已受理', 'owner1 诉求已受理通知');
});

test('E5', 'staff1 开始处理 → PROCESSING', async () => {
  const id = need(S.appealId, 'appealId');
  const r = await request('POST', `/appeals/${id}/process`, { token: tokenOf('staff1'), expected: 200, label: 'staff1 开始处理诉求' });
  assertEq(r.data.status, 'PROCESSING', '开始处理后 status');
  assertEq(r.data.statusLabel, '处理中', '开始处理后 statusLabel');
  assert(eventTypes(r.data).includes('PROCESSING'), '开始处理后事件应含 PROCESSING');
});

test('E6', 'staff1 反馈处理结果 → REPLIED，owner1 可见 result', async () => {
  const id = need(S.appealId, 'appealId');
  S.appealResult = `已协调保洁班组当日完成清运并冲洗点位（验收 ${RUN_ID}）`;
  const r = await request('POST', `/appeals/${id}/reply`, {
    token: tokenOf('staff1'), body: { result: S.appealResult }, expected: 200, label: 'staff1 反馈诉求处理结果',
  });
  const vo = r.data;
  assertEq(vo.status, 'REPLIED', '反馈后 status');
  assertEq(vo.statusLabel, '待确认办结', '反馈后 statusLabel');
  assertEq(vo.result, S.appealResult, '反馈后 result');
  assert(vo.repliedAt, '反馈后 repliedAt 应非空');
  assert(eventTypes(vo).includes('REPLIED'), '反馈后事件应含 REPLIED');

  const ownerView = await request('GET', `/appeals/${id}`, { token: tokenOf('owner1'), expected: 200, label: 'owner1 查看处理结果' });
  assertEq(ownerView.data.result, S.appealResult, 'owner1 详情应可见 result');
  const ownerNotifs = await allNotifications('owner1');
  assertNotif(ownerNotifs, (n) => n.bizId === id && n.title === '便民诉求处理结果待确认', 'owner1 处理结果待确认通知');
});

test('E7', 'owner1 再次督办成功累计：superviseCount=2、supervisions=2、SUPERVISED 事件 2 条', async () => {
  const id = need(S.appealId, 'appealId');
  S.superviseReason2 = `结果已看到，但请补充消杀记录（${RUN_ID}）`;
  const beforeStaff = await unreadCount('staff1');
  const r = await request('POST', `/appeals/${id}/supervise`, {
    token: tokenOf('owner1'), body: { reason: S.superviseReason2 }, expected: 200, label: 'owner1 再次督办诉求',
  });
  const vo = r.data;
  assertEq(vo.superviseCount, 2, '再次督办后 superviseCount');
  assertEq(vo.supervisions.length, 2, '再次督办后 supervisions 条数');
  assertEq(vo.supervisions[vo.supervisions.length - 1].reason, S.superviseReason2, '最新督办原因');
  assertEq(eventTypes(vo).filter((t) => t === 'SUPERVISED').length, 2, 'SUPERVISED 事件应为 2 条');
  const afterStaff = await unreadCount('staff1');
  assertEq(afterStaff, beforeStaff + 1, '再次督办后 staff1 未读 +1');
});

test('E8', 'owner1 确认办结 → COMPLETED，completedAt 与 COMPLETED 事件、通知可查', async () => {
  const id = need(S.appealId, 'appealId');
  const beforeOwner = await unreadCount('owner1');
  const r = await request('POST', `/appeals/${id}/complete`, { token: tokenOf('owner1'), expected: 200, label: 'owner1 确认办结诉求' });
  const vo = r.data;
  assertEq(vo.status, 'COMPLETED', '办结后 status');
  assertEq(vo.statusLabel, '已办结', '办结后 statusLabel');
  assert(vo.completedAt, '办结后 completedAt 应非空');
  const lastEvent = vo.events[vo.events.length - 1];
  assertEq(lastEvent.eventType, 'COMPLETED', '最后一条事件应为 COMPLETED');
  assert(String(lastEvent.description).includes('业主确认办结'), `COMPLETED 事件描述应为业主确认办结，实际 ${fmt(lastEvent.description)}`);
  const afterOwner = await unreadCount('owner1');
  assert(afterOwner >= beforeOwner, '办结后 owner1 未读数应不减少');
  const ownerNotifs = await allNotifications('owner1');
  assertNotif(ownerNotifs, (n) => n.bizId === id && n.title === '便民诉求已办结', 'owner1 诉求已办结通知');
});

test('E9', 'COMPLETED 后督办/受理/处理/反馈/办结 → 409', async () => {
  const id = need(S.appealId, 'appealId');
  await request('POST', `/appeals/${id}/supervise`, { token: tokenOf('owner1'), body: { reason: '已办结后督办' }, expected: 409, label: 'COMPLETED 后督办' });
  await request('POST', `/appeals/${id}/accept`, { token: tokenOf('staff1'), expected: 409, label: 'COMPLETED 后受理' });
  await request('POST', `/appeals/${id}/process`, { token: tokenOf('staff1'), expected: 409, label: 'COMPLETED 后开始处理' });
  await request('POST', `/appeals/${id}/reply`, { token: tokenOf('staff1'), body: { result: '已办结后反馈' }, expected: 409, label: 'COMPLETED 后反馈' });
  await request('POST', `/appeals/${id}/complete`, { token: tokenOf('owner1'), expected: 409, label: 'COMPLETED 后再次办结' });
});

test('E10', '诉求完整事件序列：SUBMITTED → SUPERVISED → ACCEPTED → PROCESSING → REPLIED → SUPERVISED → COMPLETED', async () => {
  const id = need(S.appealId, 'appealId');
  const r = await request('GET', `/appeals/${id}`, { token: tokenOf('owner1'), expected: 200, label: '读取诉求完整时间线' });
  assertJsonEq(eventTypes(r.data), ['SUBMITTED', 'SUPERVISED', 'ACCEPTED', 'PROCESSING', 'REPLIED', 'SUPERVISED', 'COMPLETED'], '诉求事件序列');
  assertAll(r.data.events, (e) => e.eventType && e.description && e.operatorRole && e.createdAt, '诉求事件字段应完整');
  assertEq(r.data.superviseCount, 2, '最终 superviseCount');
  assertEq(r.data.supervisions.length, 2, '最终 supervisions 条数');
  assertEq(r.data.result, S.appealResult, '最终 result');
});

test('E11', '诉求列表/关键词/状态筛选：staff 可按标题找到，owner 列表含新诉求', async () => {
  const id = need(S.appealId, 'appealId');
  const kw = await request('GET', `/appeals?keyword=${encodeURIComponent(S.appealTitle)}&size=100`, { token: tokenOf('staff1'), expected: 200, label: '按标题搜索诉求' });
  assertEq(kw.data.total, 1, '诉求标题关键词应命中 1 条');
  assertEq(kw.data.list[0].id, id, '诉求搜索 id');
  const filtered = await request('GET', `/appeals?type=APPEAL&status=COMPLETED&keyword=${encodeURIComponent(S.appealTitle)}&size=100`, {
    token: tokenOf('staff1'), expected: 200, label: '按类型+状态+关键词过滤诉求',
  });
  assertEq(filtered.data.total, 1, 'type+status+keyword 应命中 1 条');
  const ownerList = await fetchAllPages('owner1', '/appeals');
  assert(ownerList.list.some((a) => a.id === id), 'owner1 诉求列表应包含新诉求');
});

// ===========================================================================
// F. 账单 / 缴费 / 逾期
// ===========================================================================
section('F', '账单 / 缴费 / 逾期');

test('F1', '历史账期基准：目标账期未被种子覆盖（total=0），且不是当前/上月/未来', async () => {
  assert(TARGET_PERIOD !== CURRENT_PERIOD && TARGET_PERIOD !== LAST_PERIOD, '目标账期不应为当前月或上月');
  assert(TARGET_PERIOD < CURRENT_PERIOD, '目标账期应在当前月之前');
  assert(NEXT_PERIOD > CURRENT_PERIOD, '未来账期应晚于当前月');
  const pre = await request('GET', `/bills?period=${TARGET_PERIOD}&size=100`, { token: tokenOf('admin'), expected: 200, label: '生成前查目标账期账单' });
  assertEq(pre.data.total, 0, `目标账期 ${TARGET_PERIOD} 生成前 total 应为 0`);
  assertEq(pre.data.list.length, 0, '目标账期生成前 list 应为空');
});

test('F2', '收费标准与账单生成：created = 有主房屋 + 有主车位；金额 = 面积×单价/标准价', async () => {
  const standards = await request('GET', '/fee-standards', { token: tokenOf('staff1'), expected: 200, label: '查询收费标准' });
  assert(Array.isArray(standards.data) && standards.data.length === 4, `收费标准应为 4 条（2 小区 × 2 类型），实际 ${fmt(standards.data && standards.data.length)}`);
  const rateOf = (communityId, feeType) => {
    const s = standards.data.find((x) => x.communityId === communityId && x.feeType === feeType && x.status === 'ACTIVE');
    return s ? Number(s.unitPrice) : null;
  };
  assertMoney(rateOf(1, 'PROPERTY'), 2.8, 'c1 物业费单价');
  assertMoney(rateOf(1, 'PARKING'), 150, 'c1 停车费单价');
  assertMoney(rateOf(2, 'PROPERTY'), 3.2, 'c2 物业费单价');
  assertMoney(rateOf(2, 'PARKING'), 180, 'c2 停车费单价');

  const rooms = await fetchAllPages('staff1', '/rooms');
  const parking = (await request('GET', '/parking-spaces', { token: tokenOf('staff1'), expected: 200, label: '查询停车位' })).data;
  assert(Array.isArray(parking), '停车位列表应为数组');
  const ownedRooms = rooms.list.filter((r) => r.ownerUserId !== null && r.ownerUserId !== undefined);
  const activeParking = parking.filter((p) => p.status === 'ACTIVE' && p.ownerUserId !== null && p.ownerUserId !== undefined);
  assertEq(ownedRooms.length, 7, '有主房屋数量（V2 种子）');
  assertEq(activeParking.length, 3, '有主且 ACTIVE 的停车位数量（V2 种子）');
  const expectedCount = ownedRooms.length + activeParking.length;
  assertEq(expectedCount, 10, '每账期预期账单数 = 7 有主房屋 + 3 有主车位');
  S.expectedBillCount = expectedCount;

  let expectedCents = 0;
  for (const room of ownedRooms) expectedCents += Math.round(Number(room.area) * rateOf(room.communityId, 'PROPERTY') * 100);
  for (const p of activeParking) expectedCents += Math.round(rateOf(p.communityId, 'PARKING') * 100);
  S.expectedTotalCents = expectedCents;
  assertEq(expectedCents, 267620, '目标账期预期应收合计（2676.20）');

  const r = await request('POST', '/bills/generate', {
    token: tokenOf('staff1'), body: { period: TARGET_PERIOD }, expected: 200, label: '生成历史账期账单',
  });
  assertEq(r.data.period, TARGET_PERIOD, '生成返回 period');
  assertEq(r.data.created, expectedCount, '生成 created 应等于有主房屋+有主车位数量');
  assertEq(r.data.skipped, 0, '首次生成 skipped');
  assertMoney(r.data.totalAmount, expectedCents / 100, '首次生成 totalAmount');
  S.generatedTotalCents = expectedCents;
});

test('F3', '重复生成同一账期幂等：created=0、skipped=10、totalAmount=0', async () => {
  const expectedCount = need(S.expectedBillCount, 'expectedBillCount');
  const r = await request('POST', '/bills/generate', {
    token: tokenOf('staff1'), body: { period: TARGET_PERIOD }, expected: 200, label: '重复生成同账期账单',
  });
  assertEq(r.data.created, 0, '重复生成 created');
  assertEq(r.data.skipped, expectedCount, '重复生成 skipped 应等于该账期账单数');
  assertMoney(r.data.totalAmount, 0, '重复生成 totalAmount');
});

test('F4', '目标账期账单明细：10 张、dueDate=月末、金额=面积×单价/标准价、停车费/物业费字段正确', async () => {
  const expectedCount = need(S.expectedBillCount, 'expectedBillCount');
  const all = await fetchAllPages('admin', '/bills', { period: TARGET_PERIOD });
  assertEq(all.total, expectedCount, '目标账期账单总数');
  assertEq(all.list.length, expectedCount, '目标账期 list 长度');
  assertAll(all.list, (b) => b.period === TARGET_PERIOD, '目标账期 period 应一致');
  assertAll(all.list, (b) => b.dueDate === TARGET_DUE, `目标账期 dueDate 应为 ${TARGET_DUE}`);
  assertAll(all.list, (b) => b.status === 'UNPAID', '生成后账单应均为 UNPAID');
  assertAll(all.list, (b) => b.statusLabel === '待缴费', '生成后 statusLabel 应为待缴费');
  assertAll(all.list, (b) => b.payment === null || b.payment === undefined, '未缴账单 payment 应为 null');
  assertEq(new Set(all.list.map((b) => b.id)).size, expectedCount, '目标账期账单 id 应唯一');

  const standards = (await request('GET', '/fee-standards', { token: tokenOf('staff1'), expected: 200, label: '读取收费标准' })).data;
  const rateOf = (cid, ft) => Number(standards.find((s) => s.communityId === cid && s.feeType === ft && s.status === 'ACTIVE').unitPrice);
  const rooms = (await fetchAllPages('staff1', '/rooms')).list;
  const ownedRooms = rooms.filter((r) => r.ownerUserId !== null && r.ownerUserId !== undefined);
  const parking = (await request('GET', '/parking-spaces', { token: tokenOf('staff1'), expected: 200, label: '读取停车位' })).data;
  const activeParking = parking.filter((p) => p.status === 'ACTIVE' && p.ownerUserId !== null && p.ownerUserId !== undefined);

  for (const room of ownedRooms) {
    const bill = all.list.find((b) => b.roomId === room.id && b.feeType === 'PROPERTY');
    assert(bill, `房屋 ${room.id} 应生成物业费账单`);
    assertEq(bill.ownerUserId, room.ownerUserId, `房屋 ${room.id} 账单 ownerUserId`);
    assertEq(bill.roomNo, room.roomNo, `房屋 ${room.id} 账单 roomNo`);
    assertEq(bill.buildingName, room.buildingName, `房屋 ${room.id} 账单 buildingName`);
    assertEq(bill.feeTypeLabel, '物业费', '物业费 feeTypeLabel');
    assertEq(bill.parkingSpaceId, null, '物业费账单 parkingSpaceId 应为 null');
    assertMoney(bill.amount, Math.round(Number(room.area) * rateOf(room.communityId, 'PROPERTY') * 100) / 100,
      `房屋 ${room.id} 物业费 = 面积×单价`);
    assert(/^BL\d{6}P\d{4,}$/.test(bill.billNo), `物业费 billNo 格式应 BL+yyyyMM+P+源id，实际 ${bill.billNo}`);
  }
  for (const p of activeParking) {
    const bill = all.list.find((b) => b.parkingSpaceId === p.id && b.feeType === 'PARKING');
    assert(bill, `车位 ${p.id} 应生成停车费账单`);
    assertEq(bill.ownerUserId, p.ownerUserId, `车位 ${p.id} 账单 ownerUserId`);
    assertEq(bill.spaceNo, p.spaceNo, `车位 ${p.id} 账单 spaceNo`);
    assertEq(bill.feeTypeLabel, '停车费', '停车费 feeTypeLabel');
    assertEq(bill.roomId, null, '停车费账单 roomId 应为 null');
    assertMoney(bill.amount, rateOf(p.communityId, 'PARKING'), `车位 ${p.id} 停车费 = 标准价`);
    assert(/^BL\d{6}K\d{4,}$/.test(bill.billNo), `停车费 billNo 格式应 BL+yyyyMM+K+源id，实际 ${bill.billNo}`);
  }

  const find = (roomId) => all.list.find((b) => b.roomId === roomId && b.feeType === 'PROPERTY');
  const findP = (pid) => all.list.find((b) => b.parkingSpaceId === pid && b.feeType === 'PARKING');
  S.billRoom1 = find(1); S.billRoom2 = find(2); S.billRoom4 = find(4);
  S.billRoom5 = find(5); S.billRoom6 = find(6); S.billRoom8 = find(8); S.billRoom9 = find(9);
  S.billParking1 = findP(1); S.billParking2 = findP(2); S.billParking3 = findP(3);
  for (const key of ['billRoom1', 'billRoom2', 'billRoom4', 'billRoom5', 'billRoom6', 'billRoom8', 'billRoom9', 'billParking1', 'billParking2', 'billParking3']) {
    assert(S[key], `目标账期样本账单缺少 ${key}`);
  }
  assertMoney(S.billRoom1.amount, 250.6, '样本：c1 1-101 物业费 89.5×2.80');
  assertMoney(S.billRoom8.amount, 313.6, '样本：c2 1-101 物业费 98×3.20');
  assertMoney(S.billParking1.amount, 150, '样本：c1 B1-001 停车费 150');
  assertMoney(S.billParking3.amount, 180, '样本：c2 A-021 停车费 180');
  assertEq(S.billRoom1.ownerUserId, 4, '样本 1-101 ownerUserId');
  assertEq(S.billRoom8.ownerUserId, 6, '样本 c2 1-101 ownerUserId');
  assertEq(S.billRoom8.buildingName, '1号楼', '样本 c2 buildingName');
  assertEq(S.billRoom8.communityName, '翠湖雅苑', '样本 c2 communityName');
  assertEq(S.billParking1.spaceNo, 'B1-001', '样本车位号');
  assertEq(S.billParking1.plateNumber, '沪A·D12345', '样本车牌');
  S.targetBills = all.list;
});

test('F5', 'mark-overdue：新账期全部逾期、affected 正确、owner 未读 +1；重复调用 affected=0', async () => {
  const expectedCount = need(S.expectedBillCount, 'expectedBillCount');
  const allBefore = await fetchAllPages('admin', '/bills');
  const expectedAffected = allBefore.list.filter((b) => b.status === 'UNPAID' && b.dueDate < TODAY).length;
  assert(expectedAffected >= expectedCount, `mark-overdue 预期受影响数应 >= 目标账期账单数，实际 ${expectedAffected}`);
  assertEq(expectedAffected, expectedCount, '仅目标账期（10 张）应为 UNPAID 且已到期');
  const currentUnpaidBefore = allBefore.list.filter((b) => b.period === CURRENT_PERIOD && b.status === 'UNPAID').length;

  const unreadBefore = await unreadCount('owner1');
  const r = await request('POST', '/bills/mark-overdue', { token: tokenOf('staff1'), expected: 200, label: 'mark-overdue 首次' });
  assertEq(r.data.affected, expectedAffected, 'mark-overdue affected');
  const unreadAfter = await unreadCount('owner1');
  assertEq(unreadAfter, unreadBefore + 1, '逾期提醒后 owner1 未读 +1');

  const targetAfter = await fetchAllPages('admin', '/bills', { period: TARGET_PERIOD });
  assertAll(targetAfter.list, (b) => b.status === 'OVERDUE', '目标账期账单应全部 OVERDUE');
  assertAll(targetAfter.list, (b) => b.statusLabel === '已逾期', '逾期账单 statusLabel 应为已逾期');
  const allAfter = await fetchAllPages('admin', '/bills');
  const currentUnpaidAfter = allAfter.list.filter((b) => b.period === CURRENT_PERIOD && b.status === 'UNPAID').length;
  assertEq(currentUnpaidAfter, currentUnpaidBefore, '未到期的当月账单不应被误标记逾期');

  const unreadBefore2 = await unreadCount('owner1');
  const r2 = await request('POST', '/bills/mark-overdue', { token: tokenOf('staff1'), expected: 200, label: 'mark-overdue 重复调用' });
  assertEq(r2.data.affected, 0, '重复 mark-overdue affected 应为 0');
  const unreadAfter2 = await unreadCount('owner1');
  assertEq(unreadAfter2, unreadBefore2, '重复 mark-overdue 不应再发逾期通知');

  const owner1Notifs = await allNotifications('owner1');
  assertEq(owner1Notifs.filter((n) => n.type === 'BILL' && n.title === '费用逾期提醒').length, 1, 'owner1 逾期提醒通知应仅 1 条');
});

test('F6', '账单生成/逾期通知：各业主收到聚合通知且数量/金额正确', async () => {
  const target = S.targetBills;
  const ownerNames = { 4: 'owner1', 5: 'owner2', 6: 'owner3' };
  for (const [ownerId, name] of Object.entries(ownerNames)) {
    const bills = target.filter((b) => b.ownerUserId === Number(ownerId));
    assert(bills.length > 0, `${name} 应有目标账期账单`);
    const count = bills.length;
    const amountStr = yuan(sumBy(bills, (b) => cents(b.amount)));
    const notifs = await allNotifications(name);
    const gen = assertNotif(notifs, (n) => n.type === 'BILL' && n.title === '新的费用账单已生成' && String(n.content).includes(`${count} 张账单`),
      `${name} 新账单生成通知`);
    assert((gen.content || '').includes(amountStr), `${name} 新账单通知金额应含 ${amountStr}，实际 ${fmt(gen.content)}`);
    const overdue = assertNotif(notifs, (n) => n.type === 'BILL' && n.title === '费用逾期提醒' && String(n.content).includes(`${count} 张账单已逾期`),
      `${name} 逾期提醒通知`);
    assert((overdue.content || '').includes(amountStr), `${name} 逾期通知金额应含 ${amountStr}，实际 ${fmt(overdue.content)}`);
  }
});

test('F7', 'owner1 查看本人账单（仅本人 4 张目标账期）；伪造 ownerUserId 被忽略', async () => {
  const mine = await fetchAllPages('owner1', '/bills', { period: TARGET_PERIOD });
  assertEq(mine.total, 4, 'owner1 目标账期账单数应为 4（3 物业 + 1 车位）');
  assertAll(mine.list, (b) => b.ownerUserId === 4, 'owner1 目标账期账单应仅本人');
  assert(mine.list.every((b) => b.period === TARGET_PERIOD), 'owner1 目标账期 period 应一致');
  assert(mine.list.some((b) => b.roomId === 1), 'owner1 目标账期应含 1-101 物业费');
  const allMine = await fetchAllPages('owner1', '/bills');
  const bypass = await fetchAllPages('owner1', '/bills', { ownerUserId: 5 });
  assertAll(bypass.list, (b) => b.ownerUserId === 4, 'owner1 传 ownerUserId=5 仍应仅返回本人账单');
  assertEq(bypass.total, allMine.total, 'owner1 越权参数 total 应等于本人全部账单数');
});

test('F8', 'owner1 用 WECHAT 缴费 → PAID，返回 payment 且详情一致，未读 +1', async () => {
  const bill = need(S.billRoom1, 'billRoom1');
  const before = await unreadCount('owner1');
  const r = await request('POST', `/bills/${bill.id}/pay`, {
    token: tokenOf('owner1'), body: { payMethod: 'WECHAT', remark: `验收缴费-${RUN_ID}` }, expected: 200, label: 'owner1 微信缴费',
  });
  const p = r.data;
  assert(typeof p.id === 'number' && p.id > 0, '缴费返回 payment.id');
  assert(/^PAY/.test(p.paymentNo), `paymentNo 应以 PAY 开头，实际 ${p.paymentNo}`);
  assertEq(p.billId, bill.id, 'payment.billId');
  assertEq(p.billNo, bill.billNo, 'payment.billNo');
  assertEq(p.payMethod, 'WECHAT', 'payMethod');
  assertEq(p.payMethodLabel, '微信支付', 'payMethodLabel');
  assertEq(p.status, 'SUCCESS', 'payment.status');
  assertEq(p.ownerUserId, 4, 'payment.ownerUserId');
  assertEq(p.ownerName, '陈晨', 'payment.ownerName');
  assertEq(p.feeType, 'PROPERTY', 'payment.feeType');
  assertEq(p.feeTypeLabel, '物业费', 'payment.feeTypeLabel');
  assertEq(p.period, TARGET_PERIOD, 'payment.period');
  assertMoney(p.amount, bill.amount, 'payment.amount 应等于账单金额');
  assert(p.paidAt, 'payment.paidAt 应非空');
  S.payBillId = bill.id;
  S.payId = p.id;
  S.paymentVO = p;

  const d = await request('GET', `/bills/${bill.id}`, { token: tokenOf('owner1'), expected: 200, label: '缴费后查账单详情' });
  assertEq(d.data.status, 'PAID', '缴费后账单 status');
  assertEq(d.data.statusLabel, '已缴清', '缴费后 statusLabel');
  assert(d.data.paidAt, '缴费后账单 paidAt 应非空');
  assert(d.data.payment && d.data.payment.id === p.id, '账单详情 payment.id 应与缴费返回一致');
  assertMoney(d.data.payment.amount, bill.amount, '账单详情 payment.amount');
  assertEq(d.data.payment.payMethod, 'WECHAT', '账单详情 payment.payMethod');

  const after = await unreadCount('owner1');
  assertEq(after, before + 1, '缴费成功后 owner1 未读 +1');
  const notifs = await allNotifications('owner1');
  const n = assertNotif(notifs, (x) => x.type === 'BILL' && x.bizId === bill.id && x.title === '缴费成功', 'owner1 缴费成功通知');
  assert((n.content || '').includes(yuan(cents(bill.amount))), '缴费成功通知应含缴费金额');
  assertEq(n.link, `/pages/bills/detail?id=${bill.id}`, '缴费成功通知 link');
});

test('F9', '重复缴费 → 409；owner2 支付 owner1 账单 → 403/404；账单仍 OVERDUE', async () => {
  const bill = need(S.billRoom1, 'billRoom1');
  const repeat = await request('POST', `/bills/${bill.id}/pay`, {
    token: tokenOf('owner1'), body: { payMethod: 'ALIPAY' }, expected: 409, label: '重复缴费',
  });
  assert(String(repeat.json.message).includes('已缴清'), `重复缴费提示应含「已缴清」，实际 ${fmt(repeat.json.message)}`);

  const bill4 = need(S.billRoom4, 'billRoom4');
  await request('POST', `/bills/${bill4.id}/pay`, {
    token: tokenOf('owner2'), body: { payMethod: 'WECHAT' }, expected: [403, 404], label: 'owner2 支付 owner1 账单',
  });
  const chk = await request('GET', `/bills/${bill4.id}`, { token: tokenOf('owner1'), expected: 200, label: '越权缴费后查账单' });
  assertEq(chk.data.status, 'OVERDUE', 'owner2 越权缴费失败后账单应仍为 OVERDUE');
  assertEq(chk.data.payment, null, '越权缴费失败后账单不应有 payment');
});

test('F10', 'staff1 代登记另一张账单（owner2）→ PAID，payment 归属仍为业主', async () => {
  const bill = need(S.billRoom2, 'billRoom2');
  const r = await request('POST', `/bills/${bill.id}/pay`, {
    token: tokenOf('staff1'), body: { payMethod: 'BANK', remark: '物业代登记（API 验收）' }, expected: 200, label: 'staff1 代登记缴费',
  });
  const p = r.data;
  assertEq(p.billId, bill.id, '代登记 payment.billId');
  assertEq(p.ownerUserId, 5, '代登记 payment.ownerUserId 应仍为账单业主');
  assertEq(p.ownerName, '林悦', '代登记 payment.ownerName');
  assertEq(p.payMethod, 'BANK', '代登记 payMethod');
  assertEq(p.payMethodLabel, '银行卡', '代登记 payMethodLabel');
  assertEq(p.status, 'SUCCESS', '代登记 payment.status');
  assertMoney(p.amount, bill.amount, '代登记 payment.amount');
  S.staffPayBillId = bill.id;
  S.staffPayId = p.id;

  const d = await request('GET', `/bills/${bill.id}`, { token: tokenOf('admin'), expected: 200, label: '代登记后查账单' });
  assertEq(d.data.status, 'PAID', '代登记后账单 status');
  assert(d.data.payment && d.data.payment.id === p.id, '代登记后账单 payment 存在');
  assertEq(d.data.payment.ownerUserId, 5, '代登记后 payment.ownerUserId');
});

test('F11', '缴费记录归属：OWNER 仅本人；STAFF 可见全部；新账期缴费数/金额一致', async () => {
  const owner1Payments = await fetchAllPages('owner1', '/payments');
  assertAll(owner1Payments.list, (p) => p.ownerUserId === 4, 'owner1 缴费记录应仅本人');
  assert(owner1Payments.list.some((p) => p.id === S.payId), 'owner1 缴费记录应含新缴费');
  assert(!owner1Payments.list.some((p) => p.id === S.staffPayId), 'owner1 缴费记录不应含 owner2 的缴费');

  const staffPayments = await fetchAllPages('staff1', '/payments');
  assert(staffPayments.total > owner1Payments.total, 'staff 缴费记录总数应多于 owner1（可见全部）');
  assert(staffPayments.list.some((p) => p.id === S.staffPayId), 'staff 缴费记录应含代登记记录');
  assert(staffPayments.list.some((p) => p.id === S.payId), 'staff 缴费记录应含 owner1 的缴费');

  const targetPayments = await fetchAllPages('staff1', '/payments', { period: TARGET_PERIOD });
  assertEq(targetPayments.total, 2, '此时目标账期应有 2 笔缴费（room1+room2）');
  assertAll(targetPayments.list, (p) => p.period === TARGET_PERIOD, '目标账期缴费 period 应一致');
  for (const p of targetPayments.list) {
    const bill = [S.billRoom1, S.billRoom2].find((b) => b.id === p.billId);
    assert(bill, `缴费 ${p.id} 应对应目标账期样本账单`);
    assertMoney(p.amount, bill.amount, '缴费金额应等于账单金额');
  }
});

test('F12', '逾期/已缴状态与金额一致：PAID=2、OVERDUE=8，PAID 账单均有 payment', async () => {
  const paid = await fetchAllPages('admin', '/bills', { period: TARGET_PERIOD, status: 'PAID' });
  const overdue = await fetchAllPages('admin', '/bills', { period: TARGET_PERIOD, status: 'OVERDUE' });
  assertEq(paid.total, 2, '目标账期 PAID 账单数');
  assertEq(overdue.total, 8, '目标账期 OVERDUE 账单数');
  let paidCents = 0;
  for (const b of paid.list) {
    paidCents += cents(b.amount);
    assertEq(b.status, 'PAID', 'PAID 过滤 status');
    assert(b.paidAt, 'PAID 账单 paidAt 应非空');
    assert(b.payment && b.payment.billId === b.id, 'PAID 账单应含 payment 且 billId 一致');
    assertMoney(b.payment.amount, b.amount, 'PAID 账单 payment.amount 应等于账单金额');
  }
  assertEq(paidCents, cents(250.6) + cents(313.6), 'PAID 账单金额合计应为 250.60 + 313.60');
  assertAll(overdue.list, (b) => b.status === 'OVERDUE' && b.payment === null, 'OVERDUE 账单不应有 payment');

  // 全目标账期金额恒等
  const all = await fetchAllPages('admin', '/bills', { period: TARGET_PERIOD });
  assertEq(sumBy(all.list, (b) => cents(b.amount)), need(S.expectedTotalCents, 'expectedTotalCents'), '目标账期总金额应保持不变');
  assertEq(sumBy(all.list, (b) => cents(b.amount)), paidCents + sumBy(overdue.list, (b) => cents(b.amount)), 'PAID + OVERDUE 金额应等于总金额');
});

test('F13', '并发重复缴费保护：同一账单两个并发支付仅一个成功（另一个 409），仅生成 1 笔 payment', async () => {
  const bill = need(S.billRoom6, 'billRoom6');
  const before = await request('GET', `/bills/${bill.id}`, { token: tokenOf('owner1'), expected: 200, label: '并发缴费前读取账单' });
  assert(before.data.status === 'OVERDUE', '并发缴费前账单应为 OVERDUE');

  const [r1, r2] = await Promise.all([
    rawRequest('POST', `/bills/${bill.id}/pay`, { token: tokenOf('owner1'), body: { payMethod: 'WECHAT', remark: '并发支付A' } }),
    rawRequest('POST', `/bills/${bill.id}/pay`, { token: tokenOf('owner1'), body: { payMethod: 'ALIPAY', remark: '并发支付B' } }),
  ]);
  const statuses = [r1.status, r2.status].sort((a, b) => a - b);
  assertJsonEq(statuses, [200, 409], '并发缴费应恰好 1 个 200 + 1 个 409');
  const okResp = r1.status === 200 ? r1 : r2;
  const conflict = r1.status === 409 ? r1 : r2;
  assertEq(okResp.json.code, 0, '并发成功响应 code 应为 0');
  assertEq(conflict.json.code, 409, '并发冲突响应 code 应为 409');
  assert(okResp.data && okResp.data.id, '并发成功响应应返回 payment');
  S.concurrentPayId = okResp.data.id;

  const after = await request('GET', `/bills/${bill.id}`, { token: tokenOf('owner1'), expected: 200, label: '并发缴费后读取账单' });
  assertEq(after.data.status, 'PAID', '并发缴费后账单 status 应为 PAID');
  assert(after.data.payment && after.data.payment.id === okResp.data.id, '并发缴费后账单 payment 应为成功那笔');
  const payments = await fetchAllPages('staff1', '/payments', { period: TARGET_PERIOD });
  assertEq(payments.list.filter((p) => p.billId === bill.id).length, 1, '并发缴费后该账单应仅 1 笔 payment');
  assertEq(payments.total, 3, '目标账期缴费总数应为 3（room1 + room2 + 并发 room6）');
  assertEq(sumBy(payments.list, (p) => cents(p.amount)), 92260, '目标账期已缴金额合计应为 922.60');
});

test('F14', '并发缴费后状态复核：PAID=3、OVERDUE=7，金额合计一致', async () => {
  const paid = await fetchAllPages('admin', '/bills', { period: TARGET_PERIOD, status: 'PAID' });
  const overdue = await fetchAllPages('admin', '/bills', { period: TARGET_PERIOD, status: 'OVERDUE' });
  assertEq(paid.total, 3, '并发后目标账期 PAID 账单数');
  assertEq(overdue.total, 7, '并发后目标账期 OVERDUE 账单数');
  const paidCents = sumBy(paid.list, (b) => cents(b.amount));
  assertEq(paidCents, 92260, 'PAID 金额合计应为 922.60');
  assertEq(paidCents + sumBy(overdue.list, (b) => cents(b.amount)), need(S.expectedTotalCents, 'expectedTotalCents'), 'PAID + OVERDUE 应等于总金额');
  assert(paid.list.some((b) => b.id === S.billRoom6.id), '并发成功缴费的 room6 账单应在 PAID 列表');
});

test('F15', '非法账期：未来账期 / 非法格式 / 空账期 → 400', async () => {
  const cases = [
    [NEXT_PERIOD, '未来账期'],
    ['2026-13', '非法月份'],
    ['2026-00', '非法月份 00'],
    ['abc', '非法格式'],
    ['2026/12', '错误分隔符'],
  ];
  for (const [period, label] of cases) {
    await request('POST', '/bills/generate', {
      token: tokenOf('staff1'), body: { period }, expected: 400, label: `生成账单 ${label} ${period}`,
    });
  }
  await request('POST', '/bills/generate', { token: tokenOf('staff1'), body: {}, expected: 400, label: '缺少账期' });
  const check = await fetchAllPages('admin', '/bills', { period: TARGET_PERIOD });
  assertEq(check.total, need(S.expectedBillCount, 'expectedBillCount'), '非法生成请求不应改变目标账期账单数');
});

// ===========================================================================
// G. 大修基金
// ===========================================================================
section('G', '大修基金');

test('G1', '匿名 GET /fund/public：种子汇总 755000/203000/552000、balanced=true、5 栋均平衡', async () => {
  const d = await publicFund();
  const s = d.summary;
  assertMoney(s.depositTotal, 755000, '种子 depositTotal');
  assertMoney(s.expenditureTotal, 203000, '种子 expenditureTotal');
  assertMoney(s.balance, 552000, '种子 balance');
  assertMoney(s.difference, 0, '种子 difference');
  assertEq(s.balanced, true, '种子 balanced');
  assertEq(s.depositCount, 9, '种子 depositCount');
  assertEq(s.expenditureCount, 5, '种子 expenditureCount');
  assertEq(d.buildings.length, 5, 'buildings 应为 5 栋');
  assertJsonEq(d.buildings.map((b) => b.buildingId), [1, 2, 3, 4, 5], 'buildings 按 communityId, buildingId 升序');
  assertAll(d.buildings, (b) => b.balanced === true, '每栋 balanced=true');
  assertAll(d.buildings, (b) => cents(b.depositTotal) - cents(b.expenditureTotal) === cents(b.balance), '每栋 缴存-支出=余额');
  assertEq(sumBy(d.buildings, (b) => cents(b.depositTotal)), cents(s.depositTotal), '分栋缴存合计 = 总缴存');
  assertEq(sumBy(d.buildings, (b) => cents(b.expenditureTotal)), cents(s.expenditureTotal), '分栋支出合计 = 总支出');
  assertEq(sumBy(d.buildings, (b) => cents(b.balance)), cents(s.balance), '分栋余额合计 = 总余额');
  assertEq(d.deposits.length, 9, 'deposits 流水 9 条');
  assertEq(d.expenditures.length, 5, 'expenditures 流水 5 条');
  assert(d.checkedAt, 'checkedAt 应非空');
  const b1 = d.buildings.find((b) => b.buildingId === 1);
  assertMoney(b1.depositTotal, 270000, 'building1 depositTotal');
  assertMoney(b1.expenditureTotal, 93000, 'building1 expenditureTotal');
  assertMoney(b1.balance, 177000, 'building1 balance');
  assertEq(b1.communityName, '阳光花园小区', 'building1 communityName');
  assertEq(b1.buildingName, '1号楼', 'building1 buildingName');
});

test('G2', '基金公示按 communityId 过滤：summary/buildings/流水范围一致', async () => {
  const c1 = await publicFund('?communityId=1');
  assertMoney(c1.summary.depositTotal, 500000, 'c1 depositTotal');
  assertMoney(c1.summary.expenditureTotal, 133000, 'c1 expenditureTotal');
  assertMoney(c1.summary.balance, 367000, 'c1 balance');
  assertEq(c1.summary.depositCount, 6, 'c1 depositCount');
  assertEq(c1.summary.expenditureCount, 3, 'c1 expenditureCount');
  assertEq(c1.summary.balanced, true, 'c1 balanced');
  assertJsonEq(c1.buildings.map((b) => b.buildingId), [1, 2, 3], 'c1 buildings');
  assertAll(c1.deposits, (x) => x.communityId === 1, 'c1 deposits 应仅社区 1');
  assertAll(c1.expenditures, (x) => x.communityId === 1, 'c1 expenditures 应仅社区 1');
  assertEq(c1.deposits.length, 6, 'c1 deposits 条数');
  assertEq(c1.expenditures.length, 3, 'c1 expenditures 条数');

  const c2 = await publicFund('?communityId=2');
  assertMoney(c2.summary.depositTotal, 255000, 'c2 depositTotal');
  assertMoney(c2.summary.expenditureTotal, 70000, 'c2 expenditureTotal');
  assertMoney(c2.summary.balance, 185000, 'c2 balance');
  assertEq(c2.summary.balanced, true, 'c2 balanced');
  assertJsonEq(c2.buildings.map((b) => b.buildingId), [4, 5], 'c2 buildings');
});

test('G3', '按 buildingId 过滤 summary/records；buildings 按契约仍为 communityId 范围全部楼栋', async () => {
  const b1 = await publicFund('?buildingId=1');
  assertMoney(b1.summary.depositTotal, 270000, 'buildingId=1 depositTotal');
  assertMoney(b1.summary.expenditureTotal, 93000, 'buildingId=1 expenditureTotal');
  assertMoney(b1.summary.balance, 177000, 'buildingId=1 balance');
  assertEq(b1.summary.balanced, true, 'buildingId=1 balanced');
  assertAll(b1.deposits, (x) => x.buildingId === 1, 'buildingId=1 deposits 应仅 1 号楼');
  assertAll(b1.expenditures, (x) => x.buildingId === 1, 'buildingId=1 expenditures 应仅 1 号楼');
  assertEq(b1.deposits.length, 3, 'buildingId=1 deposits 条数');
  assertEq(b1.expenditures.length, 2, 'buildingId=1 expenditures 条数');
  assertEq(b1.buildings.length, 5, '未传 communityId 时 buildings 应为全部 5 栋（契约：仅随 communityId 过滤）');

  const b1c1 = await publicFund('?communityId=1&buildingId=1');
  assertJsonEq(b1c1.buildings.map((b) => b.buildingId), [1, 2, 3], 'communityId=1&buildingId=1 的 buildings 应仅社区 1 的 3 栋');
  assertMoney(b1c1.summary.balance, 177000, 'communityId=1&buildingId=1 summary.balance');

  const b3 = await publicFund('?buildingId=3');
  assertMoney(b3.summary.depositTotal, 80000, 'buildingId=3 depositTotal');
  assertMoney(b3.summary.expenditureTotal, 0, 'buildingId=3 expenditureTotal');
  assertMoney(b3.summary.balance, 80000, 'buildingId=3 balance');
  assertEq(b3.summary.balanced, true, 'buildingId=3 balanced');
});

test('G4', 'staff1 向 3 号楼缴存 1234.56：楼栋余额 +金额、总汇总同步、balanced=true、communityId 由楼栋推导', async () => {
  S.depositorName = `验收缴存-${RUN_ID}`;
  S.depositVoucher = `FD-E2E-${RUN_ID}`;
  const r = await request('POST', '/fund/deposits', {
    token: tokenOf('staff1'),
    body: {
      buildingId: 3,
      depositorName: S.depositorName,
      roomNo: '3-101',
      amount: 1234.56,
      depositDate: TODAY,
      voucherNo: S.depositVoucher,
      remark: 'API 验收缴存',
      communityId: 2, // 前端伪造：后端应以 buildingId=3 推导 communityId=1
    },
    expected: 200,
    label: 'staff1 登记大修基金缴存',
  });
  const d = r.data;
  assert(typeof d.id === 'number' && d.id > 9, '缴存返回 id 应 >9');
  assertEq(d.buildingId, 3, '缴存 buildingId');
  assertEq(d.communityId, 1, '缴存 communityId 应由楼栋推导为 1（忽略前端传值）');
  assertEq(d.communityName, '阳光花园小区', '缴存 communityName');
  assertEq(d.buildingName, '3号楼', '缴存 buildingName');
  assertEq(d.depositorName, S.depositorName, '缴存 depositorName');
  assertEq(d.roomNo, '3-101', '缴存 roomNo');
  assertEq(d.voucherNo, S.depositVoucher, '缴存 voucherNo');
  assertEq(d.depositDate, TODAY, '缴存 depositDate');
  assertMoney(d.amount, 1234.56, '缴存 amount');
  assertEq(d.createdByName, '张敏', '缴存 createdByName');
  S.depositId = d.id;

  const b3 = await publicFund('?buildingId=3');
  assertMoney(b3.summary.depositTotal, 81234.56, '缴存后 3 号楼 depositTotal');
  assertMoney(b3.summary.balance, 81234.56, '缴存后 3 号楼 balance');
  assertEq(b3.summary.depositCount, 2, '缴存后 3 号楼 depositCount');
  assertEq(b3.summary.balanced, true, '缴存后 3 号楼 balanced');
  const b3row = b3.buildings.find((b) => b.buildingId === 3);
  assertMoney(b3row.balance, 81234.56, 'buildings 中 3 号楼余额同步');
  assertEq(b3row.balanced, true, 'buildings 中 3 号楼 balanced');

  const all = await publicFund();
  assertMoney(all.summary.depositTotal, 756234.56, '缴存后总 depositTotal');
  assertMoney(all.summary.expenditureTotal, 203000, '缴存后总 expenditureTotal');
  assertMoney(all.summary.balance, 553234.56, '缴存后总 balance');
  assertEq(all.summary.depositCount, 10, '缴存后总 depositCount');
  assertEq(all.summary.balanced, true, '缴存后总 balanced');
});

test('G5', 'staff1 向 1 号楼支出 500.25：楼栋余额 −金额、总汇总同步、balanced=true', async () => {
  S.projectName = `验收支出-${RUN_ID}`;
  S.expenseVoucher = `FE-E2E-${RUN_ID}`;
  const r = await request('POST', '/fund/expenditures', {
    token: tokenOf('staff1'),
    body: {
      buildingId: 1,
      projectName: S.projectName,
      amount: 500.25,
      expenseDate: TODAY,
      supplier: '验收供应商',
      description: 'API 验收大修基金支出',
      voucherNo: S.expenseVoucher,
    },
    expected: 200,
    label: 'staff1 登记大修基金支出',
  });
  const d = r.data;
  assert(typeof d.id === 'number' && d.id > 5, '支出返回 id 应 >5');
  assertEq(d.buildingId, 1, '支出 buildingId');
  assertEq(d.communityId, 1, '支出 communityId');
  assertEq(d.projectName, S.projectName, '支出 projectName');
  assertEq(d.supplier, '验收供应商', '支出 supplier');
  assertEq(d.expenseDate, TODAY, '支出 expenseDate');
  assertEq(d.voucherNo, S.expenseVoucher, '支出 voucherNo');
  assertMoney(d.amount, 500.25, '支出 amount');
  assertEq(d.createdByName, '张敏', '支出 createdByName');
  S.expenditureId = d.id;

  const b1 = await publicFund('?buildingId=1');
  assertMoney(b1.summary.expenditureTotal, 93500.25, '支出后 1 号楼 expenditureTotal');
  assertMoney(b1.summary.balance, 176499.75, '支出后 1 号楼 balance');
  assertEq(b1.summary.expenditureCount, 3, '支出后 1 号楼 expenditureCount');
  assertEq(b1.summary.balanced, true, '支出后 1 号楼 balanced');

  const all = await publicFund();
  assertMoney(all.summary.depositTotal, 756234.56, '支出后总 depositTotal');
  assertMoney(all.summary.expenditureTotal, 203500.25, '支出后总 expenditureTotal');
  assertMoney(all.summary.balance, 552734.31, '支出后总 balance');
  assertEq(all.summary.expenditureCount, 6, '支出后总 expenditureCount');
  assertEq(all.summary.balanced, true, '支出后总 balanced');
});

test('G6', '超额支出（余额+0.01）→ 409：余额不变、无残留流水、无通知溢出', async () => {
  const before = await publicFund('?buildingId=1');
  const balCents = cents(before.summary.balance);
  assertEq(balCents, 17649975, '超额支出前 1 号楼余额应为 176499.75');
  const overAmount = (balCents + 1) / 100; // 176499.76
  const expCountBefore = (await fetchAllPages('staff1', '/fund/expenditures')).total;
  const r = await request('POST', '/fund/expenditures', {
    token: tokenOf('staff1'),
    body: { buildingId: 1, projectName: `超额支出-${RUN_ID}`, amount: overAmount, expenseDate: TODAY },
    expected: 409,
    label: `超额支出 ${overAmount}`,
  });
  assert(String(r.json.message).includes('余额不足'), `超额支出提示应含「余额不足」，实际 ${fmt(r.json.message)}`);

  const after = await publicFund('?buildingId=1');
  assertEq(cents(after.summary.balance), balCents, '超额支出失败后余额应不变');
  assertEq(cents(after.summary.expenditureTotal), cents(before.summary.expenditureTotal), '超额支出失败后支出合计不变');
  assertEq(after.summary.expenditureCount, before.summary.expenditureCount, '超额支出失败后支出笔数不变');
  assertEq(after.summary.balanced, true, '超额支出失败后仍 balanced');
  const expCountAfter = (await fetchAllPages('staff1', '/fund/expenditures')).total;
  assertEq(expCountAfter, expCountBefore, '超额支出失败不应留下流水记录');
  const leftover = await request('GET', `/fund/expenditures?keyword=${encodeURIComponent(`超额支出-${RUN_ID}`)}&size=10`, {
    token: tokenOf('staff1'), expected: 200, label: '按项目名查超额支出残留',
  });
  assertEq(leftover.data.total, 0, '超额支出不应有残留流水');
});

test('G7', 'POST /fund/reconcile → balanced=true、differenceTotal=0、5 栋均平衡', async () => {
  const r = await request('POST', '/fund/reconcile', { token: tokenOf('staff1'), expected: 200, label: '大修基金对账' });
  const d = r.data;
  assertEq(d.balanced, true, 'reconcile balanced');
  assertMoney(d.differenceTotal, 0, 'reconcile differenceTotal');
  assert(d.checkedAt, 'reconcile checkedAt 应非空');
  assert(Array.isArray(d.buildings) && d.buildings.length === 5, 'reconcile buildings 应为 5 栋');
  assertAll(d.buildings, (b) => b.balanced === true, 'reconcile 每栋 balanced=true');
  assertEq(sumBy(d.buildings, (b) => cents(b.difference)), 0, 'reconcile 分栋 difference 合计应为 0');
  const all = await publicFund();
  assertEq(d.balanced, all.summary.balanced, 'reconcile 与 public 的 balanced 应一致');
});

test('G8', 'OWNER 调用基金登记/支出/对账接口 → 403', async () => {
  await request('POST', '/fund/deposits', {
    token: tokenOf('owner1'),
    body: { buildingId: 3, depositorName: '越权缴存', amount: 100, depositDate: TODAY },
    expected: 403,
    label: 'OWNER 登记基金缴存',
  });
  await request('POST', '/fund/expenditures', {
    token: tokenOf('owner1'),
    body: { buildingId: 1, projectName: '越权支出', amount: 100, expenseDate: TODAY },
    expected: 403,
    label: 'OWNER 登记基金支出',
  });
  await request('POST', '/fund/reconcile', { token: tokenOf('owner1'), expected: 403, label: 'OWNER 基金对账' });
});

test('G9', '基金流水分页可按关键词查到新登记流水', async () => {
  const dep = await request('GET', `/fund/deposits?keyword=${encodeURIComponent(S.depositorName)}&size=10`, {
    token: tokenOf('staff1'), expected: 200, label: '按缴存人查基金缴存',
  });
  assertEq(dep.data.total, 1, '按缴存人唯一关键词应查到 1 条缴存');
  assertEq(dep.data.list[0].id, S.depositId, '缴存列表命中新缴存 id');
  const exp = await request('GET', `/fund/expenditures?keyword=${encodeURIComponent(S.projectName)}&size=10`, {
    token: tokenOf('staff1'), expected: 200, label: '按项目名查基金支出',
  });
  assertEq(exp.data.total, 1, '按项目名唯一关键词应查到 1 条支出');
  assertEq(exp.data.list[0].id, S.expenditureId, '支出列表命中新支出 id');
});

// ===========================================================================
// H. 通知与审计
// ===========================================================================
section('H', '通知与审计');

test('H1', '关键流程后 owner1 / staff1 / admin 未读数均较初始基线增长', async () => {
  T.finalUnread = {
    owner1: await unreadCount('owner1'),
    staff1: await unreadCount('staff1'),
    admin: await unreadCount('admin'),
  };
  for (const name of ['owner1', 'staff1', 'admin']) {
    assert(T.finalUnread[name] > S.baselineUnread[name],
      `${name} 未读数应从基线 ${S.baselineUnread[name]} 增长，实际 ${T.finalUnread[name]}`);
  }
  T.totalNewUnread = (T.finalUnread.owner1 - S.baselineUnread.owner1) + (T.finalUnread.staff1 - S.baselineUnread.staff1) + (T.finalUnread.admin - S.baselineUnread.admin);
  assert(T.totalNewUnread >= 20, `三轮核心流程应产生较多未读消息，实际新增 ${T.totalNewUnread}`);
});

test('H2', 'unread-count 与 unreadOnly 列表一致；列表默认按时间倒序', async () => {
  const r = await request('GET', '/notifications/unread-count', { token: tokenOf('owner1'), expected: 200, label: 'owner1 未读数' });
  assertEq(r.data.count, T.finalUnread.owner1, 'unread-count 与 H1 一致');
  const unread = await fetchAllPages('owner1', '/notifications', { unreadOnly: true });
  assertEq(unread.total, T.finalUnread.owner1, 'unreadOnly 列表 total 应等于未读数');
  assertAll(unread.list, (n) => n.isRead === false, 'unreadOnly 列表应均为 isRead=false');
  const all = await fetchAllPages('owner1', '/notifications');
  assertEq(all.total, all.list.length, '通知全量 total 与 list 长度一致');
  assert(all.list.some((n) => n.isRead === true), 'owner1 通知中应含种子里已读消息');
  for (let i = 1; i < all.list.length; i++) {
    const prev = parseShanghai(all.list[i - 1].createdAt);
    const cur = parseShanghai(all.list[i].createdAt);
    if (!(prev >= cur)) fail(`通知列表应按创建时间倒序，第 ${i} 条 ${all.list[i - 1].createdAt} < ${all.list[i].createdAt}`);
  }
});

test('H3', '单条已读：他人消息不可读（404）、本人已读幂等、未读数递减', async () => {
  const unread = await fetchAllPages('owner1', '/notifications', { unreadOnly: true });
  const target = unread.list[0];
  assert(target, 'owner1 应有未读消息');
  await request('POST', `/notifications/${target.id}/read`, { token: tokenOf('owner2'), expected: 404, label: 'owner2 标记 owner1 消息已读' });

  const before = await unreadCount('owner1');
  await request('POST', `/notifications/${target.id}/read`, { token: tokenOf('owner1'), expected: 200, label: 'owner1 标记消息已读' });
  const after = await unreadCount('owner1');
  assertEq(after, before - 1, '单条已读后未读数应 -1');
  await request('POST', `/notifications/${target.id}/read`, { token: tokenOf('owner1'), expected: 200, label: '重复标记同一条已读' });
  const after2 = await unreadCount('owner1');
  assertEq(after2, after, '重复已读应幂等（未读数不变）');

  const all = await fetchAllPages('owner1', '/notifications');
  const one = all.list.find((n) => n.id === target.id);
  assertEq(one.isRead, true, '已读消息 isRead 应为 true');
  assert(one.readAt, '已读消息 readAt 应非空');
});

test('H4', 'read-all：返回 updated=未读数、之后未读归零、重复调用 updated=0', async () => {
  const before = await unreadCount('owner1');
  assert(before > 0, `read-all 前 owner1 应有未读消息，实际 ${before}`);
  const r = await request('POST', '/notifications/read-all', { token: tokenOf('owner1'), expected: 200, label: 'owner1 全部已读' });
  assertEq(r.data.updated, before, 'read-all.updated 应等于当前未读数');
  const after = await unreadCount('owner1');
  assertEq(after, 0, 'read-all 后未读数应为 0');
  const unread = await fetchAllPages('owner1', '/notifications', { unreadOnly: true });
  assertEq(unread.total, 0, 'read-all 后 unreadOnly 列表应无数据');
  const again = await request('POST', '/notifications/read-all', { token: tokenOf('owner1'), expected: 200, label: 'owner1 重复全部已读' });
  assertEq(again.data.updated, 0, '重复 read-all updated 应为 0');
});

test('H5', 'OWNER 通知内容：公告/报修/诉求/账单四类关键消息与 link 可查', async () => {
  const all = await allNotifications('owner1');
  const ann = assertNotif(all, (n) => n.type === 'ANNOUNCEMENT' && n.bizId === S.announcementId, 'owner1 公告通知');
  assertEq(ann.title, `小区公告：${S.announcementTitle}`, '公告通知标题');
  assertEq(ann.link, `/pages/announcements/detail?id=${S.announcementId}`, '公告通知 link');

  for (const [pred, label] of [
    [(n) => n.type === 'REPAIR' && n.bizId === S.repairFullId && n.title === '报修已受理', '报修已受理'],
    [(n) => n.type === 'REPAIR' && n.bizId === S.repairFullId && n.title === '报修已完成，请确认', '报修已完成，请确认'],
    [(n) => n.type === 'REPAIR' && n.bizId === S.repairReworkId && n.title === '返工维修已开始', '返工维修已开始'],
    [(n) => n.type === 'APPEAL' && n.bizId === S.appealId && n.title === '便民诉求已受理', '诉求已受理'],
    [(n) => n.type === 'APPEAL' && n.bizId === S.appealId && n.title === '便民诉求处理结果待确认', '诉求处理结果待确认'],
    [(n) => n.type === 'APPEAL' && n.bizId === S.appealId && n.title === '便民诉求已办结', '诉求已办结'],
    [(n) => n.type === 'BILL' && n.title === '新的费用账单已生成' && String(n.content).includes('1072.60'), '新账单生成通知（owner1 聚合 1072.60）'],
    [(n) => n.type === 'BILL' && n.title === '费用逾期提醒' && String(n.content).includes('1072.60'), '逾期提醒（owner1 聚合 1072.60）'],
    [(n) => n.type === 'BILL' && n.bizId === S.payBillId && n.title === '缴费成功', '缴费成功通知'],
  ]) {
    const hit = assertNotif(all, pred, `owner1 通知「${label}」`);
    assert(String(hit.content || '').length > 0, `owner1 通知「${label}」content 应非空`);
  }
  assert(all.filter((n) => n.pushStatus === 'MOCK').length > 0, 'mock 推送消息 pushStatus 应为 MOCK');
});

test('H6', 'STAFF/ADMIN 通知：新工单/评价/退回/SLA/督办等关键消息齐全', async () => {
  const staff = await allNotifications('staff1');
  for (const [pred, label] of [
    [(n) => n.type === 'REPAIR' && n.bizId === S.repairFullId && n.title === '新的报修工单待受理', '新报修待受理'],
    [(n) => n.type === 'REPAIR' && n.bizId === S.repairFullId && n.title === '业主已确认维修完成', '业主已确认维修完成'],
    [(n) => n.type === 'REPAIR' && n.bizId === S.repairFullId && n.title === '业主已完成服务评价', '业主已完成服务评价'],
    [(n) => n.type === 'REPAIR' && n.bizId === S.repairReworkId && n.title === '报修被退回，需重新处理', '报修被退回'],
    [(n) => n.type === 'REPAIR' && n.bizId === 2 && n.title === '报修工单超时提醒', 'SLA 超时提醒'],
    [(n) => n.type === 'REPAIR' && n.bizId === 2 && n.title === '报修工单超时升级督办', 'SLA 自动升级督办'],
    [(n) => n.type === 'REPAIR' && n.bizId === 3 && n.title === '报修工单已升级督办', '手动升级 #3'],
    [(n) => n.type === 'APPEAL' && n.bizId === S.appealId && n.title === '新的便民诉求待受理', '新诉求待受理'],
    [(n) => n.type === 'APPEAL' && n.bizId === S.appealId && n.title === '便民诉求督办提醒', '诉求督办提醒'],
  ]) {
    assertNotif(staff, pred, `staff1 通知「${label}」`);
  }
  const admin = await allNotifications('admin');
  for (const [pred, label] of [
    [(n) => n.type === 'REPAIR' && n.bizId === S.repairFullId && n.title === '新的报修工单待受理', '新报修待受理'],
    [(n) => n.type === 'REPAIR' && n.bizId === 2 && n.title === '报修工单超时提醒', 'SLA 超时提醒'],
    [(n) => n.type === 'REPAIR' && n.bizId === 2 && n.title === '报修工单超时升级督办', 'SLA 升级督办'],
    [(n) => n.type === 'REPAIR' && n.bizId === 3 && n.title === '报修工单已升级督办', '手动升级 #3'],
    [(n) => n.type === 'APPEAL' && n.bizId === S.appealId && n.title === '便民诉求督办提醒', '诉求督办提醒'],
  ]) {
    assertNotif(admin, pred, `admin 通知「${label}」`);
  }
  const owner2 = await allNotifications('owner2');
  assertNotif(owner2, (n) => n.type === 'REPAIR' && n.bizId === 2 && n.title === '报修工单已升级督办', 'owner2 报修升级通知');
  const owner1 = await allNotifications('owner1');
  assertNotif(owner1, (n) => n.type === 'REPAIR' && n.bizId === 3 && n.title === '报修工单已升级督办', 'owner1 手动升级通知');
});

test('H7', '审计 actions 列表非空且覆盖关键动作', async () => {
  const r = await request('GET', '/admin/audit-logs/actions', { token: tokenOf('admin'), expected: 200, label: '审计动作列表' });
  assert(Array.isArray(r.data) && r.data.length >= 10, `actions 应为非空数组（应 >=10），实际 ${fmt(r.data)}`);
  for (const action of [
    '提交报修工单', '受理并派工报修', '开始维修', '提交维修完成', '确认报修结果', '提交服务评价', '业主申请重新处理',
    '发布公告', '新建公告', '登记缴费', '登记大修基金缴存', '登记大修基金支出', '校验大修基金账目',
    '执行报修SLA超时扫描', '升级报修工单', '督办诉求', '受理诉求', '提交诉求/投诉',
  ]) {
    assertIncludes(r.data, action, `审计 actions 应包含「${action}」`);
  }
});

test('H8', '按 action 过滤审计：报修/公告/缴费/基金/SLA/诉求 关键动作均有 SUCCESS 记录且字段完整', async () => {
  const cache = new Map();
  const getLogs = async (action) => {
    if (!cache.has(action)) cache.set(action, await auditQuery({ action, size: 100 }));
    return cache.get(action);
  };
  const expectations = [
    { action: '提交报修工单', resourceId: String(need(S.repairFullId, 'repairFullId')), username: 'owner1' },
    { action: '受理并派工报修', resourceId: String(need(S.repairFullId, 'repairFullId')), username: 'staff1' },
    { action: '确认报修结果', resourceId: String(need(S.repairFullId, 'repairFullId')), username: 'owner1' },
    { action: '提交服务评价', resourceId: String(need(S.repairFullId, 'repairFullId')), username: 'owner1' },
    { action: '业主申请重新处理', resourceId: String(need(S.repairReworkId, 'repairReworkId')), username: 'owner1' },
    { action: '新建公告', resourceId: String(need(S.announcementId, 'announcementId')), username: 'admin' },
    { action: '发布公告', resourceId: String(need(S.announcementId, 'announcementId')), username: 'admin' },
    { action: '登记缴费', resourceId: String(need(S.payBillId, 'payBillId')), username: 'owner1' },
    { action: '登记缴费', resourceId: String(need(S.staffPayBillId, 'staffPayBillId')), username: 'staff1' },
    { action: '登记大修基金缴存', resourceId: String(need(S.depositId, 'depositId')), username: 'staff1' },
    { action: '登记大修基金支出', resourceId: String(need(S.expenditureId, 'expenditureId')), username: 'staff1' },
    { action: '执行报修SLA超时扫描', resourceId: null, username: 'admin' },
    { action: '升级报修工单', resourceId: '3', username: 'admin' },
    { action: '督办诉求', resourceId: String(need(S.appealId, 'appealId')), username: 'owner1' },
    { action: '受理诉求', resourceId: String(need(S.appealId, 'appealId')), username: 'staff1' },
  ];
  for (const exp of expectations) {
    const data = await getLogs(exp.action);
    const hit = data.list.find((r) => r.action === exp.action && r.result === 'SUCCESS' && r.username === exp.username
      && (exp.resourceId === null ? (r.resourceId === null || r.resourceId === undefined) : r.resourceId === exp.resourceId));
    assert(hit, `审计应查到 action=${exp.action}, resourceId=${fmt(exp.resourceId)}, username=${exp.username}, result=SUCCESS 的记录`);
    assert('resourceId' in hit, `审计记录应含 resourceId 字段（${exp.action}）`);
    assert(String(hit.summary || '').length > 0, `审计 summary 应非空（${exp.action}）`);
    assert(String(hit.detail || '').length > 1, `审计 detail 应非空（${exp.action}）`);
    assert(hit.createdAt, `审计 createdAt 应非空（${exp.action}）`);
    assert(hit.method && hit.path, `审计 method/path 应非空（${exp.action}）`);
    assertEq(hit.result, 'SUCCESS', `审计 result（${exp.action}）`);
  }
  // detail 应带请求参数（RUN_ID 可佐证）
  for (const action of ['提交报修工单', '新建公告', '登记大修基金缴存', '登记大修基金支出', '督办诉求']) {
    const data = await getLogs(action);
    const hit = data.list.find((r) => r.result === 'SUCCESS' && String(r.detail || '').includes(RUN_ID));
    assert(hit, `审计 detail 应包含本次请求参数（RUN_ID），action=${action}`);
  }
});

test('H9', '失败操作审计 FAILURE：错误密码登录密码脱敏、重复/越权缴费记 FAILURE', async () => {
  const failAll = await auditQuery({ result: 'FAILURE', size: 100 });
  assert(failAll.total >= 2, `FAILURE 审计应至少 2 条，实际 ${failAll.total}`);
  assertAll(failAll.list, (r) => r.result === 'FAILURE', 'result=FAILURE 过滤应仅返回 FAILURE');

  const loginFails = await auditQuery({ action: '用户登录', result: 'FAILURE', size: 100 });
  const loginFail = loginFails.list.find((r) => r.username === 'owner1');
  assert(loginFail, '错误密码登录应记录一条 FAILURE 审计（username=owner1）');
  assertEq(loginFail.result, 'FAILURE', '失败登录 result');
  assert(String(loginFail.summary).includes('失败'), '失败登录 summary 应标注失败');
  assert(!JSON.stringify(loginFail).includes(S.wrongPassword), '失败登录审计任何字段都不应出现明文密码');
  let detail = null;
  try { detail = JSON.parse(loginFail.detail); } catch { /* 下面断言会失败 */ }
  assert(detail && detail.request, '失败登录审计 detail 应为含 request 的 JSON 字符串');
  assertEq(detail.request.password, '***', '失败登录审计 request.password 应脱敏为 ***');
  assertEq(detail.request.username, 'owner1', '失败登录审计保留尝试用户名');
  assert(String(detail.error || '').includes('用户名或密码错误'), '失败登录审计 error 应记录业务错误');

  const payFails = await auditQuery({ action: '登记缴费', result: 'FAILURE', size: 100 });
  assert(payFails.list.length >= 2, `缴费 FAILURE 审计应至少 2 条（重复缴费+越权缴费），实际 ${payFails.list.length}`);
  const repeat = payFails.list.find((r) => r.username === 'owner1' && String(r.detail).includes('已缴清'));
  assert(repeat, '重复缴费失败应记录 FAILURE 审计（owner1，含「已缴清」）');
  const forbidden = payFails.list.find((r) => r.username === 'owner2' && String(r.detail).includes('无权缴纳'));
  assert(forbidden, 'owner2 越权缴费应记录 FAILURE 审计（含「无权缴纳」）');
});

test('H10', '审计筛选与分页：resourceType / userId / keyword / result / page / size 上限 100', async () => {
  const byType = await auditQuery({ resourceType: '报修工单', size: 100 });
  assert(byType.total >= 6, `resourceType=报修工单 审计应 >=6，实际 ${byType.total}`);
  assertAll(byType.list, (r) => r.resourceType === '报修工单', 'resourceType 过滤应一致');

  const byUser = await auditQuery({ userId: 4, size: 100 });
  assert(byUser.total >= 3, `userId=4 审计应 >=3，实际 ${byUser.total}`);
  assertAll(byUser.list, (r) => r.userId === 4, 'userId 过滤应一致');

  const kw = await auditQuery({ keyword: String(need(S.repairFullId, 'repairFullId')), size: 100 });
  assert(kw.total >= 1, 'keyword 应能匹配 resourceId');
  assert(kw.list.some((r) => r.resourceId === String(S.repairFullId)), 'keyword 命中记录 resourceId 应等于报修 id');

  const p1 = await auditQuery({ page: 1, size: 5 });
  const p2 = await auditQuery({ page: 2, size: 5 });
  assertEq(p1.list.length, 5, '审计第 1 页 size=5 应有 5 条');
  assertEq(p2.list.length, 5, '审计第 2 页 size=5 应有 5 条');
  assertEq(p1.page, 1, '审计 page=1');
  assertEq(p2.page, 2, '审计 page=2');
  assertEq(p1.size, 5, '审计 size=5');
  assertEq(p1.total, p2.total, '审计分页 total 应一致');
  const ids1 = new Set(p1.list.map((r) => r.id));
  assert(!p2.list.some((r) => ids1.has(r.id)), '审计第 1/2 页不应有重复记录');
  for (let i = 1; i < p1.list.length; i++) {
    const prev = parseShanghai(p1.list[i - 1].createdAt);
    const cur = parseShanghai(p1.list[i].createdAt);
    if (!(prev >= cur)) fail('审计列表应按时间倒序');
  }
  const cap = await auditQuery({ size: 1000 });
  assertEq(cap.size, 100, '审计 size 上限应为 100');
  assert(cap.list.length <= 100, '审计 size=1000 时 list 长度应 <=100');
});

// ===========================================================================
// I. Dashboard 一致性（全部业务流程之后）
// ===========================================================================
section('I', 'Dashboard 一致性');

function indexBy(list, key) {
  const m = new Map();
  for (const item of list) m.set(String(item[key]), item);
  return m;
}

function centsSum(list, picker) {
  return list.reduce((sum, x) => sum + cents(picker(x)), 0);
}

test('I1', 'STAFF 默认看板 200：结构完整、默认最近 30 天、基本恒等式成立', async () => {
  const r = await request('GET', '/admin/dashboard', { token: tokenOf('staff1'), expected: 200, label: 'STAFF 默认看板' });
  const d = r.data;
  assert(d && d.filters && d.overview, '看板应返回 filters/overview');
  assertEq(d.filters.communityId, null, '默认 filters.communityId 应为 null');
  assertEq(d.filters.endDate, TODAY, '默认 endDate 应为今天');
  assertEq(d.filters.startDate, addDays(TODAY, -29), '默认 startDate 应为今天往前 29 天（最近 30 天）');
  for (const key of ['repairTrend', 'appealTrend', 'repairStatusDistribution', 'appealStatusDistribution', 'feeCollectionByPeriod', 'feeStatusDistribution', 'feeTypeDistribution', 'announcementByCommunity', 'repairByCommunity', 'appealByCommunity', 'feeByCommunity']) {
    assert(Array.isArray(d[key]), `看板字段 ${key} 应为数组`);
  }
  assertEq(d.repairTrend.length, 30, '默认看板 repairTrend 应覆盖 30 天');
  assertEq(d.appealTrend.length, 30, '默认看板 appealTrend 应覆盖 30 天');
  const ov = d.overview;
  assertEq(ov.repairTotal, ov.repairOpen + ov.repairEvaluated, 'repairTotal = repairOpen + repairEvaluated');
  assertEq(ov.appealTotal, ov.appealOpen + ov.appealCompleted, 'appealTotal = appealOpen + appealCompleted');
  assertEq(cents(ov.billAmountTotal), cents(ov.billAmountPaid) + cents(ov.billAmountUnpaid), 'billAmountTotal = billAmountPaid + billAmountUnpaid');
  assertEq(ov.fundBalanced, true, '看板 fundBalanced 应为 true');
  assertEq(cents(ov.fundDepositTotal) - cents(ov.fundExpenditureTotal), cents(ov.fundBalance), 'fundDepositTotal - fundExpenditureTotal = fundBalance');
});

test('I2', '全量看板（范围覆盖目标账期）：overview 与原始列表逐项一致', async () => {
  const r = await request('GET', `/admin/dashboard?startDate=${RANGE_START}&endDate=${TODAY}`, { token: tokenOf('admin'), expected: 200, label: 'ADMIN 全量看板' });
  T.dashboard = r.data;
  const d = r.data;
  const ov = d.overview;
  assertEq(d.filters.startDate, RANGE_START, 'filters.startDate 回显');
  assertEq(d.filters.endDate, TODAY, 'filters.endDate 回显');
  assertEq(d.filters.communityId, null, 'filters.communityId 应为 null');

  const repairs = (await fetchAllPages('admin', '/repairs')).list.filter((x) => {
    const day = String(x.createdAt || '').slice(0, 10);
    return day >= RANGE_START && day <= TODAY;
  });
  const appeals = (await fetchAllPages('admin', '/appeals')).list.filter((x) => {
    const day = String(x.createdAt || '').slice(0, 10);
    return day >= RANGE_START && day <= TODAY;
  });
  const bills = (await fetchAllPages('admin', '/bills')).list.filter((b) => b.period >= TARGET_PERIOD && b.period <= CURRENT_PERIOD);
  const anns = (await fetchAllPages('admin', '/announcements')).list.filter((x) => {
    const day = String(x.createdAt || '').slice(0, 10);
    return day >= RANGE_START && day <= TODAY;
  });

  assertEq(ov.repairTotal, repairs.length, 'overview.repairTotal 应等于范围内报修数');
  assertEq(ov.repairEvaluated, repairs.filter((x) => x.status === 'EVALUATED').length, 'overview.repairEvaluated');
  assertEq(ov.repairOpen, ov.repairTotal - ov.repairEvaluated, 'repairOpen = total - evaluated');
  assertEq(ov.repairOverdue, repairs.filter((x) => x.overdue === true).length, 'overview.repairOverdue 应等于列表 overdue 数');
  const scored = repairs.filter((x) => typeof x.evaluationScore === 'number');
  const avgScore = scored.length ? round2(scored.reduce((s, x) => s + x.evaluationScore, 0) / scored.length) : 0;
  assertMoney(ov.avgEvaluationScore, avgScore, 'avgEvaluationScore 应为有评分工单均值');
  assertEq(ov.appealTotal, appeals.length, 'overview.appealTotal 应等于范围内诉求数');
  assertEq(ov.appealCompleted, appeals.filter((x) => x.status === 'COMPLETED').length, 'overview.appealCompleted');
  assertEq(ov.appealOpen, ov.appealTotal - ov.appealCompleted, 'appealOpen = total - completed');
  assertEq(ov.appealSuperviseTotal, sumBy(appeals, (x) => x.superviseCount), 'appealSuperviseTotal 应为 superviseCount 合计');

  assertEq(ov.billTotal, bills.length, 'overview.billTotal 应等于范围内账单数');
  assertEq(cents(ov.billAmountTotal), centsSum(bills, (x) => x.amount), 'overview.billAmountTotal 应等于列表金额合计');
  assertEq(cents(ov.billAmountPaid), centsSum(bills.filter((x) => x.status === 'PAID'), (x) => x.amount), 'overview.billAmountPaid 应等于 PAID 金额合计');
  assertEq(ov.billAmountUnpaid, round2((cents(ov.billAmountTotal) - cents(ov.billAmountPaid)) / 100), 'billAmountUnpaid = total - paid');
  assertEq(cents(ov.billAmountTotal), cents(ov.billAmountPaid) + cents(ov.billAmountUnpaid), 'billAmountTotal = paid + unpaid');
  const rateCents = cents(ov.billAmountTotal) === 0 ? 0 : Math.round(cents(ov.billAmountPaid) * 10000 / cents(ov.billAmountTotal));
  assertEq(cents(ov.collectionRate), rateCents, 'collectionRate = paid / total * 100（四舍五入 2 位）');
  assertEq(ov.overdueBillCount, bills.filter((x) => x.status === 'OVERDUE').length, 'overdueBillCount');
  assertEq(cents(ov.overdueAmount), centsSum(bills.filter((x) => x.status === 'OVERDUE'), (x) => x.amount), 'overdueAmount');
  assertEq(ov.announcementTotal, anns.length, 'announcementTotal 应等于范围内公告数');
  assertEq(ov.announcementPublished, anns.filter((x) => x.status === 'PUBLISHED').length, 'announcementPublished');
  assertEq(ov.announcementViewTotal, sumBy(anns, (x) => x.viewCount), 'announcementViewTotal 应等于公告 viewCount 合计');

  const fund = await publicFund();
  assertEq(cents(ov.fundDepositTotal), cents(fund.summary.depositTotal), 'fundDepositTotal 应等于基金公示 depositTotal');
  assertEq(cents(ov.fundExpenditureTotal), cents(fund.summary.expenditureTotal), 'fundExpenditureTotal 应等于基金公示 expenditureTotal');
  assertEq(cents(ov.fundBalance), cents(fund.summary.balance), 'fundBalance 应等于基金公示 balance');
  assertEq(ov.fundBalanced, true, 'fundBalanced 应为 true');
  assertEq(ov.fundBalanced, fund.summary.balanced, 'fundBalanced 应与基金公示一致');

  T.dashboardSource = { repairs, appeals, bills, anns, fund };
});

test('I3', '看板分布 / 趋势 / 账期聚合与 overview 恒等（含空状态容忍）', async () => {
  const d = need(T.dashboard, 'dashboard');
  const ov = d.overview;
  const src = need(T.dashboardSource, 'dashboardSource');

  assertEq(sumBy(d.repairStatusDistribution, (x) => x.count), ov.repairTotal, '报修状态分布合计 = repairTotal');
  assertEq(sumBy(d.repairCategoryDistribution, (x) => x.count), ov.repairTotal, '报修分类分布合计 = repairTotal');
  assertEq(sumBy(d.appealStatusDistribution, (x) => x.count), ov.appealTotal, '诉求状态分布合计 = appealTotal');
  assertEq(sumBy(d.appealTypeDistribution, (x) => x.count), ov.appealTotal, '诉求类型分布合计 = appealTotal');
  assertEq(sumBy(d.feeStatusDistribution, (x) => x.count), ov.billTotal, '费用状态分布数量合计 = billTotal');
  assertEq(centsSum(d.feeStatusDistribution, (x) => x.amount), cents(ov.billAmountTotal), '费用状态分布金额合计 = billAmountTotal');
  assertEq(sumBy(d.feeTypeDistribution, (x) => x.count), ov.billTotal, '费用类型分布数量合计 = billTotal');
  assertEq(centsSum(d.feeTypeDistribution, (x) => x.amount), cents(ov.billAmountTotal), '费用类型分布金额合计 = billAmountTotal');
  assertAll(d.repairStatusDistribution, (x) => x.status && x.label && x.count > 0, '状态分布应仅含 count>0 且有中文 label');
  assertAll(d.repairStatusDistribution, (x) => typeof x.count === 'number', '状态分布 count 应为数字');

  // 趋势：日期范围连续升序，created 合计 = total
  for (const [trend, total, label] of [[d.repairTrend, ov.repairTotal, '报修趋势'], [d.appealTrend, ov.appealTotal, '诉求趋势']]) {
    assertEq(trend.length, inclusiveDays(RANGE_START, TODAY), `${label} 应覆盖范围内每一天`);
    assertEq(trend[0].date, RANGE_START, `${label} 首日`);
    assertEq(trend[trend.length - 1].date, TODAY, `${label} 末日`);
    assertEq(sumBy(trend, (x) => x.created), total, `${label} created 合计应等于 total`);
    for (let i = 1; i < trend.length; i++) {
      if (!(trend[i - 1].date < trend[i].date)) fail(`${label} 应按日期升序`);
    }
  }
  const repairCompletedExpected = src.repairs.filter((x) => {
    const day = String(x.completedAt || '').slice(0, 10);
    return day >= RANGE_START && day <= TODAY;
  }).length;
  assertEq(sumBy(d.repairTrend, (x) => x.completed), repairCompletedExpected, '报修趋势 completed 合计应等于范围内 completedAt 数');
  const appealCompletedExpected = src.appeals.filter((x) => {
    const day = String(x.completedAt || '').slice(0, 10);
    return day >= RANGE_START && day <= TODAY;
  }).length;
  assertEq(sumBy(d.appealTrend, (x) => x.completed), appealCompletedExpected, '诉求趋势 completed 合计应等于范围内 completedAt 数');

  // 账期费用
  const periods = d.feeCollectionByPeriod.map((x) => x.period);
  assertJsonEq(periods, periods.slice().sort(), 'feeCollectionByPeriod 应按 period 升序');
  assertEq(sumBy(d.feeCollectionByPeriod, (x) => x.billCount), ov.billTotal, '账期费用 billCount 合计 = billTotal');
  assertEq(centsSum(d.feeCollectionByPeriod, (x) => x.totalAmount), cents(ov.billAmountTotal), '账期费用 totalAmount 合计 = billAmountTotal');
  assertEq(centsSum(d.feeCollectionByPeriod, (x) => x.paidAmount), cents(ov.billAmountPaid), '账期费用 paidAmount 合计 = billAmountPaid');
  assertEq(centsSum(d.feeCollectionByPeriod, (x) => x.unpaidAmount), cents(ov.billAmountUnpaid), '账期费用 unpaidAmount 合计 = billAmountUnpaid');
  for (const p of d.feeCollectionByPeriod) {
    assertEq(cents(p.unpaidAmount), cents(p.totalAmount) - cents(p.paidAmount), `账期 ${p.period} unpaidAmount = total - paid`);
    const expectedRate = cents(p.totalAmount) === 0 ? 0 : Math.round(cents(p.paidAmount) * 10000 / cents(p.totalAmount));
    assertEq(cents(p.collectionRate), expectedRate, `账期 ${p.period} collectionRate`);
    const expected = src.bills.filter((b) => b.period === p.period);
    assertEq(p.billCount, expected.length, `账期 ${p.period} billCount`);
    assertEq(cents(p.totalAmount), centsSum(expected, (b) => b.amount), `账期 ${p.period} totalAmount`);
  }
  const expectedPeriods = [...new Set(src.bills.map((b) => b.period))].sort();
  assertJsonEq(periods, expectedPeriods, 'feeCollectionByPeriod 应覆盖范围内全部账期');
});

test('I4', '全量按小区数组之和 = overview；byCommunity 覆盖全部 2 个小区', async () => {
  const d = need(T.dashboard, 'dashboard');
  const ov = d.overview;

  assertEq(d.repairByCommunity.length, 2, 'repairByCommunity 应覆盖 2 个小区');
  assertEq(sumBy(d.repairByCommunity, (x) => x.total), ov.repairTotal, 'repairByCommunity total 之和 = repairTotal');
  assertEq(sumBy(d.repairByCommunity, (x) => x.open), ov.repairOpen, 'repairByCommunity open 之和 = repairOpen');
  assertEq(sumBy(d.repairByCommunity, (x) => x.evaluated), ov.repairEvaluated, 'repairByCommunity evaluated 之和 = repairEvaluated');
  assertEq(sumBy(d.repairByCommunity, (x) => x.overdue), ov.repairOverdue, 'repairByCommunity overdue 之和 = repairOverdue');

  assertEq(d.appealByCommunity.length, 2, 'appealByCommunity 应覆盖 2 个小区');
  assertEq(sumBy(d.appealByCommunity, (x) => x.total), ov.appealTotal, 'appealByCommunity total 之和 = appealTotal');
  assertEq(sumBy(d.appealByCommunity, (x) => x.open), ov.appealOpen, 'appealByCommunity open 之和 = appealOpen');
  assertEq(sumBy(d.appealByCommunity, (x) => x.completed), ov.appealCompleted, 'appealByCommunity completed 之和 = appealCompleted');

  assertEq(d.feeByCommunity.length, 2, 'feeByCommunity 应覆盖 2 个小区');
  assertEq(sumBy(d.feeByCommunity, (x) => x.billCount), ov.billTotal, 'feeByCommunity billCount 之和 = billTotal');
  assertEq(centsSum(d.feeByCommunity, (x) => x.totalAmount), cents(ov.billAmountTotal), 'feeByCommunity totalAmount 之和 = billAmountTotal');
  assertEq(centsSum(d.feeByCommunity, (x) => x.paidAmount), cents(ov.billAmountPaid), 'feeByCommunity paidAmount 之和 = billAmountPaid');
  assertEq(centsSum(d.feeByCommunity, (x) => x.unpaidAmount), cents(ov.billAmountUnpaid), 'feeByCommunity unpaidAmount 之和 = billAmountUnpaid');
  assertEq(sumBy(d.feeByCommunity, (x) => x.overdueCount), ov.overdueBillCount, 'feeByCommunity overdueCount 之和 = overdueBillCount');

  assertEq(d.announcementByCommunity.length, 2, 'announcementByCommunity 应覆盖 2 个小区');
  assertEq(sumBy(d.announcementByCommunity, (x) => x.total), ov.announcementTotal, 'announcementByCommunity total 之和 = announcementTotal');
  assertEq(sumBy(d.announcementByCommunity, (x) => x.published), ov.announcementPublished, 'announcementByCommunity published 之和 = announcementPublished');
  assertEq(sumBy(d.announcementByCommunity, (x) => x.viewCount), ov.announcementViewTotal, 'announcementByCommunity viewCount 之和 = announcementViewTotal');

  assertJsonEq(d.repairByCommunity.map((x) => x.communityId).sort((a, b) => a - b), [1, 2], 'repairByCommunity 小区 id');
  assertJsonEq(d.appealByCommunity.map((x) => x.communityId).sort((a, b) => a - b), [1, 2], 'appealByCommunity 小区 id');
  assertAll(d.repairByCommunity, (x) => x.communityName && typeof x.communityName === 'string', 'repairByCommunity 应有 communityName');
});

test('I5', 'communityId=1 过滤：分小区数组仅含小区 1，overview 与全量中小区 1 的条目一致', async () => {
  const full = need(T.dashboard, 'dashboard');
  const r = await request('GET', `/admin/dashboard?communityId=1&startDate=${RANGE_START}&endDate=${TODAY}`, {
    token: tokenOf('staff1'), expected: 200, label: 'communityId=1 看板',
  });
  const f = r.data;
  const ov = f.overview;
  assertEq(f.filters.communityId, 1, 'filters.communityId 回显 1');
  assertEq(ov.communityCount, 1, 'communityId=1 时 communityCount=1');
  assertEq(ov.buildingCount, 3, 'communityId=1 时 buildingCount=3');
  assertEq(ov.roomCount, 7, 'communityId=1 时 roomCount=7');
  for (const [key, label] of [['repairByCommunity', '报修'], ['appealByCommunity', '诉求'], ['feeByCommunity', '费用'], ['announcementByCommunity', '公告']]) {
    assertEq(f[key].length, 1, `${label} byCommunity 应只含小区 1`);
    assertEq(f[key][0].communityId, 1, `${label} byCommunity[0].communityId`);
  }
  const rf = full.repairByCommunity.find((x) => x.communityId === 1);
  assertEq(ov.repairTotal, rf.total, 'communityId=1 repairTotal 应等于全量中小区 1 条目');
  assertEq(ov.repairOpen, rf.open, 'communityId=1 repairOpen 应等于全量中小区 1 条目');
  assertEq(ov.repairEvaluated, rf.evaluated, 'communityId=1 repairEvaluated 应等于全量中小区 1 条目');
  assertEq(ov.repairOverdue, rf.overdue, 'communityId=1 repairOverdue 应等于全量中小区 1 条目');
  assertEq(ov.repairTotal, f.repairByCommunity[0].total, 'communityId=1 overview 与分小区条目 total 一致');

  const af = full.appealByCommunity.find((x) => x.communityId === 1);
  assertEq(ov.appealTotal, af.total, 'communityId=1 appealTotal 应等于全量中小区 1 条目');
  assertEq(ov.appealOpen, af.open, 'communityId=1 appealOpen 应等于全量中小区 1 条目');
  assertEq(ov.appealCompleted, af.completed, 'communityId=1 appealCompleted 应等于全量中小区 1 条目');

  const ff = full.feeByCommunity.find((x) => x.communityId === 1);
  assertEq(ov.billTotal, ff.billCount, 'communityId=1 billTotal 应等于全量中小区 1 条目');
  assertEq(cents(ov.billAmountTotal), cents(ff.totalAmount), 'communityId=1 billAmountTotal 与小区条目一致');
  assertEq(cents(ov.billAmountPaid), cents(ff.paidAmount), 'communityId=1 billAmountPaid 与小区条目一致');
  assertEq(cents(ov.billAmountUnpaid), cents(ff.unpaidAmount), 'communityId=1 billAmountUnpaid 与小区条目一致');
  assertEq(ov.overdueBillCount, ff.overdueCount, 'communityId=1 overdueBillCount 与小区条目一致');

  const anf = full.announcementByCommunity.find((x) => x.communityId === 1);
  assertEq(ov.announcementTotal, anf.total, 'communityId=1 announcementTotal 应等于全量中小区 1 条目');
  assertEq(ov.announcementPublished, anf.published, 'communityId=1 announcementPublished 与小区条目一致');
  assertEq(ov.announcementViewTotal, anf.viewCount, 'communityId=1 announcementViewTotal 与小区条目一致');

  const fundC1 = await publicFund('?communityId=1');
  assertEq(cents(ov.fundDepositTotal), cents(fundC1.summary.depositTotal), 'communityId=1 fundDepositTotal 应等于基金公示 c1 汇总');
  assertEq(cents(ov.fundExpenditureTotal), cents(fundC1.summary.expenditureTotal), 'communityId=1 fundExpenditureTotal');
  assertEq(cents(ov.fundBalance), cents(fundC1.summary.balance), 'communityId=1 fundBalance');
  assertEq(ov.fundBalanced, true, 'communityId=1 fundBalanced 应为 true');
});

test('I6', '看板日期参数校验：非法日期 / start>end / 跨度>366 天 → 400；OWNER → 403', async () => {
  const paths = [
    `/admin/dashboard?startDate=not-a-date&endDate=${TODAY}`,
    `/admin/dashboard?startDate=2026-13-40&endDate=${TODAY}`,
    `/admin/dashboard?startDate=${TODAY}&endDate=${YESTERDAY}`,
    `/admin/dashboard?startDate=${LONG_AGO}&endDate=${TODAY}`,
  ];
  for (const path of paths) {
    await request('GET', path, { token: tokenOf('staff1'), expected: 400, label: `非法看板参数 ${path}` });
  }
  await request('GET', '/admin/dashboard', { token: tokenOf('owner1'), expected: 403, label: 'OWNER 访问看板' });
});

test('I7', '看板基础量：小区/楼栋/房屋/业主数；communityId=1 与 communityId=2 总和 = 全量', async () => {
  const full = need(T.dashboard, 'dashboard');
  const ov = full.overview;
  assertEq(ov.communityCount, 2, 'communityCount');
  assertEq(ov.buildingCount, 5, 'buildingCount');
  assertEq(ov.roomCount, 10, 'roomCount');
  assertEq(ov.ownerCount, 3, 'ownerCount（3 个 OWNER 种子账号）');
  const r2 = await request('GET', `/admin/dashboard?communityId=2&startDate=${RANGE_START}&endDate=${TODAY}`, {
    token: tokenOf('admin'), expected: 200, label: 'communityId=2 看板',
  });
  const o2 = r2.data.overview;
  assertEq(o2.communityCount, 1, 'communityId=2 communityCount');
  assertEq(o2.buildingCount, 2, 'communityId=2 buildingCount');
  assertEq(o2.roomCount, 3, 'communityId=2 roomCount');
  assertEq(o2.ownerCount + 2, ov.ownerCount, 'community1 ownerCount（2）+ community2 ownerCount（1）= ownerCount');
  assertEq(o2.repairTotal + full.repairByCommunity.find((x) => x.communityId === 1).total, ov.repairTotal, '两小区报修数之和 = 全量');
  assertEq(o2.billTotal + full.feeByCommunity.find((x) => x.communityId === 1).billCount, ov.billTotal, '两小区账单数之和 = 全量');
});

// ===========================================================================
// J. 基础安全 / 分页 / 错误包装
// ===========================================================================
section('J', '基础安全与分页');

test('J1', '健康检查公开且包装正确；/actuator/health 公开可用', async () => {
  const h = await request('GET', '/health', { expected: 200, label: '健康检查（公开）' });
  assertEq(h.json.code, 0, '健康检查 code');
  assertEq(h.json.message, 'success', '健康检查 message');
  assertEq(h.data.status, 'UP', '健康检查 data.status');
  assertEq(h.data.service, 'property-services', '健康检查 data.service');
  assert(h.data.time, '健康检查 data.time 应非空');
  assertEq(typeof h.json.timestamp, 'number', '健康检查 timestamp 类型');

  // /actuator/health 位于根路径（不在 /api 下），按 docs/API.md 第 13 节应为公开。
  const rootBase = BASE.replace(/\/api$/, '');
  let actRes;
  try {
    actRes = await fetch(`${rootBase}/actuator/health`);
  } catch (e) {
    fail(`actuator 健康检查请求失败：${e.message}`);
  }
  assertEq(actRes.status, 200, 'actuator 健康检查 HTTP（公开，不应 401）');
  let actJson = null;
  try { actJson = await actRes.json(); } catch { /* 下面断言失败 */ }
  assert(actJson && actJson.status === 'UP', `actuator health 应返回 status=UP，实际 ${fmt(actJson)}`);
});

test('J2', '不存在资源 → 404（读 & 写），且响应 code=404', async () => {
  for (const [path, label] of [['/repairs/999999', '报修'], ['/appeals/999999', '诉求'], ['/bills/999999', '账单'], ['/announcements/999999', '公告']]) {
    const r = await request('GET', path, { token: tokenOf('admin'), expected: 404, label: `不存在的${label}` });
    assertEq(r.json.code, 404, `不存在${label} code`);
  }
  await request('POST', '/admin/repairs/999999/escalate', { token: tokenOf('admin'), body: { reason: 'x' }, expected: 404, label: '升级不存在工单' });
  await request('POST', '/bills/999999/pay', { token: tokenOf('admin'), body: { payMethod: 'WECHAT' }, expected: 404, label: '支付不存在账单' });
  await request('GET', '/fund/deposits?keyword=__no_such_deposit__', { token: tokenOf('staff1'), expected: 200, label: '空结果基金缴存查询' });
});

test('J3', '非法 JSON / 空请求体 / 缺必填字段 → 400 且包装正确', async () => {
  const bad = await request('POST', '/auth/login', {
    rawBody: '{"username":', headers: { 'Content-Type': 'application/json' }, expected: 400, label: '非法 JSON 登录请求',
  });
  assert(typeof bad.json.message === 'string' && bad.json.message.length > 0, '非法 JSON 应返回可读 message');
  await request('POST', '/auth/login', { rawBody: '', headers: { 'Content-Type': 'application/json' }, expected: 400, label: '空请求体登录' });
  await request('POST', '/auth/login', { body: {}, expected: 400, label: '缺必填登录字段' });
  await request('POST', '/repairs', { token: tokenOf('owner1'), body: {}, expected: 400, label: '空报修请求' });
  await request('POST', '/appeals', { token: tokenOf('owner1'), body: {}, expected: 400, label: '空诉求请求' });
});

test('J4', '业务校验 400：非法缴费方式（账单状态不变）、非法分页参数类型', async () => {
  const bill = need(S.billParking1, 'billParking1');
  const before = await request('GET', `/bills/${bill.id}`, { token: tokenOf('owner1'), expected: 200, label: '非法缴费前读取账单' });
  assertEq(before.data.status, 'OVERDUE', '非法缴费前账单应为 OVERDUE');
  const r = await request('POST', `/bills/${bill.id}/pay`, {
    token: tokenOf('owner1'), body: { payMethod: 'CASH' }, expected: 400, label: '非法缴费方式 CASH',
  });
  assert(String(r.json.message).includes('缴费方式'), `非法缴费方式提示应含「缴费方式」，实际 ${fmt(r.json.message)}`);
  const after = await request('GET', `/bills/${bill.id}`, { token: tokenOf('owner1'), expected: 200, label: '非法缴费后读取账单' });
  assertEq(after.data.status, 'OVERDUE', '非法缴费方式后账单状态应不变');
  assertEq(after.data.payment, null, '非法缴费方式后不应生成 payment');

  await request('GET', '/bills?size=abc', { token: tokenOf('admin'), expected: 400, label: '非法 size 参数类型' });
  await request('GET', '/repairs?page=abc', { token: tokenOf('admin'), expected: 400, label: '非法 page 参数类型' });
});

test('J5', '列表分页 page/size 正常：不重叠、pages 正确、size 上限 100、越界页为空', async () => {
  const p1 = await request('GET', '/bills?page=1&size=5', { token: tokenOf('admin'), expected: 200, label: '账单分页第 1 页' });
  const total = p1.data.total;
  assert(total >= 30, `账单总数应 >=30（种子20 + 目标账期10），实际 ${total}`);
  assertEq(p1.data.page, 1, 'page=1');
  assertEq(p1.data.size, 5, 'size=5');
  assertEq(p1.data.list.length, 5, 'page1 返回 5 条');
  assertEq(p1.data.pages, Math.ceil(total / 5), 'pages 计算');

  const p2 = await request('GET', '/bills?page=2&size=5', { token: tokenOf('admin'), expected: 200, label: '账单分页第 2 页' });
  assertEq(p2.data.page, 2, 'page=2');
  assertEq(p2.data.list.length, 5, 'page2 返回 5 条');
  const ids1 = new Set(p1.data.list.map((b) => b.id));
  assert(!p2.data.list.some((b) => ids1.has(b.id)), '第 1/2 页账单不应重复');

  const cap = await request('GET', '/bills?page=1&size=1000', { token: tokenOf('admin'), expected: 200, label: '账单 size=1000 上限' });
  assertEq(cap.data.size, 100, 'size 上限应为 100');
  assertEq(cap.data.list.length, Math.min(100, total), 'size=1000 时 list 长度应 <=100 且取满');
  assertEq(cap.data.pages, Math.ceil(total / 100), 'size=1000 时 pages 按 100 计算');

  const far = await request('GET', '/bills?page=99&size=100', { token: tokenOf('admin'), expected: 200, label: '越界页账单' });
  assertEq(far.data.list.length, 0, '越界页 list 应为空');
  assertEq(far.data.total, total, '越界页 total 仍应为全量');

  const repairsCap = await request('GET', '/repairs?page=1&size=1000', { token: tokenOf('admin'), expected: 200, label: '报修 size=1000 上限' });
  assertEq(repairsCap.data.size, 100, '报修列表 size 上限应为 100');
  const notifCap = await request('GET', '/notifications?page=1&size=1000', { token: tokenOf('admin'), expected: 200, label: '通知 size=1000 上限' });
  assertEq(notifCap.data.size, 100, '通知列表 size 上限应为 100');
});

test('J6', '全流程并发/重复保护复核：并发缴费账单最终仅 1 笔 payment 且状态 PAID', async () => {
  const bill = need(S.billRoom6, 'billRoom6');
  const d = await request('GET', `/bills/${bill.id}`, { token: tokenOf('admin'), expected: 200, label: '并发保护复核账单' });
  assertEq(d.data.status, 'PAID', '并发保护复核 status');
  assertEq(d.data.payment.id, need(S.concurrentPayId, 'concurrentPayId'), '并发保护复核 payment id');
  const payments = await fetchAllPages('admin', '/payments', { period: TARGET_PERIOD });
  assertEq(payments.list.filter((p) => p.billId === bill.id).length, 1, '同一账单最终应仅 1 笔 payment');
  assertEq(cents(d.data.amount), cents(d.data.payment.amount), '账单金额与缴费金额一致');
});

// ===========================================================================
// 运行器
// ===========================================================================
async function preflight() {
  try {
    const res = await fetch(`${BASE}/health`);
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const j = await res.json();
    if (j.code !== 0 || !j.data || j.data.status !== 'UP') throw new Error(`health 响应异常: ${fmt(j, 200)}`);
  } catch (e) {
    console.error(`\n[预检失败] 无法连接验收后端 ${BASE}：${e.message}`);
    console.error('请先运行 bash scripts/acceptance-api.sh（自动启动独立验收后端），或通过 API_BASE 指定已启动的验收后端。\n');
    process.exit(2);
  }
}

function printFailures(failures) {
  console.log('\n' + '─'.repeat(72));
  console.log('失败明细（步骤 / 期望 / 实际）');
  console.log('─'.repeat(72));
  for (const f of failures) {
    console.log(`\n✗ ${f.id} ${f.title}`);
    for (const line of String(f.message).split('\n')) console.log(`    ${line}`);
  }
}

async function main() {
  console.log('═'.repeat(72));
  console.log('小区物业便民服务系统 · 跨模块 API 验收测试（真实 HTTP）');
  console.log('═'.repeat(72));
  console.log(`目标后端 : ${BASE}`);
  console.log(`运行标识 : ${RUN_ID}`);
  console.log(`上海日期 : ${TODAY}（当前账期 ${CURRENT_PERIOD}；目标历史账期 ${TARGET_PERIOD}；未来账期 ${NEXT_PERIOD}）`);
  console.log(`数据范围 : ${RANGE_START} → ${TODAY}（用于 Dashboard 全量一致性）`);
  console.log(`用例数量 : ${cases.length}\n`);

  await preflight();

  const results = [];
  let lastSection = '';
  const failures = [];
  let passed = 0;
  let failed = 0;
  const t0 = Date.now();

  for (const c of cases) {
    if (c.secId !== lastSection) {
      console.log(`\n[${c.secId}] ${c.secTitle}`);
      lastSection = c.secId;
    }
    const start = Date.now();
    process.stdout.write(`  ${c.id.padEnd(4)} ${c.title} ... `);
    try {
      await c.fn();
      console.log(`✓ (${Date.now() - start}ms)`);
      passed++;
      results.push({ id: c.id, ok: true });
    } catch (e) {
      console.log('✗');
      failed++;
      const message = e instanceof CheckError ? e.message : (e && e.stack ? e.stack : String(e));
      results.push({ id: c.id, ok: false, message });
      failures.push({ id: c.id, title: c.title, message });
    }
  }
  const elapsed = ((Date.now() - t0) / 1000).toFixed(1);

  if (failures.length) {
    printFailures(failures);
  }

  console.log('\n' + '═'.repeat(72));
  console.log('验收结果');
  console.log('═'.repeat(72));
  console.log(`场景通过 : ${passed} / ${cases.length}（失败 ${failed}）`);
  console.log(`断言     : ${assertions} 条（失败 ${failedAssertions}）`);
  console.log(`响应包装 : 校验 ${envelopeChecks} 次`);
  console.log(`HTTP 请求: ${requestCount} 次（另并发原始请求 ${rawRequestCount} 次）`);
  console.log(`耗时     : ${elapsed}s`);
  console.log(`运行标识 : ${RUN_ID}`);
  if (failed === 0) {
    console.log('\n✅ 全部验收场景通过');
  } else {
    console.log(`\n❌ 验收失败：${failed} 个场景未通过，请查看上方失败明细`);
  }
  console.log('═'.repeat(72));
  process.exitCode = failed === 0 ? 0 : 1;
}

await main();
