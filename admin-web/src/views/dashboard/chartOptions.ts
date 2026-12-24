/**
 * 数据看板 · ECharts option 构造器（纯函数，便于复用与单测）。
 * 所有图表统一配色（绿 / 青 / 橙 / 红 / 灰）、中文 tooltip 与坐标轴样式。
 * 数据字段严格来自 docs/API.md §10 的 DashboardVO；无数据时由 DashboardView 传入 empty 显示 el-empty。
 */
import type { EChartsOption } from 'echarts'
import type {
  AnnouncementByCommunity,
  AppealStatusBucket,
  AppealTrendPoint,
  AppealTypeBucket,
  FeeByCommunity,
  FeeCollectionPeriod,
  FeeStatusBucket,
  FeeTypeBucket,
  RepairByCommunity,
  RepairCategoryBucket,
  RepairStatusBucket,
  RepairTrendPoint,
} from '@/types/dashboard'
import {
  APPEAL_STATUS_META,
  APPEAL_STATUS_ORDER,
  APPEAL_TYPE_META,
  BILL_STATUS_META,
  BILL_STATUS_ORDER,
  FEE_TYPE_META,
  REPAIR_STATUS_META,
  REPAIR_STATUS_ORDER,
  getStatusColor,
} from '@/utils/labels'
import {
  formatCompactNumber,
  formatMoney,
  formatNumber,
  formatPercent,
  formatPeriod,
} from '@/utils/format'

/* -------------------------------------------------------------------------- */
/* 基础常量与工具                                                              */
/* -------------------------------------------------------------------------- */

/** 图表统一色板：绿 → 青 → 橙 → 红 → 灰 */
export const CHART_PALETTE = [
  '#0f9167',
  '#1f9d84',
  '#5c9fb2',
  '#e2a23c',
  '#d95d55',
  '#6fbf97',
  '#d4b35a',
  '#8a9a95',
] as const

const FONT_FAMILY =
  '-apple-system, BlinkMacSystemFont, "Segoe UI", "PingFang SC", "Hiragino Sans GB", "Microsoft YaHei", sans-serif'

const TEXT_COLOR = '#1b302a'
const MUTED_COLOR = '#84938d'
const AXIS_LABEL_COLOR = '#4f645d'

const TOOLTIP_BASE = {
  confine: true,
  backgroundColor: 'rgba(255, 255, 255, 0.98)',
  borderColor: '#e2ece7',
  borderWidth: 1,
  padding: [10, 12] as [number, number],
  textStyle: { color: '#263b35', fontSize: 12, fontFamily: FONT_FAMILY },
  extraCssText:
    'border-radius: 12px; box-shadow: 0 14px 36px -12px rgba(10, 46, 35, 0.26); backdrop-filter: blur(8px);',
}

const TOP_LEGEND = {
  top: 0,
  right: 4,
  icon: 'roundRect' as const,
  itemWidth: 12,
  itemHeight: 4,
  itemGap: 16,
  textStyle: { color: '#5f736c', fontSize: 11.5, fontFamily: FONT_FAMILY },
}

const SPLIT_LINE = { lineStyle: { color: '#edf3f0', type: 'dashed' as const } }

interface TipRow {
  color?: string
  label: string
  value: string
}

interface TipParam {
  dataIndex?: number
  axisValue?: string
  name?: string
  percent?: number
  value?: unknown
}

interface DonutRow {
  name: string
  value: number
  color: string
  count: number
  amount?: number
}

function tipParams(raw: unknown): TipParam[] {
  return (Array.isArray(raw) ? raw : [raw]) as TipParam[]
}

function escapeHtml(value: string): string {
  return value.replace(/[&<>"']/g, (char) => {
    switch (char) {
      case '&':
        return '&amp;'
      case '<':
        return '&lt;'
      case '>':
        return '&gt;'
      case '"':
        return '&quot;'
      default:
        return '&#39;'
    }
  })
}

/** 自定义 tooltip HTML（配合全局 .chart-tip 样式） */
function tipHtml(title: string, rows: TipRow[]): string {
  const body = rows
    .map(
      (row) =>
        `<div class="chart-tip__row"><span class="chart-tip__dot" style="background:${row.color ?? '#8a9a95'}"></span><span class="chart-tip__label">${escapeHtml(row.label)}</span><span class="chart-tip__value">${escapeHtml(row.value)}</span></div>`,
    )
    .join('')
  return `<div class="chart-tip"><div class="chart-tip__title">${escapeHtml(title)}</div>${body}</div>`
}

/** 将十六进制色转为带透明度的 rgba（用于面积渐变） */
function withAlpha(hex: string, alpha: number): string {
  const value = hex.replace('#', '')
  const r = Number.parseInt(value.slice(0, 2), 16)
  const g = Number.parseInt(value.slice(2, 4), 16)
  const b = Number.parseInt(value.slice(4, 6), 16)
  return `rgba(${r}, ${g}, ${b}, ${alpha})`
}

/** 按指定顺序排序（未知枚举排在最后）；用于状态环形图 / 横向柱状图 */
function sortByOrder<T>(items: T[], order: string[], keyOf: (item: T) => string): T[] {
  return [...items].sort((a, b) => {
    const ai = order.indexOf(keyOf(a))
    const bi = order.indexOf(keyOf(b))
    return (ai === -1 ? order.length + 1 : ai) - (bi === -1 ? order.length + 1 : bi)
  })
}

function sumValues(rows: Array<{ value: number }>): number {
  return rows.reduce((sum, row) => sum + (Number(row.value) || 0), 0)
}

/* -------------------------------------------------------------------------- */
/* 趋势折线 / 面积图                                                            */
/* -------------------------------------------------------------------------- */

interface TrendRow {
  date: string
  created: number
  completed: number
}

function buildTrendOption(
  rows: TrendRow[],
  names: [string, string],
  unit: string,
  colors: [string, string],
): EChartsOption {
  const dates = rows.map((row) => row.date)
  const dense = dates.length > 14
  const valueFormatter = (value: unknown) => `${formatNumber(Number(value ?? 0), 0)} ${unit}`

  return {
    color: colors,
    tooltip: {
      ...TOOLTIP_BASE,
      trigger: 'axis',
      axisPointer: {
        type: 'line',
        lineStyle: { color: 'rgba(15, 145, 103, 0.3)', width: 1, type: 'dashed' },
      },
    },
    legend: { ...TOP_LEGEND, data: names },
    grid: { left: 4, right: 16, top: 38, bottom: 2, containLabel: true },
    xAxis: {
      type: 'category',
      boundaryGap: false,
      data: dates,
      axisLine: { lineStyle: { color: '#dfe9e4' } },
      axisTick: { show: false },
      axisLabel: {
        color: MUTED_COLOR,
        fontSize: 11,
        margin: 12,
        hideOverlap: true,
        formatter: (value: string) => value.slice(5),
      },
    },
    yAxis: {
      type: 'value',
      minInterval: 1,
      splitNumber: 4,
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: {
        color: MUTED_COLOR,
        fontSize: 11,
        formatter: (value: number) => formatNumber(value, 0),
      },
      splitLine: SPLIT_LINE,
    },
    series: [
      {
        name: names[0],
        type: 'line',
        data: rows.map((row) => row.created),
        smooth: 0.32,
        showSymbol: !dense,
        symbol: 'circle',
        symbolSize: 6,
        lineStyle: { width: 2.5, color: colors[0] },
        itemStyle: { color: colors[0], borderColor: '#ffffff', borderWidth: 2 },
        areaStyle: {
          color: {
            type: 'linear',
            x: 0,
            y: 0,
            x2: 0,
            y2: 1,
            colorStops: [
              { offset: 0, color: withAlpha(colors[0], 0.24) },
              { offset: 1, color: withAlpha(colors[0], 0) },
            ],
          },
        },
        emphasis: { focus: 'series' },
        tooltip: { valueFormatter },
      },
      {
        name: names[1],
        type: 'line',
        data: rows.map((row) => row.completed),
        smooth: 0.32,
        showSymbol: !dense,
        symbol: 'circle',
        symbolSize: 6,
        lineStyle: { width: 2.5, color: colors[1] },
        itemStyle: { color: colors[1], borderColor: '#ffffff', borderWidth: 2 },
        areaStyle: {
          color: {
            type: 'linear',
            x: 0,
            y: 0,
            x2: 0,
            y2: 1,
            colorStops: [
              { offset: 0, color: withAlpha(colors[1], 0.16) },
              { offset: 1, color: withAlpha(colors[1], 0) },
            ],
          },
        },
        emphasis: { focus: 'series' },
        tooltip: { valueFormatter },
      },
    ],
  }
}

/** 报修趋势：新增报修（created） vs 完成维修（completed） */
export function buildRepairTrendOption(rows: RepairTrendPoint[]): EChartsOption {
  return buildTrendOption(rows, ['新增报修', '完成维修'], '单', ['#0f9167', '#5c9fb2'])
}

/** 诉求趋势：新增诉求（created） vs 办结（completed） */
export function buildAppealTrendOption(rows: AppealTrendPoint[]): EChartsOption {
  return buildTrendOption(rows, ['新增诉求', '办结诉求'], '件', ['#0f9167', '#5c9fb2'])
}

/* -------------------------------------------------------------------------- */
/* 环形图（报修状态 / 诉求类型 / 费用类型 / 费用状态）                            */
/* -------------------------------------------------------------------------- */

interface DonutConfig {
  rows: DonutRow[]
  centerValue: string
  centerLabel: string
  centerSize?: number
  tooltipRows: (row: DonutRow, percent: number) => TipRow[]
  legendText?: (row: DonutRow) => string
}

function buildDonutOption(config: DonutConfig): EChartsOption {
  const { rows, centerValue, centerLabel, centerSize = 25, tooltipRows, legendText } = config
  const lookup = new Map(rows.map((row) => [row.name, row]))

  return {
    color: rows.map((row) => row.color),
    tooltip: {
      ...TOOLTIP_BASE,
      trigger: 'item',
      formatter: (params: unknown) => {
        const param = tipParams(params)[0]
        if (!param) return ''
        const row = rows[param.dataIndex ?? -1] ?? lookup.get(param.name ?? '')
        if (!row) return ''
        return tipHtml(row.name, tooltipRows(row, param.percent ?? 0))
      },
    },
    legend: {
      bottom: 0,
      left: 'center',
      icon: 'circle',
      itemWidth: 8,
      itemHeight: 8,
      itemGap: 12,
      textStyle: { color: '#5f736c', fontSize: 11, fontFamily: FONT_FAMILY },
      formatter: (name: string) => {
        const row = lookup.get(name)
        return row && legendText ? legendText(row) : name
      },
    },
    title: {
      text: centerValue,
      subtext: centerLabel,
      left: 'center',
      top: '34%',
      itemGap: 4,
      textStyle: {
        color: TEXT_COLOR,
        fontSize: centerSize,
        fontWeight: 700,
        fontFamily: FONT_FAMILY,
        lineHeight: centerSize + 5,
      },
      subtextStyle: { color: '#8a9993', fontSize: 11, fontFamily: FONT_FAMILY },
    },
    series: [
      {
        type: 'pie',
        radius: ['54%', '76%'],
        center: ['50%', '44%'],
        avoidLabelOverlap: false,
        padAngle: 1.2,
        itemStyle: { borderColor: '#ffffff', borderWidth: 2, borderRadius: 5 },
        label: { show: false },
        labelLine: { show: false },
        emphasis: {
          scale: true,
          scaleSize: 5,
          itemStyle: { shadowBlur: 16, shadowColor: 'rgba(10, 46, 35, 0.2)' },
        },
        data: rows.map((row) => ({
          name: row.name,
          value: row.value,
          itemStyle: { color: row.color },
        })),
      },
    ],
  }
}

/** 报修状态分布（环形）：仅渲染后端返回的 count>0 状态 */
export function buildRepairStatusOption(items: RepairStatusBucket[]): EChartsOption {
  const sorted = sortByOrder(items, REPAIR_STATUS_ORDER, (item) => item.status)
  const rows: DonutRow[] = sorted.map((item) => ({
    name: item.label || REPAIR_STATUS_META[item.status]?.label || item.status,
    value: item.count,
    count: item.count,
    color: getStatusColor('repairStatus', item.status),
  }))

  return buildDonutOption({
    rows,
    centerValue: formatNumber(sumValues(rows), 0),
    centerLabel: '工单总量',
    tooltipRows: (row, percent) => [
      { color: row.color, label: '工单数量', value: `${row.count} 单` },
      { color: '#9fb0aa', label: '占比', value: formatPercent(percent, 1) },
    ],
    legendText: (row) => `${row.name} ${row.count}`,
  })
}

/** 诉求类型分布（环形）：便民诉求 / 投诉 */
export function buildAppealTypeOption(items: AppealTypeBucket[]): EChartsOption {
  const ordered = sortByOrder(items, Object.keys(APPEAL_TYPE_META), (item) => item.type)
  const rows: DonutRow[] = ordered.map((item) => ({
    name: item.label || APPEAL_TYPE_META[item.type]?.label || item.type,
    value: item.count,
    count: item.count,
    color: getStatusColor('appealType', item.type),
  }))

  return buildDonutOption({
    rows,
    centerValue: formatNumber(sumValues(rows), 0),
    centerLabel: '诉求总量',
    tooltipRows: (row, percent) => [
      { color: row.color, label: '诉求数量', value: `${row.count} 件` },
      { color: '#9fb0aa', label: '占比', value: formatPercent(percent, 1) },
    ],
    legendText: (row) => `${row.name} ${row.count}`,
  })
}

/** 费用类型构成（环形，以金额为权重） */
export function buildFeeTypeOption(items: FeeTypeBucket[]): EChartsOption {
  const ordered = sortByOrder(items, Object.keys(FEE_TYPE_META), (item) => item.feeType)
  const rows: DonutRow[] = ordered.map((item) => ({
    name: item.label || FEE_TYPE_META[item.feeType]?.label || item.feeType,
    value: item.amount,
    count: item.count,
    amount: item.amount,
    color: getStatusColor('feeType', item.feeType),
  }))

  return buildDonutOption({
    rows,
    centerValue: formatMoney(sumValues(rows), { decimals: 0 }),
    centerLabel: '费用总额',
    centerSize: 21,
    tooltipRows: (row, percent) => [
      { color: row.color, label: '账单数量', value: `${row.count} 笔` },
      { color: row.color, label: '费用金额', value: formatMoney(row.amount) },
      { color: '#9fb0aa', label: '金额占比', value: formatPercent(percent, 1) },
    ],
    legendText: (row) => `${row.name} ${row.count} 笔`,
  })
}

/** 费用状态分布（环形，以金额为权重）：待缴费 / 已缴清 / 已逾期 */
export function buildFeeStatusOption(items: FeeStatusBucket[]): EChartsOption {
  const ordered = sortByOrder(items, BILL_STATUS_ORDER, (item) => item.status)
  const rows: DonutRow[] = ordered.map((item) => ({
    name: item.label || BILL_STATUS_META[item.status]?.label || item.status,
    value: item.amount,
    count: item.count,
    amount: item.amount,
    color: getStatusColor('billStatus', item.status),
  }))

  return buildDonutOption({
    rows,
    centerValue: formatMoney(sumValues(rows), { decimals: 0 }),
    centerLabel: '账单总额',
    centerSize: 21,
    tooltipRows: (row, percent) => [
      { color: row.color, label: '账单数量', value: `${row.count} 笔` },
      { color: row.color, label: '账单金额', value: formatMoney(row.amount) },
      { color: '#9fb0aa', label: '金额占比', value: formatPercent(percent, 1) },
    ],
    legendText: (row) => `${row.name} ${row.count} 笔`,
  })
}

/* -------------------------------------------------------------------------- */
/* 横向柱状图（诉求状态 / 报修分类）                                              */
/* -------------------------------------------------------------------------- */

/** 诉求状态分布（横向柱状，按状态机顺序） */
export function buildAppealStatusOption(items: AppealStatusBucket[]): EChartsOption {
  const ordered = sortByOrder(items, APPEAL_STATUS_ORDER, (item) => item.status)
  const total = ordered.reduce((sum, item) => sum + item.count, 0)
  const display = [...ordered].reverse() // y 轴从下到上绘制：反转后流程首项在顶部

  return {
    tooltip: {
      ...TOOLTIP_BASE,
      trigger: 'axis',
      axisPointer: { type: 'shadow', shadowStyle: { color: 'rgba(15, 145, 103, 0.05)' } },
      formatter: (params: unknown) => {
        const param = tipParams(params)[0]
        if (!param) return ''
        const item = display[param.dataIndex ?? 0]
        if (!item) return ''
        const label = item.label || APPEAL_STATUS_META[item.status]?.label || item.status
        const color = getStatusColor('appealStatus', item.status)
        return tipHtml(label, [
          { color, label: '诉求数量', value: `${item.count} 件` },
          {
            color: '#9fb0aa',
            label: '占比',
            value: formatPercent(total > 0 ? (item.count / total) * 100 : 0, 1),
          },
        ])
      },
    },
    grid: { left: 4, right: 44, top: 10, bottom: 2, containLabel: true },
    xAxis: {
      type: 'value',
      minInterval: 1,
      splitNumber: 3,
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: {
        color: MUTED_COLOR,
        fontSize: 11,
        formatter: (value: number) => formatNumber(value, 0),
      },
      splitLine: SPLIT_LINE,
    },
    yAxis: {
      type: 'category',
      data: display.map((item) => item.label || APPEAL_STATUS_META[item.status]?.label || item.status),
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: { color: AXIS_LABEL_COLOR, fontSize: 12, margin: 12 },
    },
    series: [
      {
        type: 'bar',
        barWidth: 14,
        showBackground: true,
        backgroundStyle: { color: '#f2f7f5', borderRadius: 7 },
        data: display.map((item) => ({
          value: item.count,
          itemStyle: {
            color: getStatusColor('appealStatus', item.status),
            borderRadius: [0, 7, 7, 0],
          },
        })),
        label: {
          show: true,
          position: 'right',
          color: '#31463f',
          fontSize: 12,
          fontWeight: 600,
          formatter: '{c} 件',
        },
        emphasis: { itemStyle: { opacity: 0.86 } },
      },
    ],
  }
}

/** 报修分类分布（横向柱状，按数量降序：数量最多的在最上方） */
export function buildRepairCategoryOption(items: RepairCategoryBucket[]): EChartsOption {
  const sorted = [...items].sort((a, b) => a.count - b.count)
  const total = sorted.reduce((sum, item) => sum + item.count, 0)
  const names = sorted.map((item) => item.category?.trim() || '未分类')

  return {
    tooltip: {
      ...TOOLTIP_BASE,
      trigger: 'axis',
      axisPointer: { type: 'shadow', shadowStyle: { color: 'rgba(15, 145, 103, 0.05)' } },
      formatter: (params: unknown) => {
        const param = tipParams(params)[0]
        if (!param) return ''
        const index = param.dataIndex ?? 0
        const name = names[index] ?? '未分类'
        const count = sorted[index]?.count ?? 0
        return tipHtml(name, [
          { color: '#0f9167', label: '报修数量', value: `${count} 单` },
          {
            color: '#9fb0aa',
            label: '占比',
            value: formatPercent(total > 0 ? (count / total) * 100 : 0, 1),
          },
        ])
      },
    },
    grid: { left: 4, right: 42, top: 10, bottom: 2, containLabel: true },
    xAxis: {
      type: 'value',
      minInterval: 1,
      splitNumber: 3,
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: {
        color: MUTED_COLOR,
        fontSize: 11,
        formatter: (value: number) => formatNumber(value, 0),
      },
      splitLine: SPLIT_LINE,
    },
    yAxis: {
      type: 'category',
      data: names,
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: { color: AXIS_LABEL_COLOR, fontSize: 12, margin: 10, width: 72, overflow: 'truncate' },
    },
    series: [
      {
        type: 'bar',
        barWidth: 13,
        showBackground: true,
        backgroundStyle: { color: '#f2f7f5', borderRadius: 7 },
        data: sorted.map((item) => item.count),
        itemStyle: {
          borderRadius: [0, 7, 7, 0],
          color: {
            type: 'linear',
            x: 0,
            y: 0,
            x2: 1,
            y2: 0,
            colorStops: [
              { offset: 0, color: '#7fd6b6' },
              { offset: 1, color: '#0f9167' },
            ],
          },
        },
        label: {
          show: true,
          position: 'right',
          color: '#31463f',
          fontSize: 12,
          fontWeight: 600,
          formatter: '{c} 单',
        },
        emphasis: { itemStyle: { opacity: 0.86 } },
      },
    ],
  }
}

/* -------------------------------------------------------------------------- */
/* 费用账期收缴（柱 + 折线）                                                     */
/* -------------------------------------------------------------------------- */

export function buildFeeCollectionOption(rows: FeeCollectionPeriod[]): EChartsOption {
  const periods = rows.map((row) => row.period)

  return {
    color: ['#c5dcd4', '#0f9167', '#e2a23c'],
    tooltip: {
      ...TOOLTIP_BASE,
      trigger: 'axis',
      axisPointer: { type: 'shadow', shadowStyle: { color: 'rgba(15, 145, 103, 0.05)' } },
      formatter: (params: unknown) => {
        const param = tipParams(params)[0]
        if (!param) return ''
        const row = rows[param.dataIndex ?? 0]
        if (!row) return ''
        return tipHtml(formatPeriod(row.period), [
          { color: '#c5dcd4', label: '应收金额', value: formatMoney(row.totalAmount) },
          { color: '#0f9167', label: '实收金额', value: formatMoney(row.paidAmount) },
          { color: '#e2a23c', label: '收缴率', value: formatPercent(row.collectionRate) },
          { color: '#8a9a95', label: '欠费金额', value: formatMoney(row.unpaidAmount) },
          { color: '#a6b5af', label: '账单数量', value: `${row.billCount} 笔` },
        ])
      },
    },
    legend: { ...TOP_LEGEND, data: ['应收金额', '实收金额', '收缴率'] },
    grid: { left: 6, right: 12, top: 40, bottom: 2, containLabel: true },
    xAxis: {
      type: 'category',
      data: periods,
      axisLine: { lineStyle: { color: '#dfe9e4' } },
      axisTick: { show: false },
      axisLabel: {
        color: MUTED_COLOR,
        fontSize: 11,
        margin: 12,
        hideOverlap: true,
        interval: 'auto',
      },
    },
    yAxis: [
      {
        type: 'value',
        splitNumber: 4,
        axisLine: { show: false },
        axisTick: { show: false },
        axisLabel: {
          color: MUTED_COLOR,
          fontSize: 11,
          formatter: (value: number) => formatCompactNumber(value, 1),
        },
        splitLine: SPLIT_LINE,
      },
      {
        type: 'value',
        min: 0,
        max: 100,
        splitNumber: 4,
        axisLine: { show: false },
        axisTick: { show: false },
        axisLabel: { color: '#b58a45', fontSize: 11, formatter: '{value}%' },
        splitLine: { show: false },
      },
    ],
    series: [
      {
        name: '应收金额',
        type: 'bar',
        data: rows.map((row) => row.totalAmount),
        barMaxWidth: 22,
        barGap: '22%',
        barCategoryGap: '38%',
        itemStyle: { color: '#c5dcd4', borderRadius: [5, 5, 0, 0] },
        emphasis: { itemStyle: { color: '#b4d2c8' } },
      },
      {
        name: '实收金额',
        type: 'bar',
        data: rows.map((row) => row.paidAmount),
        barMaxWidth: 22,
        itemStyle: {
          borderRadius: [5, 5, 0, 0],
          color: {
            type: 'linear',
            x: 0,
            y: 0,
            x2: 0,
            y2: 1,
            colorStops: [
              { offset: 0, color: '#2bb388' },
              { offset: 1, color: '#0f8a64' },
            ],
          },
        },
      },
      {
        name: '收缴率',
        type: 'line',
        yAxisIndex: 1,
        data: rows.map((row) => row.collectionRate),
        smooth: 0.3,
        symbol: 'circle',
        symbolSize: 7,
        lineStyle: { width: 2.5, color: '#e2a23c' },
        itemStyle: { color: '#e2a23c', borderColor: '#ffffff', borderWidth: 2 },
        label: {
          show: rows.length <= 5,
          position: 'top',
          color: '#a87930',
          fontSize: 10,
          fontWeight: 600,
          formatter: (params: unknown) => {
            const value = Number((params as { value?: number }).value ?? 0)
            return `${value.toFixed(1)}%`
          },
        },
        emphasis: { focus: 'series' },
      },
    ],
  }
}

/* -------------------------------------------------------------------------- */
/* 按小区对比（报修 / 公告 / 费用）                                               */
/* -------------------------------------------------------------------------- */

function communityAxis(rows: Array<{ communityName: string }>) {
  return {
    type: 'category' as const,
    data: rows.map((row) => row.communityName),
    axisLine: { lineStyle: { color: '#dfe9e4' } },
    axisTick: { show: false },
    axisLabel: {
      color: AXIS_LABEL_COLOR,
      fontSize: 11.5,
      margin: 12,
      interval: 0,
      width: 86,
      overflow: 'break' as const,
      lineHeight: 15,
    },
  }
}

/** 按小区 · 报修工单（堆叠柱：待处理（未超时） + 超时 + 已评价，合计即报修总量） */
export function buildRepairByCommunityOption(rows: RepairByCommunity[]): EChartsOption {
  const seriesBase = {
    type: 'bar' as const,
    stack: 'repair',
    barMaxWidth: 42,
    barWidth: rows.length <= 2 ? 36 : '46%',
    itemStyle: { borderColor: '#ffffff', borderWidth: 1.5 },
    emphasis: { focus: 'series' as const },
  }

  return {
    color: ['#e2a23c', '#d95d55', '#0f9167'],
    tooltip: {
      ...TOOLTIP_BASE,
      trigger: 'axis',
      axisPointer: { type: 'shadow', shadowStyle: { color: 'rgba(15, 145, 103, 0.05)' } },
      formatter: (params: unknown) => {
        const param = tipParams(params)[0]
        if (!param) return ''
        const row = rows[param.dataIndex ?? 0]
        if (!row) return ''
        return tipHtml(row.communityName, [
          { color: '#0f9167', label: '报修总量', value: `${row.total} 单` },
          { color: '#e2a23c', label: '待处理（含超时）', value: `${row.open} 单` },
          { color: '#d95d55', label: '其中超时', value: `${row.overdue} 单` },
          { color: '#6fbf97', label: '已评价', value: `${row.evaluated} 单` },
        ])
      },
    },
    legend: {
      top: 0,
      left: 0,
      icon: 'roundRect',
      itemWidth: 10,
      itemHeight: 10,
      itemGap: 12,
      textStyle: { color: '#5f736c', fontSize: 11, fontFamily: FONT_FAMILY },
    },
    grid: { left: 4, right: 10, top: 42, bottom: 2, containLabel: true },
    xAxis: communityAxis(rows),
    yAxis: {
      type: 'value',
      minInterval: 1,
      splitNumber: 4,
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: {
        color: MUTED_COLOR,
        fontSize: 11,
        formatter: (value: number) => formatNumber(value, 0),
      },
      splitLine: SPLIT_LINE,
    },
    series: [
      {
        ...seriesBase,
        name: '待处理',
        data: rows.map((row) => Math.max(row.open - row.overdue, 0)),
        itemStyle: { ...seriesBase.itemStyle, color: '#e2a23c' },
      },
      {
        ...seriesBase,
        name: '超时',
        data: rows.map((row) => row.overdue),
        itemStyle: { ...seriesBase.itemStyle, color: '#d95d55' },
      },
      {
        ...seriesBase,
        name: '已评价',
        data: rows.map((row) => row.evaluated),
        itemStyle: { ...seriesBase.itemStyle, color: '#0f9167' },
      },
    ],
  }
}

/** 按小区 · 公告发布与浏览（已发布 / 草稿堆叠柱 + 浏览量折线） */
export function buildAnnouncementByCommunityOption(rows: AnnouncementByCommunity[]): EChartsOption {
  const barBase = {
    type: 'bar' as const,
    stack: 'announcement',
    barMaxWidth: 40,
    barWidth: rows.length <= 2 ? 36 : '46%',
    emphasis: { focus: 'series' as const },
  }

  return {
    color: ['#0f9167', '#cbdcd5', '#5c9fb2'],
    tooltip: {
      ...TOOLTIP_BASE,
      trigger: 'axis',
      axisPointer: { type: 'shadow', shadowStyle: { color: 'rgba(15, 145, 103, 0.05)' } },
      formatter: (params: unknown) => {
        const param = tipParams(params)[0]
        if (!param) return ''
        const row = rows[param.dataIndex ?? 0]
        if (!row) return ''
        return tipHtml(row.communityName, [
          { color: '#0f9167', label: '公告总数', value: `${row.total} 条` },
          { color: '#0f9167', label: '已发布', value: `${row.published} 条` },
          { color: '#cbdcd5', label: '草稿', value: `${Math.max(row.total - row.published, 0)} 条` },
          { color: '#5c9fb2', label: '累计浏览', value: `${formatNumber(row.viewCount, 0)} 次` },
        ])
      },
    },
    legend: {
      top: 0,
      left: 0,
      icon: 'roundRect',
      itemWidth: 10,
      itemHeight: 10,
      itemGap: 12,
      textStyle: { color: '#5f736c', fontSize: 11, fontFamily: FONT_FAMILY },
    },
    grid: { left: 4, right: 12, top: 42, bottom: 2, containLabel: true },
    xAxis: communityAxis(rows),
    yAxis: [
      {
        type: 'value',
        minInterval: 1,
        splitNumber: 4,
        axisLine: { show: false },
        axisTick: { show: false },
        axisLabel: {
          color: MUTED_COLOR,
          fontSize: 11,
          formatter: (value: number) => formatNumber(value, 0),
        },
        splitLine: SPLIT_LINE,
      },
      {
        type: 'value',
        minInterval: 1,
        splitNumber: 4,
        axisLine: { show: false },
        axisTick: { show: false },
        axisLabel: {
          color: '#6e96a6',
          fontSize: 11,
          formatter: (value: number) => formatCompactNumber(value, 1),
        },
        splitLine: { show: false },
      },
    ],
    series: [
      {
        ...barBase,
        name: '已发布',
        data: rows.map((row) => row.published),
        itemStyle: { color: '#0f9167', borderColor: '#ffffff', borderWidth: 1.5 },
      },
      {
        ...barBase,
        name: '草稿',
        data: rows.map((row) => Math.max(row.total - row.published, 0)),
        itemStyle: { color: '#cbdcd5', borderColor: '#ffffff', borderWidth: 1.5 },
      },
      {
        name: '浏览量',
        type: 'line',
        yAxisIndex: 1,
        data: rows.map((row) => row.viewCount),
        smooth: 0.3,
        symbol: 'circle',
        symbolSize: 7,
        lineStyle: { width: 2.5, color: '#5c9fb2' },
        itemStyle: { color: '#5c9fb2', borderColor: '#ffffff', borderWidth: 2 },
        emphasis: { focus: 'series' },
      },
    ],
  }
}

/** 按小区 · 费用实收与欠费（堆叠柱 + 收缴率折线） */
export function buildFeeByCommunityOption(rows: FeeByCommunity[]): EChartsOption {
  const barBase = {
    type: 'bar' as const,
    stack: 'fee',
    barMaxWidth: 42,
    barWidth: rows.length <= 2 ? 36 : '46%',
    itemStyle: { borderColor: '#ffffff', borderWidth: 1.5 },
    emphasis: { focus: 'series' as const },
  }

  return {
    color: ['#0f9167', '#e2a23c', '#5c9fb2'],
    tooltip: {
      ...TOOLTIP_BASE,
      trigger: 'axis',
      axisPointer: { type: 'shadow', shadowStyle: { color: 'rgba(15, 145, 103, 0.05)' } },
      formatter: (params: unknown) => {
        const param = tipParams(params)[0]
        if (!param) return ''
        const row = rows[param.dataIndex ?? 0]
        if (!row) return ''
        return tipHtml(row.communityName, [
          { color: '#8a9a95', label: '应收金额', value: formatMoney(row.totalAmount) },
          { color: '#0f9167', label: '实收金额', value: formatMoney(row.paidAmount) },
          { color: '#e2a23c', label: '欠费金额', value: formatMoney(row.unpaidAmount) },
          { color: '#5c9fb2', label: '收缴率', value: formatPercent(row.collectionRate) },
          { color: '#d95d55', label: '逾期账单', value: `${row.overdueCount} 笔` },
        ])
      },
    },
    legend: {
      top: 0,
      left: 0,
      icon: 'roundRect',
      itemWidth: 10,
      itemHeight: 10,
      itemGap: 12,
      textStyle: { color: '#5f736c', fontSize: 11, fontFamily: FONT_FAMILY },
    },
    grid: { left: 6, right: 10, top: 42, bottom: 2, containLabel: true },
    xAxis: communityAxis(rows),
    yAxis: [
      {
        type: 'value',
        splitNumber: 4,
        axisLine: { show: false },
        axisTick: { show: false },
        axisLabel: {
          color: MUTED_COLOR,
          fontSize: 11,
          formatter: (value: number) => formatCompactNumber(value, 1),
        },
        splitLine: SPLIT_LINE,
      },
      {
        type: 'value',
        min: 0,
        max: 100,
        splitNumber: 4,
        axisLine: { show: false },
        axisTick: { show: false },
        axisLabel: { color: '#6e96a6', fontSize: 11, formatter: '{value}%' },
        splitLine: { show: false },
      },
    ],
    series: [
      {
        ...barBase,
        name: '实收金额',
        data: rows.map((row) => row.paidAmount),
        itemStyle: { ...barBase.itemStyle, color: '#0f9167' },
      },
      {
        ...barBase,
        name: '欠费金额',
        data: rows.map((row) => row.unpaidAmount),
        itemStyle: { ...barBase.itemStyle, color: '#e2a23c' },
      },
      {
        name: '收缴率',
        type: 'line',
        yAxisIndex: 1,
        data: rows.map((row) => row.collectionRate),
        smooth: 0.3,
        symbol: 'circle',
        symbolSize: 7,
        lineStyle: { width: 2.5, color: '#5c9fb2' },
        itemStyle: { color: '#5c9fb2', borderColor: '#ffffff', borderWidth: 2 },
        emphasis: { focus: 'series' },
      },
    ],
  }
}
