import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const E2E_DIR = path.dirname(fileURLToPath(import.meta.url))
const AUTH_DIR = path.join(E2E_DIR, '.auth')
const RESULTS_DIR = path.join(E2E_DIR, 'results')
const BASE_URL = process.env.E2E_BASE_URL ?? 'http://127.0.0.1:4184'
const API_URL = process.env.E2E_API_URL ?? 'http://127.0.0.1:18084'
const PASSWORD = 'Prop@123'

interface AuthLoginResult {
  token: string
  user: Record<string, unknown>
}

interface Session {
  token: string
  user: Record<string, unknown>
}

function log(message: string): void {
  process.stdout.write(`[global-setup] ${message}\n`)
}

async function waitForHttp(url: string, label: string, timeoutMs = 90_000): Promise<void> {
  const deadline = Date.now() + timeoutMs
  let lastError = ''
  while (Date.now() < deadline) {
    try {
      const response = await fetch(url, { signal: AbortSignal.timeout(4000) })
      if (response.ok) {
        log(`${label} 就绪：${url}`)
        return
      }
      lastError = `HTTP ${response.status}`
    } catch (error) {
      lastError = (error as Error).message
    }
    await new Promise((resolve) => setTimeout(resolve, 500))
  }
  throw new Error(`[global-setup] ${label} 未就绪（${url}）：${lastError}`)
}

async function api<T>(method: string, route: string, token?: string, body?: unknown): Promise<T> {
  const response = await fetch(`${API_URL}${route}`, {
    method,
    headers: {
      Accept: 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(20_000),
  })
  const text = await response.text()
  let payload: { code?: number; message?: string; data?: T }
  try {
    payload = JSON.parse(text) as { code?: number; message?: string; data?: T }
  } catch {
    throw new Error(`[global-setup] ${method} ${route} 非 JSON 响应（${response.status}）：${text.slice(0, 200)}`)
  }
  if (!response.ok || payload.code !== 0) {
    throw new Error(`[global-setup] ${method} ${route} 失败（HTTP ${response.status}）：${payload.message ?? text.slice(0, 200)}`)
  }
  return payload.data as T
}

async function login(username: string): Promise<Session> {
  const result = await api<AuthLoginResult>('POST', '/api/auth/login', undefined, { username, password: PASSWORD })
  if (!result?.token) throw new Error(`[global-setup] ${username} 登录未返回 token`)
  return { token: result.token, user: result.user }
}

/** 用 Asia/Shanghai 时区取 “今天” 与 “当前月 − 3” 的历史账期（不依赖本机时区）。 */
function shanghaiDateParts(): { today: string; billingPeriod: string } {
  const today = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(new Date())
  const [year, month] = today.split('-').map(Number)
  const target = new Date(Date.UTC(year, month - 1 - 3, 1))
  const billingPeriod = `${target.getUTCFullYear()}-${String(target.getUTCMonth() + 1).padStart(2, '0')}`
  return { today, billingPeriod }
}

function writeStorageState(file: string, token: string): void {
  fs.writeFileSync(
    file,
    JSON.stringify(
      {
        cookies: [],
        origins: [
          {
            origin: BASE_URL,
            localStorage: [{ name: 'property_admin_token', value: token }],
          },
        ],
      },
      null,
      2,
    ),
  )
}

export default async function globalSetup(): Promise<void> {
  fs.mkdirSync(AUTH_DIR, { recursive: true })
  fs.mkdirSync(RESULTS_DIR, { recursive: true })
  fs.mkdirSync(process.env.E2E_SCREENSHOT_DIR ?? path.resolve(E2E_DIR, '../../docs/screenshots'), { recursive: true })

  log(`BASE_URL=${BASE_URL}  API_URL=${API_URL}`)
  await waitForHttp(`${API_URL}/api/health`, '独立后端 18084')
  await waitForHttp(`${BASE_URL}/`, 'admin-web preview 4184')

  const admin = await login('admin')
  const staff = await login('staff1')
  const owner1 = await login('owner1')
  log(`已登录 3 个种子上游账号：admin(${admin.user.username}) / staff1(${staff.user.username}) / owner1(${owner1.user.username})`)

  const sessions = { admin, staff, owner1 }
  fs.writeFileSync(path.join(AUTH_DIR, 'sessions.json'), JSON.stringify(sessions, null, 2))
  writeStorageState(path.join(AUTH_DIR, 'admin.json'), admin.token)
  writeStorageState(path.join(AUTH_DIR, 'staff.json'), staff.token)

  const { today, billingPeriod } = shanghaiDateParts()
  const runId = process.env.E2E_RUN_ID || `e2e${Date.now().toString(36)}`
  fs.writeFileSync(
    path.join(AUTH_DIR, 'run.json'),
    JSON.stringify(
      {
        runId,
        startedAt: new Date().toISOString(),
        baseUrl: BASE_URL,
        apiUrl: API_URL,
        today,
        billingPeriod,
      },
      null,
      2,
    ),
  )
  log(`runId=${runId}  today=${today}  billingPeriod=${billingPeriod}`)

  // 种子数据自检：后续用例依赖这些基础数据存在
  const communities = await api<Array<{ id: number; name: string }>>('GET', '/api/communities', admin.token)
  const buildings = await api<Array<Record<string, unknown>>>('GET', '/api/buildings', admin.token)
  const owner1Rooms = await api<Array<Record<string, unknown>>>('GET', '/api/rooms/mine', owner1.token)
  const usersPage = await api<{ list: Array<Record<string, unknown>>; total: number }>(
    'GET',
    '/api/users?page=1&size=100',
    admin.token,
  )
  const seed = { communities, buildings, owner1Rooms, users: usersPage.list }
  fs.writeFileSync(path.join(AUTH_DIR, 'seed.json'), JSON.stringify(seed, null, 2))

  if (communities.length < 2) throw new Error(`[global-setup] 种子小区数量异常：${communities.length}（期望 ≥2）`)
  if (buildings.length < 5) throw new Error(`[global-setup] 种子楼栋数量异常：${buildings.length}（期望 ≥5）`)
  if (owner1Rooms.length < 1) throw new Error('[global-setup] owner1 没有房屋，无法创建报修/诉求')
  log(`种子自检通过：小区 ${communities.length}、楼栋 ${buildings.length}、owner1 房屋 ${owner1Rooms.length}、用户 ${usersPage.total}`)

  // 初始化控制台错误收集文件（consoleGuard 追加写入）
  fs.writeFileSync(
    path.join(RESULTS_DIR, 'console-errors.json'),
    JSON.stringify({ runId, startedAt: new Date().toISOString(), entries: [] }, null, 2),
  )
}
