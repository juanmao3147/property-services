import { http, type RequestConfig } from './http'
import type { PageResult } from '@/types/api'
import type {
  ResetPasswordPayload,
  RoleVO,
  UserCreatePayload,
  UserOptionQuery,
  UserOptionVO,
  UserQuery,
  UserUpdatePayload,
  UserVO,
} from '@/types/user'

/**
 * 用户与角色 API（docs/API.md §3）。
 * 所有 URL 不带 `/api` 前缀（http 的 baseURL 已处理）。
 */

/** `GET /api/users` — 用户分页列表（STAFF / ADMIN）。 */
export function listUsers(params: UserQuery, config?: RequestConfig): Promise<PageResult<UserVO>> {
  return http.get<PageResult<UserVO>>('/users', { ...config, params })
}

/** `GET /api/users/options?role=&communityId=` — 用户下拉选项（STAFF / ADMIN）。 */
export function listUserOptions(
  params: UserOptionQuery = {},
  config?: RequestConfig,
): Promise<UserOptionVO[]> {
  return http.get<UserOptionVO[]>('/users/options', { ...config, params })
}

/** `GET /api/roles` — 全部角色（STAFF / ADMIN）。 */
export function listRoles(config?: RequestConfig): Promise<RoleVO[]> {
  return http.get<RoleVO[]>('/roles', config)
}

/** `POST /api/users` — 创建用户（仅 ADMIN）。 */
export function createUser(payload: UserCreatePayload, config?: RequestConfig): Promise<UserVO> {
  return http.post<UserVO>('/users', payload, config)
}

/** `PUT /api/users/{id}` — 更新用户资料 / 角色 / 状态（仅 ADMIN）。 */
export function updateUser(
  id: number,
  payload: UserUpdatePayload,
  config?: RequestConfig,
): Promise<UserVO> {
  return http.put<UserVO>(`/users/${id}`, payload, config)
}

/** `POST /api/users/{id}/reset-password` — 重置密码（仅 ADMIN）。 */
export function resetUserPassword(
  id: number,
  payload: ResetPasswordPayload,
  config?: RequestConfig,
): Promise<null> {
  return http.post<null>(`/users/${id}/reset-password`, payload, config)
}

export const userApi = {
  list: listUsers,
  options: listUserOptions,
  roles: listRoles,
  create: createUser,
  update: updateUser,
  resetPassword: resetUserPassword,
}

export default userApi
