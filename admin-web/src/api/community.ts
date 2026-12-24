import { http, type RequestConfig } from './http'
import type { CommunityVO } from '@/types/community'

/**
 * `GET /api/communities` — 全量小区列表（任意登录用户，含楼栋 / 房屋统计）。
 * 当前管理端核心仅用于数据看板的小区筛选；admin-community 页面代理可在本文件继续扩展 CRUD / 楼栋 / 房屋 API。
 */
export function listCommunities(config?: RequestConfig): Promise<CommunityVO[]> {
  return http.get<CommunityVO[]>('/communities', config)
}

export const communityApi = {
  list: listCommunities,
}

export default communityApi
