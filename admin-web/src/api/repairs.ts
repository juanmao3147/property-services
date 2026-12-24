import { http, type RequestConfig } from './http'
import type { PageResult } from '@/types/api'
import type {
  RepairAcceptPayload,
  RepairCompletePayload,
  RepairEscalatePayload,
  RepairQuery,
  RepairSlaScanResult,
  RepairVO,
} from '@/types/repair'

function buildQuery(params: RepairQuery): Record<string, string | number | boolean> {
  const query: Record<string, string | number | boolean> = {}
  if (params.page) query.page = params.page
  if (params.size) query.size = params.size
  if (params.status) query.status = params.status
  if (params.urgency) query.urgency = params.urgency
  if (params.keyword?.trim()) query.keyword = params.keyword.trim()
  if (params.communityId) query.communityId = params.communityId
  if (params.overdueOnly) query.overdueOnly = true
  return query
}

/** `GET /api/repairs` — 报修工单分页（STAFF/ADMIN 可查看全部）。 */
export function listRepairs(params: RepairQuery = {}, config?: RequestConfig): Promise<PageResult<RepairVO>> {
  return http.get<PageResult<RepairVO>>('/repairs', { ...config, params: buildQuery(params) })
}

/** `GET /api/repairs/{id}` — 工单详情（含 events 时间线）。 */
export function getRepair(id: number, config?: RequestConfig): Promise<RepairVO> {
  return http.get<RepairVO>(`/repairs/${id}`, config)
}

/** `POST /api/repairs/{id}/accept` — 接单派工（仅 PENDING）。 */
export function acceptRepair(
  id: number,
  payload: RepairAcceptPayload = {},
  config?: RequestConfig,
): Promise<RepairVO> {
  const body: RepairAcceptPayload = {}
  if (payload.workerName?.trim()) body.workerName = payload.workerName.trim()
  return http.post<RepairVO>(`/repairs/${id}/accept`, body, config)
}

/** `POST /api/repairs/{id}/start` — 开始维修（仅 ASSIGNED / REWORK）。 */
export function startRepair(id: number, config?: RequestConfig): Promise<RepairVO> {
  return http.post<RepairVO>(`/repairs/${id}/start`, undefined, config)
}

/** `POST /api/repairs/{id}/complete` — 提交完工（仅 PROCESSING）。 */
export function completeRepair(
  id: number,
  payload: RepairCompletePayload,
  config?: RequestConfig,
): Promise<RepairVO> {
  return http.post<RepairVO>(`/repairs/${id}/complete`, payload, config)
}

/** `POST /api/admin/repairs/{id}/escalate` — ADMIN 升级督办（仅活跃状态）。 */
export function escalateRepair(
  id: number,
  payload: RepairEscalatePayload = {},
  config?: RequestConfig,
): Promise<RepairVO> {
  const body: RepairEscalatePayload = {}
  if (payload.reason?.trim()) body.reason = payload.reason.trim()
  return http.post<RepairVO>(`/admin/repairs/${id}/escalate`, body, config)
}

/** `POST /api/admin/repairs/sla-scan` — ADMIN 手动触发 SLA 超时扫描。 */
export function scanRepairSla(config?: RequestConfig): Promise<RepairSlaScanResult> {
  return http.post<RepairSlaScanResult>('/admin/repairs/sla-scan', undefined, config)
}

export const repairApi = {
  list: listRepairs,
  detail: getRepair,
  accept: acceptRepair,
  start: startRepair,
  complete: completeRepair,
  escalate: escalateRepair,
  slaScan: scanRepairSla,
}

export default repairApi
