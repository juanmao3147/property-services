/** 角色编码（docs/API.md §1.2） */
export type RoleCode = 'ADMIN' | 'STAFF' | 'OWNER'

/** `UserVO`（docs/API.md §2） */
export interface UserVO {
  id: number
  username: string
  realName: string
  nickname?: string | null
  phone?: string | null
  email?: string | null
  avatarUrl?: string | null
  communityId?: number | null
  communityName?: string | null
  roles: string[]
  roleNames?: string[]
  status?: number
  lastLoginAt?: string | null
  createdAt?: string
}

export interface LoginPayload {
  username: string
  password: string
}

/** `POST /api/auth/login` 返回的 `AuthResponse` */
export interface AuthResponse {
  token: string
  tokenType: string
  expiresIn: number
  user: UserVO
}

/** `RoleVO`（docs/API.md §3） */
export interface RoleVO {
  id: number
  code: string
  name: string
  description?: string | null
}

/** `GET /api/users/options` 下拉选项（docs/API.md §3） */
export interface UserOptionVO {
  id: number
  username: string
  realName: string
  phone?: string | null
  communityId?: number | null
  communityName?: string | null
}

/** `GET /api/users` 分页查询参数（docs/API.md §3） */
export interface UserQuery {
  page?: number
  size?: number
  keyword?: string
  role?: string
  communityId?: number
  status?: number
}

/** `GET /api/users/options` 查询参数（docs/API.md §3） */
export interface UserOptionQuery {
  role?: string
  communityId?: number
}

/** `POST /api/users` 创建用户请求（docs/API.md §3） */
export interface UserCreatePayload {
  username: string
  password: string
  realName: string
  nickname?: string | null
  phone?: string | null
  email?: string | null
  communityId?: number | null
  roleCodes: string[]
  status?: number
}

/** `PUT /api/users/{id}` 更新用户请求；`username` 不可修改（docs/API.md §3） */
export interface UserUpdatePayload {
  realName?: string
  nickname?: string | null
  phone?: string | null
  email?: string | null
  communityId?: number | null
  roleCodes?: string[]
  status?: number
}

/** `POST /api/users/{id}/reset-password` 请求（docs/API.md §3） */
export interface ResetPasswordPayload {
  newPassword: string
}
