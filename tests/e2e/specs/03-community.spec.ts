import path from 'node:path'
import { expect, test } from '../helpers/fixtures'
import { AUTH_DIR } from '../helpers/paths'
import { apiDelete, apiGet, apiLogin, apiPost, apiPut, apiErrorStatus, type PageResult } from '../helpers/api'
import { readRun, readSessions } from '../helpers/run'
import {
  chooseSelectOption,
  clickMessageBoxButton,
  expectMessage,
  expectTableRows,
  formItem,
  gotoAndExpectTitle,
  rowByText,
  shot,
  tableRows,
  visibleDialog,
  visibleDrawer,
} from '../helpers/ui'

test.use({ storageState: path.join(AUTH_DIR, 'admin.json') })

interface Announcement {
  id: number
  title: string
  status: string
  content: string
  communityId: number
  category: string
  isPinned: boolean
}

interface Building {
  id: number
  code: string
  name: string
  floors: number
  totalUnits: number
  communityId: number
  roomCount: number
}

interface Room {
  id: number
  roomNo: string
  area: number
  occupancyStatus: string
  buildingId: number
  communityId: number
}

interface UserRow {
  id: number
  username: string
  realName: string
  roles: string[]
  roleNames?: string[]
  communityId: number | null
  status: number
}

test.describe('公告通知与基础信息（admin-community 页面）', () => {
  test('公告：新建草稿 → 发布 → 列表/详情 → owner1 收到消息 → 删除', async ({ page }) => {
    const run = readRun()
    const { admin, owner1 } = readSessions()
    const title = `E2E验收公告-${run.runId}`
    const content = `各位业主：本周六 9:00-17:00 对 1 号楼电梯进行年度维保，请合理安排出行。\n（E2E 验收自动生成，用例结束后删除）`
    const keyword = title

    await gotoAndExpectTitle(page, '/announcements', '公告通知')
    await expectTableRows(page)

    // --- 新建草稿 ---
    await page.getByRole('button', { name: '新建公告' }).click()
    const dialog = visibleDialog(page)
    await expect(dialog).toContainText('新建公告')

    await chooseSelectOption(page, formItem(dialog, '所属小区').locator('.el-select').first(), '阳光花园小区')
    await chooseSelectOption(page, formItem(dialog, '公告分类').locator('.el-select').first(), '小区公告')
    await dialog.locator('.el-radio').filter({ hasText: '草稿' }).click()
    await dialog.locator('input[placeholder^="请输入公告标题"]').fill(title)
    await dialog.locator('textarea').fill(content)
    await dialog.getByRole('button', { name: '保存草稿', exact: true }).click()
    await expect(dialog).toBeHidden({ timeout: 15_000 })
    await expectMessage(page, /公告已保存为草稿/)

    // 关键字筛选，确认列表出现且状态为草稿
    await page.locator('#announcement-keyword').fill(keyword)
    await page.getByRole('button', { name: '查询', exact: true }).click()
    const draftRow = rowByText(page, title)
    await expect(draftRow).toBeVisible({ timeout: 15_000 })
    await expect(draftRow).toContainText('草稿')

    const adminList = await apiGet<PageResult<Announcement>>('/api/announcements', {
      token: admin.token,
      query: { page: 1, size: 20, keyword },
    })
    const draft = adminList.list.find((item) => item.title === title)
    expect(draft, '后台应能查到新建草稿').toBeTruthy()
    expect(draft!.status).toBe('DRAFT')
    // 草稿对业主不可见（OWNER 强制仅本小区 + PUBLISHED）
    const ownerDraftList = await apiGet<PageResult<Announcement>>('/api/announcements', {
      token: owner1.token,
      query: { page: 1, size: 20, keyword },
    })
    expect(ownerDraftList.total, '草稿不应被业主看到').toBe(0)

    // --- 发布（列表操作列） ---
    await draftRow.getByRole('button', { name: '发布', exact: true }).click()
    await clickMessageBoxButton(page, '发布并通知')
    await expectMessage(page, /公告已发布/)
    await expect(rowByText(page, title)).toContainText('已发布', { timeout: 15_000 })

    const publishedList = await apiGet<PageResult<Announcement>>('/api/announcements', {
      token: admin.token,
      query: { page: 1, size: 20, keyword },
    })
    const published = publishedList.list.find((item) => item.title === title)
    expect(published?.status).toBe('PUBLISHED')

    // owner1 能查到已发布公告，并收到站内消息
    const ownerPublished = await apiGet<PageResult<Announcement>>('/api/announcements', {
      token: owner1.token,
      query: { page: 1, size: 20, keyword },
    })
    expect(ownerPublished.list.some((item) => item.id === published!.id), '业主应能看到已发布公告').toBeTruthy()
    const notifications = await apiGet<PageResult<{ id: number; title: string; type: string; bizType: string; bizId: number }>>(
      '/api/notifications',
      { token: owner1.token, query: { page: 1, size: 100 } },
    )
    const notice = notifications.list.find((item) => item.title.includes(title))
    expect(notice, 'owner1 应收到公告发布站内消息').toBeTruthy()
    expect(notice!.type).toBe('ANNOUNCEMENT')

    // --- 查看详情 ---
    await rowByText(page, title).getByRole('button', { name: '查看', exact: true }).click()
    const drawer = visibleDrawer(page)
    await expect(drawer).toContainText(title)
    await expect(drawer).toContainText('本周六 9:00-17:00')
    await expect(drawer).toContainText('阳光花园小区')
    await drawer.getByRole('button', { name: '关闭', exact: true }).click()
    await expect(drawer).toBeHidden({ timeout: 8000 })

    // 清空筛选，留档完整公告列表截图（新公告在最前，含已发布状态）
    await page.locator('#announcement-keyword').fill('')
    await page.getByRole('button', { name: '查询', exact: true }).click()
    await expectTableRows(page)
    await expect(rowByText(page, title)).toBeVisible()
    await page.evaluate(() => window.scrollTo(0, 0))
    await page.waitForTimeout(300)
    await shot(page, 'admin-announcements.png')

    // --- 清理：删除自建公告 ---
    await page.locator('#announcement-keyword').fill(keyword)
    await page.getByRole('button', { name: '查询', exact: true }).click()
    await expect(rowByText(page, title)).toBeVisible()
    await rowByText(page, title).getByRole('button', { name: '删除', exact: true }).click()
    await clickMessageBoxButton(page, '删除')
    await expectMessage(page, /公告已删除/)

    await expect
      .poll(async () => {
        const list = await apiGet<PageResult<Announcement>>('/api/announcements', {
          token: admin.token,
          query: { page: 1, size: 20, keyword },
        })
        return list.total
      })
      .toBe(0)
  })

  test('小区管理页可访问；楼栋列表/筛选 + 新增→编辑→删除（服务端生效）', async ({ page }) => {
    const run = readRun()
    const { admin } = readSessions()
    const code = `E2E-${run.runId}`
    const name = `E2E验收楼栋-${run.runId}`
    const renamed = `${name}-改`

    // 小区管理：仅列表验证（ADMIN 可见写按钮）
    await gotoAndExpectTitle(page, '/community/communities', '小区管理')
    await expect(page.getByText('阳光花园小区').first()).toBeVisible({ timeout: 15_000 })
    await expect(page.getByText('翠湖雅苑').first()).toBeVisible()
    await expect(page.getByRole('button', { name: '新增小区' }).first()).toBeVisible()

    // 楼栋管理
    await gotoAndExpectTitle(page, '/community/buildings', '楼栋管理')
    await expectTableRows(page)

    // 筛选：阳光花园小区 -> 3 栋
    const filterResponse = page.waitForResponse(
      (response) => response.url().includes('/api/buildings') && response.url().includes('communityId=1'),
    )
    await chooseSelectOption(page, page.locator('#building-community'), '阳光花园小区')
    await filterResponse
    await expect(page.locator('.el-table__row').filter({ hasText: '阳光花园小区' })).toHaveCount(3, { timeout: 15_000 })
    await expect(page.locator('.el-table__row').filter({ hasText: '翠湖雅苑' })).toHaveCount(0)

    // 新增
    await page.getByRole('button', { name: '新增楼栋' }).first().click()
    const dialog = visibleDialog(page)
    await expect(dialog).toContainText('新增楼栋')
    await chooseSelectOption(page, formItem(dialog, '所属小区').locator('.el-select').first(), '阳光花园小区')
    await dialog.locator('input[placeholder="如 B1"]').fill(code)
    await dialog.locator('input[placeholder="如 1号楼"]').fill(name)
    await formItem(dialog, '层数').locator('input').fill('5')
    await formItem(dialog, '层数').locator('input').press('Tab')
    await formItem(dialog, '总户数').locator('input').fill('20')
    await formItem(dialog, '总户数').locator('input').press('Tab')
    await dialog.getByRole('button', { name: '确认新增' }).click()
    await expect(dialog).toBeHidden({ timeout: 15_000 })
    await expectMessage(page, /楼栋已新增/)

    // 列表出现 + 服务端生效
    const createdRow = rowByText(page, name)
    await expect(createdRow).toBeVisible({ timeout: 15_000 })
    const afterCreate = await apiGet<Building[]>('/api/buildings', {
      token: admin.token,
      query: { communityId: 1, keyword: run.runId },
    })
    const created = afterCreate.find((item) => item.code === code)
    expect(created, '新增楼栋应写入服务端').toBeTruthy()
    expect(created!.name).toBe(name)
    expect(created!.floors).toBe(5)
    expect(created!.totalUnits).toBe(20)

    await page.evaluate(() => window.scrollTo(0, 0))
    await page.waitForTimeout(300)
    await shot(page, 'admin-buildings.png')

    // 编辑
    await rowByText(page, name).getByRole('button', { name: '编辑', exact: true }).click()
    const editDialog = visibleDialog(page)
    await expect(editDialog).toContainText('编辑楼栋')
    await editDialog.locator('input[placeholder="如 1号楼"]').fill(renamed)
    await formItem(editDialog, '层数').locator('input').fill('6')
    await formItem(editDialog, '层数').locator('input').press('Tab')
    await editDialog.getByRole('button', { name: '保存修改' }).click()
    await expect(editDialog).toBeHidden({ timeout: 15_000 })
    await expectMessage(page, /楼栋信息已更新/)
    await expect(rowByText(page, renamed)).toBeVisible({ timeout: 15_000 })

    const afterEdit = await apiGet<Building[]>('/api/buildings', {
      token: admin.token,
      query: { communityId: 1, keyword: run.runId },
    })
    const edited = afterEdit.find((item) => item.id === created!.id)
    expect(edited?.name, '编辑楼栋名称应服务端生效').toBe(renamed)
    expect(edited?.floors, '编辑楼栋层数应服务端生效').toBe(6)

    // 删除
    await rowByText(page, renamed).getByRole('button', { name: '删除', exact: true }).click()
    await clickMessageBoxButton(page, '删除')
    await expectMessage(page, /楼栋已删除/)
    await expect(rowByText(page, renamed)).toHaveCount(0, { timeout: 15_000 })
    const afterDelete = await apiGet<Building[]>('/api/buildings', {
      token: admin.token,
      query: { communityId: 1, keyword: run.runId },
    })
    expect(afterDelete.find((item) => item.id === created!.id), '删除后服务端不应再返回该楼栋').toBeFalsy()
  })

  test('房屋列表/筛选 + 新增→编辑→删除（服务端生效，留档 admin-rooms.png）', async ({ page }) => {
    const run = readRun()
    const { admin } = readSessions()
    const roomNo = `E2E-${run.runId}`

    await gotoAndExpectTitle(page, '/community/rooms', '房屋管理')
    await expectTableRows(page)

    // 筛选：小区 + 关键字
    await chooseSelectOption(page, page.locator('#room-community'), '阳光花园小区')
    await page.getByRole('button', { name: '查询', exact: true }).click()
    await expect
      .poll(async () => page.locator('.el-table__row').filter({ hasText: '翠湖雅苑' }).count(), { timeout: 15_000 })
      .toBe(0)

    // 新增
    await page.getByRole('button', { name: '新增房屋' }).first().click()
    const dialog = visibleDialog(page)
    await expect(dialog).toContainText('新增房屋')
    await chooseSelectOption(page, formItem(dialog, '所属小区').locator('.el-select').first(), '阳光花园小区')
    await chooseSelectOption(page, formItem(dialog, '所属楼栋').locator('.el-select').first(), '1号楼')
    await dialog.locator('input[placeholder="如 1-101"]').fill(roomNo)
    await dialog.locator('input[placeholder="请输入面积"]').fill('88.5')
    await dialog.locator('.el-radio').filter({ hasText: '空置' }).click()
    await dialog.getByRole('button', { name: '确认新增' }).click()
    await expect(dialog).toBeHidden({ timeout: 15_000 })
    await expectMessage(page, /房屋已新增/)

    // 关键字搜索到新房间
    await page.locator('#room-keyword').fill(run.runId)
    await page.getByRole('button', { name: '查询', exact: true }).click()
    await expect(rowByText(page, roomNo)).toBeVisible({ timeout: 15_000 })

    type RoomPage = PageResult<Room>
    const createdList = await apiGet<RoomPage>('/api/rooms', {
      token: admin.token,
      query: { page: 1, size: 20, keyword: run.runId },
    })
    const created = createdList.list.find((item) => item.roomNo === roomNo)
    expect(created, '新增房屋应写入服务端').toBeTruthy()
    expect(created!.area).toBe(88.5)
    expect(created!.occupancyStatus).toBe('VACANT')
    expect(created!.buildingId).toBe(1)

    await page.evaluate(() => window.scrollTo(0, 0))
    await page.waitForTimeout(300)
    await shot(page, 'admin-rooms.png')

    // 编辑：面积 88.5 -> 99.5，入住状态 空置 -> 已入住
    await rowByText(page, roomNo).getByRole('button', { name: '编辑', exact: true }).click()
    const editDialog = visibleDialog(page)
    await expect(editDialog).toContainText('编辑房屋')
    await editDialog.locator('input[placeholder="请输入面积"]').fill('99.5')
    await editDialog.locator('.el-radio').filter({ hasText: '已入住' }).click()
    await editDialog.getByRole('button', { name: '保存修改' }).click()
    await expect(editDialog).toBeHidden({ timeout: 15_000 })
    await expectMessage(page, /房屋信息已更新/)
    await expect(rowByText(page, roomNo)).toContainText('已入住', { timeout: 15_000 })

    const editedList = await apiGet<RoomPage>('/api/rooms', {
      token: admin.token,
      query: { page: 1, size: 20, keyword: run.runId },
    })
    const edited = editedList.list.find((item) => item.id === created!.id)
    expect(edited?.area, '编辑房屋面积应服务端生效').toBe(99.5)
    expect(edited?.occupancyStatus, '编辑入住状态应服务端生效').toBe('OCCUPIED')

    // 删除
    await rowByText(page, roomNo).getByRole('button', { name: '删除', exact: true }).click()
    await clickMessageBoxButton(page, '删除')
    await expectMessage(page, /房屋已删除/)
    await expect(rowByText(page, roomNo)).toHaveCount(0, { timeout: 15_000 })
    await expect
      .poll(async () => {
        const list = await apiGet<RoomPage>('/api/rooms', {
          token: admin.token,
          query: { page: 1, size: 20, keyword: run.runId },
        })
        return list.total
      })
      .toBe(0)
  })

  test('住户与账号：筛选 + 新增用户→改角色/姓名→重置密码→停用（服务端生效）', async ({ page }) => {
    const run = readRun()
    const { admin } = readSessions()
    const username = `ui${run.runId}`
    const phone = `139${String(Date.now()).slice(-8)}`
    const newPassword = 'E2e@12345'
    const renamed = 'E2E验收用户-改'

    await gotoAndExpectTitle(page, '/users', '住户与账号')
    await expectTableRows(page)

    // 角色筛选：小区业主
    await chooseSelectOption(page, page.locator('#user-role'), '小区业主')
    await page.getByRole('button', { name: '查询', exact: true }).click()
    await expect(page.locator('.el-table__row').filter({ hasText: 'owner1' })).toBeVisible({ timeout: 15_000 })
    await expect(page.locator('.el-table__row').filter({ hasText: 'admin' })).toHaveCount(0)
    // 关键字筛选
    await page.locator('#user-keyword').fill('owner1')
    await page.getByRole('button', { name: '查询', exact: true }).click()
    await expect(page.locator('.el-table__row').filter({ hasText: 'owner1' })).toBeVisible()
    // 重置筛选
    await page.getByRole('button', { name: '重置', exact: true }).click()
    await expect(page.locator('.el-table__row').filter({ hasText: 'admin' })).toBeVisible({ timeout: 15_000 })

    // 新增用户
    await page.getByRole('button', { name: '新增用户' }).click()
    const dialog = visibleDialog(page)
    await expect(dialog).toContainText('新增用户')
    await dialog.locator('input[placeholder="用于登录，如 owner4"]').fill(username)
    await dialog.locator('input[placeholder="6-50 位密码"]').fill('Prop@123')
    await dialog.locator('input[placeholder="请输入真实姓名"]').fill('E2E验收用户')
    await dialog.locator('input[placeholder="选填，如 13800000011"]').fill(phone)
    await chooseSelectOption(page, formItem(dialog, '所属小区').locator('.el-select').first(), '阳光花园小区')
    await dialog.getByRole('button', { name: '确认新增' }).click()
    await expect(dialog).toBeHidden({ timeout: 15_000 })
    await expectMessage(page, /用户已创建/)

    // 搜索新账号 + 服务端核对
    await page.locator('#user-keyword').fill(username)
    await page.getByRole('button', { name: '查询', exact: true }).click()
    const createdRow = rowByText(page, username)
    await expect(createdRow).toBeVisible({ timeout: 15_000 })
    const createdList = await apiGet<PageResult<UserRow>>('/api/users', {
      token: admin.token,
      query: { page: 1, size: 20, keyword: username },
    })
    const created = createdList.list.find((item) => item.username === username)
    expect(created, '新增用户应写入服务端').toBeTruthy()
    expect(created!.roles).toEqual(['OWNER'])
    expect(created!.status).toBe(1)
    expect(created!.communityId).toBe(1)

    await page.evaluate(() => window.scrollTo(0, 0))
    await page.waitForTimeout(300)
    await shot(page, 'admin-users.png')

    // 编辑：真实姓名 + 角色 OWNER -> STAFF
    await rowByText(page, username).getByRole('button', { name: '编辑', exact: true }).click()
    const editDialog = visibleDialog(page)
    await expect(editDialog).toContainText('编辑用户')
    await editDialog.locator('input[placeholder="请输入真实姓名"]').fill(renamed)
    const roleSelect = formItem(editDialog, '角色').locator('.el-select').first()
    await roleSelect.click()
    const roleDropdown = page.locator('.el-select-dropdown:visible').last()
    await roleDropdown.locator('.el-select-dropdown__item').filter({ hasText: '物业工作人员' }).click()
    await roleDropdown.locator('.el-select-dropdown__item').filter({ hasText: '小区业主' }).click()
    await editDialog.locator('.el-dialog__title').click()
    await editDialog.getByRole('button', { name: '保存修改' }).click()
    await expect(editDialog).toBeHidden({ timeout: 15_000 })
    await expectMessage(page, /用户信息已更新/)
    await expect(rowByText(page, username)).toContainText(renamed, { timeout: 15_000 })

    const afterEditList = await apiGet<PageResult<UserRow>>('/api/users', {
      token: admin.token,
      query: { page: 1, size: 20, keyword: username },
    })
    const afterEdit = afterEditList.list.find((item) => item.id === created!.id)
    expect(afterEdit?.realName, '编辑真实姓名应服务端生效').toBe(renamed)
    expect(afterEdit?.roles, '编辑角色应服务端生效').toEqual(['STAFF'])

    // 重置密码
    await rowByText(page, username).getByRole('button', { name: '重置密码', exact: true }).click()
    const resetDialog = visibleDialog(page)
    await expect(resetDialog).toContainText('重置用户密码')
    await resetDialog.locator('input[placeholder="请输入 6-50 位新密码"]').fill(newPassword)
    await resetDialog.locator('input[placeholder="请再次输入新密码"]').fill(newPassword)
    await resetDialog.getByRole('button', { name: '确认重置' }).click()
    await expect(resetDialog).toBeHidden({ timeout: 15_000 })
    await expectMessage(page, /已为.*重置密码/)

    // 新密码可登录、旧密码失效
    const freshLogin = await apiLogin(username, newPassword)
    expect(freshLogin.user.username).toBe(username)
    expect(freshLogin.user.roles).toEqual(['STAFF'])
    expect(await apiErrorStatus(apiLogin(username, 'Prop@123')), '旧密码应失效（401）').toBe(401)

    // 停用账号（清理），停用后登录被拒（403）
    await rowByText(page, username).getByRole('button', { name: '编辑', exact: true }).click()
    const disableDialog = visibleDialog(page)
    await disableDialog.locator('.el-radio').filter({ hasText: '停用' }).click()
    await disableDialog.getByRole('button', { name: '保存修改' }).click()
    await expect(disableDialog).toBeHidden({ timeout: 15_000 })
    await expectMessage(page, /用户信息已更新/)
    await expect(rowByText(page, username)).toContainText('停用', { timeout: 15_000 })

    const disabledList = await apiGet<PageResult<UserRow>>('/api/users', {
      token: admin.token,
      query: { page: 1, size: 20, keyword: username },
    })
    expect(disabledList.list.find((item) => item.id === created!.id)?.status).toBe(0)
    expect(await apiErrorStatus(apiLogin(username, newPassword)), '停用账号登录应被拒（403）').toBe(403)
  })
})
