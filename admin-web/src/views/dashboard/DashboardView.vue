<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  Bell,
  ChatDotRound,
  CircleCheckFilled,
  Coin,
  HomeFilled,
  House,
  InfoFilled,
  OfficeBuilding,
  Refresh,
  RefreshLeft,
  Tools,
  TrendCharts,
  User,
  Wallet,
  WarningFilled,
} from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import EChart from '@/components/EChart.vue'
import ChartPanel from '@/views/dashboard/components/ChartPanel.vue'
import {
  buildAnnouncementByCommunityOption,
  buildAppealStatusOption,
  buildAppealTrendOption,
  buildAppealTypeOption,
  buildFeeByCommunityOption,
  buildFeeCollectionOption,
  buildFeeStatusOption,
  buildFeeTypeOption,
  buildRepairByCommunityOption,
  buildRepairCategoryOption,
  buildRepairStatusOption,
  buildRepairTrendOption,
} from '@/views/dashboard/chartOptions'
import { communityApi } from '@/api/community'
import { dashboardApi } from '@/api/dashboard'
import { isApiError } from '@/api/http'
import type { CommunityOption } from '@/types/community'
import type { DashboardOverview, DashboardQuery, DashboardVO } from '@/types/dashboard'
import {
  addDays,
  countDaysInclusive,
  formatClock,
  formatMoney,
  formatNumber,
  formatPercent,
  getDateRange,
  parseDate,
  toDateString,
} from '@/utils/format'

/* -------------------------------------------------------------------------- */
/* 常量与状态                                                                  */
/* -------------------------------------------------------------------------- */

const DEFAULT_DAYS = 30
/** docs/API.md §10：日期跨度最长 366 天 */
const MAX_RANGE_DAYS = 366

const dateRange = ref<string[]>(getDateRange(DEFAULT_DAYS))
const communityId = ref<number | null>(null)
const communityOptions = ref<CommunityOption[]>([])
const communitiesLoading = ref(false)

const dashboard = ref<DashboardVO | null>(null)
const loading = ref(true)
const errorMessage = ref('')
const lastUpdatedAt = ref<Date | null>(null)

let requestSeq = 0

/* -------------------------------------------------------------------------- */
/* 计算属性                                                                    */
/* -------------------------------------------------------------------------- */

const overview = computed<DashboardOverview | null>(() => dashboard.value?.overview ?? null)
const selectedCommunityId = computed<number | undefined>(() =>
  typeof communityId.value === 'number' ? communityId.value : undefined,
)

const isDefaultFilter = computed(() => {
  const [start, end] = getDateRange(DEFAULT_DAYS)
  return selectedCommunityId.value === undefined && dateRange.value[0] === start && dateRange.value[1] === end
})

const hasAnyData = computed(() => {
  const data = overview.value
  if (!data) return false
  return [data.repairTotal, data.appealTotal, data.billTotal, data.announcementTotal, data.fundDepositTotal, data.fundExpenditureTotal].some(
    (value) => Number(value) > 0,
  )
})

const collectionRateWidth = computed(() => {
  const rate = Number(overview.value?.collectionRate ?? 0)
  return Math.min(100, Math.max(0, Number.isFinite(rate) ? rate : 0))
})

const announcementPublishedRate = computed(() => {
  const data = overview.value
  if (!data || data.announcementTotal <= 0) return 0
  return Math.min(100, Math.max(0, (data.announcementPublished / data.announcementTotal) * 100))
})

const announcementBadgeText = computed(() => {
  const data = overview.value
  if (!data || data.announcementTotal <= 0) return '暂无公告'
  return `发布率 ${formatNumber(announcementPublishedRate.value, 0)}%`
})

const fundSpendRate = computed(() => {
  const data = overview.value
  if (!data || !data.fundDepositTotal) return 0
  const rate = (data.fundExpenditureTotal / data.fundDepositTotal) * 100
  return Math.min(100, Math.max(0, Number.isFinite(rate) ? rate : 0))
})

const fundBalanceRate = computed(() => Math.max(0, 100 - fundSpendRate.value))

/* 图表 option（全部基于真实 dashboard 响应；无数据时由 empty 控制显示 el-empty） */
const repairTrendOption = computed(() => buildRepairTrendOption(dashboard.value?.repairTrend ?? []))
const repairStatusOption = computed(() => buildRepairStatusOption(dashboard.value?.repairStatusDistribution ?? []))
const repairCategoryOption = computed(() => buildRepairCategoryOption(dashboard.value?.repairCategoryDistribution ?? []))
const appealTypeOption = computed(() => buildAppealTypeOption(dashboard.value?.appealTypeDistribution ?? []))
const appealStatusOption = computed(() => buildAppealStatusOption(dashboard.value?.appealStatusDistribution ?? []))
const appealTrendOption = computed(() => buildAppealTrendOption(dashboard.value?.appealTrend ?? []))
const feeTypeOption = computed(() => buildFeeTypeOption(dashboard.value?.feeTypeDistribution ?? []))
const feeCollectionOption = computed(() => buildFeeCollectionOption(dashboard.value?.feeCollectionByPeriod ?? []))
const feeStatusOption = computed(() => buildFeeStatusOption(dashboard.value?.feeStatusDistribution ?? []))
const repairCommunityOption = computed(() => buildRepairByCommunityOption(dashboard.value?.repairByCommunity ?? []))
const announcementCommunityOption = computed(() =>
  buildAnnouncementByCommunityOption(dashboard.value?.announcementByCommunity ?? []),
)
const feeCommunityOption = computed(() => buildFeeByCommunityOption(dashboard.value?.feeByCommunity ?? []))

/* 空数据判定：没有业务量时显示 el-empty，而不是拿全 0 数据画空图 */
const hasRepairTrend = computed(() =>
  (dashboard.value?.repairTrend ?? []).some((point) => point.created > 0 || point.completed > 0),
)
const hasRepairStatus = computed(() => (dashboard.value?.repairStatusDistribution ?? []).length > 0)
const hasRepairCategory = computed(() => (dashboard.value?.repairCategoryDistribution ?? []).length > 0)
const hasAppealType = computed(() => (dashboard.value?.appealTypeDistribution ?? []).length > 0)
const hasAppealStatus = computed(() => (dashboard.value?.appealStatusDistribution ?? []).length > 0)
const hasAppealTrend = computed(() =>
  (dashboard.value?.appealTrend ?? []).some((point) => point.created > 0 || point.completed > 0),
)
const hasFeeType = computed(() =>
  (dashboard.value?.feeTypeDistribution ?? []).some((item) => item.amount > 0 || item.count > 0),
)
const hasFeeCollection = computed(() => (dashboard.value?.feeCollectionByPeriod ?? []).length > 0)
const hasFeeStatus = computed(() =>
  (dashboard.value?.feeStatusDistribution ?? []).some((item) => item.amount > 0 || item.count > 0),
)
const hasRepairCommunity = computed(() =>
  (dashboard.value?.repairByCommunity ?? []).some((item) => item.total > 0),
)
const hasAnnouncementCommunity = computed(() =>
  (dashboard.value?.announcementByCommunity ?? []).some((item) => item.total > 0 || item.viewCount > 0),
)
const hasFeeCommunity = computed(() =>
  (dashboard.value?.feeByCommunity ?? []).some((item) => item.totalAmount > 0),
)

/* -------------------------------------------------------------------------- */
/* 数据加载                                                                    */
/* -------------------------------------------------------------------------- */

function buildQuery(): DashboardQuery {
  const query: DashboardQuery = {}
  if (selectedCommunityId.value !== undefined) query.communityId = selectedCommunityId.value
  const [startDate, endDate] = dateRange.value
  if (startDate && endDate) {
    query.startDate = startDate
    query.endDate = endDate
  }
  return query
}

/** 小区列表接口失败时，用 dashboard 响应中的 byCommunity 数据推导筛选项（graceful fallback） */
function deriveCommunityOptions(data: DashboardVO): void {
  if (communityOptions.value.length > 0) return
  const map = new Map<number, string>()
  for (const row of data.repairByCommunity) map.set(row.communityId, row.communityName)
  for (const row of data.appealByCommunity) map.set(row.communityId, row.communityName)
  for (const row of data.feeByCommunity) map.set(row.communityId, row.communityName)
  for (const row of data.announcementByCommunity) map.set(row.communityId, row.communityName)
  if (map.size > 0) {
    communityOptions.value = Array.from(map.entries())
      .map(([id, name]) => ({ id, name }))
      .sort((a, b) => a.id - b.id)
  }
}

async function loadCommunities(): Promise<void> {
  communitiesLoading.value = true
  try {
    const rows = await communityApi.list({ silent: true })
    if (Array.isArray(rows) && rows.length > 0) {
      communityOptions.value = rows.map((row) => ({ id: row.id, name: row.name }))
    }
  } catch {
    // /api/communities 由 backend-community 交付；未就绪时忽略，看板仍可加载并尝试 fallback
  } finally {
    communitiesLoading.value = false
  }
}

async function loadDashboard(): Promise<void> {
  const seq = ++requestSeq
  loading.value = true
  errorMessage.value = ''
  try {
    const data = await dashboardApi.getDashboard(buildQuery(), { silent: true })
    if (seq !== requestSeq) return
    dashboard.value = data
    lastUpdatedAt.value = new Date()
    deriveCommunityOptions(data)
  } catch (error) {
    if (seq !== requestSeq) return
    errorMessage.value = isApiError(error) ? error.message : '数据看板加载失败，请稍后重试'
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

function refresh(): void {
  if (!communityOptions.value.length) void loadCommunities()
  void loadDashboard()
}

function retry(): void {
  refresh()
}

/* -------------------------------------------------------------------------- */
/* 筛选交互                                                                    */
/* -------------------------------------------------------------------------- */

function handleCommunityChange(value: unknown): void {
  communityId.value = typeof value === 'number' ? value : null
  void loadDashboard()
}

function handleDateChange(value: unknown): void {
  if (!Array.isArray(value) || value.length !== 2) return
  const [rawStart, rawEnd] = value as [unknown, unknown]
  if (typeof rawStart !== 'string' || typeof rawEnd !== 'string') return

  let start = rawStart
  let end = rawEnd
  if (start > end) [start, end] = [end, start]

  if (countDaysInclusive(start, end) > MAX_RANGE_DAYS) {
    const endDate = parseDate(end) ?? new Date()
    start = toDateString(addDays(endDate, -(MAX_RANGE_DAYS - 1)))
    ElMessage.warning('统计周期最长支持 366 天，已自动调整为近 366 天')
  }

  dateRange.value = [start, end]
  void loadDashboard()
}

function resetFilters(): void {
  communityId.value = null
  dateRange.value = getDateRange(DEFAULT_DAYS)
  void loadDashboard()
}

function isFutureDate(date: Date): boolean {
  const today = new Date()
  const startOfTomorrow = new Date(today.getFullYear(), today.getMonth(), today.getDate() + 1)
  return date.getTime() >= startOfTomorrow.getTime()
}

function rangeToDates(days: number): [Date, Date] {
  const [start, end] = getDateRange(days)
  return [parseDate(start) ?? new Date(), parseDate(end) ?? new Date()]
}

const dateShortcuts = [
  { text: '近 7 天', value: () => rangeToDates(7) },
  { text: '近 30 天', value: () => rangeToDates(30) },
  { text: '近 90 天', value: () => rangeToDates(90) },
  {
    text: '本月',
    value: () => {
      const now = new Date()
      return [new Date(now.getFullYear(), now.getMonth(), 1), now] as [Date, Date]
    },
  },
  {
    text: '上月',
    value: () => {
      const now = new Date()
      return [
        new Date(now.getFullYear(), now.getMonth() - 1, 1),
        new Date(now.getFullYear(), now.getMonth(), 0),
      ] as [Date, Date]
    },
  },
]

onMounted(() => {
  void loadCommunities()
  void loadDashboard()
})
</script>

<template>
  <div class="dashboard">
    <PageHeader
      eyebrow="运营总览"
      title="数据看板"
      description="汇总报修、诉求、费用与公告数据，掌握社区服务运行态势。"
    />

    <!-- 筛选条 -->
    <section class="filter-bar" aria-label="统计筛选">
      <div class="filter-bar__main">
        <div class="filter-field">
          <label class="filter-field__label" for="dashboard-community">小区</label>
          <el-select
            id="dashboard-community"
            v-model="communityId"
            class="filter-field__control filter-field__control--community"
            placeholder="全部小区"
            clearable
            filterable
            :loading="communitiesLoading"
            @change="handleCommunityChange"
          >
            <el-option
              v-for="item in communityOptions"
              :key="item.id"
              :label="item.name"
              :value="item.id"
            />
          </el-select>
        </div>

        <div class="filter-field">
          <label class="filter-field__label">统计周期</label>
          <el-date-picker
            v-model="dateRange"
            class="filter-field__control filter-field__control--date"
            type="daterange"
            value-format="YYYY-MM-DD"
            format="YYYY-MM-DD"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            :clearable="false"
            :editable="false"
            :disabled-date="isFutureDate"
            :shortcuts="dateShortcuts"
            unlink-panels
            @change="handleDateChange"
          />
        </div>

        <el-button v-if="!isDefaultFilter" class="filter-reset" text :icon="RefreshLeft" @click="resetFilters">
          重置筛选
        </el-button>
      </div>

      <div class="filter-bar__meta">
        <span v-if="lastUpdatedAt" class="updated-at">
          <i aria-hidden="true"></i>
          数据更新于 {{ formatClock(lastUpdatedAt) }}
        </span>
        <el-button :icon="Refresh" :loading="loading" @click="refresh">刷新数据</el-button>
      </div>
    </section>

    <p class="filter-note">
      <el-icon><InfoFilled /></el-icon>
      <span>
        统计口径：报修 / 诉求 / 公告按创建时间；费用按账单账期；基础数据与大修基金为当前时点全量（受小区筛选影响，不受日期范围影响）。
      </span>
    </p>

    <!-- 首次加载：骨架屏 -->
    <div
      v-if="loading && !dashboard"
      class="dash-skeleton"
      role="status"
      aria-busy="true"
      aria-label="正在加载数据看板"
    >
      <div class="dash-skeleton__kpis">
        <div v-for="n in 4" :key="n" class="skeleton-card">
          <span class="sk sk--icon"></span>
          <span class="sk sk--value"></span>
          <span class="sk sk--line"></span>
          <span class="sk sk--line sk--short"></span>
        </div>
      </div>
      <div class="skeleton-panel">
        <span class="sk sk--line sk--short"></span>
        <span class="sk sk--chart"></span>
      </div>
      <div class="skeleton-panel">
        <span class="sk sk--line sk--short"></span>
        <span class="sk sk--chart"></span>
      </div>
      <span class="sr-only">正在加载数据看板…</span>
    </div>

    <!-- 首屏错误态（如 dashboard 接口尚未就绪 / 后端异常） -->
    <section v-else-if="errorMessage && !dashboard" class="dash-error" role="alert">
      <span class="dash-error__icon"><el-icon><WarningFilled /></el-icon></span>
      <h2>数据看板暂时无法加载</h2>
      <p class="dash-error__message">{{ errorMessage }}</p>
      <p class="dash-error__hint">
        看板数据来自 <code>GET /api/admin/dashboard</code>。请确认后端统计服务已启动后重试；页面其余功能不受影响。
      </p>
      <div class="dash-error__actions">
        <el-button type="primary" :icon="Refresh" :loading="loading" @click="retry">重新加载</el-button>
      </div>
    </section>

    <!-- 数据正常 -->
    <template v-else-if="dashboard && overview">
      <div class="dash-body" :class="{ 'is-loading': loading }" :aria-busy="loading">
        <div v-if="errorMessage" class="dash-refresh-error" role="alert">
          <el-icon><WarningFilled /></el-icon>
          <span>刷新失败：{{ errorMessage }}</span>
          <el-button link type="primary" @click="retry">重试</el-button>
        </div>

        <!-- 核心 KPI -->
        <section class="kpi-grid" aria-label="核心指标">
          <!-- 报修 -->
          <article class="kpi-card kpi-card--repair">
            <header class="kpi-card__head">
              <span class="kpi-card__icon"><el-icon><Tools /></el-icon></span>
              <div class="kpi-card__heading">
                <span class="kpi-card__label">报修工单</span>
                <span class="kpi-card__hint">所选周期新增</span>
              </div>
              <span class="kpi-card__badge" :class="overview.repairOverdue > 0 ? 'is-alert' : 'is-calm'">
                <i aria-hidden="true"></i>
                {{ overview.repairOverdue > 0 ? `${overview.repairOverdue} 单超时` : '无超时工单' }}
              </span>
            </header>
            <div class="kpi-card__value">
              <strong class="kpi-card__num">{{ formatNumber(overview.repairTotal, 0) }}</strong>
              <span class="kpi-card__unit">单</span>
            </div>
            <div class="kpi-card__stats">
              <div>
                <span>待处理</span>
                <b>{{ formatNumber(overview.repairOpen, 0) }}</b>
              </div>
              <div>
                <span>超时</span>
                <b :class="{ 'is-danger': overview.repairOverdue > 0 }">{{ formatNumber(overview.repairOverdue, 0) }}</b>
              </div>
              <div :title="`基于 ${overview.repairEvaluated} 单已评价工单，满分 5 分`">
                <span>平均满意度</span>
                <b class="kpi-card__score">
                  {{ overview.repairEvaluated > 0 ? formatNumber(overview.avgEvaluationScore, 2) : '—' }}
                  <em v-if="overview.repairEvaluated > 0">/5</em>
                </b>
              </div>
            </div>
          </article>

          <!-- 诉求 -->
          <article class="kpi-card kpi-card--appeal">
            <header class="kpi-card__head">
              <span class="kpi-card__icon"><el-icon><ChatDotRound /></el-icon></span>
              <div class="kpi-card__heading">
                <span class="kpi-card__label">诉求投诉</span>
                <span class="kpi-card__hint">便民诉求与投诉</span>
              </div>
              <span class="kpi-card__badge" :class="overview.appealSuperviseTotal > 0 ? 'is-warn' : 'is-calm'">
                <i aria-hidden="true"></i>
                {{ overview.appealSuperviseTotal > 0 ? `${overview.appealSuperviseTotal} 次督办` : '无督办' }}
              </span>
            </header>
            <div class="kpi-card__value">
              <strong class="kpi-card__num">{{ formatNumber(overview.appealTotal, 0) }}</strong>
              <span class="kpi-card__unit">件</span>
            </div>
            <div class="kpi-card__stats">
              <div>
                <span>未办结</span>
                <b>{{ formatNumber(overview.appealOpen, 0) }}</b>
              </div>
              <div>
                <span>已办结</span>
                <b>{{ formatNumber(overview.appealCompleted, 0) }}</b>
              </div>
              <div>
                <span>督办次数</span>
                <b :class="{ 'is-warn-text': overview.appealSuperviseTotal > 0 }">
                  {{ formatNumber(overview.appealSuperviseTotal, 0) }}
                </b>
              </div>
            </div>
          </article>

          <!-- 费用 -->
          <article class="kpi-card kpi-card--fee">
            <header class="kpi-card__head">
              <span class="kpi-card__icon"><el-icon><Wallet /></el-icon></span>
              <div class="kpi-card__heading">
                <span class="kpi-card__label">费用收缴</span>
                <span class="kpi-card__hint">按账单账期</span>
              </div>
              <span class="kpi-card__badge" :class="overview.overdueBillCount > 0 ? 'is-alert' : 'is-calm'">
                <i aria-hidden="true"></i>
                {{ overview.overdueBillCount > 0 ? `${overview.overdueBillCount} 笔逾期` : '无逾期账单' }}
              </span>
            </header>
            <div class="kpi-card__value">
              <strong class="kpi-card__num">{{ formatMoney(overview.billAmountPaid) }}</strong>
              <span class="kpi-card__unit">实收</span>
            </div>
            <p class="kpi-card__sub">
              应收 {{ formatMoney(overview.billAmountTotal) }}
              <i aria-hidden="true"></i>
              欠费 {{ formatMoney(overview.billAmountUnpaid) }}
            </p>
            <div class="kpi-progress">
              <div
                class="kpi-progress__track"
                role="progressbar"
                aria-label="费用收缴率"
                aria-valuemin="0"
                aria-valuemax="100"
                :aria-valuenow="Math.round(collectionRateWidth)"
              >
                <span :style="{ width: `${collectionRateWidth}%` }"></span>
              </div>
              <span class="kpi-progress__label">
                收缴率 <b>{{ formatPercent(overview.collectionRate) }}</b>
              </span>
            </div>
            <div class="kpi-card__stats">
              <div>
                <span>当期账单</span>
                <b>{{ formatNumber(overview.billTotal, 0) }}<em>笔</em></b>
              </div>
              <div>
                <span>逾期账单</span>
                <b :class="{ 'is-danger': overview.overdueBillCount > 0 }">
                  {{ formatNumber(overview.overdueBillCount, 0) }}<em>笔</em></b
                >
              </div>
              <div>
                <span>逾期金额</span>
                <b :class="{ 'is-danger': overview.overdueAmount > 0 }">
                  {{ formatMoney(overview.overdueAmount) }}
                </b>
              </div>
            </div>
          </article>

          <!-- 公告 -->
          <article class="kpi-card kpi-card--notice">
            <header class="kpi-card__head">
              <span class="kpi-card__icon"><el-icon><Bell /></el-icon></span>
              <div class="kpi-card__heading">
                <span class="kpi-card__label">公告通知</span>
                <span class="kpi-card__hint">公告与装修通知</span>
              </div>
              <span class="kpi-card__badge is-calm">
                <i aria-hidden="true"></i>
                {{ announcementBadgeText }}
              </span>
            </header>
            <div class="kpi-card__value">
              <strong class="kpi-card__num">{{ formatNumber(overview.announcementTotal, 0) }}</strong>
              <span class="kpi-card__unit">条</span>
            </div>
            <div class="kpi-card__stats">
              <div>
                <span>已发布</span>
                <b>{{ formatNumber(overview.announcementPublished, 0) }}</b>
              </div>
              <div>
                <span>草稿</span>
                <b>{{ formatNumber(Math.max(overview.announcementTotal - overview.announcementPublished, 0), 0) }}</b>
              </div>
              <div>
                <span>浏览总量</span>
                <b>{{ formatNumber(overview.announcementViewTotal, 0) }}</b>
              </div>
            </div>
          </article>
        </section>

        <!-- 大修基金 + 基础底数 -->
        <section class="summary-grid" aria-label="大修基金与基础底数">
          <article class="fund-card">
            <div class="fund-card__pattern" aria-hidden="true"></div>
            <div class="fund-card__glow" aria-hidden="true"></div>

            <header class="fund-card__head">
              <div class="fund-card__title-wrap">
                <span class="fund-card__icon"><el-icon><Coin /></el-icon></span>
                <div>
                  <h2 class="fund-card__title">大修基金余额</h2>
                  <p class="fund-card__hint">当前时点 · 全量口径</p>
                </div>
              </div>
              <span class="fund-badge" :class="overview.fundBalanced ? 'is-ok' : 'is-bad'">
                <el-icon>
                  <component :is="overview.fundBalanced ? CircleCheckFilled : WarningFilled" />
                </el-icon>
                {{ overview.fundBalanced ? '账实平衡' : '账实不平' }}
              </span>
            </header>

            <div class="fund-card__value">{{ formatMoney(overview.fundBalance) }}</div>
            <p class="fund-card__formula">
              缴存合计 − 支出合计 = 余额
              <span aria-hidden="true">·</span>
              {{ overview.fundBalanced ? '账目核对一致' : '请前往大修基金核对账目' }}
            </p>

            <div class="fund-card__meter-wrap">
              <div
                class="fund-card__meter"
                role="img"
                :aria-label="`大修基金累计支出占缴存 ${formatPercent(fundSpendRate, 1)}`"
              >
                <span :style="{ width: `${fundSpendRate}%` }"></span>
              </div>
              <div class="fund-card__meter-legend">
                <span><i class="is-spend" aria-hidden="true"></i>累计支出 {{ formatPercent(fundSpendRate, 1) }}</span>
                <span><i class="is-balance" aria-hidden="true"></i>结余 {{ formatPercent(fundBalanceRate, 1) }}</span>
              </div>
            </div>

            <div class="fund-card__stats">
              <div>
                <span>累计缴存</span>
                <b>{{ formatMoney(overview.fundDepositTotal) }}</b>
              </div>
              <div>
                <span>累计支出</span>
                <b>{{ formatMoney(overview.fundExpenditureTotal) }}</b>
              </div>
            </div>
          </article>

          <article class="base-card">
            <header class="base-card__head">
              <div>
                <h2 class="base-card__title">基础底数</h2>
                <p class="base-card__hint">社区规模 · 当前时点全量口径</p>
              </div>
              <span class="base-card__chip">全量</span>
            </header>

            <div class="base-grid">
              <div class="base-item">
                <span class="base-item__icon"><el-icon><OfficeBuilding /></el-icon></span>
                <div class="base-item__text">
                  <b>{{ formatNumber(overview.communityCount, 0) }}</b>
                  <span>小区</span>
                </div>
              </div>
              <div class="base-item">
                <span class="base-item__icon"><el-icon><House /></el-icon></span>
                <div class="base-item__text">
                  <b>{{ formatNumber(overview.buildingCount, 0) }}</b>
                  <span>楼栋</span>
                </div>
              </div>
              <div class="base-item">
                <span class="base-item__icon"><el-icon><HomeFilled /></el-icon></span>
                <div class="base-item__text">
                  <b>{{ formatNumber(overview.roomCount, 0) }}</b>
                  <span>房屋</span>
                </div>
              </div>
              <div class="base-item">
                <span class="base-item__icon"><el-icon><User /></el-icon></span>
                <div class="base-item__text">
                  <b>{{ formatNumber(overview.ownerCount, 0) }}</b>
                  <span>业主</span>
                </div>
              </div>
            </div>

            <p class="base-card__note">基础数据与大修基金为当前时点全量口径，受小区筛选影响，不受日期范围影响。</p>
          </article>
        </section>

        <div v-if="!hasAnyData" class="dash-empty-banner">
          <el-icon><InfoFilled /></el-icon>
          <span>所选时间范围内暂无业务数据，KPI 与图表已按空态展示。可尝试放宽日期范围或切换小区。</span>
        </div>

        <!-- 业务洞察 -->
        <section class="dash-section" aria-labelledby="insight-heading">
          <div class="section-head">
            <h2 id="insight-heading" class="section-head__title">
              <span class="section-head__icon"><el-icon><TrendCharts /></el-icon></span>
              业务洞察
            </h2>
            <span class="section-head__hint">按所选小区与统计周期实时聚合</span>
          </div>

          <div class="chart-grid">
            <ChartPanel
              class="span-8"
              title="报修趋势"
              subtitle="新增报修与完成维修的每日走势"
              tone="green"
            >
              <EChart
                :option="repairTrendOption"
                :empty="!hasRepairTrend"
                empty-text="所选周期内暂无报修趋势数据"
                height="300"
                aria-label="报修趋势图：新增报修与完成维修"
              />
            </ChartPanel>

            <ChartPanel class="span-4" title="报修状态分布" subtitle="各状态工单数量与占比" tone="green">
              <EChart
                :option="repairStatusOption"
                :empty="!hasRepairStatus"
                empty-text="暂无报修状态数据"
                height="300"
                aria-label="报修状态分布环形图"
              />
            </ChartPanel>

            <ChartPanel class="span-4" title="报修分类分布" subtitle="按报修分类统计工单数量" tone="green">
              <EChart
                :option="repairCategoryOption"
                :empty="!hasRepairCategory"
                empty-text="暂无报修分类数据"
                height="300"
                aria-label="报修分类分布横向柱状图"
              />
            </ChartPanel>

            <ChartPanel class="span-4" title="诉求类型分布" subtitle="便民诉求与投诉的构成" tone="teal">
              <EChart
                :option="appealTypeOption"
                :empty="!hasAppealType"
                empty-text="暂无诉求类型数据"
                height="300"
                aria-label="诉求类型分布环形图"
              />
            </ChartPanel>

            <ChartPanel class="span-4" title="诉求状态分布" subtitle="从待受理到已办结的状态分布" tone="teal">
              <EChart
                :option="appealStatusOption"
                :empty="!hasAppealStatus"
                empty-text="暂无诉求状态数据"
                height="300"
                aria-label="诉求状态分布横向柱状图"
              />
            </ChartPanel>

            <ChartPanel class="span-8" title="诉求趋势" subtitle="新增诉求与办结数量的每日走势" tone="teal">
              <EChart
                :option="appealTrendOption"
                :empty="!hasAppealTrend"
                empty-text="所选周期内暂无诉求趋势数据"
                height="300"
                aria-label="诉求趋势图：新增诉求与办结诉求"
              />
            </ChartPanel>

            <ChartPanel class="span-4" title="费用类型构成" subtitle="物业费与停车费的金额构成" tone="amber">
              <EChart
                :option="feeTypeOption"
                :empty="!hasFeeType"
                empty-text="暂无费用类型数据"
                height="300"
                aria-label="费用类型构成环形图"
              />
            </ChartPanel>

            <ChartPanel class="span-4" title="费用状态分布" subtitle="各账单状态的金额与笔数" tone="amber">
              <EChart
                :option="feeStatusOption"
                :empty="!hasFeeStatus"
                empty-text="暂无费用状态数据"
                height="300"
                aria-label="费用状态分布环形图"
              />
            </ChartPanel>

            <ChartPanel class="span-8" title="费用账期收缴" subtitle="各账期应收、实收与收缴率" tone="amber">
              <EChart
                :option="feeCollectionOption"
                :empty="!hasFeeCollection"
                empty-text="所选账期内暂无费用账单"
                height="300"
                aria-label="费用账期收缴柱状与折线组合图"
              />
            </ChartPanel>
          </div>
        </section>

        <!-- 小区对比 -->
        <section class="dash-section" aria-labelledby="community-heading">
          <div class="section-head">
            <h2 id="community-heading" class="section-head__title">
              <span class="section-head__icon"><el-icon><OfficeBuilding /></el-icon></span>
              小区对比
            </h2>
            <span class="section-head__hint">按小区拆解工单、公告与费用运行情况</span>
          </div>

          <div class="chart-grid chart-grid--community">
            <ChartPanel
              class="span-4"
              title="按小区 · 报修工单"
              subtitle="堆叠合计即报修总量，含待处理与超时明细"
              tone="green"
            >
              <EChart
                :option="repairCommunityOption"
                :empty="!hasRepairCommunity"
                empty-text="各小区暂无报修数据"
                height="300"
                aria-label="按小区报修工单堆叠柱状图"
              />
            </ChartPanel>

            <ChartPanel
              class="span-4"
              title="按小区 · 公告触达"
              subtitle="已发布 / 草稿堆叠柱 + 累计浏览量折线"
              tone="slate"
            >
              <EChart
                :option="announcementCommunityOption"
                :empty="!hasAnnouncementCommunity"
                empty-text="各小区暂无公告数据"
                height="300"
                aria-label="按小区公告发布与浏览量图"
              />
            </ChartPanel>

            <ChartPanel
              class="span-4"
              title="按小区 · 费用收缴"
              subtitle="实收 / 欠费堆叠柱 + 收缴率折线"
              tone="amber"
            >
              <EChart
                :option="feeCommunityOption"
                :empty="!hasFeeCommunity"
                empty-text="各小区暂无费用数据"
                height="300"
                aria-label="按小区费用实收与欠费图"
              />
            </ChartPanel>
          </div>
        </section>

        <p class="dash-footnote">
          <el-icon><InfoFilled /></el-icon>
          数据由后端统计服务按当前筛选条件实时聚合；金额单位为人民币元，比率保留两位小数。
        </p>

        <transition name="fade">
          <div v-if="loading" class="dash-loading-mask" role="status" aria-live="polite">
            <span class="dash-loading-mask__spinner" aria-hidden="true"></span>
            <span>正在更新看板数据…</span>
          </div>
        </transition>
      </div>
    </template>
  </div>
</template>

<style scoped>
.dashboard {
  min-width: 0;
}

/* ==========================================================================
   筛选条
   ========================================================================== */
.filter-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px 16px;
  padding: 14px 16px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-lg);
  background: var(--c-surface);
  box-shadow: var(--shadow-card);
}

.filter-bar__main {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 20px;
  min-width: 0;
}

.filter-field {
  display: flex;
  align-items: center;
  gap: 9px;
  min-width: 0;
}

.filter-field__label {
  flex: none;
  color: var(--c-text-secondary);
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.01em;
  white-space: nowrap;
}

.filter-field__control--community {
  width: 178px;
}

.filter-field__control--date {
  width: 270px;
}

.filter-reset {
  font-size: 12px;
  font-weight: 500;
}

.filter-bar__meta {
  display: flex;
  align-items: center;
  gap: 12px;
}

.updated-at {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--c-text-muted);
  font-size: 11.5px;
  white-space: nowrap;
}

.updated-at i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--c-brand-400);
  box-shadow: 0 0 0 3px rgba(43, 179, 136, 0.14);
  animation: pulse-dot 2.4s ease-in-out infinite;
}

.filter-note {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin: 10px 2px 0;
  color: var(--c-text-muted);
  font-size: 11.5px;
  line-height: 1.65;
}

.filter-note .el-icon {
  flex: none;
  margin-top: 2px;
  font-size: 13px;
}

/* ==========================================================================
   骨架屏 / 错误态
   ========================================================================== */
.dash-skeleton {
  margin-top: 18px;
}

.dash-skeleton__kpis {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
}

.skeleton-card {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 20px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-lg);
  background: var(--c-surface);
}

.skeleton-panel {
  display: flex;
  flex-direction: column;
  gap: 16px;
  height: 372px;
  margin-top: 16px;
  padding: 22px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-lg);
  background: var(--c-surface);
}

.sk {
  display: block;
  border-radius: 8px;
  background: linear-gradient(90deg, #edf4f0 25%, #f8fbf9 37%, #edf4f0 63%);
  background-size: 400% 100%;
  animation: skeleton-wave 1.5s ease infinite;
}

.sk--icon {
  width: 36px;
  height: 36px;
  border-radius: 11px;
}

.sk--value {
  width: 55%;
  height: 32px;
}

.sk--line {
  width: 100%;
  height: 10px;
}

.sk--short {
  width: 38%;
}

.sk--chart {
  flex: 1;
  width: 100%;
  border-radius: 14px;
}

.dash-error {
  display: flex;
  flex-direction: column;
  align-items: center;
  margin-top: 18px;
  padding: 54px 24px 50px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-xl);
  background:
    radial-gradient(480px 240px at 50% 0%, rgba(226, 162, 60, 0.08), transparent 72%),
    var(--c-surface);
  box-shadow: var(--shadow-card);
  text-align: center;
}

.dash-error__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 64px;
  height: 64px;
  border-radius: 20px;
  background: #fdf4e5;
  color: #d9932d;
  font-size: 30px;
}

.dash-error h2 {
  margin: 18px 0 0;
  color: var(--c-text);
  font-size: 20px;
  font-weight: 700;
  letter-spacing: -0.01em;
}

.dash-error__message {
  margin-top: 8px;
  color: var(--c-text-secondary);
  font-size: 13.5px;
}

.dash-error__hint {
  max-width: 560px;
  margin-top: 10px;
  color: var(--c-text-muted);
  font-size: 12px;
  line-height: 1.75;
}

.dash-error__hint code {
  padding: 2px 6px;
  border-radius: 5px;
  background: var(--c-brand-50);
  color: var(--c-brand-700);
  font-size: 11px;
}

.dash-error__actions {
  margin-top: 22px;
}

.dash-refresh-error {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 14px;
  padding: 10px 14px;
  border: 1px solid #f2ddb7;
  border-radius: 12px;
  background: #fff9ee;
  color: #8c5f15;
  font-size: 12.5px;
}

.dash-refresh-error .el-button {
  margin-left: auto;
  font-size: 12.5px;
}

/* ==========================================================================
   主体 & KPI
   ========================================================================== */
.dash-body {
  position: relative;
  min-width: 0;
}

.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
  margin-top: 18px;
}

.kpi-card {
  --kpi-accent: #0f9167;
  --kpi-soft: #e8f7f1;

  position: relative;
  display: flex;
  flex-direction: column;
  min-width: 0;
  overflow: hidden;
  padding: 18px 20px 16px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-lg);
  background: var(--c-surface);
  box-shadow: var(--shadow-card);
  transition:
    transform 0.25s var(--ease-out),
    box-shadow 0.25s ease,
    border-color 0.25s ease;
}

.kpi-card:hover {
  border-color: #d8e7e0;
  box-shadow: var(--shadow-card-hover);
  transform: translateY(-2px);
}

.kpi-card::after {
  position: absolute;
  top: -54px;
  right: -46px;
  width: 142px;
  height: 142px;
  border-radius: 50%;
  background: radial-gradient(circle, var(--kpi-soft), transparent 70%);
  content: '';
  pointer-events: none;
}

.kpi-card > * {
  position: relative;
  z-index: 1;
}

.kpi-card--repair {
  --kpi-accent: #0f9167;
  --kpi-soft: #e5f6ef;
}

.kpi-card--appeal {
  --kpi-accent: #1f9d84;
  --kpi-soft: #e3f6f3;
}

.kpi-card--fee {
  --kpi-accent: #d28e27;
  --kpi-soft: #fcf2e0;
}

.kpi-card--notice {
  --kpi-accent: #557a99;
  --kpi-soft: #ecf3f8;
}

.kpi-card__head {
  display: flex;
  align-items: center;
  gap: 10px;
}

.kpi-card__icon {
  display: inline-flex;
  flex: none;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 11px;
  background: var(--kpi-soft);
  color: var(--kpi-accent);
  font-size: 17px;
}

.kpi-card__heading {
  display: flex;
  flex-direction: column;
  min-width: 0;
  line-height: 1.3;
}

.kpi-card__label {
  color: var(--c-text);
  font-size: 13px;
  font-weight: 600;
  letter-spacing: 0.01em;
}

.kpi-card__hint {
  margin-top: 2px;
  overflow: hidden;
  color: var(--c-text-muted);
  font-size: 10.5px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.kpi-card__badge {
  display: inline-flex;
  flex: none;
  align-items: center;
  gap: 5px;
  margin-left: auto;
  padding: 3px 8px;
  border-radius: 999px;
  font-size: 10px;
  font-weight: 600;
  line-height: 1.5;
  white-space: nowrap;
}

.kpi-card__badge i {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: currentColor;
}

.kpi-card__badge.is-calm {
  background: var(--kpi-soft);
  color: var(--kpi-accent);
}

.kpi-card__badge.is-warn {
  background: #fdf4e5;
  color: #9b6a18;
}

.kpi-card__badge.is-alert {
  background: var(--c-rose-soft);
  color: #b64a42;
}

.kpi-card__value {
  display: flex;
  align-items: baseline;
  gap: 7px;
  margin-top: 14px;
}

.kpi-card__num {
  color: var(--c-text);
  font-family: var(--font-sans);
  font-size: clamp(26px, 2.4vw, 32px);
  font-weight: 700;
  letter-spacing: -0.025em;
  line-height: 1.15;
  font-variant-numeric: tabular-nums;
  font-feature-settings: 'tnum';
}

.kpi-card__unit {
  color: var(--c-text-muted);
  font-size: 12px;
  font-weight: 500;
}

.kpi-card__sub {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 5px;
  margin-top: 7px;
  color: var(--c-text-muted);
  font-size: 11px;
  line-height: 1.5;
  font-variant-numeric: tabular-nums;
}

.kpi-card__sub i {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: var(--c-text-faint);
}

.kpi-progress {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 9px;
}

.kpi-progress__track {
  flex: 1;
  height: 6px;
  overflow: hidden;
  border-radius: 999px;
  background: #f0f4f2;
}

.kpi-progress__track span {
  display: block;
  height: 100%;
  min-width: 0;
  border-radius: 999px;
  background: linear-gradient(90deg, #f0b452, #d9932d);
  transition: width 0.5s var(--ease-out);
}

.kpi-progress__label {
  flex: none;
  color: var(--c-text-muted);
  font-size: 10.5px;
  white-space: nowrap;
}

.kpi-progress__label b {
  margin-left: 2px;
  color: var(--c-text);
  font-size: 11.5px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.kpi-card__stats {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
  margin-top: auto;
  padding-top: 14px;
}

.kpi-card__stats > div {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
  padding-left: 10px;
  border-left: 1px solid var(--c-border-light);
}

.kpi-card__stats > div:first-child {
  padding-left: 0;
  border-left: 0;
}

.kpi-card__stats span {
  overflow: hidden;
  color: var(--c-text-muted);
  font-size: 10.5px;
  line-height: 1.4;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.kpi-card__stats b {
  display: inline-flex;
  align-items: baseline;
  gap: 2px;
  color: var(--c-text);
  font-size: 14px;
  font-weight: 600;
  line-height: 1.35;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.kpi-card__stats b em {
  color: var(--c-text-muted);
  font-size: 10px;
  font-style: normal;
  font-weight: 500;
}

.kpi-card__stats b.is-danger {
  color: #c74c45;
}

.kpi-card__stats b.is-warn-text {
  color: #a47320;
}

.kpi-card__score em {
  margin-left: 1px;
  color: var(--c-text-muted);
  font-size: 10px;
  font-style: normal;
  font-weight: 500;
}

/* ==========================================================================
   大修基金 + 基础底数
   ========================================================================== */
.summary-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.18fr) minmax(0, 0.82fr);
  gap: 16px;
  margin-top: 16px;
}

.fund-card {
  position: relative;
  display: flex;
  flex-direction: column;
  min-width: 0;
  overflow: hidden;
  padding: 22px 24px 18px;
  border-radius: var(--radius-lg);
  color: #eafaf3;
  background:
    radial-gradient(120% 90% at 100% 0%, rgba(65, 205, 158, 0.24), transparent 52%),
    linear-gradient(135deg, #0c4a3a 0%, #0a3a2e 55%, #072b23 100%);
  box-shadow: 0 22px 44px -28px rgba(7, 46, 35, 0.58);
}

.fund-card__pattern {
  position: absolute;
  inset: 0;
  background-image: radial-gradient(rgba(255, 255, 255, 0.1) 1px, transparent 1px);
  background-size: 18px 18px;
  mask-image: linear-gradient(132deg, rgba(0, 0, 0, 0.62), transparent 62%);
  pointer-events: none;
}

.fund-card__glow {
  position: absolute;
  top: -96px;
  right: -64px;
  width: 270px;
  height: 270px;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(80, 226, 174, 0.32), transparent 68%);
  pointer-events: none;
}

.fund-card__head,
.fund-card__value,
.fund-card__formula,
.fund-card__meter-wrap,
.fund-card__stats {
  position: relative;
  z-index: 1;
}

.fund-card__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.fund-card__title-wrap {
  display: flex;
  align-items: center;
  gap: 10px;
}

.fund-card__icon {
  display: inline-flex;
  flex: none;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border: 1px solid rgba(255, 255, 255, 0.12);
  border-radius: 11px;
  background: rgba(255, 255, 255, 0.08);
  color: #b7f7dc;
  font-size: 17px;
}

.fund-card__title {
  margin: 0;
  color: #f4fdf9;
  font-size: 13px;
  font-weight: 600;
  letter-spacing: 0.02em;
  line-height: 1.35;
}

.fund-card__hint {
  margin-top: 2px;
  color: rgba(206, 240, 228, 0.5);
  font-size: 10.5px;
  line-height: 1.5;
}

.fund-badge {
  display: inline-flex;
  flex: none;
  align-items: center;
  gap: 5px;
  padding: 4px 10px;
  border: 1px solid transparent;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
  line-height: 1.5;
  white-space: nowrap;
}

.fund-badge .el-icon {
  font-size: 13px;
}

.fund-badge.is-ok {
  border-color: rgba(157, 240, 206, 0.28);
  background: rgba(157, 240, 206, 0.14);
  color: #b6f6de;
}

.fund-badge.is-bad {
  border-color: rgba(255, 153, 145, 0.32);
  background: rgba(217, 93, 85, 0.26);
  color: #ffd5d1;
}

.fund-card__value {
  margin-top: 16px;
  color: #ffffff;
  font-size: clamp(28px, 2.7vw, 36px);
  font-weight: 700;
  letter-spacing: -0.025em;
  line-height: 1.15;
  font-variant-numeric: tabular-nums;
}

.fund-card__formula {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-top: 7px;
  color: rgba(220, 246, 236, 0.56);
  font-size: 11px;
  line-height: 1.55;
}

.fund-card__formula span {
  opacity: 0.6;
}

.fund-card__meter-wrap {
  margin-top: 16px;
}

.fund-card__meter {
  height: 6px;
  overflow: hidden;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.12);
}

.fund-card__meter span {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, #f1b85c, #e2a23c);
  transition: width 0.5s var(--ease-out);
}

.fund-card__meter-legend {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 4px 12px;
  margin-top: 7px;
  color: rgba(217, 244, 234, 0.58);
  font-size: 10.5px;
  font-variant-numeric: tabular-nums;
}

.fund-card__meter-legend span {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.fund-card__meter-legend i {
  width: 6px;
  height: 6px;
  border-radius: 2px;
}

.fund-card__meter-legend i.is-spend {
  background: #e9b055;
}

.fund-card__meter-legend i.is-balance {
  background: #9ff0cd;
}

.fund-card__stats {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
  margin-top: auto;
  padding-top: 14px;
  border-top: 1px solid rgba(255, 255, 255, 0.1);
}

.fund-card__stats > div {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.fund-card__stats span {
  color: rgba(210, 241, 230, 0.52);
  font-size: 10.5px;
  line-height: 1.5;
}

.fund-card__stats b {
  color: #f3fdf9;
  font-size: 14.5px;
  font-weight: 600;
  line-height: 1.35;
  font-variant-numeric: tabular-nums;
}

.base-card {
  display: flex;
  flex-direction: column;
  min-width: 0;
  padding: 20px 22px 16px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-lg);
  background: var(--c-surface);
  box-shadow: var(--shadow-card);
}

.base-card__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.base-card__title {
  margin: 0;
  color: var(--c-text);
  font-size: 14.5px;
  font-weight: 600;
  letter-spacing: 0.01em;
  line-height: 1.4;
}

.base-card__hint {
  margin-top: 4px;
  color: var(--c-text-muted);
  font-size: 11px;
}

.base-card__chip {
  flex: none;
  padding: 2px 8px;
  border: 1px solid rgba(15, 145, 103, 0.16);
  border-radius: 999px;
  background: var(--c-brand-50);
  color: var(--c-brand-600);
  font-size: 10px;
  font-weight: 600;
  line-height: 1.7;
}

.base-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 9px;
  margin-top: 14px;
}

.base-item {
  display: flex;
  align-items: center;
  gap: 9px;
  min-width: 0;
  padding: 10px 11px;
  border: 1px solid var(--c-border-light);
  border-radius: 12px;
  background: var(--c-surface-soft);
}

.base-item__icon {
  display: inline-flex;
  flex: none;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: 9px;
  background: var(--c-surface);
  color: var(--c-brand-600);
  font-size: 15px;
  box-shadow: var(--shadow-xs);
}

.base-item__text {
  display: flex;
  flex-direction: column;
  min-width: 0;
  line-height: 1.25;
}

.base-item__text b {
  color: var(--c-text);
  font-size: 18px;
  font-weight: 700;
  letter-spacing: -0.01em;
  font-variant-numeric: tabular-nums;
}

.base-item__text span {
  margin-top: 2px;
  color: var(--c-text-muted);
  font-size: 10.5px;
}

.base-card__note {
  margin-top: auto;
  padding-top: 12px;
  color: var(--c-text-muted);
  font-size: 10.5px;
  line-height: 1.6;
}

/* ==========================================================================
   空态提示 / 分区 / 图表网格
   ========================================================================== */
.dash-empty-banner {
  display: flex;
  align-items: flex-start;
  gap: 7px;
  margin-top: 16px;
  padding: 11px 14px;
  border: 1px solid rgba(43, 179, 136, 0.18);
  border-radius: 12px;
  background: var(--c-brand-50);
  color: var(--c-brand-700);
  font-size: 12px;
  line-height: 1.65;
}

.dash-empty-banner .el-icon {
  flex: none;
  margin-top: 2px;
}

.dash-section {
  margin-top: 28px;
}

.section-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 6px 14px;
  margin-bottom: 13px;
  padding: 0 2px;
}

.section-head__title {
  display: flex;
  align-items: center;
  gap: 9px;
  margin: 0;
  color: var(--c-text);
  font-size: 16px;
  font-weight: 700;
  letter-spacing: -0.01em;
  line-height: 1.4;
}

.section-head__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 9px;
  background: var(--c-brand-50);
  color: var(--c-brand-600);
  font-size: 15px;
}

.section-head__hint {
  color: var(--c-text-muted);
  font-size: 11.5px;
}

.chart-grid {
  display: grid;
  grid-template-columns: repeat(12, minmax(0, 1fr));
  gap: 16px;
  align-items: stretch;
}

.span-4 {
  grid-column: span 4;
}

.span-8 {
  grid-column: span 8;
}

.dash-footnote {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin: 22px 2px 0;
  color: var(--c-text-muted);
  font-size: 11px;
  line-height: 1.65;
}

.dash-footnote .el-icon {
  flex: none;
  margin-top: 2px;
  font-size: 12px;
}

/* 刷新遮罩（保留旧数据，避免页面跳动） */
.dash-loading-mask {
  position: absolute;
  inset: 0;
  z-index: 20;
  display: flex;
  align-items: flex-start;
  justify-content: center;
  gap: 10px;
  padding-top: 130px;
  border-radius: var(--radius-lg);
  background: rgba(243, 247, 245, 0.58);
  backdrop-filter: blur(2px);
  color: var(--c-text-secondary);
  font-size: 12.5px;
}

.dash-loading-mask__spinner {
  width: 18px;
  height: 18px;
  border: 2px solid rgba(15, 145, 103, 0.2);
  border-top-color: var(--c-brand-500);
  border-radius: 50%;
  animation: spin 0.8s linear infinite;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

@keyframes pulse-dot {
  0%,
  100% {
    box-shadow: 0 0 0 3px rgba(43, 179, 136, 0.14);
  }
  50% {
    box-shadow: 0 0 0 5px rgba(43, 179, 136, 0.06);
  }
}

@keyframes skeleton-wave {
  0% {
    background-position: 100% 50%;
  }
  100% {
    background-position: 0 50%;
  }
}

/* ==========================================================================
   响应式
   ========================================================================== */
@media (max-width: 1320px) {
  .kpi-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .dash-skeleton__kpis {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .span-4 {
    grid-column: span 6;
  }

  .span-8 {
    grid-column: span 12;
  }

  /* 小区对比保持三列并排，横向对比更直观 */
  .chart-grid--community .span-4 {
    grid-column: span 4;
  }
}

@media (max-width: 980px) {
  .summary-grid {
    grid-template-columns: 1fr;
  }

  .filter-bar__meta {
    width: 100%;
    justify-content: space-between;
  }

  .chart-grid--community .span-4 {
    grid-column: span 6;
  }

  .chart-grid--community .span-4:last-child {
    grid-column: span 12;
  }
}

@media (max-width: 760px) {
  .filter-bar {
    padding: 12px;
  }

  .filter-bar__main {
    width: 100%;
    flex-direction: column;
    align-items: stretch;
    gap: 10px;
  }

  .filter-field {
    align-items: flex-start;
    flex-direction: column;
    gap: 5px;
  }

  .filter-field__control--community,
  .filter-field__control--date {
    width: 100%;
  }

  .filter-field__control--community {
    width: 100%;
  }

  .kpi-grid,
  .dash-skeleton__kpis {
    grid-template-columns: 1fr;
  }

  .span-4,
  .span-8,
  .chart-grid--community .span-4 {
    grid-column: span 12;
  }

  .section-head {
    margin-bottom: 10px;
  }

  .base-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 420px) {
  .kpi-card {
    padding: 16px 16px 14px;
  }

  .fund-card {
    padding: 18px 16px 16px;
  }

  .base-card {
    padding: 18px 16px 14px;
  }

  .base-grid {
    grid-template-columns: 1fr;
  }
}
</style>
