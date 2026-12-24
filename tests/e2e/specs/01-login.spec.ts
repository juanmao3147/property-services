import { allowConsoleError, expect, test } from '../helpers/fixtures'
import { shot } from '../helpers/ui'

/**
 * 登录页 / 会话：
 * 1. 未登录访问 / -> /login?redirect=/dashboard，登录页可读；
 * 2. OWNER 登录被拒（提示“业主账号请使用微信小程序登录”，不残留 token）；
 * 3. admin / Prop@123 登录 -> Dashboard；刷新恢复会话；退出登录清 token。
 */
test.describe('登录与登录态', () => {
  test('未登录访问 / 重定向到 /login，登录页可读并留档 admin-login.png', async ({ page }) => {
    await page.goto('/')
    await page.waitForURL(/\/login\?redirect=%2Fdashboard|\/login\?redirect=\/dashboard/, { timeout: 15_000 })

    await expect(page.getByRole('heading', { name: '欢迎回来' })).toBeVisible()
    await expect(page.locator('input[placeholder="请输入用户名"]')).toBeVisible()
    await expect(page.locator('input[placeholder="请输入登录密码"]')).toBeVisible()
    await expect(page.getByRole('button', { name: /登录管理端/ })).toBeVisible()
    await expect(page.getByText('演示账号', { exact: true })).toBeVisible()

    const token = await page.evaluate(() => window.localStorage.getItem('property_admin_token'))
    expect(token, '未登录时不应有 token').toBeNull()

    await shot(page, 'admin-login.png')
  })

  test('OWNER 登录被拒并提示“业主账号请使用微信小程序登录”，不残留 token', async ({ page }) => {
    // owner1 调用 /api/auth/login 允许成功，但管理端主动拒绝仅 OWNER 会话；登录请求本身不会 401。
    await page.goto('/login')
    await page.locator('input[placeholder="请输入用户名"]').fill('owner1')
    await page.locator('input[placeholder="请输入登录密码"]').fill('Prop@123')
    await page.getByRole('button', { name: /登录管理端/ }).click()

    const alert = page.locator('.login-alert--warning')
    await expect(alert).toBeVisible({ timeout: 15_000 })
    await expect(alert).toContainText('业主账号请使用微信小程序登录')
    await expect(page).toHaveURL(/\/login/)
    // 不应进入管理端布局
    await expect(page.locator('nav[aria-label="主导航"]')).toHaveCount(0)

    await expect
      .poll(async () => page.evaluate(() => window.localStorage.getItem('property_admin_token')))
      .toBeNull()

    await shot(page, 'admin-login-owner-blocked.png')
  })

  test('admin 登录进入 Dashboard，刷新恢复会话，退出登录清 token', async ({ page }) => {
    await page.goto('/login')
    await page.locator('input[placeholder="请输入用户名"]').fill('admin')
    await page.locator('input[placeholder="请输入登录密码"]').fill('Prop@123')
    await page.getByRole('button', { name: /登录管理端/ }).click()

    await page.waitForURL(/\/dashboard/, { timeout: 20_000 })
    await expect(page.locator('h1.page-header__title')).toHaveText('数据看板')
    await expect(page.locator('.kpi-card--repair .kpi-card__num')).toBeVisible({ timeout: 20_000 })

    const token = await page.evaluate(() => window.localStorage.getItem('property_admin_token'))
    expect(token, '登录成功后应持久化 property_admin_token').toBeTruthy()
    expect(typeof token).toBe('string')

    // 刷新后经 /api/auth/me 恢复会话（不跳回登录页）
    await page.reload()
    await expect(page.locator('h1.page-header__title')).toHaveText('数据看板')
    await expect(page.locator('.kpi-card--repair .kpi-card__num')).toBeVisible({ timeout: 20_000 })
    await expect(page).toHaveURL(/\/dashboard/)
    await expect(page.locator('button[aria-label="账号菜单"]')).toContainText('系统管理员')

    // 退出登录：用户菜单 -> 确认框 -> /login，token 清除
    await page.locator('button[aria-label="账号菜单"]').click()
    await page.locator('.el-dropdown-menu:visible').getByText('退出登录', { exact: true }).click()
    const box = page.locator('.el-message-box:visible')
    await expect(box).toContainText('退出登录')
    await box.getByRole('button', { name: '退出登录' }).click()
    await page.waitForURL(/\/login/, { timeout: 15_000 })

    await expect
      .poll(async () => page.evaluate(() => window.localStorage.getItem('property_admin_token')))
      .toBeNull()
    await expect(page.locator('input[placeholder="请输入用户名"]')).toBeVisible()
  })
})
