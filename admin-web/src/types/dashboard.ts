/**
 * 统计看板契约类型（docs/API.md §10）。
 * 字段名与后端 `DashboardVO` 一一对应，请勿在页面里自行改名。
 */
export interface DashboardQuery {
  communityId?: number
  /** yyyy-MM-dd；不传时后端默认最近 30 天 */
  startDate?: string
  /** yyyy-MM-dd；不传时后端默认最近 30 天 */
  endDate?: string
}

export interface DashboardFilters {
  communityId: number | null
  startDate: string
  endDate: string
}

export interface DashboardOverview {
  communityCount: number
  buildingCount: number
  roomCount: number
  ownerCount: number
  repairTotal: number
  repairOpen: number
  repairOverdue: number
  repairEvaluated: number
  avgEvaluationScore: number
  appealTotal: number
  appealOpen: number
  appealCompleted: number
  appealSuperviseTotal: number
  billTotal: number
  billAmountTotal: number
  billAmountPaid: number
  billAmountUnpaid: number
  collectionRate: number
  overdueBillCount: number
  overdueAmount: number
  announcementTotal: number
  announcementPublished: number
  announcementViewTotal: number
  fundDepositTotal: number
  fundExpenditureTotal: number
  fundBalance: number
  fundBalanced: boolean
}

export interface RepairStatusBucket {
  status: string
  label: string
  count: number
}

export interface RepairTrendPoint {
  date: string
  created: number
  completed: number
}

export interface RepairCategoryBucket {
  category: string
  count: number
}

export interface AppealStatusBucket {
  status: string
  label: string
  count: number
}

export interface AppealTypeBucket {
  type: string
  label: string
  count: number
}

export interface AppealTrendPoint {
  date: string
  created: number
  completed: number
}

export interface FeeCollectionPeriod {
  period: string
  billCount: number
  totalAmount: number
  paidAmount: number
  unpaidAmount: number
  collectionRate: number
}

export interface FeeStatusBucket {
  status: string
  label: string
  count: number
  amount: number
}

export interface FeeTypeBucket {
  feeType: string
  label: string
  count: number
  amount: number
}

export interface AnnouncementByCommunity {
  communityId: number
  communityName: string
  total: number
  published: number
  viewCount: number
}

export interface RepairByCommunity {
  communityId: number
  communityName: string
  total: number
  open: number
  overdue: number
  evaluated: number
}

export interface AppealByCommunity {
  communityId: number
  communityName: string
  total: number
  open: number
  completed: number
}

export interface FeeByCommunity {
  communityId: number
  communityName: string
  billCount: number
  totalAmount: number
  paidAmount: number
  unpaidAmount: number
  collectionRate: number
  overdueCount: number
}

export interface DashboardVO {
  filters: DashboardFilters
  overview: DashboardOverview
  repairStatusDistribution: RepairStatusBucket[]
  repairTrend: RepairTrendPoint[]
  repairCategoryDistribution: RepairCategoryBucket[]
  appealStatusDistribution: AppealStatusBucket[]
  appealTypeDistribution: AppealTypeBucket[]
  appealTrend: AppealTrendPoint[]
  feeCollectionByPeriod: FeeCollectionPeriod[]
  feeStatusDistribution: FeeStatusBucket[]
  feeTypeDistribution: FeeTypeBucket[]
  announcementByCommunity: AnnouncementByCommunity[]
  repairByCommunity: RepairByCommunity[]
  appealByCommunity: AppealByCommunity[]
  feeByCommunity: FeeByCommunity[]
}
