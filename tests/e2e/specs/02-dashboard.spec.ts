import path from 'node:path'
import { expect, test } from '../helpers/fixtures'
import { readRun } from '../helpers/run'
import { chooseSelectOption, shot } from '../helpers/ui'
import { AUTH_DIR } from '../helpers/paths'

test.use({ storageState: path.join(AUTH_DIR, 'admin.json') })

interface DashboardOverview {
  communityCount: number
  buildingCount: number
  roomCount: number
  ownerCount: number
  repairTotal: number
  repairOpen: number
  repairOverdue: number
  repairEvaluated: number
  avgEvaluationScore: number
  appealTotal: number
  appealOpen: number
  appealCompleted: number
  appealSuperviseTotal: number
  billTotal: number
  billAmountTotal: number
  billAmountPaid: number
  billAmountUnpaid: number
  collectionRate: number
  overdueBillCount: number
  overdueAmount: number
  announcementTotal: number
  announcementPublished: number
  announcementViewTotal: number
  fundDepositTotal: number
  fundExpenditureTotal: number
  fundBalance: number
  fundBalanced: boolean
}

interface DashboardPayload {
  overview: DashboardOverview
  filters: { communityId: number | null; startDate: string; endDate: string }
}

const intFmt = new Intl.NumberFormat('en-US', { maximumFractionDigits: 0 })
const moneyFmt = new Intl.NumberFormat('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
const fmtInt = (value: number): string => intFmt.format(value)
const fmtMoney = (value: number): string => `¥${moneyFmt.format(value)}`

function shiftDate(date: string, days: number): string {
  const [year, month, day] = date.split('-').map(Number)
  const target = new Date(Date.UTC(year, month - 1, day + days))
  return target.toISOString().slice(0, 10)
}

function isDashboardResponse(response: { url(): string }): boolean {
  return response.url().includes('/api/admin/dashboard')
}

async function readDashboard(response: { json(): Promise<unknown> }): Promise<{ data: DashboardPayload }> {
  return (await response.json()) as { data: DashboardPayload }
}

async function assertKpiMatches(page: import('@playwright/test').Page, payload: DashboardPayload): Promise<void> {
  const o = payload.overview
  await expect(page.locator('.kpi-card--repair .kpi-card__num')).toHaveText(fmtInt(o.repairTotal))
  await expect(page.locator('.kpi-card--appeal .kpi-card__num')).toHaveText(fmtInt(o.appealTotal))
  await expect(page.locator('.kpi-card--fee .kpi-card__num')).toHaveText(fmtMoney(o.billAmountPaid))
  await expect(page.locator('.kpi-card--notice .kpi-card__num')).toHaveText(fmtInt(o.announcementTotal))
  await expect(page.locator('.fund-card__value')).toHaveText(fmtMoney(o.fundBalance))

  // 卡片内的次级指标也必须与 API 响应一致
  await expect(page.locator('.kpi-card--repair')).toContainText(fmtInt(o.repairOpen))
  await expect(page.locator('.kpi-card--repair')).toContainText(fmtInt(o.repairOverdue))
  await expect(page.locator('.kpi-card--appeal')).toContainText(fmtInt(o.appealOpen))
  await expect(page.locator('.kpi-card--notice')).toContainText(fmtInt(o.announcementPublished))
  await expect(page.locator('.kpi-card--fee')).toContainText(fmtMoney(o.billAmountTotal))
  await expect(page.locator('.kpi-card--fee')).toContainText(fmtMoney(o.billAmountUnpaid))
  await expect(page.locator('.kpi-card--fee')).toContainText(`${moneyFmt.format(o.collectionRate)}%`)
  await expect(page.locator('.fund-card__value').locator('..')).toBeVisible()
  await expect(page.locator('.fund-card')).toContainText(fmtMoney(o.fundDepositTotal))
  await expect(page.locator('.fund-card')).toContainText(fmtMoney(o.fundExpenditureTotal))
  await expect(page.locator('.base-card')).toContainText(fmtInt(o.communityCount))
  await expect(page.locator('.base-card')).toContainText(fmtInt(o.buildingCount))
  await expect(page.locator('.base-card')).toContainText(fmtInt(o.roomCount))
  await expect(page.locator('.base-card')).toContainText(fmtInt(o.ownerCount))
}

test.describe('数据看板', () => {
  test('KPI / 图表与 /api/admin/dashboard 一致，留档 admin-dashboard(-full).png', async ({ page }) => {
    const responsePromise = page.waitForResponse(isDashboardResponse)
    await page.goto('/dashboard')
    const response = await responsePromise
    expect(response.ok()).toBeTruthy()
    const body = await readDashboard(response)
    const dash = body.data
    expect(dash.filters.startDate).toBeTruthy()

    await expect(page.locator('h1.page-header__title')).toHaveText('数据看板')
    await expect(page.locator('.kpi-grid')).toBeVisible({ timeout: 20_000 })
    await expect(page.locator('.dash-error')).toHaveCount(0)

    await assertKpiMatches(page, dash)

    // 12 个图表面板；有数据的图表必须渲染 ECharts canvas（>= 8 即“数量合理”）
    await expect(page.locator('.chart-panel')).toHaveCount(12)
    await expect
      .poll(async () => page.locator('.chart-panel canvas').count(), { timeout: 20_000 })
      .toBeGreaterThanOrEqual(8)
    const canvasCount = await page.locator('.chart-panel canvas').count()
    const emptyCount = await page.locator('.chart-panel .echart__empty').count()
    expect(canvasCount, 'ECharts canvas 数应合理（12 图表中至少 8 个有数据）').toBeLessThanOrEqual(12)
    expect(canvasCount + emptyCount, '有数据图表 + 空态图表 应覆盖 12 个图表面板').toBe(12)
    // eslint-disable-next-line no-console
    console.log(`[dashboard] canvas=${canvasCount} empty=${emptyCount}`)

    // 视角/整页留档（默认筛选：全部小区 + 近 30 天）
    await page.evaluate(() => window.scrollTo(0, 0))
    await page.waitForTimeout(600)
    await shot(page, 'admin-dashboard.png')
    await shot(page, 'admin-dashboard-full.png', { fullPage: true })
  })

  test('切换小区筛选与“近 7 天”快捷范围触发真实请求并更新 KPI', async ({ page }) => {
    const run = readRun()
    const initialPromise = page.waitForResponse(isDashboardResponse)
    await page.goto('/dashboard')
    const initialBody = await readDashboard(await initialPromise)
    await expect(page.locator('.kpi-card--repair .kpi-card__num')).toBeVisible({ timeout: 20_000 })

    // 1) 小区筛选 -> 阳光花园小区（id=1）
    const communityResponsePromise = page.waitForResponse(
      (response) => isDashboardResponse(response) && new URL(response.url()).searchParams.get('communityId') === '1',
    )
    await chooseSelectOption(page, page.locator('#dashboard-community'), '阳光花园小区')
    const communityBody = await readDashboard(await communityResponsePromise)
    expect(communityBody.data.filters.communityId).toBe(1)
    await assertKpiMatches(page, communityBody.data)

    // 小区筛选条件下，报修总量应小于全量（种子数据下必然成立）
    expect(communityBody.data.overview.repairTotal).toBeLessThan(initialBody.data.overview.repairTotal)
    await expect(page.getByRole('button', { name: '重置筛选' })).toBeVisible()

    // 2) 日期快捷 “近 7 天” -> startDate = 今天 − 6
    const expectedStart = shiftDate(run.today, -6)
    await page.locator('.filter-field__control--date').click()
    const panel = page.locator('.el-picker-panel:visible')
    await expect(panel).toBeVisible()
    const dateResponsePromise = page.waitForResponse((response) => {
      if (!isDashboardResponse(response)) return false
      const params = new URL(response.url()).searchParams
      return params.get('communityId') === '1' && params.get('startDate') === expectedStart
    })
    await panel.locator('.el-picker-panel__shortcut').filter({ hasText: '近 7 天' }).click()
    const dateBody = await readDashboard(await dateResponsePromise)
    expect(dateBody.data.filters.startDate).toBe(expectedStart)
    expect(dateBody.data.filters.endDate).toBe(run.today)
    await assertKpiMatches(page, dateBody.data)

    // 3) 重置筛选 -> 回到默认（全部小区 + 近 30 天）
    const resetResponsePromise = page.waitForResponse((response) => {
      if (!isDashboardResponse(response)) return false
      const params = new URL(response.url()).searchParams
      return !params.get('communityId') && params.get('startDate') === initialBody.data.filters.startDate
    })
    await page.getByRole('button', { name: '重置筛选' }).click()
    const resetBody = await readDashboard(await resetResponsePromise)
    expect(resetBody.data.filters.communityId).toBeNull()
    await assertKpiMatches(page, resetBody.data)
    await expect(page.getByRole('button', { name: '重置筛选' })).toHaveCount(0)
  })
})
