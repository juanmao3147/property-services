import path from 'node:path'
import { expect, test } from '../helpers/fixtures'
import { AUTH_DIR } from '../helpers/paths'
import { apiGet, type PageResult } from '../helpers/api'
import { readRun, readSessions } from '../helpers/run'
import {
  chooseSelectOption,
  expectTableRows,
  gotoAndExpectTitle,
  rowByText,
  shot,
  visibleDrawer,
} from '../helpers/ui'

test.use({ storageState: path.join(AUTH_DIR, 'admin.json') })

interface AuditLog {
  id: number
  action: string
  resourceType?: string
  summary?: string
  result: string
  detail?: string
  method?: string
  path?: string
  username?: string
  createdAt: string
}

test.describe('操作日志（admin-ops 页面，仅 ADMIN）', () => {
  test('最近操作覆盖公告/报修/缴费/基金/扫描；详情 JSON；动作/结果/日期筛选', async ({ page }) => {
    const run = readRun()
    const { admin } = readSessions()

    // 前置：通过 API 确认本轮各业务写操作均已落审计
    const allAudits = await apiGet<PageResult<AuditLog>>('/api/admin/audit-logs', {
      token: admin.token,
      query: { page: 1, size: 100 },
    })
    const actions = new Set(allAudits.list.map((item) => item.action))
    const expectedActions = [
      '发布公告',
      '删除公告',
      '新增楼栋',
      '修改楼栋',
      '删除楼栋',
      '新增房屋',
      '修改房屋',
      '删除房屋',
      '创建用户',
      '修改用户',
      '重置用户密码',
      '受理并派工报修',
      '开始维修',
      '提交维修完成',
      '确认报修结果',
      '提交服务评价',
      '受理诉求',
      '开始处理诉求',
      '督办诉求',
      '反馈诉求处理结果',
      '办结诉求',
      '生成月度账单',
      '登记缴费',
      '标记逾期账单',
      '登记大修基金缴存',
      '登记大修基金支出',
      '校验大修基金账目',
      '执行报修SLA超时扫描',
    ]
    const missing = expectedActions.filter((action) => !actions.has(action))
    expect(missing, `审计缺少操作：${missing.join('、')}`).toEqual([])

    await gotoAndExpectTitle(page, '/audit', '操作日志')
    await expectTableRows(page)
    // 第一页（最新 10 条）应能看到本轮最近操作：基金对账 / 缴费 / 逾期 / 诉求办结等
    await expect(page.locator('.audit-table-card')).toContainText('校验大修基金账目', { timeout: 15_000 })
    await expect(page.locator('.audit-table-card')).toContainText('登记缴费')
    await expect(page.locator('.audit-table-card')).toContainText('标记逾期账单')
    await page.evaluate(() => window.scrollTo(0, 0))
    await page.waitForTimeout(400)
    await shot(page, 'admin-audit.png')

    // ---------- 动作筛选：发布公告 -> 打开详情 JSON ----------
    await chooseSelectOption(page, page.locator('#audit-action'), '发布公告')
    const firstPublish = page.locator('.audit-table-card .el-table__row').filter({ hasText: '发布公告' }).first()
    await expect(firstPublish).toBeVisible({ timeout: 15_000 })
    await expect(page.locator('.audit-table-card .el-table__row').filter({ hasText: '用户登录' })).toHaveCount(0)
    await expect
      .poll(
        async () => {
          const texts = await page.locator('.audit-table-card .el-table__row').allInnerTexts()
          return texts.length > 0 && texts.every((text) => text.includes('发布公告'))
        },
        { timeout: 15_000 },
      )
      .toBe(true)

    await firstPublish.getByRole('button', { name: '查看详情', exact: true }).click()
    const drawer = visibleDrawer(page)
    await expect(drawer).toContainText('发布公告', { timeout: 15_000 })
    await expect(drawer).toContainText('操作详情（detail JSON）')
    const jsonPre = drawer.locator('pre.audit-json')
    await expect(jsonPre).toBeVisible({ timeout: 10_000 })
    const pretty = (await jsonPre.innerText()).trim()
    let parsed: Record<string, unknown>
    try {
      parsed = JSON.parse(pretty) as Record<string, unknown>
    } catch (error) {
      throw new Error(`审计详情不是合法 JSON：${pretty.slice(0, 300)} → ${(error as Error).message}`)
    }
    expect(Object.keys(parsed).length, '审计详情 JSON 应包含请求参数快照').toBeGreaterThan(0)
    await expect(drawer).toContainText('请求方法')
    await expect(drawer).toContainText('请求路径')
    await drawer.getByRole('button', { name: '关闭', exact: true }).click()
    await expect(drawer).toBeHidden({ timeout: 8000 })

    // ---------- 结果筛选：先筛“失败”（登录失败审计），再筛“成功”，以 UI 状态断言 ----------
    await page.getByRole('button', { name: '重置', exact: true }).click()
    await expectTableRows(page)

    const auditRows = page.locator('.audit-table-card .el-table__row')
    await chooseSelectOption(page, page.locator('#audit-result'), '失败')
    await expect
      .poll(
        async () => {
          const texts = await auditRows.allInnerTexts()
          return texts.length > 0 && texts.every((text) => text.includes('失败'))
        },
        { timeout: 15_000 },
      )
      .toBe(true)

    await chooseSelectOption(page, page.locator('#audit-result'), '成功')
    await expect
      .poll(
        async () => {
          const texts = await auditRows.allInnerTexts()
          return texts.length > 0 && texts.every((text) => !text.includes('失败'))
        },
        { timeout: 15_000 },
      )
      .toBe(true)
    await expect(auditRows.first()).toContainText('成功')

    // ---------- 日期筛选：今天（在日期面板点选“今天”两次，形成 [今天, 今天]） ----------
    await page.getByRole('button', { name: '重置', exact: true }).click()
    await expectTableRows(page)

    // 日期选择器根节点是 .el-date-editor（其内部只读 input 被 placeholder 覆盖，直接点 input 会被拦截）
    await page.locator('.audit-field--date .el-date-editor').click()
    const panel = page.locator('.el-picker-panel:visible').last()
    await expect(panel).toBeVisible({ timeout: 8000 })
    const todayCell = panel.locator('.el-date-table td.today').first()
    await expect(todayCell).toBeVisible({ timeout: 8000 })
    await todayCell.click()
    await page.waitForTimeout(250)
    const todayCellAgain = page.locator('.el-picker-panel:visible .el-date-table td.today').first()
    await todayCellAgain.click()

    // 用 UI + API 双向确认日期筛选生效（不依赖固定响应时序）
    await expect(page.locator('.audit-field--date input').first()).toHaveValue(run.today, { timeout: 15_000 })
    await expect(page.locator('.audit-field--date input').nth(1)).toHaveValue(run.today)
    const todayAudits = await apiGet<PageResult<AuditLog>>('/api/admin/audit-logs', {
      token: admin.token,
      query: { page: 1, size: 10, startDate: run.today, endDate: run.today },
    })
    expect(todayAudits.total).toBeGreaterThan(0)
    await expect
      .poll(async () => (await page.locator('.audit-stats').innerText()).replace(/\s+/g, ' '), {
        timeout: 15_000,
      })
      .toContain(`筛选结果 ${todayAudits.total} 条`)
    await expect
      .poll(
        async () => {
          const texts = await auditRows.allInnerTexts()
          return texts.length > 0 && texts.every((text) => text.includes(run.today))
        },
        { timeout: 15_000 },
      )
      .toBe(true)

    // 重置后列表恢复（重新按时间倒序显示最新操作）
    await page.getByRole('button', { name: '重置', exact: true }).click()
    await expectTableRows(page)
    await expect(page.locator('.audit-table-card')).toContainText('校验大修基金账目', { timeout: 15_000 })
    await expect(page.locator('input#audit-keyword')).toHaveValue('')
  })
})
