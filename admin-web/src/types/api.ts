/**
 * 后端统一响应包装（docs/API.md §1.1）。
 * 成功时 code = 0；失败时 code 与 HTTP 状态码一致，message 为中文提示。
 */
export interface ApiResponse<T = unknown> {
  code: number
  message: string
  data: T
  timestamp?: number
}

/** 分页响应结构（docs/API.md §1.3）。`page` 从 1 开始。 */
export interface PageResult<T> {
  list: T[]
  total: number
  page: number
  size: number
  pages: number
}

/** 通用分页查询参数。 */
export interface PageQuery {
  page?: number
  size?: number
}
