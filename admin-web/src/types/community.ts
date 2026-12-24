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
