/**
 * 大修基金相关类型（docs/API.md §9）。
 * 字段与后端 `FundPublicVO` / `FundSummaryVO` / `BuildingFundVO` /
 * `FundDepositVO` / `FundExpenditureVO` / `FundReconcileVO` 保持一致。
 */

export interface FundSummaryVO {
  depositTotal: number
  expenditureTotal: number
  balance: number
  difference: number
  balanced: boolean
  depositCount: number
  expenditureCount: number
}

export interface BuildingFundVO {
  buildingId: number
  buildingName: string
  communityId: number
  communityName: string
  depositTotal: number
  expenditureTotal: number
  balance: number
  difference: number
  balanced: boolean
  depositCount: number
  expenditureCount: number
  updatedAt: string | null
}

export interface FundDepositVO {
  id: number
  communityId: number
  communityName: string
  buildingId: number
  buildingName: string
  depositorName: string
  roomNo: string | null
  amount: number
  depositDate: string
  voucherNo: string | null
  remark: string | null
  createdByName: string | null
  createdAt: string
}

export interface FundExpenditureVO {
  id: number
  communityId: number
  communityName: string
  buildingId: number
  buildingName: string
  projectName: string
  amount: number
  expenseDate: string
  supplier: string | null
  description: string | null
  voucherNo: string | null
  createdByName: string | null
  createdAt: string
}

export interface FundPublicVO {
  summary: FundSummaryVO
  checkedAt: string
  buildings: BuildingFundVO[]
  deposits: FundDepositVO[]
  expenditures: FundExpenditureVO[]
}

export interface FundReconcileVO {
  balanced: boolean
  differenceTotal: number
  checkedAt: string
  buildings: BuildingFundVO[]
}

/** 基金流水分页查询参数（缴存 / 支出共用）。 */
export interface FundQuery {
  page?: number
  size?: number
  communityId?: number
  buildingId?: number
  keyword?: string
}

export interface FundDepositPayload {
  buildingId: number
  depositorName: string
  roomNo?: string
  amount: number
  depositDate: string
  voucherNo?: string
  remark?: string
}

export interface FundExpenditurePayload {
  buildingId: number
  projectName: string
  amount: number
  expenseDate: string
  supplier?: string
  description?: string
  voucherNo?: string
}
