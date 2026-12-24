import { http, type RequestConfig } from './http'
import type { PageResult } from '@/types/api'
import type {
  BuildingPayload,
  BuildingQuery,
  BuildingVO,
  CommunityPayload,
  CommunityVO,
  RoomPayload,
  RoomQuery,
  RoomVO,
} from '@/types/community'

/**
 * 小区 / 楼栋 / 房屋 API（docs/API.md §4）。
 * 所有 URL 不带 `/api` 前缀（http 的 baseURL 已处理）。
 */

/* -------------------------------- 小区 ---------------------------------- */

/** `GET /api/communities` — 全量小区列表（任意登录用户，含楼栋 / 房屋统计）。 */
export function listCommunities(config?: RequestConfig): Promise<CommunityVO[]> {
  return http.get<CommunityVO[]>('/communities', config)
}

/** `POST /api/communities` — 新增小区（仅 ADMIN）。 */
export function createCommunity(payload: CommunityPayload, config?: RequestConfig): Promise<CommunityVO> {
  return http.post<CommunityVO>('/communities', payload, config)
}

/** `PUT /api/communities/{id}` — 编辑小区（仅 ADMIN）。 */
export function updateCommunity(
  id: number,
  payload: CommunityPayload,
  config?: RequestConfig,
): Promise<CommunityVO> {
  return http.put<CommunityVO>(`/communities/${id}`, payload, config)
}

/** `DELETE /api/communities/{id}` — 删除小区（仅 ADMIN；存在楼栋时 409）。 */
export function deleteCommunity(id: number, config?: RequestConfig): Promise<null> {
  return http.delete<null>(`/communities/${id}`, config)
}

/* -------------------------------- 楼栋 ---------------------------------- */

/** `GET /api/buildings?communityId=&keyword=` — 不分页楼栋列表（任意登录用户）。 */
export function listBuildings(params: BuildingQuery = {}, config?: RequestConfig): Promise<BuildingVO[]> {
  return http.get<BuildingVO[]>('/buildings', { ...config, params })
}

/** `POST /api/buildings` — 新增楼栋（STAFF / ADMIN）。 */
export function createBuilding(payload: BuildingPayload, config?: RequestConfig): Promise<BuildingVO> {
  return http.post<BuildingVO>('/buildings', payload, config)
}

/** `PUT /api/buildings/{id}` — 编辑楼栋（STAFF / ADMIN）。 */
export function updateBuilding(
  id: number,
  payload: BuildingPayload,
  config?: RequestConfig,
): Promise<BuildingVO> {
  return http.put<BuildingVO>(`/buildings/${id}`, payload, config)
}

/** `DELETE /api/buildings/{id}` — 删除楼栋（STAFF / ADMIN；存在房屋时 409）。 */
export function deleteBuilding(id: number, config?: RequestConfig): Promise<null> {
  return http.delete<null>(`/buildings/${id}`, config)
}

/* -------------------------------- 房屋 ---------------------------------- */

/** `GET /api/rooms` — 房屋分页列表（STAFF / ADMIN）。 */
export function listRooms(params: RoomQuery, config?: RequestConfig): Promise<PageResult<RoomVO>> {
  return http.get<PageResult<RoomVO>>('/rooms', { ...config, params })
}

/** `POST /api/rooms` — 新增房屋（STAFF / ADMIN）。 */
export function createRoom(payload: RoomPayload, config?: RequestConfig): Promise<RoomVO> {
  return http.post<RoomVO>('/rooms', payload, config)
}

/** `PUT /api/rooms/{id}` — 编辑房屋（STAFF / ADMIN）。 */
export function updateRoom(id: number, payload: RoomPayload, config?: RequestConfig): Promise<RoomVO> {
  return http.put<RoomVO>(`/rooms/${id}`, payload, config)
}

/** `DELETE /api/rooms/{id}` — 删除房屋（STAFF / ADMIN；存在关联数据时 409）。 */
export function deleteRoom(id: number, config?: RequestConfig): Promise<null> {
  return http.delete<null>(`/rooms/${id}`, config)
}

export const communityApi = {
  list: listCommunities,
  create: createCommunity,
  update: updateCommunity,
  remove: deleteCommunity,
  listBuildings,
  createBuilding,
  updateBuilding,
  removeBuilding: deleteBuilding,
  listRooms,
  createRoom,
  updateRoom,
  removeRoom: deleteRoom,
}

export default communityApi
