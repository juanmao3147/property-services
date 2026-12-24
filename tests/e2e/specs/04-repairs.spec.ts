import path from 'node:path'
import { expect, test } from '../helpers/fixtures'
import { AUTH_DIR } from '../helpers/paths'
import { apiGet, apiPost, type PageResult } from '../helpers/api'
import { readRun, readSeed, readSessions } from '../helpers/run'
import {
  clickMessageBoxButton,
  expectMessage,
  expectTableRows,
  gotoAndExpectTitle,
  messageBoxText,
  rowByText,
  shot,
  visibleDialog,
  visibleDrawer,
} from '../helpers/ui'

test.use({ storageState: path.join(AUTH_DIR, 'admin.json') })

interface Repair {
  id: number
  orderNo: string
  status: string
  title: string
  workerName?: string
  repairResult?: string
  evaluationScore?: number
  evaluationComment?: string
  reworkCount?: number
  reworkReason?: string
  events?: Array<{ id: number; eventType: string; description: string; operatorName?: string }>
}

interface SlaScanResult {
  reminded: number
  escalated: number
  scannedAt: string
}

function firstRoomId(): number {
  const seed = readSeed()
  const room = seed.owner1Rooms[0] as { id?: number } | undefined
  if (!room?.id) throw new Error('owner1 没有可用的房屋')
  return room.id
}

async function createRepair(ownerToken: string, title: string, description: string): Promise<Repair> {
  return apiPost<Repair>('/api/repairs', {
    token: ownerToken,
    body: {
      roomId: firstRoomId(),
      category: '水电维修',
      title,
      description,
      contactName: '陈晨',
      contactPhone: '13800000011',
      urgency: 'NORMAL',
    },
  })
}

async function searchRepair(page: import('@playwright/test').Page, keyword: string): Promise<void> {
  await page.locator('#repair-keyword').fill(keyword)
  await page.getByRole('button', { name: '查询', exact: true }).first().click()
}

test.describe('报修工单闭环（admin-ops 页面）', () => {
  test('owner1 报修 → UI 接单派工/开始维修/提交完工 → owner1 确认+评价 → UI 已评价与时间线', async ({ page }) => {
    const run = readRun()
    const { owner1, admin } = readSessions()
    const title = `E2E报修-${run.runId}`
    const worker = 'E2E维修员'
    const resultText = '已更换水龙头阀芯并做密封处理，试水 20 分钟无渗漏。'
    const evaluationComment = 'E2E验收：维修及时，服务满意'

    const created = await createRepair(owner1.token, title, '厨房水龙头持续漏水，请安排师傅上门检查处理。')
    expect(created.status).toBe('PENDING')
    expect(created.id).toBeGreaterThan(0)

    await gotoAndExpectTitle(page, '/repairs', '报修工单')
    await expectTableRows(page)
    await searchRepair(page, title)

    const row = rowByText(page, title)
    await expect(row).toBeVisible({ timeout: 15_000 })
    await expect(row).toContainText('待受理')
    await row.getByRole('button', { name: '详情', exact: true }).click()

    // ---------- 详情抽屉：接单派工 ----------
    const drawer = visibleDrawer(page)
    await expect(drawer).toContainText(title, { timeout: 15_000 })
    await expect(drawer).toContainText(created.orderNo)
    await drawer.getByRole('button', { name: '接单派工', exact: true }).click()
    const acceptDialog = visibleDialog(page)
    await expect(acceptDialog).toContainText('接单派工')
    await acceptDialog.locator('input[placeholder="留空则默认为当前操作人姓名"]').fill(worker)
    await acceptDialog.getByRole('button', { name: '确认接单派工' }).click()
    await expect(acceptDialog).toBeHidden({ timeout: 15_000 })
    await expectMessage(page, /接单派工成功/)
    await expect(drawer).toContainText('已派工', { timeout: 15_000 })

    let detail = await apiGet<Repair>(`/api/repairs/${created.id}`, { token: admin.token })
    expect(detail.status).toBe('ASSIGNED')
    expect(detail.workerName).toBe(worker)
    expect(detail.events?.some((event) => event.eventType === 'ACCEPTED')).toBeTruthy()

    // ---------- 开始维修 ----------
    await drawer.getByRole('button', { name: '开始维修', exact: true }).click()
    await clickMessageBoxButton(page, '确认开始维修')
    await expectMessage(page, /已开始维修/)
    await expect(drawer).toContainText('维修中', { timeout: 15_000 })
    detail = await apiGet<Repair>(`/api/repairs/${created.id}`, { token: admin.token })
    expect(detail.status).toBe('PROCESSING')

    // ---------- 提交完工 ----------
    await drawer.getByRole('button', { name: '提交完工', exact: true }).click()
    const completeDialog = visibleDialog(page)
    await expect(completeDialog).toContainText('提交完工')
    await completeDialog
      .locator('textarea[placeholder^="请填写维修过程"]')
      .fill(resultText)
    await completeDialog.getByRole('button', { name: '提交完工', exact: true }).click()
    await expect(completeDialog).toBeHidden({ timeout: 15_000 })
    await expectMessage(page, /维修结果已提交/)
    await expect(drawer).toContainText('待业主确认', { timeout: 15_000 })
    await expect(drawer).toContainText(resultText)
    detail = await apiGet<Repair>(`/api/repairs/${created.id}`, { token: admin.token })
    expect(detail.status).toBe('PENDING_CONFIRM')
    expect(detail.repairResult).toBe(resultText)

    // 截图：详情抽屉（含时间线）+ 时间线局部
    await page.waitForTimeout(400)
    await shot(page, 'admin-repair-detail.png')
    const timeline = drawer.locator('.timeline-card')
    await timeline.scrollIntoViewIfNeeded()
    await page.waitForTimeout(300)
    await shot(page, 'admin-repair-timeline.png')
    await drawer.evaluate((el) => {
      const body = el.querySelector('.el-drawer__body') as HTMLElement | null
      if (body) body.scrollTop = 0
    })

    // ---------- owner1 确认 + 评价（API 辅助） ----------
    const confirmed = await apiPost<Repair>(`/api/repairs/${created.id}/confirm`, { token: owner1.token })
    expect(confirmed.status).toBe('CONFIRMED')
    const evaluated = await apiPost<Repair>(`/api/repairs/${created.id}/evaluate`, {
      token: owner1.token,
      body: { score: 5, comment: evaluationComment },
    })
    expect(evaluated.status).toBe('EVALUATED')
    expect(evaluated.evaluationScore).toBe(5)
    expect(evaluated.evaluationComment).toBe(evaluationComment)

    // 刷新 UI 看到 EVALUATED + 评价 + 完整时间线
    await drawer.getByRole('button', { name: '关闭', exact: true }).click()
    await expect(drawer).toBeHidden({ timeout: 8000 })
    await page.getByRole('button', { name: '刷新', exact: true }).click()
    await expect(rowByText(page, title)).toContainText('已评价', { timeout: 15_000 })

    await rowByText(page, title).getByRole('button', { name: '详情', exact: true }).click()
    const evaluatedDrawer = visibleDrawer(page)
    await expect(evaluatedDrawer).toContainText('已评价', { timeout: 15_000 })
    await expect(evaluatedDrawer).toContainText(evaluationComment)
    await expect(evaluatedDrawer).toContainText(worker)
    for (const eventLabel of ['提交报修', '受理派工', '开始维修', '提交完工', '确认完成', '服务评价']) {
      await expect(evaluatedDrawer).toContainText(eventLabel)
    }
    const evalTimeline = evaluatedDrawer.locator('.timeline-card')
    await evalTimeline.scrollIntoViewIfNeeded()
    await page.waitForTimeout(300)
    await shot(page, 'admin-repair-timeline.png')
    await evaluatedDrawer.getByRole('button', { name: '关闭', exact: true }).click()
    await expect(evaluatedDrawer).toBeHidden({ timeout: 8000 })

    // 列表全量视图留档（新闭环工单应在首位）
    await page.locator('#repair-keyword').fill('')
    await page.getByRole('button', { name: '查询', exact: true }).first().click()
    await expect(rowByText(page, title)).toBeVisible({ timeout: 15_000 })
    await page.evaluate(() => window.scrollTo(0, 0))
    await page.waitForTimeout(300)
    await shot(page, 'admin-repairs.png')
  })

  test('退回重办：UI 完工 → owner1 退回 → UI 再次开始/完工 → owner1 确认评价，详情显示退回原因', async ({ page }) => {
    const run = readRun()
    const { owner1, admin } = readSessions()
    const title = `E2E退回重办-${run.runId}`
    const reworkReason = '维修后仍渗水，请重新处理'

    const created = await createRepair(owner1.token, title, '卫生间地漏返味，首次维修后仍未解决。')

    await gotoAndExpectTitle(page, '/repairs', '报修工单')
    await expectTableRows(page)
    await searchRepair(page, title)
    await expect(rowByText(page, title)).toBeVisible({ timeout: 15_000 })

    // 1) UI 接单派工（行内按钮）
    await rowByText(page, title).getByRole('button', { name: '接单派工', exact: true }).click()
    let dialog = visibleDialog(page)
    await dialog.locator('input[placeholder="留空则默认为当前操作人姓名"]').fill('E2E返工维修员')
    await dialog.getByRole('button', { name: '确认接单派工' }).click()
    await expect(dialog).toBeHidden({ timeout: 15_000 })
    await expect(rowByText(page, title)).toContainText('已派工', { timeout: 15_000 })

    // 2) UI 开始维修
    await rowByText(page, title).getByRole('button', { name: '开始维修', exact: true }).click()
    await clickMessageBoxButton(page, '确认开始维修')
    await expect(rowByText(page, title)).toContainText('维修中', { timeout: 15_000 })

    // 3) UI 提交完工
    await rowByText(page, title).getByRole('button', { name: '提交完工', exact: true }).click()
    dialog = visibleDialog(page)
    await dialog
      .locator('textarea[placeholder^="请填写维修过程"]')
      .fill('第一次维修：清理地漏并更换密封圈。')
    await dialog.getByRole('button', { name: '提交完工', exact: true }).click()
    await expect(dialog).toBeHidden({ timeout: 15_000 })
    await expect(rowByText(page, title)).toContainText('待业主确认', { timeout: 15_000 })

    // 4) owner1 退回重办
    const rejected = await apiPost<Repair>(`/api/repairs/${created.id}/reject`, {
      token: owner1.token,
      body: { reason: reworkReason },
    })
    expect(rejected.status).toBe('REWORK')
    expect(rejected.reworkCount).toBe(1)

    // 5) UI 刷新 -> 重新处理中 -> 再次开始维修 -> 再次提交完工
    await page.getByRole('button', { name: '刷新', exact: true }).click()
    await expect(rowByText(page, title)).toContainText('重新处理中', { timeout: 15_000 })
    await rowByText(page, title).getByRole('button', { name: '开始维修', exact: true }).click()
    await clickMessageBoxButton(page, '确认开始维修')
    await expect(rowByText(page, title)).toContainText('维修中', { timeout: 15_000 })
    await rowByText(page, title).getByRole('button', { name: '提交完工', exact: true }).click()
    dialog = visibleDialog(page)
    await dialog
      .locator('textarea[placeholder^="请填写维修过程"]')
      .fill('第二次维修：更换防臭地漏芯并做闭水试验，已无返味。')
    await dialog.getByRole('button', { name: '提交完工', exact: true }).click()
    await expect(dialog).toBeHidden({ timeout: 15_000 })
    await expect(rowByText(page, title)).toContainText('待业主确认', { timeout: 15_000 })

    // 6) owner1 确认 + 评价
    await apiPost(`/api/repairs/${created.id}/confirm`, { token: owner1.token })
    const evaluated = await apiPost<Repair>(`/api/repairs/${created.id}/evaluate`, {
      token: owner1.token,
      body: { score: 4, comment: 'E2E退回重办后已解决' },
    })
    expect(evaluated.status).toBe('EVALUATED')
    expect(evaluated.reworkCount).toBe(1)
    expect(evaluated.reworkReason).toBe(reworkReason)

    await page.getByRole('button', { name: '刷新', exact: true }).click()
    await expect(rowByText(page, title)).toContainText('已评价', { timeout: 15_000 })

    // 详情展示退回重办原因与时间线（含 退回重办 / 再次开始 / 再次完工）
    await rowByText(page, title).getByRole('button', { name: '详情', exact: true }).click()
    const drawer = visibleDrawer(page)
    await expect(drawer).toContainText('已评价', { timeout: 15_000 })
    await expect(drawer).toContainText(reworkReason)
    await expect(drawer).toContainText('退回重办')
    await drawer.getByRole('button', { name: '关闭', exact: true }).click()
    await expect(drawer).toBeHidden({ timeout: 8000 })

    const detail = await apiGet<Repair>(`/api/repairs/${created.id}`, { token: admin.token })
    expect(detail.events?.filter((event) => event.eventType === 'REJECTED').length).toBe(1)
  })

  test('ADMIN 触发 SLA 超时扫描：确认框 → 返回 reminded/escalated → 页面结果条 + 审计记录', async ({ page }) => {
    const { admin } = readSessions()

    await gotoAndExpectTitle(page, '/repairs', '报修工单')
    await expectTableRows(page)

    await page.getByRole('button', { name: 'SLA 超时扫描', exact: true }).click()
    const confirmBox = page.locator('.el-message-box:visible')
    await expect(confirmBox).toContainText('SLA 超时扫描')
    const scanResponsePromise = page.waitForResponse(
      (response) => response.url().includes('/api/admin/repairs/sla-scan') && response.request().method() === 'POST',
    )
    await confirmBox.getByRole('button', { name: '开始扫描' }).click()
    const scanResponse = await scanResponsePromise
    expect(scanResponse.ok()).toBeTruthy()
    const scanBody = (await scanResponse.json()) as { data: SlaScanResult }
    const result = scanBody.data
    expect(typeof result.reminded).toBe('number')
    expect(typeof result.escalated).toBe('number')
    expect(result.scannedAt).toBeTruthy()

    await expect(page.locator('.el-message-box:visible').last()).toContainText('SLA 超时扫描完成', {
      timeout: 10_000,
    })
    const alertText = await page.locator('.el-message-box:visible').last().innerText()
    expect(alertText).toContain(`发送超时提醒 ${result.reminded} 条`)
    expect(alertText).toContain(`升级督办 ${result.escalated} 条`)
    await clickMessageBoxButton(page, '知道了')

    const slaResult = page.locator('.sla-result')
    await expect(slaResult).toBeVisible({ timeout: 10_000 })
    await expect(slaResult).toContainText(`发送提醒 ${result.reminded} 条`)
    await expect(slaResult).toContainText(`升级督办 ${result.escalated} 条`)

    // 手动扫描应写入审计（ADMIN 操作）
    const audits = await apiGet<PageResult<{ action: string; result: string }>>('/api/admin/audit-logs', {
      token: admin.token,
      query: { page: 1, size: 20, action: '执行报修SLA超时扫描' },
    })
    expect(
      audits.list.some((item) => item.action === '执行报修SLA超时扫描' && item.result === 'SUCCESS'),
      'SLA 手动扫描应写入操作审计',
    ).toBeTruthy()

    // 重复扫描必须幂等：紧随其后的第二次扫描不应重复提醒/升级已处理工单
    const again = await apiPost<SlaScanResult>('/api/admin/repairs/sla-scan', { token: admin.token })
    expect(typeof again.reminded).toBe('number')
    expect(typeof again.escalated).toBe('number')
    expect(again.reminded, '重复扫描不应重复提醒').toBe(0)
    expect(again.escalated, '重复扫描不应重复升级').toBe(0)
  })
})
