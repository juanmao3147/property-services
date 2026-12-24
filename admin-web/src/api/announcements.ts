import { http, type RequestConfig } from './http'
import type { PageResult } from '@/types/api'
import type {
  AnnouncementPayload,
  AnnouncementQuery,
  AnnouncementVO,
} from '@/types/announcement'

/**
 * 公告与装修通知 API（docs/API.md §5）。
 * 所有 URL 不带 `/api` 前缀（http 的 baseURL 已处理）。
 */

/** `GET /api/announcements` — 公告分页列表（按置顶、发布时间倒序）。 */
export function listAnnouncements(
  params: AnnouncementQuery,
  config?: RequestConfig,
): Promise<PageResult<AnnouncementVO>> {
  return http.get<PageResult<AnnouncementVO>>('/announcements', { ...config, params })
}

/** `GET /api/announcements/{id}` — 公告详情；已发布公告每次读取浏览量 +1。 */
export function getAnnouncement(id: number, config?: RequestConfig): Promise<AnnouncementVO> {
  return http.get<AnnouncementVO>(`/announcements/${id}`, config)
}

/** `POST /api/announcements` — 新建公告（STAFF / ADMIN）。 */
export function createAnnouncement(
  payload: AnnouncementPayload,
  config?: RequestConfig,
): Promise<AnnouncementVO> {
  return http.post<AnnouncementVO>('/announcements', payload, config)
}

/** `PUT /api/announcements/{id}` — 编辑公告（STAFF / ADMIN）。 */
export function updateAnnouncement(
  id: number,
  payload: AnnouncementPayload,
  config?: RequestConfig,
): Promise<AnnouncementVO> {
  return http.put<AnnouncementVO>(`/announcements/${id}`, payload, config)
}

/** `POST /api/announcements/{id}/publish` — 发布草稿（幂等，不重复通知）。 */
export function publishAnnouncement(id: number, config?: RequestConfig): Promise<AnnouncementVO> {
  return http.post<AnnouncementVO>(`/announcements/${id}/publish`, undefined, config)
}

/** `DELETE /api/announcements/{id}` — 删除公告（STAFF / ADMIN）。 */
export function deleteAnnouncement(id: number, config?: RequestConfig): Promise<null> {
  return http.delete<null>(`/announcements/${id}`, config)
}

export const announcementApi = {
  list: listAnnouncements,
  detail: getAnnouncement,
  create: createAnnouncement,
  update: updateAnnouncement,
  publish: publishAnnouncement,
  remove: deleteAnnouncement,
}

export default announcementApi
