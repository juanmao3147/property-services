import path from 'node:path'
import type { Page } from '@playwright/test'
import { expect, test } from '../helpers/fixtures'
import { AUTH_DIR } from '../helpers/paths'
import { apiGet, apiPost, type PageResult } from '../helpers/api'
import { readRun, readSessions } from '../helpers/run'
import {
  chooseSelectOption,
  expectMessage,
  expectTableRows,
  formItem,
  gotoAndExpectTitle,
  rowByText,
  shot,
  visibleDialog,
} from '../helpers/ui'

test.use({ storageState: path.join(AUTH_DIR, 'admin.json') })

interface Bill {
  id: number
  billNo: string
  period: string
  status: string
  amount: number
  feeType: string
  ownerName?: string
  payment?: { paymentNo: string } | null
}

interface GenerateResult {
  period: string
  created: number
  skipped: number
  totalAmount: number
}

async function switchTab(page: Page, label: string): Promise<void> {
  await page.locator('.el-tabs__item').filter({ hasText: label }).click()
}

async function pickMonthFromPanel(page: Page, period: string): Promise<void> {
  const [year, month] = period.split('-').map(Number)
  const monthNames = ['一月', '二月', '三月', '四月', '五月', '六月', '七月', '八月', '九月', '十月', '十一月', '十二月']
  const panel = page.locator('.el-picker-panel:visible').last()
  await panel.waitFor({ state: 'visible', timeout: 8000 })
  for (let i = 0; i < 24; i += 1) {
    const headerText = await panel.locator('.el-date-picker__header').innerText().catch(() => '')
    const matched = headerText.match(/(\d{4})/)
    if (matched && Number(matched[1]) === year) break
    // 月选择面板的年份切换箭头（Element Plus 2.x 提供 prev/next 按钮）
    const before = await panel.locator('.el-date-picker__header').innerText().catch(() => '')
    await panel.locator('.el-date-picker__header button').first().click()
    await page.waitForTimeout(120)
    const after = await panel.locator('.el-date-picker__header').innerText().catch(() => '')
    if (before === after) break
  }
  const monthCell = panel.locator('.el-month-table td').filter({ hasText: monthNames[month - 1] }).first()
  await monthCell.waitFor({ state: 'visible', timeout: 8000 })
  await monthCell.click()
  await page.waitForTimeout(250)
}

test.describe('费用管理（admin-ops 页面）', () => {
  test('四个 tab 可打开；UI 生成历史账期 → 登记缴费 → 标记逾期 → 缴费记录出现', async ({ page }) => {
    const run = readRun()
    const { admin } = readSessions()
    const period = run.billingPeriod
    const periodLabel = `${period.slice(0, 4)}年${period.slice(5)}月`

    await gotoAndExpectTitle(page, '/billing', '费用管理')
    await expect(page.locator('.el-tabs__item')).toHaveCount(4)
    await expectTableRows(page) // 账单列表默认 tab

    // --- 4 个 tab 均可打开且有真实数据 ---
    await switchTab(page, '缴费记录')
    await expect(page.getByRole('heading', { name: '缴费流水' })).toBeVisible({ timeout: 15_000 })
    await expectTableRows(page)

    await switchTab(page, '收费标准')
    await expect(page.getByRole('heading', { name: '收费标准列表' })).toBeVisible({ timeout: 15_000 })
    await expectTableRows(page)
    await expect(page.locator('.el-table__row').filter({ hasText: '物业服务费' }).first()).toBeVisible()
    await expect(page.locator('.el-table__row').filter({ hasText: '地下车位管理费' }).first()).toBeVisible()

    await switchTab(page, '停车位')
    await expect(page.getByRole('heading', { name: '停车位列表' })).toBeVisible({ timeout: 15_000 })
    await expectTableRows(page)
    await expect(page.locator('.el-table__row').filter({ hasText: 'B1-001' })).toBeVisible()

    await switchTab(page, '账单列表')
    await expect(page.getByRole('heading', { name: '账单管理' })).toBeVisible({ timeout: 15_000 })
    await expectTableRows(page)

    // --- UI 生成历史账期（当前月 − 3）---
    await page.getByRole('button', { name: '生成月度账单', exact: true }).click()
    const generateDialog = visibleDialog(page)
    await expect(generateDialog).toContainText('生成月度账单')
    await generateDialog.locator('input[placeholder="选择账期"]').click()
    await pickMonthFromPanel(page, period)
    await expect(generateDialog.locator('input[placeholder="选择账期"]')).toHaveValue(period)

    const generateResponsePromise = page.waitForResponse(
      (response) => response.url().includes('/api/bills/generate') && response.request().method() === 'POST',
    )
    await generateDialog.getByRole('button', { name: '确认生成' }).click()
    const generateResponse = await generateResponsePromise
    expect(generateResponse.ok()).toBeTruthy()
    const generateBody = (await generateResponse.json()) as { data: GenerateResult }
    const generated = generateBody.data
    expect(generated.period).toBe(period)
    expect(generated.created, '历史账期应新生成账单').toBeGreaterThan(0)
    expect(generated.skipped).toBe(0)
    expect(generated.totalAmount).toBeGreaterThan(0)
    await expect(generateDialog).toBeHidden({ timeout: 15_000 })
    await expectMessage(page, /账单生成完成/)

    const alert = page.locator('.billing-alert').filter({ hasText: '月度账单生成完成' })
    await expect(alert).toBeVisible({ timeout: 10_000 })
    await expect(alert).toContainText(periodLabel)
    await expect(alert).toContainText(`created：新生成 ${generated.created} 张`)
    await expect(alert).toContainText(`skipped：跳过已存在 ${generated.skipped} 张`)
    await page.waitForTimeout(200)
    await shot(page, 'admin-billing-generate.png')

    const billsForPeriod = await apiGet<PageResult<Bill>>('/api/bills', {
      token: admin.token,
      query: { page: 1, size: 100, period },
    })
    expect(billsForPeriod.total, '生成后服务端应存在该账期账单').toBe(generated.created)
    expect(billsForPeriod.list.every((bill) => bill.status === 'UNPAID')).toBeTruthy()

    // 幂等：重复生成应全部 skipped（API 复核）
    const again = await apiPost<GenerateResult>('/api/bills/generate', {
      token: admin.token,
      body: { period },
    })
    expect(again.created).toBe(0)
    expect(again.skipped).toBe(generated.created)
    expect(again.totalAmount).toBe(0)

    // --- UI 登记缴费一张未缴账单 ---
    const payable = billsForPeriod.list.find((bill) => bill.status === 'UNPAID')
    expect(payable, '应存在可缴费账单').toBeTruthy()
    const billNo = payable!.billNo

    await page.locator('#bill-keyword').fill(billNo)
    await page.getByRole('button', { name: '查询', exact: true }).first().click()
    await expect(rowByText(page, billNo)).toBeVisible({ timeout: 15_000 })
    await expect(rowByText(page, billNo)).toContainText('待缴费')
    await rowByText(page, billNo).getByRole('button', { name: '登记缴费', exact: true }).click()
    const payDialog = visibleDialog(page)
    await expect(payDialog).toContainText(`登记缴费 · ${billNo}`)
    await chooseSelectOption(page, formItem(payDialog, '支付方式').locator('.el-select').first(), '微信支付')
    await payDialog.locator('textarea').fill('E2E 验收：线下窗口登记缴费')
    await payDialog.getByRole('button', { name: '确认登记缴费' }).click()
    await expect(payDialog).toBeHidden({ timeout: 15_000 })
    await expectMessage(page, /缴费登记成功/)
    await expect(rowByText(page, billNo)).toContainText('已缴清', { timeout: 15_000 })

    const paidBill = await apiGet<Bill>(`/api/bills/${payable!.id}`, { token: admin.token })
    expect(paidBill.status, '缴费后账单状态应为 PAID').toBe('PAID')
    expect(paidBill.payment?.paymentNo, '缴费后应生成 payment').toBeTruthy()

    const payments = await apiGet<PageResult<{ paymentNo: string; billNo: string; amount: number; payMethod: string }>>(
      '/api/payments',
      { token: admin.token, query: { page: 1, size: 20, keyword: billNo } },
    )
    expect(payments.total, '缴费记录应可查').toBe(1)
    expect(payments.list[0].billNo).toBe(billNo)

    // --- UI 标记逾期 ---
    await page.locator('#bill-keyword').fill('')
    await page.getByRole('button', { name: '查询', exact: true }).first().click()
    await expectTableRows(page)

    await page.getByRole('button', { name: '标记逾期', exact: true }).click()
    const confirmBox = page.locator('.el-message-box:visible')
    await expect(confirmBox).toContainText('标记逾期账单')
    const overdueResponsePromise = page.waitForResponse(
      (response) => response.url().includes('/api/bills/mark-overdue') && response.request().method() === 'POST',
    )
    await confirmBox.getByRole('button', { name: '确认标记' }).click()
    const overdueResponse = await overdueResponsePromise
    const overdueBody = (await overdueResponse.json()) as { data: { affected: number } }
    const affected = overdueBody.data.affected
    expect(affected, '历史未缴账单应被标记逾期').toBeGreaterThan(0)
    expect(affected, '本账期除已缴一张外其余均应逾期').toBe(generated.created - 1)

    const overdueAlert = page.locator('.billing-alert').filter({ hasText: '逾期标记完成' })
    await expect(overdueAlert).toBeVisible({ timeout: 10_000 })
    await expect(overdueAlert).toContainText(`本次受影响（affected）${affected} 张账单`)
    await expectMessage(page, /已标记 .* 张逾期账单/)

    // 服务端：该账期 1 张已缴 + affected 张逾期
    const afterOverdue = await apiGet<PageResult<Bill>>('/api/bills', {
      token: admin.token,
      query: { page: 1, size: 100, period },
    })
    expect(afterOverdue.list.filter((bill) => bill.status === 'OVERDUE').length).toBe(affected)
    expect(afterOverdue.list.filter((bill) => bill.status === 'PAID').length).toBe(1)

    // 留档：账单列表（新生成账期在最前）
    await page.evaluate(() => window.scrollTo(0, 0))
    await page.waitForTimeout(400)
    await shot(page, 'admin-billing.png')

    // --- 缴费记录 tab：新缴费出现 ---
    await switchTab(page, '缴费记录')
    await expect(page.getByRole('heading', { name: '缴费流水' })).toBeVisible({ timeout: 15_000 })
    await page.locator('#payment-keyword').fill(billNo)
    await page.getByRole('button', { name: '查询', exact: true }).first().click()
    const payRow = rowByText(page, billNo)
    await expect(payRow).toBeVisible({ timeout: 15_000 })
    await expect(payRow).toContainText('微信支付')
    await expect(payRow).toContainText('E2E 验收：线下窗口登记缴费')
  })
})
