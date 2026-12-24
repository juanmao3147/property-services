/**
 * 报修工单相关类型（docs/API.md §6）。
 * 字段与后端 `RepairVO` / `RepairEventVO` 保持一致。
 */

export interface RepairEventVO {
  id: number
  eventType: string
  description: string | null
  operatorId: number | null
  operatorName: string | null
  operatorRole: string | null
  createdAt: string
}

export interface RepairVO {
  id: number
  orderNo: string
  communityId: number
  communityName: string
  buildingId: number | null
  buildingName: string | null
  roomId: number | null
  roomNo: string | null
  ownerUserId: number
  ownerName: string | null
  ownerPhone: string | null
  category: string
  title: string
  description: string
  contactName: string | null
  contactPhone: string | null
  urgency: string
  urgencyLabel?: string
  status: string
  statusLabel?: string
  images: string[]
  acceptorId: number | null
  acceptorName: string | null
  workerName: string | null
  assignedAt: string | null
  acceptedAt: string | null
  startedAt: string | null
  completedAt: string | null
  repairResult: string | null
  completeImages: string[]
  confirmedAt: string | null
  evaluationScore: number | null
  evaluationComment: string | null
  evaluatedAt: string | null
  reworkCount: number | null
  reworkReason: string | null
  acceptDeadline: string | null
  processDeadline: string | null
  reminderCount: number | null
  escalated: boolean
  escalatedAt: string | null
  escalationLevel: number | null
  overdue: boolean
  createdAt: string
  updatedAt: string
  events?: RepairEventVO[]
}

/** 报修列表查询参数（`GET /api/repairs`）。 */
export interface RepairQuery {
  page?: number
  size?: number
  status?: string
  urgency?: string
  keyword?: string
  communityId?: number
  overdueOnly?: boolean
}

/** 接单派工请求（workerName 可选，缺省为当前操作人姓名）。 */
export interface RepairAcceptPayload {
  workerName?: string
}

/** 提交完工请求。 */
export interface RepairCompletePayload {
  repairResult: string
  completeImages?: string[]
}

/** 管理员升级督办请求。 */
export interface RepairEscalatePayload {
  reason?: string
}

/** 手动 SLA 扫描结果（`POST /api/admin/repairs/sla-scan`）。 */
export interface RepairSlaScanResult {
  reminded: number
  escalated: number
  scannedAt: string
}

/** 参与 SLA 超时 / 可升级的活跃状态。 */
export const REPAIR_ACTIVE_STATUSES = ['PENDING', 'ASSIGNED', 'PROCESSING', 'REWORK'] as const
