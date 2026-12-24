import { http, type RequestConfig } from './http'
import type { PageResult } from '@/types/api'
import type {
  FundDepositPayload,
  FundDepositVO,
  FundExpenditurePayload,
  FundExpenditureVO,
  FundPublicVO,
  FundQuery,
  FundReconcileVO,
} from '@/types/fund'

function buildQuery(params: FundQuery): Record<string, string | number> {
  const query: Record<string, string | number> = {}
  if (params.page) query.page = params.page
  if (params.size) query.size = params.size
  if (params.communityId) query.communityId = params.communityId
  if (params.buildingId) query.buildingId = params.buildingId
  if (params.keyword?.trim()) query.keyword = params.keyword.trim()
  return query
}

export interface FundPublicQuery {
  communityId?: number
  buildingId?: number
}

/** `GET /api/fund/public?communityId=&buildingId=` — 公开公示口径（汇总 / 楼栋平衡 / 流水）。 */
export function getFundPublic(
  params: FundPublicQuery = {},
  config?: RequestConfig,
): Promise<FundPublicVO> {
  const query: Record<string, number> = {}
  if (params.communityId) query.communityId = params.communityId
  if (params.buildingId) query.buildingId = params.buildingId
  return http.get<FundPublicVO>('/fund/public', { ...config, params: query })
}

/** `GET /api/fund/deposits` — 缴存流水分页（STAFF/ADMIN）。 */
export function listFundDeposits(
  params: FundQuery = {},
  config?: RequestConfig,
): Promise<PageResult<FundDepositVO>> {
  return http.get<PageResult<FundDepositVO>>('/fund/deposits', { ...config, params: buildQuery(params) })
}

/** `GET /api/fund/expenditures` — 项目支出流水分页（STAFF/ADMIN）。 */
export function listFundExpenditures(
  params: FundQuery = {},
  config?: RequestConfig,
): Promise<PageResult<FundExpenditureVO>> {
  return http.get<PageResult<FundExpenditureVO>>('/fund/expenditures', {
    ...config,
    params: buildQuery(params),
  })
}

/** `POST /api/fund/deposits` — 登记缴存。 */
export function createFundDeposit(
  payload: FundDepositPayload,
  config?: RequestConfig,
): Promise<FundDepositVO> {
  const body: FundDepositPayload = {
    buildingId: payload.buildingId,
    depositorName: payload.depositorName.trim(),
    amount: payload.amount,
    depositDate: payload.depositDate,
  }
  if (payload.roomNo?.trim()) body.roomNo = payload.roomNo.trim()
  if (payload.voucherNo?.trim()) body.voucherNo = payload.voucherNo.trim()
  if (payload.remark?.trim()) body.remark = payload.remark.trim()
  return http.post<FundDepositVO>('/fund/deposits', body, config)
}

/** `POST /api/fund/expenditures` — 登记项目支出（余额不足返回 409）。 */
export function createFundExpenditure(
  payload: FundExpenditurePayload,
  config?: RequestConfig,
): Promise<FundExpenditureVO> {
  const body: FundExpenditurePayload = {
    buildingId: payload.buildingId,
    projectName: payload.projectName.trim(),
    amount: payload.amount,
    expenseDate: payload.expenseDate,
  }
  if (payload.supplier?.trim()) body.supplier = payload.supplier.trim()
  if (payload.description?.trim()) body.description = payload.description.trim()
  if (payload.voucherNo?.trim()) body.voucherNo = payload.voucherNo.trim()
  return http.post<FundExpenditureVO>('/fund/expenditures', body, config)
}

/** `POST /api/fund/reconcile?communityId=` — 重新汇总流水并与台账比对（不自动改账）。 */
export function reconcileFund(communityId?: number, config?: RequestConfig): Promise<FundReconcileVO> {
  const params: Record<string, number> = {}
  if (communityId) params.communityId = communityId
  return http.post<FundReconcileVO>('/fund/reconcile', undefined, { ...config, params })
}

export const fundApi = {
  public: getFundPublic,
  deposits: listFundDeposits,
  expenditures: listFundExpenditures,
  createDeposit: createFundDeposit,
  createExpenditure: createFundExpenditure,
  reconcile: reconcileFund,
}

export default fundApi
