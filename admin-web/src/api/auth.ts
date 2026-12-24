import { http, type RequestConfig } from './http'
import type { AuthResponse, LoginPayload, UserVO } from '@/types/user'

/** `POST /api/auth/login` — 登录并返回 token 与用户信息（任意角色均可调用，管理端会拒绝仅 OWNER） */
export function login(payload: LoginPayload, config?: RequestConfig): Promise<AuthResponse> {
  return http.post<AuthResponse>('/auth/login', payload, config)
}

/** `GET /api/auth/me` — 获取当前登录用户（刷新页面后恢复会话） */
export function fetchMe(config?: RequestConfig): Promise<UserVO> {
  return http.get<UserVO>('/auth/me', config)
}

/** `POST /api/auth/logout` — 无状态注销（前端负责清 token） */
export function logout(config?: RequestConfig): Promise<null> {
  return http.post<null>('/auth/logout', undefined, config)
}

export const authApi = {
  login,
  me: fetchMe,
  logout,
}

export default authApi
