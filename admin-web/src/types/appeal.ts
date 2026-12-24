/**
 * 便民诉求 / 投诉相关类型（docs/API.md §7）。
 * 字段与后端 `AppealVO` / `AppealEventVO` / `AppealSupervisionVO` 保持一致。
 */

export interface AppealEventVO {
  id: number
  eventType: string
  description: string | null
  operatorId: number | null
  operatorName: string | null
  operatorRole: string | null
  createdAt: string
}

export interface AppealSupervisionVO {
  id: number
  userId: number | null
  userName: string | null
  userRole: string | null
  reason: string | null
  createdAt: string
}

export interface AppealVO {
  id: number
  appealNo: string
  communityId: number
  communityName: string
  buildingId: number | null
  buildingName: string | null
  roomId: number | null
  roomNo: string | null
  ownerUserId: number
  ownerName: string | null
  ownerPhone: string | null
  contactPhone: string | null
  type: string
  typeLabel?: string
  category: string
  title: string
  content: string
  status: string
  statusLabel?: string
  handlerId: number | null
  handlerName: string | null
  result: string | null
  repliedAt: string | null
  completedAt: string | null
  superviseCount: number | null
  lastSupervisedAt: string | null
  createdAt: string
  updatedAt: string
  events?: AppealEventVO[]
  supervisions?: AppealSupervisionVO[]
}

/** 诉求列表查询参数（`GET /api/appeals`）。 */
export interface AppealQuery {
  page?: number
  size?: number
  type?: string
  category?: string
  status?: string
  keyword?: string
  communityId?: number
}

/** 反馈处理结果请求。 */
export interface AppealReplyPayload {
  result: string
}

/** 督办请求（reason 可选）。 */
export interface AppealSupervisePayload {
  reason?: string
}
