/**
 * 通用格式化工具：金额、百分比、日期时间与手机号。
 * 约定：所有函数在数据缺失时返回兜底文案（默认 `—`），不抛异常。
 */

const DATE_TIME_RE = /^(\d{4})-(\d{2})-(\d{2})(?:[ T](\d{2}):(\d{2})(?::(\d{2}))?)?/
const WEEKDAY_LABELS = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'] as const
const EMPTY = '—'

function pad(value: number): string {
  return String(value).padStart(2, '0')
}

/** `Date` → `yyyy-MM-dd`（本地时区，不使用 toISOString 以避免时区偏移）。 */
export function toDateString(date: Date = new Date()): string {
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

/** 解析 `yyyy-MM-dd` 或 `yyyy-MM-dd HH:mm:ss`，按本地时间构造 `Date`。 */
export function parseDate(value: string | null | undefined): Date | null {
  if (!value) return null
  const matched = DATE_TIME_RE.exec(value.trim())
  if (!matched) return null
  const [, y, mo, d, h = '0', mi = '0', s = '0'] = matched
  const date = new Date(Number(y), Number(mo) - 1, Number(d), Number(h), Number(mi), Number(s))
  return Number.isNaN(date.getTime()) ? null : date
}

/** 在日期上加减天数（返回新 Date，不修改入参）。 */
export function addDays(date: Date, amount: number): Date {
  const next = new Date(date.getFullYear(), date.getMonth(), date.getDate())
  next.setDate(next.getDate() + amount)
  return next
}

/**
 * 获取最近 N 天（含今天）的日期范围，返回 `[startDate, endDate]`。
 * 与 docs/API.md §10 的默认统计口径一致。
 */
export function getDateRange(days: number, end: Date = new Date()): [string, string] {
  const safeDays = Math.max(1, Math.floor(days))
  return [toDateString(addDays(end, -(safeDays - 1))), toDateString(end)]
}

/** 计算两个 `yyyy-MM-dd` 之间包含首尾的天数；无法解析时返回 0。 */
export function countDaysInclusive(startDate: string, endDate: string): number {
  const start = parseDate(startDate)
  const end = parseDate(endDate)
  if (!start || !end) return 0
  const startUtc = Date.UTC(start.getFullYear(), start.getMonth(), start.getDate())
  const endUtc = Date.UTC(end.getFullYear(), end.getMonth(), end.getDate())
  return Math.round((endUtc - startUtc) / 86_400_000) + 1
}

/** 千分位数字格式化；小数位固定，空值返回 `—`。 */
export function formatNumber(value: number | null | undefined, decimals = 0): string {
  if (value === null || value === undefined || Number.isNaN(Number(value))) return EMPTY
  const safeDecimals = Math.max(0, Math.min(6, decimals))
  const fixed = Number(value).toFixed(safeDecimals)
  const [integerPart, decimalPart] = fixed.split('.')
  const grouped = integerPart.replace(/\B(?=(\d{3})+(?!\d))/g, ',')
  return decimalPart ? `${grouped}.${decimalPart}` : grouped
}

export interface FormatMoneyOptions {
  /** 是否带人民币符号 `¥`，默认 true */
  symbol?: boolean
  /** 小数位，默认 2 */
  decimals?: number
}

/** 金额格式化：`1234.5` → `¥1,234.50`。 */
export function formatMoney(value: number | null | undefined, options: FormatMoneyOptions = {}): string {
  if (value === null || value === undefined || Number.isNaN(Number(value))) return EMPTY
  const { symbol = true, decimals = 2 } = options
  const text = formatNumber(value, decimals)
  if (text === EMPTY) return text
  if (!symbol) return text
  return Number(value) < 0 ? `-¥${text.replace('-', '')}` : `¥${text}`
}

/** 去掉多余小数 0 的紧凑数字（用于图表坐标轴、环形图中心）。 */
function trimNumber(value: number, decimals = 1): string {
  const fixed = Number(value).toFixed(decimals)
  return fixed.replace(/\.?0+$/, '')
}

/** 紧凑金额：`12345` → `1.2万`，`552000` → `55.2万`（图表坐标轴用）。 */
export function formatCompactNumber(value: number | null | undefined, decimals = 1): string {
  if (value === null || value === undefined || Number.isNaN(Number(value))) return EMPTY
  const numeric = Number(value)
  const abs = Math.abs(numeric)
  if (abs >= 100_000_000) return `${trimNumber(numeric / 100_000_000, decimals)}亿`
  if (abs >= 10_000) return `${trimNumber(numeric / 10_000, decimals)}万`
  if (Number.isInteger(numeric)) return formatNumber(numeric, 0)
  return trimNumber(numeric, decimals)
}

/** 紧凑金额（带 ¥）：用于图表 tooltip / 环形图中心。 */
export function formatMoneyCompact(value: number | null | undefined, decimals = 1): string {
  const text = formatCompactNumber(value, decimals)
  return text === EMPTY ? text : `¥${text}`
}

/** 百分比格式化：`55.79` → `55.79%`。 */
export function formatPercent(value: number | null | undefined, decimals = 2): string {
  const text = formatNumber(value, decimals)
  return text === EMPTY ? text : `${text}%`
}

export type DatePattern = 'YYYY-MM-DD' | 'YYYY-MM-DD HH:mm' | 'YYYY-MM-DD HH:mm:ss' | 'MM-DD' | 'HH:mm' | 'HH:mm:ss' | (string & {})

/**
 * 日期时间格式化，支持 `YYYY` / `MM` / `DD` / `HH` / `mm` / `ss` 占位符。
 * 输入为后端约定的 `yyyy-MM-dd HH:mm:ss`（也兼容 `yyyy-MM-dd` 与 ISO 的 `T` 分隔）。
 */
export function formatDateTime(
  value: string | null | undefined,
  pattern: DatePattern = 'YYYY-MM-DD HH:mm',
  fallback: string = EMPTY,
): string {
  const date = parseDate(value)
  if (!date) return fallback
  const tokens: Record<string, string> = {
    YYYY: String(date.getFullYear()),
    MM: pad(date.getMonth() + 1),
    DD: pad(date.getDate()),
    HH: pad(date.getHours()),
    mm: pad(date.getMinutes()),
    ss: pad(date.getSeconds()),
  }
  return pattern.replace(/YYYY|MM|DD|HH|mm|ss/g, (token) => tokens[token] ?? token)
}

/** `yyyy-MM-dd HH:mm:ss` → `yyyy-MM-dd` */
export function formatDate(value: string | null | undefined, fallback: string = EMPTY): string {
  return formatDateTime(value, 'YYYY-MM-DD', fallback)
}

/** `yyyy-MM-dd HH:mm:ss` → `MM-DD HH:mm` */
export function formatShortDateTime(value: string | null | undefined, fallback: string = EMPTY): string {
  return formatDateTime(value, 'MM-DD HH:mm', fallback)
}

/** 账期 `yyyy-MM` → `yyyy年MM月`，用于费用图表与提示。 */
export function formatPeriod(period: string | null | undefined): string {
  if (!period) return EMPTY
  const matched = /^(\d{4})-(\d{2})$/.exec(period)
  if (!matched) return period
  return `${matched[1]}年${matched[2]}月`
}

/** 中文长日期：`2026年12月25日 周五`（顶栏展示）。 */
export function formatChineseDate(date: Date = new Date()): string {
  return `${date.getFullYear()}年${date.getMonth() + 1}月${date.getDate()}日 ${WEEKDAY_LABELS[date.getDay()]}`
}

/** 当前时间 `HH:mm:ss`（数据更新时间展示）。 */
export function formatClock(date: Date = new Date()): string {
  return `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}

/** 手机号脱敏：`13800000011` → `138****0011`（非 11 位原样返回）。 */
export function maskPhone(phone: string | null | undefined, fallback: string = EMPTY): string {
  if (!phone) return fallback
  const trimmed = phone.trim()
  if (/^\d{11}$/.test(trimmed)) return `${trimmed.slice(0, 3)}****${trimmed.slice(7)}`
  return trimmed
}

/** 取姓名首字（头像占位），空名称回退到“栖”。 */
export function initialsOf(name: string | null | undefined): string {
  const trimmed = (name ?? '').trim()
  if (!trimmed) return '栖'
  return Array.from(trimmed)[0] ?? '栖'
}

/** 数值求和（忽略非数值）。 */
export function sumBy<T>(items: T[], pick: (item: T) => number): number {
  return items.reduce((total, item) => total + (Number(pick(item)) || 0), 0)
}
