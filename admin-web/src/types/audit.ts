/**
 * 操作审计类型（docs/API.md §12）。
 * 字段与后端 `AuditLog` 实体一致；`detail` 为 JSON 字符串（可能为空）。
 */

export interface AuditLogVO {
  id: number
  userId: number | null
  username: string | null
  operatorName: string | null
  userRole: string | null
  action: string
  resourceType: string | null
  resourceId: string | null
  summary: string | null
  detail: string | null
  result: string
  method: string | null
  path: string | null
  ip: string | null
  userAgent: string | null
  createdAt: string
}

/** 审计日志分页查询参数（`GET /api/admin/audit-logs`）。 */
export interface AuditLogQuery {
  page?: number
  size?: number
  keyword?: string
  action?: string
  resourceType?: string
  result?: string
  userId?: number
  startDate?: string
  endDate?: string
}
