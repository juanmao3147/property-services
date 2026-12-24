import axios, {
  type AxiosError,
  type AxiosInstance,
  type AxiosRequestConfig,
  type AxiosResponse,
  type InternalAxiosRequestConfig,
} from 'axios'
import { ElMessage } from 'element-plus'
import type { ApiResponse, PageResult } from '@/types/api'
import { clearStoredToken, getStoredToken } from '@/utils/storage'

export type { ApiResponse, PageResult }

/** 统一业务错误对象：`message` 为可直接展示的中文提示。 */
export class ApiError extends Error {
  /** 业务错误码（等于 HTTP 状态码；网络异常为 -1） */
  readonly code: number
  /** HTTP 状态码（网络异常时为空） */
  readonly status?: number

  constructor(message: string, code: number, status?: number) {
    super(message)
    this.name = 'ApiError'
    this.code = code
    this.status = status
  }
}

export function isApiError(error: unknown): error is ApiError {
  return error instanceof ApiError
}

/**
 * 请求级扩展配置：
 * - `silent`：跳过全局 ElMessage（由调用方展示错误，例如登录表单 / 看板错误态）。
 * - `skipAuthRedirect`：401 时不自动清理会话与跳转（登录、初始化 /auth/me 自行处理）。
 */
export interface RequestConfig<D = unknown> extends AxiosRequestConfig<D> {
  silent?: boolean
  skipAuthRedirect?: boolean
}

export interface HttpClient {
  request<T = unknown>(config: RequestConfig): Promise<T>
  get<T = unknown>(url: string, config?: RequestConfig): Promise<T>
  delete<T = unknown>(url: string, config?: RequestConfig): Promise<T>
  post<T = unknown>(url: string, data?: unknown, config?: RequestConfig): Promise<T>
  put<T = unknown>(url: string, data?: unknown, config?: RequestConfig): Promise<T>
  patch<T = unknown>(url: string, data?: unknown, config?: RequestConfig): Promise<T>
}

export const API_BASE_URL = '/api'

const STATUS_MESSAGES: Record<number, string> = {
  400: '请求参数有误，请检查后重试',
  401: '登录状态已失效，请重新登录',
  403: '暂无权限执行此操作',
  404: '请求的资源不存在',
  409: '操作冲突，请刷新后重试',
  500: '服务器开小差了，请稍后重试',
  502: '服务暂时不可用，请稍后重试',
  503: '服务暂时不可用，请稍后重试',
  504: '服务响应超时，请稍后重试',
}

function resolveErrorMessage(error: AxiosError<ApiResponse<unknown>>): string {
  const status = error.response?.status
  const serverMessage = error.response?.data?.message?.trim()
  if (serverMessage) return serverMessage
  if (status && STATUS_MESSAGES[status]) return STATUS_MESSAGES[status]
  if (error.code === 'ECONNABORTED' || /timeout/i.test(error.message)) {
    return '请求超时，请稍后重试'
  }
  return '无法连接服务器，请确认后端服务已启动后重试'
}

type UnauthorizedHandler = () => void | Promise<void>

let unauthorizedHandler: UnauthorizedHandler | null = null
let redirectingToLogin = false

/**
 * 注册 401 处理器（由 main.ts 注入，避免 api ↔ store / router 的循环依赖）：
 * 清理 auth store 会话并跳转登录页（保留 redirect 以便登录后返回）。
 * 未注册时兜底为整页跳转 `/login`。
 */
export function setUnauthorizedHandler(handler: UnauthorizedHandler | null): void {
  unauthorizedHandler = handler
}

async function handleUnauthorized(): Promise<void> {
  clearStoredToken()
  if (redirectingToLogin) return
  redirectingToLogin = true
  try {
    if (unauthorizedHandler) {
      await unauthorizedHandler()
      return
    }
    if (typeof window !== 'undefined' && window.location.pathname !== '/login') {
      window.location.assign('/login')
    }
  } catch {
    if (typeof window !== 'undefined' && window.location.pathname !== '/login') {
      window.location.assign('/login')
    }
  } finally {
    window.setTimeout(() => {
      redirectingToLogin = false
    }, 800)
  }
}

const axiosInstance: AxiosInstance = axios.create({
  baseURL: API_BASE_URL,
  timeout: 20_000,
  headers: {
    'Content-Type': 'application/json',
  },
})

axiosInstance.interceptors.request.use((config: InternalAxiosRequestConfig) => {
  const token = getStoredToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

axiosInstance.interceptors.response.use(
  (response: AxiosResponse<ApiResponse<unknown>>) => {
    const payload = response.data
    if (payload && typeof payload === 'object' && 'code' in payload) {
      if (payload.code === 0) {
        // 解包：业务层直接拿到 data
        return payload.data as unknown as AxiosResponse
      }
      const config = response.config as RequestConfig
      const message = payload.message?.trim() || STATUS_MESSAGES[400] || '请求失败，请稍后重试'
      if (!config.silent) ElMessage.error(message)
      return Promise.reject(new ApiError(message, payload.code, response.status))
    }
    // 非包装响应（例如文件流）原样返回
    return payload as unknown as AxiosResponse
  },
  (error: AxiosError<ApiResponse<unknown>>) => {
    if (axios.isCancel(error)) {
      return Promise.reject(new ApiError('请求已取消', -1))
    }
    const config = (error.config ?? {}) as RequestConfig
    const status = error.response?.status
    const message = resolveErrorMessage(error)

    if (status === 401 && !config.skipAuthRedirect) {
      void handleUnauthorized()
    }
    if (!config.silent) {
      ElMessage.error(message)
    }
    return Promise.reject(new ApiError(message, status ?? -1, status))
  },
)

function request<T = unknown>(config: RequestConfig): Promise<T> {
  return axiosInstance.request(config) as unknown as Promise<T>
}

/**
 * 统一请求客户端（已解包 ApiResponse.data）。
 *
 * 用法：
 * ```ts
 * const page = await http.get<PageResult<RepairVO>>('/repairs', { params: { page: 1, size: 10 } })
 * const row = await http.post<RepairVO>(`/repairs/${id}/accept`, { workerName })
 * // 需要自行处理错误 / 关闭全局提示时：
 * await http.get('/admin/dashboard', { params, silent: true })
 * ```
 * 注意：`baseURL` 已固定为 `/api`，此处 URL 不要再带 `/api` 前缀。
 */
export const http: HttpClient = {
  request,
  get: <T = unknown>(url: string, config?: RequestConfig) => request<T>({ ...config, method: 'GET', url }),
  delete: <T = unknown>(url: string, config?: RequestConfig) =>
    request<T>({ ...config, method: 'DELETE', url }),
  post: <T = unknown>(url: string, data?: unknown, config?: RequestConfig) =>
    request<T>({ ...config, method: 'POST', url, data }),
  put: <T = unknown>(url: string, data?: unknown, config?: RequestConfig) =>
    request<T>({ ...config, method: 'PUT', url, data }),
  patch: <T = unknown>(url: string, data?: unknown, config?: RequestConfig) =>
    request<T>({ ...config, method: 'PATCH', url, data }),
}

/** 原始 Axios 实例（仅供特殊场景，如需要自行处理二进制响应时使用） */
export { axiosInstance }

export default http
