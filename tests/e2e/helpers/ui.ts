import { expect, type Locator, type Page } from '@playwright/test'
import path from 'node:path'
import { SCREENSHOT_DIR } from './paths'

/** 标准验收视口（1440×900） */
export const VIEWPORT = { width: 1440, height: 900 }

export function pageTitle(page: Page): Locator {
  return page.locator('h1.page-header__title')
}

export async function gotoAndExpectTitle(page: Page, urlPath: string, title: string): Promise<void> {
  await page.goto(urlPath)
  await expect(pageTitle(page).filter({ hasText: title }).first()).toBeVisible({ timeout: 20_000 })
}

export async function expectTitle(page: Page, title: string): Promise<void> {
  await expect(pageTitle(page).filter({ hasText: title }).first()).toBeVisible({ timeout: 20_000 })
}

export function sidebarLink(page: Page, title: string): Locator {
  return page.locator('nav[aria-label="主导航"] a.nav-item').filter({ hasText: title }).first()
}

export async function clickSidebar(page: Page, title: string): Promise<void> {
  await sidebarLink(page, title).click()
}

export function visibleDialog(page: Page): Locator {
  return page.locator('.el-dialog:visible').last()
}

export function visibleDrawer(page: Page): Locator {
  return page.locator('.el-drawer:visible').last()
}

/** 表单弹窗中的表单项（按 label 文本定位） */
export function formItem(scope: Locator, label: string | RegExp): Locator {
  return scope.locator('.el-form-item').filter({ hasText: label }).first()
}

export async function chooseSelectOption(page: Page, opener: Locator, optionText: string | RegExp): Promise<void> {
  // Element Plus 非 filterable 的 el-select 会把 id 放到只读 input 上，placeholder span 覆盖 input，
  // 直接点击 input 会被 "intercepts pointer events" 拦截；统一点击 .el-select__wrapper。
  const tag = await opener.evaluate((el) => el.tagName).catch(() => '')
  if (tag === 'INPUT') {
    await opener.locator('xpath=ancestor::div[contains(@class,"el-select__wrapper")]').first().click()
  } else {
    const innerWrapper = opener.locator('.el-select__wrapper').first()
    if ((await innerWrapper.count()) > 0) await innerWrapper.click()
    else await opener.click()
  }
  const dropdown = page.locator('.el-select-dropdown:visible').last()
  await dropdown.waitFor({ state: 'visible', timeout: 8000 })
  const option = dropdown.locator('.el-select-dropdown__item').filter({ hasText: optionText }).first()
  await option.waitFor({ state: 'visible', timeout: 8000 })
  await option.click()
  await page.waitForTimeout(120)
  // 单选下拉选择后应收起；等收起再操作下一个下拉，避免拾取到上一个仍在过渡中的 popper
  await dropdown.waitFor({ state: 'hidden', timeout: 2000 }).catch(() => undefined)
}

/** 在已聚焦的日期输入框中直接键入 YYYY-MM-DD 或 YYYY-MM 并回车（Element Plus 支持键盘输入） */
export async function typeDateInto(input: Locator, value: string): Promise<void> {
  await input.click()
  await input.fill(value)
  await input.press('Enter')
  await input.press('Tab')
  await input.page().waitForTimeout(150)
}

export async function shot(
  page: Page,
  name: string,
  opts: { fullPage?: boolean } = {},
): Promise<void> {
  await page.screenshot({
    path: path.join(SCREENSHOT_DIR, name),
    fullPage: opts.fullPage ?? false,
    animations: 'disabled',
  })
}

/** 等待某张列表的首行渲染（真实数据） */
export async function expectTableRows(page: Page, scope?: Locator, timeout = 20_000): Promise<void> {
  const root = scope ?? page
  await expect(root.locator('.el-table__body tbody tr').first()).toBeVisible({ timeout })
}

export function tableRows(page: Page, scope?: Locator): Locator {
  const root = scope ?? page
  return root.locator('.el-table__body tbody tr')
}

/** 在表格（或指定区域）中找到包含文本的行 */
export function rowByText(page: Page, text: string | RegExp, scope?: Locator): Locator {
  const root = scope ?? page
  return root.locator('.el-table__row').filter({ hasText: text }).first()
}

/** 等待 el-message 出现并匹配（Page 级别 toast） */
export async function expectMessage(page: Page, text: string | RegExp): Promise<void> {
  await expect(page.locator('.el-message').filter({ hasText: text }).last()).toBeVisible({ timeout: 10000 })
}

/** Element Plus 确认框：点击按钮（按文本） */
export async function clickMessageBoxButton(page: Page, text: string | RegExp): Promise<void> {
  const box = page.locator('.el-message-box:visible').last()
  await box.waitFor({ state: 'visible', timeout: 8000 })
  await box.getByRole('button', { name: text }).click()
}

/** 等待 Element Plus 确认/提示框出现并返回其文本 */
export async function messageBoxText(page: Page): Promise<string> {
  const box = page.locator('.el-message-box:visible').last()
  await box.waitFor({ state: 'visible', timeout: 10000 })
  return (await box.innerText()) ?? ''
}

export async function closeMessageBox(page: Page, buttonText: string | RegExp = /知道了|确定|关闭/): Promise<void> {
  const box = page.locator('.el-message-box:visible').last()
  if (await box.isVisible().catch(() => false)) {
    await box.getByRole('button', { name: buttonText }).click()
    await expect(box).toBeHidden({ timeout: 5000 }).catch(() => undefined)
  }
}

/** 在 [start, end] 日期范围选择器中填值（两个输入框） */
export async function fillDateRange(page: Page, startInput: Locator, endInput: Locator, start: string, end: string): Promise<void> {
  await startInput.click()
  await startInput.fill(start)
  await endInput.fill(end)
  await endInput.press('Enter')
  await page.waitForTimeout(150)
}

export function escapeRegExp(text: string): string {
  return text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
}
