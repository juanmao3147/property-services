import path from 'node:path'
import { expect, test } from '../helpers/fixtures'
import { AUTH_DIR } from '../helpers/paths'
import { apiGet } from '../helpers/api'
import { readRun, readSessions } from '../helpers/run'
import {
  chooseSelectOption,
  clickMessageBoxButton,
  expectMessage,
  formItem,
  gotoAndExpectTitle,
  shot,
  visibleDialog,
} from '../helpers/ui'

test.use({ storageState: path.join(AUTH_DIR, 'admin.json') })

interface FundBuilding {
  buildingId: number
  buildingName: string
  communityName: string
  depositTotal: number
  expenditureTotal: number
  balance: number
  difference: number
  balanced: boolean
}

interface FundPublic {
  summary: {
    depositTotal: number
    expenditureTotal: number
    balance: number
    difference: number
    balanced: boolean
    depositCount: number
    expenditureCount: number
  }
  buildings: FundBuilding[]
  deposits: Array<{ id: number; amount: number; voucherNo?: string; depositorName: string; buildingId: number }>
  expenditures: Array<{ id: number; amount: number; projectName: string; voucherNo?: string; buildingId: number }>
}

const moneyFmt = new Intl.NumberFormat('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
const fmtMoney = (value: number): string => `¥${moneyFmt.format(value)}`

function round2(value: number): number {
  return Math.round(value * 100) / 100
}

async function getPublicFund(): Promise<FundPublic> {
  return apiGet<FundPublic>('/api/fund/public')
}

test.describe('大修基金（admin-ops 页面）', () => {
  test('总览/楼栋平衡/公式 → UI 缴存（3号楼）+ 支出（1号楼）→ 余额变化 → 重新对账 balanced', async ({ page }) => {
    const run = readRun()
    const { admin } = readSessions()
    const depositAmount = 1234.56
    const expenseAmount = 500
    const depositVoucher = `E2E-FD-${run.runId}`
    const expenseVoucher = `E2E-FE-${run.runId}`
    const projectName = `E2E验收-电梯钢丝绳更换-${run.runId}`

    const before = await getPublicFund()
    expect(before.summary.balanced, '初始大修基金应账实平衡').toBe(true)

    await gotoAndExpectTitle(page, '/fund', '大修基金')
    await expect(page.locator('.fund-kpis')).toBeVisible({ timeout: 20_000 })
    await expect(page.locator('.fund-kpi--deposit .fund-kpi__value')).toHaveText(fmtMoney(before.summary.depositTotal))
    await expect(page.locator('.fund-kpi--expense .fund-kpi__value')).toHaveText(fmtMoney(before.summary.expenditureTotal))
    await expect(page.locator('.fund-kpi--balance .fund-kpi__value')).toHaveText(fmtMoney(before.summary.balance))
    await expect(page.locator('.fund-kpi--check')).toContainText('账实平衡')
    await expect(page.locator('.fund-kpi--check')).toContainText('缴存合计 − 支出合计 = 余额')
    await expect(page.getByText('台账余额 = 缴存合计 − 支出合计').first()).toBeVisible()

    // 楼栋平衡表：5 栋、公式/差额/平衡状态
    const buildingTable = page.locator('section[aria-label="楼栋大修基金平衡表"]')
    await expect(buildingTable.locator('.el-table__row')).toHaveCount(before.buildings.length, { timeout: 15_000 })
    await expect(buildingTable).toContainText('3号楼')
    await expect(buildingTable).toContainText('缴存合计 − 支出合计 = 余额')
    const building3Before = before.buildings.find((item) => item.buildingId === 3)!
    const building1Before = before.buildings.find((item) => item.buildingId === 1)!
    expect(building3Before.balance).toBe(80000)
    expect(building1Before.balance).toBe(177000)

    // ---------- UI 登记缴存（楼栋 3） ----------
    await page.getByRole('button', { name: '登记缴存', exact: true }).first().click()
    const depositDialog = visibleDialog(page)
    await expect(depositDialog).toContainText('登记大修基金缴存')
    await chooseSelectOption(
      page,
      formItem(depositDialog, '楼栋').locator('.el-select').first(),
      /3号楼/,
    )
    await depositDialog.locator('input[placeholder="例如：陈晨"]').fill('E2E缴存人')
    await depositDialog.locator('input[placeholder="例如：1-101"]').fill('3-101')
    await formItem(depositDialog, '缴存金额').locator('input').fill(String(depositAmount))
    await formItem(depositDialog, '缴存金额').locator('input').press('Tab')
    await depositDialog.locator('input[placeholder="例如：FD-2026-010"]').fill(depositVoucher)
    await depositDialog.locator('textarea').fill('E2E 验收：住宅专项维修资金续缴')
    await depositDialog.getByRole('button', { name: '确认登记缴存' }).click()
    await expect(depositDialog).toBeHidden({ timeout: 15_000 })
    await expectMessage(page, /大修基金缴存登记成功/)

    const afterDeposit = await getPublicFund()
    expect(afterDeposit.summary.depositTotal).toBe(round2(before.summary.depositTotal + depositAmount))
    expect(afterDeposit.summary.balance).toBe(round2(before.summary.balance + depositAmount))
    expect(afterDeposit.summary.balanced).toBe(true)
    expect(afterDeposit.summary.depositCount).toBe(before.summary.depositCount + 1)
    const building3After = afterDeposit.buildings.find((item) => item.buildingId === 3)!
    expect(building3After.balance).toBe(round2(building3Before.balance + depositAmount))
    expect(afterDeposit.deposits.some((item) => item.voucherNo === depositVoucher)).toBeTruthy()

    await expect(page.locator('.fund-kpi--deposit .fund-kpi__value')).toHaveText(
      fmtMoney(afterDeposit.summary.depositTotal),
      { timeout: 15_000 },
    )
    await expect(page.locator('.fund-kpi--balance .fund-kpi__value')).toHaveText(
      fmtMoney(afterDeposit.summary.balance),
    )

    // ---------- UI 登记项目支出（楼栋 1） ----------
    await page.getByRole('button', { name: '登记项目支出', exact: true }).first().click()
    const expenseDialog = visibleDialog(page)
    await expect(expenseDialog).toContainText('登记大修基金项目支出')
    await chooseSelectOption(
      page,
      formItem(expenseDialog, '楼栋').locator('.el-select').first(),
      /阳光花园小区.*1号楼/,
    )
    await expenseDialog
      .locator('input[placeholder="例如：1号楼电梯钢丝绳更换及年检"]')
      .fill(projectName)
    await formItem(expenseDialog, '支出金额').locator('input').fill(String(expenseAmount))
    await formItem(expenseDialog, '支出金额').locator('input').press('Tab')
    await expenseDialog.locator('input[placeholder="例如：上海恒安电梯工程有限公司"]').fill('E2E验收供应商')
    await expenseDialog.locator('input[placeholder="例如：FE-2026-010"]').fill(expenseVoucher)
    await expenseDialog
      .locator('textarea[placeholder^="请说明支出用途"]')
      .fill('E2E 验收：更换电梯钢丝绳并完成年检。')
    await expenseDialog.getByRole('button', { name: '确认登记支出' }).click()
    await expect(expenseDialog).toBeHidden({ timeout: 15_000 })
    await expectMessage(page, /大修基金项目支出登记成功/)

    const afterExpense = await getPublicFund()
    expect(afterExpense.summary.expenditureTotal).toBe(round2(before.summary.expenditureTotal + expenseAmount))
    expect(afterExpense.summary.balance).toBe(
      round2(before.summary.balance + depositAmount - expenseAmount),
    )
    expect(afterExpense.summary.balanced).toBe(true)
    const building1After = afterExpense.buildings.find((item) => item.buildingId === 1)!
    expect(building1After.balance).toBe(round2(building1Before.balance - expenseAmount))
    expect(afterExpense.expenditures.some((item) => item.voucherNo === expenseVoucher)).toBeTruthy()
    expect(
      afterExpense.summary.depositTotal - afterExpense.summary.expenditureTotal,
      '缴存合计 − 支出合计 应等于余额',
    ).toBe(afterExpense.summary.balance)

    await expect(page.locator('.fund-kpi--expense .fund-kpi__value')).toHaveText(
      fmtMoney(afterExpense.summary.expenditureTotal),
      { timeout: 15_000 },
    )
    await expect(page.locator('.fund-kpi--balance .fund-kpi__value')).toHaveText(
      fmtMoney(afterExpense.summary.balance),
    )
    await expect(page.locator('.fund-kpi--check')).toContainText('账实平衡')

    // ---------- 重新对账 ----------
    await page.getByRole('button', { name: '重新对账', exact: true }).click()
    const reconcileConfirm = page.locator('.el-message-box:visible')
    await expect(reconcileConfirm).toContainText('重新对账')
    const reconcileResponsePromise = page.waitForResponse(
      (response) => response.url().includes('/api/fund/reconcile') && response.request().method() === 'POST',
    )
    await reconcileConfirm.getByRole('button', { name: '开始对账' }).click()
    const reconcileResponse = await reconcileResponsePromise
    expect(reconcileResponse.ok()).toBeTruthy()
    const reconcileBody = (await reconcileResponse.json()) as {
      data: { balanced: boolean; differenceTotal: number; buildings: FundBuilding[] }
    }
    expect(reconcileBody.data.balanced, '重新对账应 balanced=true').toBe(true)
    expect(reconcileBody.data.differenceTotal).toBe(0)

    const reconcileDialog = visibleDialog(page)
    await expect(reconcileDialog).toContainText('大修基金对账结果', { timeout: 10_000 })
    await expect(reconcileDialog).toContainText('对账通过')
    await expect(reconcileDialog).toContainText('各楼栋缴存合计')
    await expect(reconcileDialog).toContainText('对账结果（balanced）')
    await expect(reconcileDialog).toContainText('平衡差额合计（differenceTotal）')
    await page.waitForTimeout(300)
    await shot(page, 'admin-fund-reconcile.png')
    await reconcileDialog.getByRole('button', { name: '知道了' }).click()
    await expect(reconcileDialog).toBeHidden({ timeout: 8000 })

    // 留档：基金总览（总览 KPI + 楼栋平衡表 + 流水）
    await page.evaluate(() => window.scrollTo(0, 0))
    await page.waitForTimeout(400)
    await shot(page, 'admin-fund.png')

    // 对账后再次确认公式与流水仍一致
    const finalFund = await getPublicFund()
    expect(finalFund.summary.balanced).toBe(true)
    expect(finalFund.summary.difference).toBe(0)
    expect(
      finalFund.buildings.every(
        (item) => round2(item.depositTotal - item.expenditureTotal) === item.balance && item.balanced,
      ),
      '各楼栋均满足 缴存合计 − 支出合计 = 余额',
    ).toBeTruthy()
  })
})
