import { http, type RequestConfig } from './http'
import type { PageResult } from '@/types/api'
import type { AuditLogQuery, AuditLogVO } from '@/types/audit'

function buildQuery(params: AuditLogQuery): Record<string, string | number> {
  const query: Record<string, string | number> = {}
  if (params.page) query.page = params.page
  if (params.size) query.size = params.size
  if (params.keyword?.trim()) query.keyword = params.keyword.trim()
  if (params.action) query.action = params.action
  if (params.resourceType?.trim()) query.resourceType = params.resourceType.trim()
  if (params.result) query.result = params.result
  if (params.userId !== undefined && params.userId !== null) query.userId = params.userId
  if (params.startDate) query.startDate = params.startDate
  if (params.endDate) query.endDate = params.endDate
  return query
}

/** `GET /api/admin/audit-logs` — 操作审计分页（仅 ADMIN）。 */
export function listAuditLogs(
  params: AuditLogQuery = {},
  config?: RequestConfig,
): Promise<PageResult<AuditLogVO>> {
  return http.get<PageResult<AuditLogVO>>('/admin/audit-logs', { ...config, params: buildQuery(params) })
}

/** `GET /api/admin/audit-logs/actions` — 去重操作动作列表（仅 ADMIN）。 */
export function listAuditActions(config?: RequestConfig): Promise<string[]> {
  return http.get<string[]>('/admin/audit-logs/actions', config)
}

export const auditApi = {
  list: listAuditLogs,
  actions: listAuditActions,
}

export default auditApi
