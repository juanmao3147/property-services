import { API_URL } from './paths'

export interface Envelope<T> {
  code: number
  message: string
  data: T
  timestamp: number
}

export interface PageResult<T> {
  list: T[]
  total: number
  page: number
  size: number
  pages: number
}

export type Query = Record<string, string | number | boolean | null | undefined>

export class ApiHttpError extends Error {
  readonly status: number
  readonly payload: unknown

  constructor(status: number, message: string, payload: unknown) {
    super(message)
    this.name = 'ApiHttpError'
    this.status = status
    this.payload = payload
  }
}

export function buildQuery(query?: Query): string {
  if (!query) return ''
  const search = new URLSearchParams()
  for (const [key, value] of Object.entries(query)) {
    if (value === undefined || value === null || value === '') continue
    search.set(key, String(value))
  }
  const qs = search.toString()
  return qs ? `?${qs}` : ''
}

export async function apiCall<T = unknown>(opts: {
  method: 'GET' | 'POST' | 'PUT' | 'DELETE'
  path: string
  token?: string
  body?: unknown
  query?: Query
}): Promise<T> {
  const url = `${API_URL}${opts.path}${buildQuery(opts.query)}`
  const headers: Record<string, string> = { Accept: 'application/json' }
  if (opts.token) headers.Authorization = `Bearer ${opts.token}`
  if (opts.body !== undefined) headers['Content-Type'] = 'application/json'

  let response: Response
  try {
    response = await fetch(url, {
      method: opts.method,
      headers,
      body: opts.body === undefined ? undefined : JSON.stringify(opts.body),
      signal: AbortSignal.timeout(30_000),
    })
  } catch (error) {
    throw new Error(`[E2E API] ${opts.method} ${url} 请求失败：${(error as Error).message}`)
  }

  const text = await response.text()
  let payload: unknown = text
  try {
    payload = text ? JSON.parse(text) : null
  } catch {
    /* 保留原始文本，便于诊断 */
  }

  if (!response.ok) {
    const message = typeof payload === 'object' && payload !== null && 'message' in payload
      ? String((payload as { message: unknown }).message)
      : text.slice(0, 300)
    throw new ApiHttpError(response.status, `[E2E API] ${opts.method} ${opts.path} -> HTTP ${response.status}: ${message}`, payload)
  }

  if (payload && typeof payload === 'object' && 'code' in payload && 'data' in payload) {
    const envelope = payload as Envelope<T>
    if (envelope.code !== 0) {
      throw new ApiHttpError(response.status, `[E2E API] ${opts.method} ${opts.path}: ${envelope.message}`, payload)
    }
    return envelope.data
  }
  return payload as T
}

export function apiGet<T = unknown>(path: string, opts: { token?: string; query?: Query } = {}): Promise<T> {
  return apiCall<T>({ method: 'GET', path, token: opts.token, query: opts.query })
}

export function apiPost<T = unknown>(path: string, opts: { token?: string; body?: unknown; query?: Query } = {}): Promise<T> {
  return apiCall<T>({ method: 'POST', path, token: opts.token, body: opts.body, query: opts.query })
}

export function apiPut<T = unknown>(path: string, opts: { token?: string; body?: unknown; query?: Query } = {}): Promise<T> {
  return apiCall<T>({ method: 'PUT', path, token: opts.token, body: opts.body, query: opts.query })
}

export function apiDelete<T = unknown>(path: string, opts: { token?: string; query?: Query } = {}): Promise<T> {
  return apiCall<T>({ method: 'DELETE', path, token: opts.token, query: opts.query })
}

/** 读取失败响应体（用于断言非法请求被拒，如 409/403） */
export async function apiErrorStatus(promise: Promise<unknown>): Promise<number> {
  try {
    await promise
  } catch (error) {
    if (error instanceof ApiHttpError) return error.status
    throw error
  }
  return 0
}

export interface AuthLoginResult {
  token: string
  tokenType?: string
  expiresIn?: number
  user: {
    id: number
    username: string
    realName?: string | null
    nickname?: string | null
    phone?: string | null
    communityId?: number | null
    communityName?: string | null
    roles: string[]
    roleNames?: string[]
    status?: number
  }
}

export function apiLogin(username: string, password: string): Promise<AuthLoginResult> {
  return apiPost<AuthLoginResult>('/api/auth/login', { body: { username, password } })
}
