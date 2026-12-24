import path from 'node:path'
import { expect, test } from '../helpers/fixtures'
import { AUTH_DIR } from '../helpers/paths'
import { apiGet, apiPost, type PageResult } from '../helpers/api'
import { readRun, readSeed, readSessions } from '../helpers/run'
import {
  chooseSelectOption,
  clickMessageBoxButton,
  expectMessage,
  expectTableRows,
  gotoAndExpectTitle,
  rowByText,
  shot,
  visibleDialog,
  visibleDrawer,
} from '../helpers/ui'

test.use({ storageState: path.join(AUTH_DIR, 'admin.json') })

interface Appeal {
  id: number
  appealNo: string
  status: string
  title: string
  result?: string
  superviseCount?: number
  events?: Array<{ id: number; eventType: string; description: string }>
  supervisions?: Array<{ id: number; userName: string; reason: string }>
}

function firstRoomId(): number {
  const room = readSeed().owner1Rooms[0] as { id?: number } | undefined
  if (!room?.id) throw new Error('owner1 没有可用的房屋')
  return room.id
}

async function searchAppeal(page: import('@playwright/test').Page, keyword: string): Promise<void> {
  await page.locator('#appeal-keyword').fill(keyword)
  await page.getByRole('button', { name: '查询', exact: true }).first().click()
}

test.describe('便民诉求与投诉闭环（admin-ops 页面）', () => {
  test('owner1 诉求 → UI 受理/开始处理/督办/反馈 → owner1 确认办结 → 时间线与督办记录', async ({ page }) => {
    const run = readRun()
    const { owner1, admin } = readSessions()
    const title = `E2E诉求-${run.runId}`
    const adminSuperviseReason = 'E2E督办：请尽快安排维修'
    const ownerSuperviseReason = 'E2E业主督办：请今日内反馈'
    const replyResult = '已安排维修人员检查楼道照明，更换感应灯并测试正常。'

    // API 辅助：owner1 提交诉求
    const created = await apiPost<Appeal>('/api/appeals', {
      token: owner1.token,
      body: {
        roomId: firstRoomId(),
        type: 'APPEAL',
        category: '设施设备',
        title,
        content: '3 号楼 2 层楼道感应灯长期不亮，夜间出行不便，请安排维修。',
        contactPhone: '13800000011',
      },
    })
    expect(created.status).toBe('PENDING')
    expect(created.appealNo).toBeTruthy()

    await gotoAndExpectTitle(page, '/appeals', '诉求投诉')
    await expectTableRows(page)
    await searchAppeal(page, title)
    await expect(rowByText(page, title)).toBeVisible({ timeout: 15_000 })
    await expect(rowByText(page, title)).toContainText('待受理')
    await rowByText(page, title).getByRole('button', { name: '详情', exact: true }).click()

    const drawer = visibleDrawer(page)
    await expect(drawer).toContainText(title, { timeout: 15_000 })
    await expect(drawer).toContainText(created.appealNo)

    // ---------- 受理 ----------
    await drawer.getByRole('button', { name: '受理', exact: true }).click()
    await clickMessageBoxButton(page, '确认受理')
    await expectMessage(page, /诉求已受理/)
    await expect(drawer).toContainText('已受理', { timeout: 15_000 })
    let detail = await apiGet<Appeal>(`/api/appeals/${created.id}`, { token: admin.token })
    expect(detail.status).toBe('ACCEPTED')

    // ---------- 开始处理 ----------
    await drawer.getByRole('button', { name: '开始处理', exact: true }).click()
    await clickMessageBoxButton(page, '开始处理')
    await expectMessage(page, /已开始处理诉求/)
    await expect(drawer).toContainText('处理中', { timeout: 15_000 })
    detail = await apiGet<Appeal>(`/api/appeals/${created.id}`, { token: admin.token })
    expect(detail.status).toBe('PROCESSING')

    // ---------- ADMIN 督办（UI） ----------
    await drawer.getByRole('button', { name: '督办', exact: true }).click()
    const superviseDialog = visibleDialog(page)
    await expect(superviseDialog).toContainText('督办诉求')
    await superviseDialog.locator('textarea').fill(adminSuperviseReason)
    await superviseDialog.getByRole('button', { name: '确认督办' }).click()
    await expect(superviseDialog).toBeHidden({ timeout: 15_000 })
    await expectMessage(page, /督办已发起/)
    await expect(drawer).toContainText(adminSuperviseReason, { timeout: 15_000 })
    await expect(drawer).toContainText('督办记录（1）')

    // ---------- owner1 再次督办（API） ----------
    const supervised = await apiPost<Appeal>(`/api/appeals/${created.id}/supervise`, {
      token: owner1.token,
      body: { reason: ownerSuperviseReason },
    })
    expect(supervised.superviseCount).toBe(2)

    // 关闭抽屉刷新，再打开看到 2 条督办记录
    await drawer.getByRole('button', { name: '关闭', exact: true }).click()
    await expect(drawer).toBeHidden({ timeout: 8000 })
    await page.getByRole('button', { name: '刷新', exact: true }).click()
    await expect(rowByText(page, title).locator('.supervise-count')).toHaveText('2', { timeout: 15_000 })

    await rowByText(page, title).getByRole('button', { name: '详情', exact: true }).click()
    const drawer2 = visibleDrawer(page)
    await expect(drawer2).toContainText(adminSuperviseReason, { timeout: 15_000 })
    await expect(drawer2).toContainText(ownerSuperviseReason)
    await expect(drawer2).toContainText('督办记录（2）')

    // ---------- 反馈处理结果（UI） ----------
    await drawer2.getByRole('button', { name: '反馈处理结果', exact: true }).click()
    const replyDialog = visibleDialog(page)
    await expect(replyDialog).toContainText('反馈处理结果')
    await replyDialog
      .locator('textarea[placeholder^="请填写处理过程与结果"]')
      .fill(replyResult)
    await replyDialog.getByRole('button', { name: '提交反馈' }).click()
    await expect(replyDialog).toBeHidden({ timeout: 15_000 })
    await expectMessage(page, /处理结果已反馈/)
    await expect(drawer2).toContainText('待确认办结', { timeout: 15_000 })
    await expect(drawer2).toContainText(replyResult)

    detail = await apiGet<Appeal>(`/api/appeals/${created.id}`, { token: admin.token })
    expect(detail.status).toBe('REPLIED')
    expect(detail.superviseCount).toBe(2)

    // ---------- owner1 确认办结（API） ----------
    const completed = await apiPost<Appeal>(`/api/appeals/${created.id}/complete`, { token: owner1.token })
    expect(completed.status).toBe('COMPLETED')

    await drawer2.getByRole('button', { name: '关闭', exact: true }).click()
    await expect(drawer2).toBeHidden({ timeout: 8000 })
    await page.getByRole('button', { name: '刷新', exact: true }).click()
    await expect(rowByText(page, title)).toContainText('已办结', { timeout: 15_000 })

    // 详情：时间线 + 督办记录（业主 / 管理员）
    await rowByText(page, title).getByRole('button', { name: '详情', exact: true }).click()
    const finalDrawer = visibleDrawer(page)
    await expect(finalDrawer).toContainText('已办结', { timeout: 15_000 })
    for (const label of ['提交诉求', '受理', '开始处理', '督办', '反馈结果', '办结']) {
      await expect(finalDrawer).toContainText(label)
    }
    await expect(finalDrawer).toContainText('E2E业主督办')
    await expect(finalDrawer).toContainText(replyResult)
    await finalDrawer.getByRole('button', { name: '关闭', exact: true }).click()
    await expect(finalDrawer).toBeHidden({ timeout: 8000 })

    // 列表全量视图留档
    await page.locator('#appeal-keyword').fill('')
    await page.getByRole('button', { name: '查询', exact: true }).first().click()
    await expect(rowByText(page, title)).toBeVisible({ timeout: 15_000 })
    await page.evaluate(() => window.scrollTo(0, 0))
    await page.waitForTimeout(300)
    await shot(page, 'admin-appeals.png')

    // 列表筛选：类型=便民诉求 + 状态=已办结 后仍能命中该诉求（以 UI 状态断言，不依赖固定响应时序）
    await page.locator('#appeal-keyword').fill(title)
    await page.getByRole('button', { name: '查询', exact: true }).first().click()
    await expect(rowByText(page, title)).toBeVisible({ timeout: 15_000 })

    await chooseSelectOption(page, page.locator('#appeal-type'), '便民诉求')
    await expect(
      page.locator('.filter-card .el-select').filter({ has: page.locator('#appeal-type') }),
    ).toContainText('便民诉求', { timeout: 10_000 })
    await chooseSelectOption(page, page.locator('#appeal-status'), '已办结')
    await expect(
      page.locator('.filter-card .el-select').filter({ has: page.locator('#appeal-status') }),
    ).toContainText('已办结', { timeout: 10_000 })

    await expect
      .poll(async () => page.locator('.el-table__row').filter({ hasText: title }).count(), { timeout: 15_000 })
      .toBe(1)
    await expect(rowByText(page, title)).toContainText('已办结')
    await expect(page.locator('.stat-strip')).toContainText(/筛选结果\s*1\s*条/)
    await expect(page.locator('#appeal-keyword')).toHaveValue(title)
  })
})
