import { http, type RequestConfig } from './http'
import type { DashboardQuery, DashboardVO } from '@/types/dashboard'

/**
 * `GET /api/admin/dashboard?communityId&startDate&endDate` — 统计看板（STAFF, ADMIN）。
 * 不传 communityId 表示全部小区；日期缺省时后端默认最近 30 天。
 */
export function getDashboard(params: DashboardQuery = {}, config?: RequestConfig): Promise<DashboardVO> {
  const query: Record<string, string | number> = {}
  if (params.communityId !== undefined && params.communityId !== null) {
    query.communityId = params.communityId
  }
  if (params.startDate) query.startDate = params.startDate
  if (params.endDate) query.endDate = params.endDate
  return http.get<DashboardVO>('/admin/dashboard', { ...config, params: query })
}

export const dashboardApi = {
  getDashboard,
}

export default dashboardApi
