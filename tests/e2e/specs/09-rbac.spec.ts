import path from 'node:path'
import type { Page } from '@playwright/test'
import { expect, test } from '../helpers/fixtures'
import { apiGet, apiPost } from '../helpers/api'
import { readRun, readSeed, readSessions } from '../helpers/run'
import {
  clickMessageBoxButton,
  expectMessage,
  expectTableRows,
  gotoAndExpectTitle,
  rowByText,
  shot,
  visibleDrawer,
} from '../helpers/ui'

async function loginViaUi(page: Page, username: string): Promise<void> {
  await page.goto('/login')
  await page.locator('input[placeholder="请输入用户名"]').fill(username)
  await page.locator('input[placeholder="请输入登录密码"]').fill('Prop@123')
  await page.getByRole('button', { name: /登录管理端/ }).click()
  await page.waitForURL(/\/dashboard/, { timeout: 20_000 })
  await expect(page.locator('h1.page-header__title')).toHaveText('数据看板')
  await expect(page.locator('.kpi-card--repair .kpi-card__num')).toBeVisible({ timeout: 20_000 })
}

function firstRoomId(): number {
  const room = readSeed().owner1Rooms[0] as { id?: number } | undefined
  if (!room?.id) throw new Error('owner1 没有可用的房屋')
  return room.id
}

test.describe('权限与只读（STAFF）', () => {
  test('staff1 登录：菜单隐藏操作日志/小区管理，直接访问 /audit → /403，用户页只读', async ({ page }) => {
    await loginViaUi(page, 'staff1')

    // 侧边栏菜单：STAFF 不应看到“操作日志”“小区管理”
    const navTitles = await page.locator('nav[aria-label="主导航"] .nav-item__title').allInnerTexts()
    expect(navTitles).toContain('数据看板')
    expect(navTitles).toContain('报修工单')
    expect(navTitles).toContain('费用管理')
    expect(navTitles).toContain('大修基金')
    expect(navTitles).not.toContain('操作日志')
    expect(navTitles).not.toContain('小区管理')
    await expect(page.locator('button[aria-label="账号菜单"]')).toContainText('张敏')

    // 直接访问 /audit → /403
    await page.goto('/audit')
    await page.waitForURL(/\/403/, { timeout: 15_000 })
    await expect(page.getByRole('heading', { name: '无权限访问该页面' })).toBeVisible({ timeout: 15_000 })
    await expect(page.getByText('403', { exact: true }).first()).toBeVisible()
    await page.waitForTimeout(300)
    await shot(page, 'admin-403.png')

    // 用户页只读：无新增 / 编辑 / 重置密码按钮
    await gotoAndExpectTitle(page, '/users', '住户与账号')
    await expectTableRows(page)
    await expect(page.locator('.el-tag').filter({ hasText: '只读' }).first()).toBeVisible()
    await expect(page.getByRole('button', { name: '新增用户' })).toHaveCount(0)
    await expect(page.locator('.el-table__row').getByRole('button')).toHaveCount(0)
    await expect(page.locator('.el-table__row').filter({ hasText: 'admin' }).first()).toBeVisible()
    await expect(page.locator('.el-table__row').filter({ hasText: 'owner1' }).first()).toBeVisible()
    await page.evaluate(() => window.scrollTo(0, 0))
    await page.waitForTimeout(300)
    await shot(page, 'admin-users-readonly.png')

    // STAFF 直接访问小区管理仍可进入只读（菜单不可见但路由可达），不显示新增/编辑
    await gotoAndExpectTitle(page, '/community/communities', '小区管理')
    await expect(page.getByText('阳光花园小区').first()).toBeVisible({ timeout: 15_000 })
    await expect(page.getByRole('button', { name: '新增小区' })).toHaveCount(0)
  })

  test('STAFF 可操作诉求（受理）；深层路由刷新可恢复会话；退出登录清 token', async ({ page }) => {
    const run = readRun()
    const { admin, owner1, staff } = readSessions()
    const title = `E2E员工受理-${run.runId}`

    // owner1 提交一条待受理诉求，供 staff1 在 UI 受理
    const appeal = await apiPost<{ id: number; status: string }>('/api/appeals', {
      token: owner1.token,
      body: {
        roomId: firstRoomId(),
        type: 'COMPLAINT',
        category: '环境卫生',
        title,
        content: 'E2E 权限验证：单元门口垃圾未及时清运，请物业尽快处理。',
        contactPhone: '13800000011',
      },
    })
    expect(appeal.status).toBe('PENDING')

    await loginViaUi(page, 'staff1')

    // STAFF 可进入并操作诉求页面
    await gotoAndExpectTitle(page, '/appeals', '诉求投诉')
    await expectTableRows(page)
    await page.locator('#appeal-keyword').fill(title)
    await page.getByRole('button', { name: '查询', exact: true }).first().click()
    await expect(rowByText(page, title)).toBeVisible({ timeout: 15_000 })

    await rowByText(page, title).getByRole('button', { name: '受理', exact: true }).click()
    await clickMessageBoxButton(page, '确认受理')
    await expectMessage(page, /诉求已受理/)
    await expect(rowByText(page, title)).toContainText('已受理', { timeout: 15_000 })

    const afterAccept = await apiGet<{ status: string; handlerName?: string }>(`/api/appeals/${appeal.id}`, {
      token: admin.token,
    })
    expect(afterAccept.status, 'STAFF 受理后服务端状态应为 ACCEPTED').toBe('ACCEPTED')
    expect(afterAccept.handlerName).toBe('张敏')
    expect(staff.user.username).toBe('staff1')

    // STAFF 也可进入账单 / 基金页面
    await gotoAndExpectTitle(page, '/billing', '费用管理')
    await expectTableRows(page)
    await gotoAndExpectTitle(page, '/fund', '大修基金')
    await expect(page.locator('.fund-kpis')).toBeVisible({ timeout: 20_000 })

    // 深层路由刷新恢复会话（token + /auth/me）
    await gotoAndExpectTitle(page, '/repairs', '报修工单')
    await expectTableRows(page)
    await page.reload()
    await expect(page.locator('h1.page-header__title')).toHaveText('报修工单', { timeout: 20_000 })
    await expect(page).toHaveURL(/\/repairs/)
    await expect(page.locator('button[aria-label="账号菜单"]')).toContainText('张敏')
    await expectTableRows(page)
    const token = await page.evaluate(() => window.localStorage.getItem('property_admin_token'))
    expect(token, '刷新后 token 应仍在').toBeTruthy()

    // 退出登录清 token
    await page.locator('button[aria-label="账号菜单"]').click()
    await page.locator('.el-dropdown-menu:visible').getByText('退出登录', { exact: true }).click()
    const box = page.locator('.el-message-box:visible')
    await expect(box).toContainText('退出登录')
    await box.getByRole('button', { name: '退出登录' }).click()
    await page.waitForURL(/\/login/, { timeout: 15_000 })
    await expect
      .poll(async () => page.evaluate(() => window.localStorage.getItem('property_admin_token')))
      .toBeNull()

    // 退出后访问深层路由 → 被守卫送到 /login?redirect=...
    await page.goto('/repairs')
    await page.waitForURL(/\/login\?redirect=(%2F|\/)repairs/, { timeout: 15_000 })
    await expect(page.locator('input[placeholder="请输入用户名"]')).toBeVisible()
  })
})
