import { defineConfig } from '@playwright/test'

const BASE_URL = process.env.E2E_BASE_URL ?? 'http://127.0.0.1:4184'

/**
 * 管理端 E2E（真实后端 + production preview，不使用 dev server）。
 * - 独立后端 18084 + 独立库 property_services_ui（由 run-e2e.sh 准备）
 * - 管理端 preview 4184，/api 代理到 18084
 * - 单 worker 串行：页面用例有顺序依赖（公告→报修→诉求→费用→基金→审计），并共用一个 UI 库
 * - 浏览器：本机 Google Chrome（channel: 'chrome'），无需下载 Playwright Chromium
 */
export default defineConfig({
  testDir: './specs',
  outputDir: './test-results',
  globalSetup: './global-setup.ts',
  timeout: 90_000,
  expect: { timeout: 10_000 },
  fullyParallel: false,
  workers: 1,
  retries: 0,
  forbidOnly: !!process.env.CI,
  reporter: [
    ['list'],
    ['html', { outputFolder: 'playwright-report', open: 'never' }],
    ['json', { outputFile: 'results/playwright-report.json' }],
  ],
  use: {
    baseURL: BASE_URL,
    channel: 'chrome',
    headless: true,
    viewport: { width: 1440, height: 900 },
    locale: 'zh-CN',
    timezoneId: 'Asia/Shanghai',
    actionTimeout: 15_000,
    navigationTimeout: 30_000,
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    video: 'off',
  },
  projects: [
    {
      name: 'chrome-1440x900',
    },
  ],
})
