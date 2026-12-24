import { http, type RequestConfig } from './http'
import type { PageResult } from '@/types/api'
import type {
  AppealQuery,
  AppealReplyPayload,
  AppealSupervisePayload,
  AppealVO,
} from '@/types/appeal'

function buildQuery(params: AppealQuery): Record<string, string | number> {
  const query: Record<string, string | number> = {}
  if (params.page) query.page = params.page
  if (params.size) query.size = params.size
  if (params.type) query.type = params.type
  if (params.category) query.category = params.category
  if (params.status) query.status = params.status
  if (params.communityId) query.communityId = params.communityId
  if (params.keyword?.trim()) query.keyword = params.keyword.trim()
  return query
}

/** `GET /api/appeals` — 诉求投诉分页。 */
export function listAppeals(params: AppealQuery = {}, config?: RequestConfig): Promise<PageResult<AppealVO>> {
  return http.get<PageResult<AppealVO>>('/appeals', { ...config, params: buildQuery(params) })
}

/** `GET /api/appeals/{id}` — 诉求详情（含 events / supervisions）。 */
export function getAppeal(id: number, config?: RequestConfig): Promise<AppealVO> {
  return http.get<AppealVO>(`/appeals/${id}`, config)
}

/** `POST /api/appeals/{id}/accept` — 受理（仅 PENDING）。 */
export function acceptAppeal(id: number, config?: RequestConfig): Promise<AppealVO> {
  return http.post<AppealVO>(`/appeals/${id}/accept`, undefined, config)
}

/** `POST /api/appeals/{id}/process` — 开始处理（仅 ACCEPTED）。 */
export function processAppeal(id: number, config?: RequestConfig): Promise<AppealVO> {
  return http.post<AppealVO>(`/appeals/${id}/process`, undefined, config)
}

/** `POST /api/appeals/{id}/reply` — 反馈处理结果（仅 PROCESSING）。 */
export function replyAppeal(id: number, payload: AppealReplyPayload, config?: RequestConfig): Promise<AppealVO> {
  return http.post<AppealVO>(`/appeals/${id}/reply`, payload, config)
}

/** `POST /api/appeals/{id}/complete` — 办结（仅 REPLIED，STAFF/ADMIN 可操作）。 */
export function completeAppeal(id: number, config?: RequestConfig): Promise<AppealVO> {
  return http.post<AppealVO>(`/appeals/${id}/complete`, undefined, config)
}

/** `POST /api/appeals/{id}/supervise` — ADMIN 督办（非 COMPLETED 均可）。 */
export function superviseAppeal(
  id: number,
  payload: AppealSupervisePayload = {},
  config?: RequestConfig,
): Promise<AppealVO> {
  const body: AppealSupervisePayload = {}
  if (payload.reason?.trim()) body.reason = payload.reason.trim()
  return http.post<AppealVO>(`/appeals/${id}/supervise`, body, config)
}

export const appealApi = {
  list: listAppeals,
  detail: getAppeal,
  accept: acceptAppeal,
  process: processAppeal,
  reply: replyAppeal,
  complete: completeAppeal,
  supervise: superviseAppeal,
}

export default appealApi
