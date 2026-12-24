/**
 * 管理端统一中文枚举 / 映射 / 配色（供 Dashboard、后续业务页面与 StatusTag 复用）。
 *
 * 约定：
 * - `*_META`：`{ label, type, color }`；`type` 为 Element Plus Tag 语义色，`color` 为图表用十六进制色。
 * - `*_LABELS`：`value → 中文`，用于表格 / 详情兜底。
 * - `*_OPTIONS`：`{ label, value }[]`，直接绑定 el-select / el-radio-group。
 * - `StatusTag.vue` 通过 `STATUS_META_REGISTRY`（type + value）渲染中文标签。
 *
 * 枚举值以 docs/API.md 为准；若后续新增后端枚举，请在此补充（页面不要各自硬编码中文）。
 */

export type TagTone = 'primary' | 'success' | 'info' | 'warning' | 'danger'

export interface StatusMeta {
  /** 中文展示文案 */
  label: string
  /** Element Plus el-tag 的 type */
  type: TagTone
  /** 图表 / 强调色（与整体绿 / 青 / 橙 / 红 / 灰配色一致） */
  color: string
}

export type StatusMetaMap = Record<string, StatusMeta>

export interface OptionItem<T extends string | number = string> {
  label: string
  value: T
}

function toLabelMap(meta: StatusMetaMap): Record<string, string> {
  return Object.fromEntries(Object.entries(meta).map(([value, item]) => [value, item.label]))
}

function toOptionList(meta: StatusMetaMap): OptionItem[] {
  return Object.entries(meta).map(([value, item]) => ({ value, label: item.label }))
}

/* -------------------------------------------------------------------------- */
/* 报修工单（docs/API.md §6）                                                   */
/* -------------------------------------------------------------------------- */

/** 状态机顺序：PENDING → ASSIGNED → PROCESSING → PENDING_CONFIRM → CONFIRMED → EVALUATED（含 REWORK） */
export const REPAIR_STATUS_META: StatusMetaMap = {
  PENDING: { label: '待受理', type: 'warning', color: '#e2a23c' },
  ASSIGNED: { label: '已派工', type: 'primary', color: '#5c9fb2' },
  PROCESSING: { label: '维修中', type: 'primary', color: '#1f9d84' },
  PENDING_CONFIRM: { label: '待业主确认', type: 'warning', color: '#d4b35a' },
  REWORK: { label: '重新处理中', type: 'danger', color: '#d96155' },
  CONFIRMED: { label: '已确认', type: 'success', color: '#6fbf97' },
  EVALUATED: { label: '已评价', type: 'success', color: '#0e7c5b' },
}

export const REPAIR_STATUS_LABELS: Record<string, string> = toLabelMap(REPAIR_STATUS_META)
export const REPAIR_STATUS_OPTIONS: OptionItem[] = toOptionList(REPAIR_STATUS_META)
/** 报修状态在图表中的展示顺序（与状态机一致） */
export const REPAIR_STATUS_ORDER: string[] = Object.keys(REPAIR_STATUS_META)

export const REPAIR_URGENCY_META: StatusMetaMap = {
  NORMAL: { label: '普通', type: 'info', color: '#8a9a95' },
  URGENT: { label: '紧急', type: 'danger', color: '#d95d55' },
}
export const REPAIR_URGENCY_LABELS: Record<string, string> = toLabelMap(REPAIR_URGENCY_META)
export const REPAIR_URGENCY_OPTIONS: OptionItem[] = toOptionList(REPAIR_URGENCY_META)

/** 报修分类为后端约定文本（种子数据中的常见值），用于筛选与表单建议项。 */
export const REPAIR_CATEGORY_OPTIONS: OptionItem[] = [
  '水电维修',
  '管道疏通',
  '电路照明',
  '门窗锁具',
  '家电维修',
  '公共设施',
  '其他',
].map((label) => ({ label, value: label }))

export const REPAIR_EVENT_META: StatusMetaMap = {
  SUBMITTED: { label: '提交报修', type: 'info', color: '#8a9a95' },
  ACCEPTED: { label: '受理派工', type: 'primary', color: '#5c9fb2' },
  STARTED: { label: '开始维修', type: 'primary', color: '#1f9d84' },
  COMPLETED: { label: '提交完工', type: 'success', color: '#6fbf97' },
  CONFIRMED: { label: '确认完成', type: 'success', color: '#0e7c5b' },
  EVALUATED: { label: '服务评价', type: 'success', color: '#0e7c5b' },
  REJECTED: { label: '退回重办', type: 'danger', color: '#d96155' },
  REMINDER: { label: '超时提醒', type: 'warning', color: '#e2a23c' },
  ESCALATED: { label: '升级督办', type: 'danger', color: '#c74a42' },
}
export const REPAIR_EVENT_LABELS: Record<string, string> = toLabelMap(REPAIR_EVENT_META)

/* -------------------------------------------------------------------------- */
/* 便民诉求与投诉（docs/API.md §7）                                            */
/* -------------------------------------------------------------------------- */

export const APPEAL_STATUS_META: StatusMetaMap = {
  PENDING: { label: '待受理', type: 'warning', color: '#e2a23c' },
  ACCEPTED: { label: '已受理', type: 'primary', color: '#5c9fb2' },
  PROCESSING: { label: '处理中', type: 'primary', color: '#1f9d84' },
  REPLIED: { label: '待确认办结', type: 'warning', color: '#d4b35a' },
  COMPLETED: { label: '已办结', type: 'success', color: '#0e7c5b' },
}
export const APPEAL_STATUS_LABELS: Record<string, string> = toLabelMap(APPEAL_STATUS_META)
export const APPEAL_STATUS_OPTIONS: OptionItem[] = toOptionList(APPEAL_STATUS_META)
export const APPEAL_STATUS_ORDER: string[] = Object.keys(APPEAL_STATUS_META)

export const APPEAL_TYPE_META: StatusMetaMap = {
  APPEAL: { label: '便民诉求', type: 'primary', color: '#0f9167' },
  COMPLAINT: { label: '投诉', type: 'warning', color: '#e2a23c' },
}
export const APPEAL_TYPE_LABELS: Record<string, string> = toLabelMap(APPEAL_TYPE_META)
export const APPEAL_TYPE_OPTIONS: OptionItem[] = toOptionList(APPEAL_TYPE_META)

const APPEAL_CATEGORY_VALUES = ['环境卫生', '设施设备', '停车管理', '噪音扰民', '物业服务', '邻里纠纷', '其他']
const CATEGORY_COLORS = ['#0f9167', '#1f9d84', '#e2a23c', '#d96155', '#5c9fb2', '#8a9a95', '#6fbf97']

export const APPEAL_CATEGORY_META: StatusMetaMap = Object.fromEntries(
  APPEAL_CATEGORY_VALUES.map((label, index) => [
    label,
    { label, type: 'info' as const, color: CATEGORY_COLORS[index % CATEGORY_COLORS.length] },
  ]),
)
export const APPEAL_CATEGORY_LABELS: Record<string, string> = toLabelMap(APPEAL_CATEGORY_META)
export const APPEAL_CATEGORY_OPTIONS: OptionItem[] = toOptionList(APPEAL_CATEGORY_META)

export const APPEAL_EVENT_META: StatusMetaMap = {
  SUBMITTED: { label: '提交诉求', type: 'info', color: '#8a9a95' },
  ACCEPTED: { label: '受理', type: 'primary', color: '#5c9fb2' },
  PROCESSING: { label: '开始处理', type: 'primary', color: '#1f9d84' },
  SUPERVISED: { label: '督办', type: 'warning', color: '#e2a23c' },
  REPLIED: { label: '反馈结果', type: 'primary', color: '#6fbf97' },
  COMPLETED: { label: '办结', type: 'success', color: '#0e7c5b' },
}
export const APPEAL_EVENT_LABELS: Record<string, string> = toLabelMap(APPEAL_EVENT_META)

/* -------------------------------------------------------------------------- */
/* 费用与缴费（docs/API.md §8）                                                */
/* -------------------------------------------------------------------------- */

export const BILL_STATUS_META: StatusMetaMap = {
  UNPAID: { label: '待缴费', type: 'warning', color: '#e2a23c' },
  PAID: { label: '已缴清', type: 'success', color: '#0f9167' },
  OVERDUE: { label: '已逾期', type: 'danger', color: '#d95d55' },
}
export const BILL_STATUS_LABELS: Record<string, string> = toLabelMap(BILL_STATUS_META)
export const BILL_STATUS_OPTIONS: OptionItem[] = toOptionList(BILL_STATUS_META)
export const BILL_STATUS_ORDER: string[] = Object.keys(BILL_STATUS_META)

export const FEE_TYPE_META: StatusMetaMap = {
  PROPERTY: { label: '物业费', type: 'primary', color: '#0f9167' },
  PARKING: { label: '停车费', type: 'warning', color: '#e2a23c' },
}
export const FEE_TYPE_LABELS: Record<string, string> = toLabelMap(FEE_TYPE_META)
export const FEE_TYPE_OPTIONS: OptionItem[] = toOptionList(FEE_TYPE_META)

export const PAY_METHOD_META: StatusMetaMap = {
  WECHAT: { label: '微信支付', type: 'success', color: '#18a46b' },
  ALIPAY: { label: '支付宝', type: 'primary', color: '#3a8ec9' },
  BANK: { label: '银行卡', type: 'info', color: '#8a9a95' },
}
export const PAY_METHOD_LABELS: Record<string, string> = toLabelMap(PAY_METHOD_META)
export const PAY_METHOD_OPTIONS: OptionItem[] = toOptionList(PAY_METHOD_META)

export const FEE_STANDARD_STATUS_META: StatusMetaMap = {
  ACTIVE: { label: '生效中', type: 'success', color: '#0f9167' },
  INACTIVE: { label: '已停用', type: 'info', color: '#8a9a95' },
}
export const FEE_STANDARD_STATUS_LABELS: Record<string, string> = toLabelMap(FEE_STANDARD_STATUS_META)
export const FEE_STANDARD_STATUS_OPTIONS: OptionItem[] = toOptionList(FEE_STANDARD_STATUS_META)

export const PARKING_STATUS_META: StatusMetaMap = {
  ACTIVE: { label: '使用中', type: 'success', color: '#0f9167' },
  INACTIVE: { label: '已停用', type: 'info', color: '#8a9a95' },
}
export const PARKING_STATUS_LABELS: Record<string, string> = toLabelMap(PARKING_STATUS_META)
export const PARKING_STATUS_OPTIONS: OptionItem[] = toOptionList(PARKING_STATUS_META)

/* -------------------------------------------------------------------------- */
/* 公告 / 房屋 / 角色 / 用户 / 审计 / 消息                                     */
/* -------------------------------------------------------------------------- */

export const ANNOUNCEMENT_CATEGORY_META: StatusMetaMap = {
  NOTICE: { label: '小区公告', type: 'primary', color: '#0f9167' },
  RENOVATION: { label: '装修通知', type: 'warning', color: '#e2a23c' },
}
export const ANNOUNCEMENT_CATEGORY_LABELS: Record<string, string> = toLabelMap(ANNOUNCEMENT_CATEGORY_META)
export const ANNOUNCEMENT_CATEGORY_OPTIONS: OptionItem[] = toOptionList(ANNOUNCEMENT_CATEGORY_META)

export const ANNOUNCEMENT_STATUS_META: StatusMetaMap = {
  DRAFT: { label: '草稿', type: 'info', color: '#8a9a95' },
  PUBLISHED: { label: '已发布', type: 'success', color: '#0f9167' },
}
export const ANNOUNCEMENT_STATUS_LABELS: Record<string, string> = toLabelMap(ANNOUNCEMENT_STATUS_META)
export const ANNOUNCEMENT_STATUS_OPTIONS: OptionItem[] = toOptionList(ANNOUNCEMENT_STATUS_META)

export const OCCUPANCY_STATUS_META: StatusMetaMap = {
  OCCUPIED: { label: '已入住', type: 'success', color: '#0f9167' },
  VACANT: { label: '空置', type: 'info', color: '#8a9a95' },
  RENOVATING: { label: '装修中', type: 'warning', color: '#e2a23c' },
}
export const OCCUPANCY_STATUS_LABELS: Record<string, string> = toLabelMap(OCCUPANCY_STATUS_META)
export const OCCUPANCY_STATUS_OPTIONS: OptionItem[] = toOptionList(OCCUPANCY_STATUS_META)

export const ROLE_META: StatusMetaMap = {
  ADMIN: { label: '系统管理员', type: 'success', color: '#0e7c5b' },
  STAFF: { label: '物业工作人员', type: 'primary', color: '#1f9d84' },
  OWNER: { label: '小区业主', type: 'info', color: '#8a9a95' },
}
export const ROLE_LABELS: Record<string, string> = toLabelMap(ROLE_META)
export const ROLE_OPTIONS: OptionItem[] = toOptionList(ROLE_META)

export const USER_STATUS_META: StatusMetaMap = {
  '1': { label: '启用', type: 'success', color: '#0f9167' },
  '0': { label: '停用', type: 'info', color: '#8a9a95' },
}
export const USER_STATUS_LABELS: Record<string, string> = toLabelMap(USER_STATUS_META)
export const USER_STATUS_OPTIONS: OptionItem<number>[] = [
  { label: '启用', value: 1 },
  { label: '停用', value: 0 },
]

export const AUDIT_RESULT_META: StatusMetaMap = {
  SUCCESS: { label: '成功', type: 'success', color: '#0f9167' },
  FAILURE: { label: '失败', type: 'danger', color: '#d95d55' },
}
export const AUDIT_RESULT_LABELS: Record<string, string> = toLabelMap(AUDIT_RESULT_META)
export const AUDIT_RESULT_OPTIONS: OptionItem[] = toOptionList(AUDIT_RESULT_META)

export const NOTIFICATION_TYPE_META: StatusMetaMap = {
  REPAIR: { label: '报修', type: 'primary', color: '#1f9d84' },
  APPEAL: { label: '诉求', type: 'warning', color: '#e2a23c' },
  BILL: { label: '账单', type: 'success', color: '#0f9167' },
  ANNOUNCEMENT: { label: '公告', type: 'info', color: '#5c9fb2' },
  FUND: { label: '大修基金', type: 'success', color: '#6fbf97' },
  SYSTEM: { label: '系统', type: 'info', color: '#8a9a95' },
}
export const NOTIFICATION_TYPE_LABELS: Record<string, string> = toLabelMap(NOTIFICATION_TYPE_META)
export const NOTIFICATION_TYPE_OPTIONS: OptionItem[] = toOptionList(NOTIFICATION_TYPE_META)

export const PUSH_STATUS_META: StatusMetaMap = {
  PENDING: { label: '待推送', type: 'info', color: '#8a9a95' },
  MOCK: { label: '模拟推送', type: 'info', color: '#5c9fb2' },
  SENT: { label: '已发送', type: 'success', color: '#0f9167' },
  FAILED: { label: '推送失败', type: 'danger', color: '#d95d55' },
  SKIPPED: { label: '已跳过', type: 'info', color: '#8a9a95' },
}
export const PUSH_STATUS_LABELS: Record<string, string> = toLabelMap(PUSH_STATUS_META)
export const PUSH_STATUS_OPTIONS: OptionItem[] = toOptionList(PUSH_STATUS_META)

/* -------------------------------------------------------------------------- */
/* StatusTag 注册表与查询助手                                                   */
/* -------------------------------------------------------------------------- */

export const STATUS_META_REGISTRY = {
  repairStatus: REPAIR_STATUS_META,
  repairUrgency: REPAIR_URGENCY_META,
  repairEvent: REPAIR_EVENT_META,
  appealStatus: APPEAL_STATUS_META,
  appealType: APPEAL_TYPE_META,
  appealCategory: APPEAL_CATEGORY_META,
  appealEvent: APPEAL_EVENT_META,
  billStatus: BILL_STATUS_META,
  feeType: FEE_TYPE_META,
  payMethod: PAY_METHOD_META,
  feeStandardStatus: FEE_STANDARD_STATUS_META,
  parkingStatus: PARKING_STATUS_META,
  announcementCategory: ANNOUNCEMENT_CATEGORY_META,
  announcementStatus: ANNOUNCEMENT_STATUS_META,
  occupancyStatus: OCCUPANCY_STATUS_META,
  role: ROLE_META,
  userStatus: USER_STATUS_META,
  auditResult: AUDIT_RESULT_META,
  notificationType: NOTIFICATION_TYPE_META,
  pushStatus: PUSH_STATUS_META,
} satisfies Record<string, StatusMetaMap>

/** `<StatusTag :type="..." :value="..." />` 的 type 允许值 */
export type StatusTagType = keyof typeof STATUS_META_REGISTRY

/** 查询某枚举值的元信息；未知值返回 undefined（不会抛错）。 */
export function getStatusMeta(
  type: StatusTagType,
  value: string | number | null | undefined,
): StatusMeta | undefined {
  if (value === null || value === undefined || value === '') return undefined
  return STATUS_META_REGISTRY[type][String(value)]
}

/** 查询中文 label；未知值返回 fallback（默认 `—`）。 */
export function getStatusLabel(
  type: StatusTagType,
  value: string | number | null | undefined,
  fallback = '—',
): string {
  return getStatusMeta(type, value)?.label ?? fallback
}

/** 查询图表色；未知值返回统一的灰色。 */
export function getStatusColor(
  type: StatusTagType,
  value: string | number | null | undefined,
  fallback = '#8a9a95',
): string {
  return getStatusMeta(type, value)?.color ?? fallback
}

/** 从普通 options 中查 label（如报修分类文本、角色下拉等）。 */
export function getOptionLabel<T extends string | number>(
  options: OptionItem<T>[],
  value: T | null | undefined,
  fallback = '—',
): string {
  if (value === null || value === undefined || value === '') return fallback
  return options.find((item) => item.value === value)?.label ?? String(value)
}

/** 根据角色编码数组取中文角色名（优先中文名，再回退本地映射）。 */
export function getRoleNames(roles: string[] | null | undefined, roleNames?: string[] | null): string[] {
  if (roleNames?.length) return roleNames
  return (roles ?? []).map((role) => ROLE_LABELS[role] ?? role)
}
