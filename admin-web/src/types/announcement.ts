/** 公告分类（docs/API.md §5） */
export type AnnouncementCategory = 'NOTICE' | 'RENOVATION'

/** 公告状态（docs/API.md §5） */
export type AnnouncementStatus = 'DRAFT' | 'PUBLISHED'

/** `AnnouncementVO`（docs/API.md §5） */
export interface AnnouncementVO {
  id: number
  communityId: number
  communityName: string
  category: AnnouncementCategory
  categoryLabel?: string
  title: string
  content: string
  isPinned: boolean
  status: AnnouncementStatus
  statusLabel?: string
  publishedAt?: string | null
  publisherId?: number | null
  publisherName?: string | null
  viewCount: number
  createdAt?: string
  updatedAt?: string
}

/** `GET /api/announcements` 分页查询参数（docs/API.md §5） */
export interface AnnouncementQuery {
  page?: number
  size?: number
  communityId?: number
  category?: AnnouncementCategory
  keyword?: string
  status?: AnnouncementStatus
}

/** 公告新增 / 修改请求（docs/API.md §5） */
export interface AnnouncementPayload {
  communityId: number
  category: AnnouncementCategory
  title: string
  content: string
  isPinned: boolean
  status: AnnouncementStatus
}
