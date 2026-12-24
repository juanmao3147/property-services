/**
 * 费用与缴费相关类型（docs/API.md §8）。
 * 字段与后端 `FeeStandardVO` / `ParkingSpaceVO` / `BillVO` / `PaymentVO` 保持一致。
 */

export interface FeeStandardVO {
  id: number
  communityId: number
  communityName: string
  feeType: string
  feeTypeLabel?: string
  name: string
  unitPrice: number
  unit: string
  effectiveDate: string
  status: string
  createdAt: string
  updatedAt: string
}

export interface FeeStandardCreatePayload {
  communityId: number
  feeType: string
  name: string
  unitPrice: number
  unit: string
  effectiveDate: string
  status?: string
}

export interface FeeStandardUpdatePayload {
  name: string
  unitPrice: number
  unit: string
  effectiveDate: string
  status: string
}

export interface ParkingSpaceVO {
  id: number
  communityId: number
  communityName: string
  buildingId: number | null
  buildingName: string | null
  spaceNo: string
  ownerUserId: number | null
  ownerName: string | null
  plateNumber: string | null
  status: string
  createdAt: string
  updatedAt: string
}

export interface ParkingSpacePayload {
  communityId: number
  buildingId?: number | null
  spaceNo: string
  ownerUserId?: number | null
  plateNumber?: string
  status?: string
}

export interface PaymentVO {
  id: number
  paymentNo: string
  billId: number
  billNo: string
  communityId: number
  communityName: string
  ownerUserId: number
  ownerName: string
  feeType: string
  feeTypeLabel?: string
  period: string
  amount: number
  payMethod: string
  payMethodLabel?: string
  status: string
  paidAt: string
  remark: string | null
  createdAt: string
}

export interface BillVO {
  id: number
  billNo: string
  communityId: number
  communityName: string
  ownerUserId: number
  ownerName: string | null
  roomId: number | null
  buildingName: string | null
  roomNo: string | null
  parkingSpaceId: number | null
  spaceNo: string | null
  plateNumber: string | null
  feeType: string
  feeTypeLabel?: string
  period: string
  amount: number
  dueDate: string
  status: string
  statusLabel?: string
  paidAt: string | null
  description: string | null
  generatedAt: string | null
  createdAt: string
  updatedAt: string
  payment: PaymentVO | null
}

export interface BillQuery {
  page?: number
  size?: number
  communityId?: number
  feeType?: string
  period?: string
  status?: string
  keyword?: string
}

export interface PaymentQuery {
  page?: number
  size?: number
  communityId?: number
  feeType?: string
  period?: string
  keyword?: string
}

export interface BillGeneratePayload {
  period: string
  communityId?: number
}

export interface BillGenerateResult {
  period: string
  created: number
  skipped: number
  totalAmount: number
}

export interface OverdueResult {
  affected: number
}

export interface PayPayload {
  payMethod: string
  remark?: string
}

/** 表单辅助：`GET /api/buildings?communityId=` 的最小字段。 */
export interface BuildingOption {
  id: number
  communityId: number
  communityName?: string
  code?: string
  name: string
}

/** 表单辅助：`GET /api/users/options?role=OWNER&communityId=` 的最小字段。 */
export interface OwnerOption {
  id: number
  username: string
  realName: string | null
  phone: string | null
  communityId: number | null
  communityName: string | null
}
