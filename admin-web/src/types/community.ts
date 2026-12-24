/** `CommunityVO`（docs/API.md §4.1） */
export interface CommunityVO {
  id: number
  code: string
  name: string
  address?: string | null
  propertyCompany?: string | null
  contactPhone?: string | null
  buildingCount?: number
  roomCount?: number
  createdAt?: string
  updatedAt?: string
}

/** 数据看板筛选只需最小字段，便于复用与降级 */
export interface CommunityOption {
  id: number
  name: string
}

/** 小区新增 / 修改请求（docs/API.md §4.1） */
export interface CommunityPayload {
  code: string
  name: string
  address: string
  propertyCompany?: string | null
  contactPhone?: string | null
}

/** `BuildingVO`（docs/API.md §4.2） */
export interface BuildingVO {
  id: number
  communityId: number
  communityName: string
  code: string
  name: string
  floors: number
  totalUnits: number
  roomCount: number
  createdAt?: string
  updatedAt?: string
}

/** 楼栋新增 / 修改请求（docs/API.md §4.2） */
export interface BuildingPayload {
  communityId: number
  code: string
  name: string
  floors: number
  totalUnits: number
}

/** `GET /api/buildings` 查询参数（不分页） */
export interface BuildingQuery {
  communityId?: number
  keyword?: string
}

/** 入住状态（docs/API.md §4.3） */
export type OccupancyStatus = 'OCCUPIED' | 'VACANT' | 'RENOVATING'

/** `RoomVO`（docs/API.md §4.3） */
export interface RoomVO {
  id: number
  communityId: number
  communityName: string
  buildingId: number
  buildingName: string
  roomNo: string
  area: number
  ownerUserId?: number | null
  ownerName?: string | null
  ownerPhone?: string | null
  occupancyStatus: OccupancyStatus
  occupancyLabel?: string
  createdAt?: string
  updatedAt?: string
}

/** `GET /api/rooms` 分页查询参数（docs/API.md §4.3） */
export interface RoomQuery {
  page?: number
  size?: number
  communityId?: number
  buildingId?: number
  keyword?: string
  ownerUserId?: number
  occupancyStatus?: OccupancyStatus
}

/** 房屋新增 / 修改请求；`ownerUserId: null` 表示清空业主绑定（docs/API.md §4.3） */
export interface RoomPayload {
  buildingId: number
  roomNo: string
  area: number
  ownerUserId: number | null
  occupancyStatus: OccupancyStatus
}
