import { http, type RequestConfig } from './http'
import type { PageResult } from '@/types/api'
import type {
  BillGeneratePayload,
  BillGenerateResult,
  BillQuery,
  BillVO,
  BuildingOption,
  FeeStandardCreatePayload,
  FeeStandardUpdatePayload,
  FeeStandardVO,
  OverdueResult,
  OwnerOption,
  ParkingSpacePayload,
  ParkingSpaceVO,
  PaymentQuery,
  PaymentVO,
  PayPayload,
} from '@/types/billing'

/* -------------------------------------------------------------------------- */
/* 账单 / 缴费                                                                 */
/* -------------------------------------------------------------------------- */

function cleanNumber(value: number | null | undefined): number | undefined {
  return value === null || value === undefined || Number.isNaN(value) ? undefined : value
}

function buildBillQuery(params: BillQuery): Record<string, string | number> {
  const query: Record<string, string | number> = {}
  if (params.page) query.page = params.page
  if (params.size) query.size = params.size
  const communityId = cleanNumber(params.communityId)
  if (communityId !== undefined) query.communityId = communityId
  if (params.feeType) query.feeType = params.feeType
  if (params.period) query.period = params.period
  if (params.status) query.status = params.status
  if (params.keyword?.trim()) query.keyword = params.keyword.trim()
  return query
}

/** `GET /api/bills` — 账单分页。 */
export function listBills(params: BillQuery = {}, config?: RequestConfig): Promise<PageResult<BillVO>> {
  return http.get<PageResult<BillVO>>('/bills', { ...config, params: buildBillQuery(params) })
}

/** `GET /api/bills/{id}` — 账单详情（含 payment）。 */
export function getBill(id: number, config?: RequestConfig): Promise<BillVO> {
  return http.get<BillVO>(`/bills/${id}`, config)
}

/** `POST /api/bills/{id}/pay` — 登记缴费（STAFF/ADMIN 可代登记）。 */
export function payBill(id: number, payload: PayPayload, config?: RequestConfig): Promise<PaymentVO> {
  const body: PayPayload = { payMethod: payload.payMethod }
  if (payload.remark?.trim()) body.remark = payload.remark.trim()
  return http.post<PaymentVO>(`/bills/${id}/pay`, body, config)
}

/** `POST /api/bills/generate` — 幂等生成月度账单。 */
export function generateBills(
  payload: BillGeneratePayload,
  config?: RequestConfig,
): Promise<BillGenerateResult> {
  const body: BillGeneratePayload = { period: payload.period }
  const communityId = cleanNumber(payload.communityId)
  if (communityId !== undefined) body.communityId = communityId
  return http.post<BillGenerateResult>('/bills/generate', body, config)
}

/** `POST /api/bills/mark-overdue` — 将到期未缴的 UNPAID 账单标记为 OVERDUE。 */
export function markOverdueBills(config?: RequestConfig): Promise<OverdueResult> {
  return http.post<OverdueResult>('/bills/mark-overdue', undefined, config)
}

/** `GET /api/payments` — 缴费记录分页。 */
export function listPayments(
  params: PaymentQuery = {},
  config?: RequestConfig,
): Promise<PageResult<PaymentVO>> {
  return http.get<PageResult<PaymentVO>>('/payments', {
    ...config,
    params: buildBillQuery({ ...params }),
  })
}

/* -------------------------------------------------------------------------- */
/* 收费标准                                                                    */
/* -------------------------------------------------------------------------- */

/** `GET /api/fee-standards?communityId=` — 收费标准列表（不分页）。 */
export function listFeeStandards(communityId?: number, config?: RequestConfig): Promise<FeeStandardVO[]> {
  const params: Record<string, number> = {}
  if (communityId) params.communityId = communityId
  return http.get<FeeStandardVO[]>('/fee-standards', { ...config, params })
}

export function createFeeStandard(
  payload: FeeStandardCreatePayload,
  config?: RequestConfig,
): Promise<FeeStandardVO> {
  return http.post<FeeStandardVO>('/fee-standards', payload, config)
}

export function updateFeeStandard(
  id: number,
  payload: FeeStandardUpdatePayload,
  config?: RequestConfig,
): Promise<FeeStandardVO> {
  return http.put<FeeStandardVO>(`/fee-standards/${id}`, payload, config)
}

/* -------------------------------------------------------------------------- */
/* 停车位                                                                      */
/* -------------------------------------------------------------------------- */

export interface ParkingQuery {
  communityId?: number
  keyword?: string
}

/** `GET /api/parking-spaces?communityId=&keyword=` — 停车位列表（不分页）。 */
export function listParkingSpaces(
  params: ParkingQuery = {},
  config?: RequestConfig,
): Promise<ParkingSpaceVO[]> {
  const query: Record<string, string | number> = {}
  const communityId = cleanNumber(params.communityId)
  if (communityId !== undefined) query.communityId = communityId
  if (params.keyword?.trim()) query.keyword = params.keyword.trim()
  return http.get<ParkingSpaceVO[]>('/parking-spaces', { ...config, params: query })
}

export function createParkingSpace(
  payload: ParkingSpacePayload,
  config?: RequestConfig,
): Promise<ParkingSpaceVO> {
  return http.post<ParkingSpaceVO>('/parking-spaces', normalizeParkingPayload(payload), config)
}

export function updateParkingSpace(
  id: number,
  payload: ParkingSpacePayload,
  config?: RequestConfig,
): Promise<ParkingSpaceVO> {
  return http.put<ParkingSpaceVO>(`/parking-spaces/${id}`, normalizeParkingPayload(payload), config)
}

export function deleteParkingSpace(id: number, config?: RequestConfig): Promise<null> {
  return http.delete<null>(`/parking-spaces/${id}`, config)
}

/** PUT 为全量字段：可选字段显式传 null 以清空。 */
function normalizeParkingPayload(payload: ParkingSpacePayload): ParkingSpacePayload {
  return {
    communityId: payload.communityId,
    buildingId: payload.buildingId ?? null,
    spaceNo: payload.spaceNo.trim(),
    ownerUserId: payload.ownerUserId ?? null,
    plateNumber: payload.plateNumber?.trim() || undefined,
    status: payload.status ?? 'ACTIVE',
  }
}

/* -------------------------------------------------------------------------- */
/* 表单下拉依赖（楼栋 / 业主）                                                 */
/* -------------------------------------------------------------------------- */

/** `GET /api/buildings?communityId=` — 楼栋下拉（按小区联动）。 */
export function listBuildingOptions(communityId?: number, config?: RequestConfig): Promise<BuildingOption[]> {
  const params: Record<string, number> = {}
  if (communityId) params.communityId = communityId
  return http.get<BuildingOption[]>('/buildings', { ...config, params })
}

/** `GET /api/users/options?role=OWNER&communityId=` — 业主下拉（按小区联动）。 */
export function listOwnerOptions(communityId?: number, config?: RequestConfig): Promise<OwnerOption[]> {
  const params: Record<string, string | number> = { role: 'OWNER' }
  if (communityId) params.communityId = communityId
  return http.get<OwnerOption[]>('/users/options', { ...config, params })
}

export const billingApi = {
  bills: {
    list: listBills,
    detail: getBill,
    pay: payBill,
    generate: generateBills,
    markOverdue: markOverdueBills,
  },
  payments: {
    list: listPayments,
  },
  feeStandards: {
    list: listFeeStandards,
    create: createFeeStandard,
    update: updateFeeStandard,
  },
  parkingSpaces: {
    list: listParkingSpaces,
    create: createParkingSpace,
    update: updateParkingSpace,
    remove: deleteParkingSpace,
  },
  options: {
    buildings: listBuildingOptions,
    owners: listOwnerOptions,
  },
}

export default billingApi
