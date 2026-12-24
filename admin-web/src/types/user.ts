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
