/**
 * 本地存储封装：统一 token key 与异常兜底（无痕模式 / 存储不可用时不影响运行）。
 * Token 持久化 key 由任务约定：`property_admin_token`（docs/DEVELOPMENT.md §4）。
 */
export const TOKEN_STORAGE_KEY = 'property_admin_token'

export function getStoredToken(): string | null {
  try {
    return window.localStorage.getItem(TOKEN_STORAGE_KEY)
  } catch {
    return null
  }
}

export function setStoredToken(token: string): void {
  try {
    window.localStorage.setItem(TOKEN_STORAGE_KEY, token)
  } catch {
    /* 存储不可用时退化为内存会话（刷新后需重新登录） */
  }
}

export function clearStoredToken(): void {
  try {
    window.localStorage.removeItem(TOKEN_STORAGE_KEY)
  } catch {
    /* ignore */
  }
}

/** 通用 JSON 存储助手（后续页面可保存筛选条件等轻量偏好）。 */
export const storage = {
  get<T>(key: string, fallback: T): T {
    try {
      const raw = window.localStorage.getItem(key)
      return raw === null ? fallback : (JSON.parse(raw) as T)
    } catch {
      return fallback
    }
  },
  set(key: string, value: unknown): void {
    try {
      window.localStorage.setItem(key, JSON.stringify(value))
    } catch {
      /* ignore */
    }
  },
  remove(key: string): void {
    try {
      window.localStorage.removeItem(key)
    } catch {
      /* ignore */
    }
  },
}
