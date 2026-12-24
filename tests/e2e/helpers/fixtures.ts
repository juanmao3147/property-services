import { test as base, expect } from '@playwright/test'
import fs from 'node:fs'
import path from 'node:path'
import { RESULTS_DIR } from './paths'

export interface ConsoleEntry {
  test: string
  file: string
  kind: 'console.error' | 'pageerror'
  text: string
  url?: string
  expected: boolean
}

/** 可解释的浏览器默认噪声（当前仅 favicon 类；如有新增必须在 README 说明） */
const DEFAULT_ALLOWED = ['favicon.ico']

function appendEntries(entries: ConsoleEntry[]): void {
  if (!entries.length) return
  const file = path.join(RESULTS_DIR, 'console-errors.json')
  let doc: { runId?: string; entries: ConsoleEntry[] } = { entries: [] }
  try {
    doc = JSON.parse(fs.readFileSync(file, 'utf8')) as { runId?: string; entries: ConsoleEntry[] }
  } catch {
    /* 首次写入 */
  }
  doc.entries = [...(doc.entries ?? []), ...entries]
  fs.writeFileSync(file, JSON.stringify(doc, null, 2))
}

/**
 * 自动收集每个测试的 console.error / pageerror。
 * - 未预期错误 -> 测试失败（并写入 results/console-errors.json）。
 * - 已知且可解释的错误（如 OWNER 登录被拒时后端 401 导致的浏览器资源报错）需在测试内
 *   调用 allowConsoleError('status of 401') 显式标注，并在 README 说明原因。
 */
export const test = base.extend<{ consoleGuard: void }>({
  consoleGuard: [
    async ({ page }, use, testInfo) => {
      const raw: Array<Omit<ConsoleEntry, 'test' | 'file' | 'expected'>> = []
      page.on('console', (message) => {
        if (message.type() !== 'error') return
        raw.push({ kind: 'console.error', text: message.text(), url: message.location().url })
      })
      page.on('pageerror', (error) => {
        raw.push({ kind: 'pageerror', text: `${error.name}: ${error.message}` })
      })

      await use()

      const allowed = [
        ...DEFAULT_ALLOWED,
        ...testInfo.annotations
          .filter((annotation) => annotation.type === 'expected-console-error')
          .map((annotation) => annotation.description ?? ''),
      ]
      const entries: ConsoleEntry[] = raw.map((entry) => ({
        ...entry,
        test: testInfo.title,
        file: path.relative(process.cwd(), testInfo.file),
        expected: allowed.some((pattern) => entry.text.includes(pattern)),
      }))
      appendEntries(entries)
      const unexpected = entries.filter((entry) => !entry.expected)
      expect(
        unexpected,
        `未预期的控制台/运行时错误：\n${unexpected.map((entry) => `- [${entry.kind}] ${entry.text}`).join('\n')}`,
      ).toEqual([])
    },
    { auto: true },
  ],
})

export { expect }

/** 在测试内声明：某类 console error 属于可解释的预期行为（例如 401 登录拒绝）。 */
export function allowConsoleError(substring: string): void {
  test.info().annotations.push({ type: 'expected-console-error', description: substring })
}
