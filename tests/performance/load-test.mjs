#!/usr/bin/env node
/**
 * 小区物业便民服务系统 · 500 并发用户操作压测（零依赖，Node 18+）
 *
 * 模拟 500 个并发虚拟用户（业主 70% / 物业 25% / 管理员 5%），在持续时间内按真实页面接口组合循环请求，
 * 统计吞吐、错误率、整体与分接口延迟分位（p50/p90/p95/p97.5/p99/max）。
 *
 * 用法：
 *   BASE_URL=http://127.0.0.1:8080/api node tests/performance/load-test.mjs
 *   BASE_URL=http://127.0.0.1:18081/api CONCURRENCY=500 DURATION_SECONDS=60 THINK_MS=120 node tests/performance/load-test.mjs
 *
 * 环境变量：
 *   BASE_URL            默认 http://127.0.0.1:8080/api
 *   CONCURRENCY         并发虚拟用户数，默认 500
 *   DURATION_SECONDS    正式压测时长（秒），默认 60
 *   WARMUP_SECONDS      预热时长（秒），默认 8
 *   THINK_MS            每次请求后的平均思考时间（毫秒），默认 120（±40% 随机抖动）
 *   OWNER_RATIO/STAFF_RATIO/ADMIN_RATIO  角色占比，默认 0.70/0.25/0.05
 *   OUTPUT_DIR          结果输出目录，默认 tests/performance/results
 *   SKIP_LOGIN_AUDIT    不适用；登录仅 3 次（每角色/每账号一次），用于获取 token
 *
 * 说明：压测数据可指向独立的性能测试库/后端（建议 property_services_perf，端口 18081），
 * 避免污染演示库；本脚本仅执行只读查询（登录与 GET），不产生业务写入。
 */
import http from 'node:http';
import https from 'node:https';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '../..');

const BASE_URL = (process.env.BASE_URL || 'http://127.0.0.1:8080/api').replace(/\/$/, '');
const CONCURRENCY = intEnv('CONCURRENCY', 500);
const DURATION_SECONDS = intEnv('DURATION_SECONDS', 60);
const WARMUP_SECONDS = intEnv('WARMUP_SECONDS', 8);
const THINK_MS = intEnv('THINK_MS', 120);
const OWNER_RATIO = floatEnv('OWNER_RATIO', 0.70);
const STAFF_RATIO = floatEnv('STAFF_RATIO', 0.25);
const ADMIN_RATIO = floatEnv('ADMIN_RATIO', 0.05);
const OUTPUT_DIR = process.env.OUTPUT_DIR || path.join(__dirname, 'results');
const THINK_JITTER = 0.4;

function intEnv(name, fallback) {
  const v = parseInt(process.env[name] || '', 10);
  return Number.isFinite(v) && v > 0 ? v : fallback;
}
function floatEnv(name, fallback) {
  const v = parseFloat(process.env[name] || '');
  return Number.isFinite(v) && v >= 0 ? v : fallback;
}

const isHttps = BASE_URL.startsWith('https://');
const transport = isHttps ? https : http;
const agent = new transport.Agent({
  keepAlive: true,
  keepAliveMsecs: 30_000,
  maxSockets: Math.max(CONCURRENCY * 2, 200),
  maxFreeSockets: Math.max(CONCURRENCY, 100),
});

function request(method, route, token, body) {
  const url = new URL(BASE_URL + route);
  const payload = body == null ? null : Buffer.from(JSON.stringify(body));
  const started = process.hrtime.bigint();
  return new Promise((resolve) => {
    const req = transport.request(
      {
        protocol: url.protocol,
        hostname: url.hostname,
        port: url.port || (isHttps ? 443 : 80),
        path: url.pathname + url.search,
        method,
        agent,
        headers: {
          Accept: 'application/json',
          ...(payload ? { 'Content-Type': 'application/json', 'Content-Length': payload.length } : {}),
          ...(token ? { Authorization: `Bearer ${token}` } : {}),
        },
        timeout: 15000,
      },
      (res) => {
        let data = '';
        res.setEncoding('utf8');
        res.on('data', (chunk) => { data += chunk; });
        res.on('end', () => {
          const ms = Number(process.hrtime.bigint() - started) / 1e6;
          let json = null;
          try { json = JSON.parse(data); } catch { /* non-json */ }
          resolve({ status: res.statusCode, ms, json, raw: data, error: null });
        });
      },
    );
    req.on('timeout', () => { req.destroy(new Error('timeout 15000ms')); });
    req.on('error', (err) => {
      const ms = Number(process.hrtime.bigint() - started) / 1e6;
      resolve({ status: 0, ms, json: null, raw: '', error: err.message });
    });
    if (payload) req.write(payload);
    req.end();
  });
}

async function login(username) {
  const res = await request('POST', '/auth/login', null, { username, password: 'Prop@123' });
  if (res.status !== 200 || !res.json || res.json.code !== 0) {
    throw new Error(`登录 ${username} 失败: HTTP ${res.status} ${res.raw.slice(0, 200)}`);
  }
  return res.json.data.token;
}

function pickWeighted(items) {
  const total = items.reduce((sum, item) => sum + item.weight, 0);
  let r = Math.random() * total;
  for (const item of items) {
    r -= item.weight;
    if (r <= 0) return item;
  }
  return items[items.length - 1];
}

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

function thinkDelay() {
  if (THINK_MS <= 0) return 0;
  const factor = 1 + (Math.random() * 2 - 1) * THINK_JITTER;
  return Math.max(0, Math.round(THINK_MS * factor));
}

function percentile(sorted, p) {
  if (!sorted.length) return 0;
  const idx = Math.min(sorted.length - 1, Math.ceil((p / 100) * sorted.length) - 1);
  return sorted[Math.max(0, idx)];
}

function round(n, digits = 2) {
  return Number.isFinite(n) ? Number(n.toFixed(digits)) : 0;
}

function summarizeEndpoint(rows) {
  const latencies = rows.latencies.slice().sort((a, b) => a - b);
  const errors = rows.errors;
  return {
    endpoint: rows.endpoint,
    count: rows.count,
    errors,
    errorRatePct: rows.count ? round((errors / rows.count) * 100, 2) : 0,
    p50Ms: round(percentile(latencies, 50)),
    p90Ms: round(percentile(latencies, 90)),
    p95Ms: round(percentile(latencies, 95)),
    p97_5Ms: round(percentile(latencies, 97.5)),
    p99Ms: round(percentile(latencies, 99)),
    maxMs: round(latencies[latencies.length - 1] || 0),
    avgMs: round(latencies.reduce((a, b) => a + b, 0) / (latencies.length || 1)),
  };
}

async function main() {
  console.log(`[load] target=${BASE_URL} concurrency=${CONCURRENCY} duration=${DURATION_SECONDS}s warmup=${WARMUP_SECONDS}s think=${THINK_MS}ms`);
  let tokens;
  try {
    const [owner, staff, admin] = await Promise.all([login('owner1'), login('staff1'), login('admin')]);
    tokens = { OWNER: owner, STAFF: staff, ADMIN: admin };
  } catch (e) {
    console.error(`[load] 无法登录，请确认后端已启动、种子数据已初始化: ${e.message}`);
    process.exit(2);
  }
  const health = await request('GET', '/health', null, null);
  if (health.status !== 200) {
    console.error(`[load] /health 不可用: ${health.status}`);
    process.exit(2);
  }

  // 按真实页面接口组合构造角色化请求（只读）
  const ownerRoutes = [
    { weight: 20, path: '/announcements?page=1&size=10', label: 'GET /announcements' },
    { weight: 15, path: '/repairs?page=1&size=10', label: 'GET /repairs' },
    { weight: 10, path: '/appeals?page=1&size=10', label: 'GET /appeals' },
    { weight: 20, path: '/bills?page=1&size=10', label: 'GET /bills' },
    { weight: 15, path: '/fund/public', label: 'GET /fund/public' },
    { weight: 10, path: '/notifications?page=1&size=10', label: 'GET /notifications' },
    { weight: 5, path: '/rooms/mine', label: 'GET /rooms/mine' },
    { weight: 5, path: '/notifications/unread-count', label: 'GET /notifications/unread-count' },
  ];
  const staffRoutes = [
    { weight: 25, path: '/repairs?page=1&size=10', label: 'GET /repairs' },
    { weight: 20, path: '/appeals?page=1&size=10', label: 'GET /appeals' },
    { weight: 15, path: '/bills?page=1&size=10', label: 'GET /bills' },
    { weight: 10, path: '/announcements?page=1&size=10', label: 'GET /announcements' },
    { weight: 10, path: '/admin/dashboard', label: 'GET /admin/dashboard' },
    { weight: 10, path: '/fund/public', label: 'GET /fund/public' },
    { weight: 5, path: '/notifications?page=1&size=10', label: 'GET /notifications' },
    { weight: 5, path: '/notifications/unread-count', label: 'GET /notifications/unread-count' },
  ];
  const adminRoutes = [
    { weight: 25, path: '/admin/dashboard', label: 'GET /admin/dashboard' },
    { weight: 15, path: '/admin/audit-logs?page=1&size=10', label: 'GET /admin/audit-logs' },
    { weight: 15, path: '/repairs?page=1&size=10', label: 'GET /repairs' },
    { weight: 15, path: '/appeals?page=1&size=10', label: 'GET /appeals' },
    { weight: 10, path: '/bills?page=1&size=10', label: 'GET /bills' },
    { weight: 10, path: '/announcements?page=1&size=10', label: 'GET /announcements' },
    { weight: 10, path: '/notifications?page=1&size=10', label: 'GET /notifications' },
  ];

  const roles = [];
  for (let i = 0; i < CONCURRENCY; i++) {
    const r = Math.random();
    if (r < OWNER_RATIO) roles.push('OWNER');
    else if (r < OWNER_RATIO + STAFF_RATIO) roles.push('STAFF');
    else roles.push('ADMIN');
  }

  const allLatencies = [];
  const endpointMap = new Map();
  const errorSamples = [];
  let totalRequests = 0;
  let totalErrors = 0;
  let recording = false;
  const startAt = Date.now();
  const recordAt = startAt + WARMUP_SECONDS * 1000;
  const endAt = recordAt + DURATION_SECONDS * 1000;
  let loginRequests = 0;

  function record(label, res) {
    if (!recording) return;
    totalRequests++;
    allLatencies.push(res.ms);
    if (!endpointMap.has(label)) endpointMap.set(label, { endpoint: label, latencies: [], count: 0, errors: 0 });
    const row = endpointMap.get(label);
    row.count++;
    row.latencies.push(res.ms);
    const ok = res.status === 200 && res.json && res.json.code === 0;
    if (!ok) {
      row.errors++;
      totalErrors++;
      if (errorSamples.length < 10) {
        errorSamples.push({ label, status: res.status, error: res.error, message: res.json && res.json.message });
      }
    }
  }

  async function worker(workerId) {
    const role = roles[workerId];
    const routes = role === 'OWNER' ? ownerRoutes : role === 'STAFF' ? staffRoutes : adminRoutes;
    const token = tokens[role];
    while (Date.now() < endAt) {
      if (!recording && Date.now() >= recordAt) recording = true;
      const item = pickWeighted(routes);
      const res = await request('GET', item.path, token);
      record(item.label, res);
      if (Date.now() >= endAt) break;
      const delay = thinkDelay();
      if (delay) await sleep(delay);
    }
  }

  console.log(`[load] 预热 ${WARMUP_SECONDS}s 后开始记录，持续 ${DURATION_SECONDS}s；角色分布: OWNER=${roles.filter(r => r === 'OWNER').length} STAFF=${roles.filter(r => r === 'STAFF').length} ADMIN=${roles.filter(r => r === 'ADMIN').length}`);
  const workers = Array.from({ length: CONCURRENCY }, (_, i) => worker(i));
  await Promise.all(workers);

  // 只有记录窗口内的请求进入统计；recording 在第一个 worker 检测时间时开启，可能提前少量请求进入，可接受
  const overall = allLatencies.slice().sort((a, b) => a - b);
  const endpoints = [...endpointMap.values()].map(summarizeEndpoint).sort((a, b) => b.count - a.count);
  const elapsedSeconds = Math.max(1, (Date.now() - recordAt) / 1000);
  const result = {
    generatedAt: new Date().toISOString(),
    target: BASE_URL,
    concurrency: CONCURRENCY,
    durationSeconds: DURATION_SECONDS,
    warmupSeconds: WARMUP_SECONDS,
    thinkMs: THINK_MS,
    roleDistribution: {
      owner: roles.filter((r) => r === 'OWNER').length,
      staff: roles.filter((r) => r === 'STAFF').length,
      admin: roles.filter((r) => r === 'ADMIN').length,
    },
    recordedSeconds: round(elapsedSeconds, 1),
    totalRequests,
    totalErrors,
    errorRatePct: totalRequests ? round((totalErrors / totalRequests) * 100, 2) : 0,
    throughputRps: round(totalRequests / elapsedSeconds),
    overall: {
      p50Ms: round(percentile(overall, 50)),
      p90Ms: round(percentile(overall, 90)),
      p95Ms: round(percentile(overall, 95)),
      p97_5Ms: round(percentile(overall, 97.5)),
      p99Ms: round(percentile(overall, 99)),
      maxMs: round(overall[overall.length - 1] || 0),
      avgMs: round(overall.reduce((a, b) => a + b, 0) / (overall.length || 1)),
    },
    criteria: {
      normalP97_5Under2000ms: percentile(overall, 97.5) <= 2000,
      peakAllUnder5000ms: (overall[overall.length - 1] || 0) <= 5000,
      errorRateUnder1Pct: totalRequests > 0 && totalErrors / totalRequests < 0.01,
    },
    endpoints,
    errorSamples,
    note: '本压测为 500 并发虚拟用户的只读页面/接口组合；写操作（缴费/工单/基金）正确性由集成测试与 E2E 覆盖。',
  };

  fs.mkdirSync(OUTPUT_DIR, { recursive: true });
  const stamp = new Date().toISOString().replace(/[:.]/g, '-');
  const outFile = path.join(OUTPUT_DIR, `load-${CONCURRENCY}u-${stamp}.json`);
  fs.writeFileSync(outFile, JSON.stringify(result, null, 2));

  console.log('\n=== 压测结果 ===');
  console.log(`总请求: ${totalRequests}，错误: ${totalErrors} (${result.errorRatePct}%)，吞吐: ${result.throughputRps} req/s，记录时长: ${result.recordedSeconds}s`);
  console.log(`总体延迟(ms): p50=${result.overall.p50Ms} p90=${result.overall.p90Ms} p95=${result.overall.p95Ms} p97.5=${result.overall.p97_5Ms} p99=${result.overall.p99Ms} max=${result.overall.maxMs} avg=${result.overall.avgMs}`);
  console.log('分接口:');
  for (const e of endpoints) {
    console.log(`  ${e.endpoint.padEnd(32)} n=${String(e.count).padStart(5)} err=${String(e.errors).padStart(3)} p50=${String(e.p50Ms).padStart(6)} p95=${String(e.p95Ms).padStart(6)} p97.5=${String(e.p97_5Ms).padStart(6)} p99=${String(e.p99Ms).padStart(6)} max=${String(e.maxMs).padStart(7)}`);
  }
  console.log('验收判定:', result.criteria);
  if (errorSamples.length) console.log('错误样例:', errorSamples);
  console.log(`结果已写入: ${outFile}`);
  console.log(`\n判定: 97.5% 请求 ≤ 2s => ${result.criteria.normalP97_5Under2000ms ? 'PASS' : 'FAIL'}；峰值 ≤ 5s => ${result.criteria.peakAllUnder5000ms ? 'PASS' : 'FAIL'}；错误率 < 1% => ${result.criteria.errorRateUnder1Pct ? 'PASS' : 'FAIL'}`);

  if (!result.criteria.normalP97_5Under2000ms || !result.criteria.peakAllUnder5000ms || totalErrors / Math.max(totalRequests, 1) >= 0.01) {
    process.exitCode = 1;
  }
}

main().catch((e) => {
  console.error('[load] fatal:', e);
  process.exit(1);
});
