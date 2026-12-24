import { http, type RequestConfig } from './http'
import type { UnreadCountVO } from '@/types/notification'

/**
 * `GET /api/notifications/unread-count` — 当前用户未读站内消息数。
 * 管理端仅用于顶栏消息角标；完整站内消息在微信小程序中查看。
 */
export function getUnreadCount(config?: RequestConfig): Promise<UnreadCountVO> {
  return http.get<UnreadCountVO>('/notifications/unread-count', config)
}

export const notificationApi = {
  unreadCount: getUnreadCount,
}

export default notificationApi
