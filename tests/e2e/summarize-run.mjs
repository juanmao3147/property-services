#!/usr/bin/env node
/**
 * 汇总一次 Playwright E2E 运行结果（不依赖第三方包）：
 *   - 读取 results/playwright-report.json（Playwright JSON reporter 输出）
 *   - 读取 results/console-errors.json、results/ui-timing.json、.auth/run.json
 *   - 生成 results/run-summary.json（可提交）并在终端打印摘要
 *
 * 用法：node summarize-run.mjs [--test-exit-code N]
 */
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const E2E_DIR = path.dirname(fileURLToPath(import.meta.url))
const RESULTS_DIR = path.join(E2E_DIR, 'results')
const AUTH_DIR = path.join(E2E_DIR, '.auth')
const SCREENSHOT_DIR = process.env.E2E_SCREENSHOT_DIR ?? path.resolve(E2E_DIR, '../../docs/screenshots')

function readJson(file, fallback = null) {
  try {
    return JSON.parse(fs.readFileSync(file, 'utf8'))
  } catch {
    return fallback
  }
}

const exitCodeArgIndex = process.argv.indexOf('--test-exit-code')
const testExitCode = exitCodeArgIndex >= 0 ? Number(process.argv[exitCodeArgIndex + 1]) : null

const report = readJson(path.join(RESULTS_DIR, 'playwright-report.json'))
const runInfo = readJson(path.join(AUTH_DIR, 'run.json'), {})
const consoleErrors = readJson(path.join(RESULTS_DIR, 'console-errors.json'), { entries: [] })
const timing = readJson(path.join(RESULTS_DIR, 'ui-timing.json'))

function collectSpecs(suites, file = '', titles = []) {
  const out = []
  for (const suite of suites ?? []) {
    const nextFile = suite.file ?? file
    const nextTitles = suite.title ? [...titles, suite.title] : titles
    for (const spec of suite.specs ?? []) {
      const results = spec.tests?.[0]?.results ?? []
      const last = results[results.length - 1]
      const status = spec.ok ? 'passed' : last?.status === 'skipped' ? 'skipped' : 'failed'
      out.push({
        file: spec.file ?? nextFile,
        title: spec.title,
        fullTitle: [...nextTitles, spec.title].join(' › '),
        status,
        durationMs: last?.duration ?? 0,
        retries: Math.max(0, results.length - 1),
        error: last?.error?.message ?? last?.errors?.[0]?.message ?? null,
      })
    }
    out.push(...collectSpecs(suite.suites, nextFile, nextTitles))
  }
  return out
}

const specs = report ? collectSpecs(report.suites) : []
const stats = report?.stats ?? {}
const passed = specs.filter((s) => s.status === 'passed').length
const failed = specs.filter((s) => s.status === 'failed').length
const skipped = specs.filter((s) => s.status === 'skipped').length

const byFile = {}
for (const spec of specs) {
  const file = spec.file || 'unknown'
  byFile[file] ??= { total: 0, passed: 0, failed: 0, skipped: 0, tests: [] }
  byFile[file].total += 1
  byFile[file][spec.status] += 1
  byFile[file].tests.push({ title: spec.title, status: spec.status, durationMs: spec.durationMs })
}

const consoleEntries = consoleErrors?.entries ?? []
const unexpectedConsole = consoleEntries.filter((entry) => !entry.expected)

let screenshots = []
try {
  screenshots = fs
    .readdirSync(SCREENSHOT_DIR)
    .filter((name) => name.endsWith('.png'))
    .sort()
    .map((name) => {
      const stat = fs.statSync(path.join(SCREENSHOT_DIR, name))
      return { name, bytes: stat.size }
    })
} catch {
  screenshots = []
}

const summary = {
  generatedAt: new Date().toISOString(),
  runId: runInfo.runId ?? null,
  startedAt: runInfo.startedAt ?? null,
  today: runInfo.today ?? null,
  billingPeriod: runInfo.billingPeriod ?? null,
  testExitCode,
  counts: {
    total: specs.length,
    passed,
    failed,
    skipped,
    flaky: stats.flaky ?? 0,
    durationMs: stats.duration ?? null,
    playwrightExpected: stats.expected ?? null,
    playwrightUnexpected: stats.unexpected ?? null,
  },
  failedSpecs: specs.filter((s) => s.status === 'failed').map((s) => ({ file: s.file, title: s.title, error: s.error })),
  byFile,
  consoleErrors: {
    total: consoleEntries.length,
    unexpected: unexpectedConsole.length,
    expected: consoleEntries.filter((entry) => entry.expected).length,
    entries: consoleEntries,
  },
  uiTiming: timing
    ? {
        overall: timing.overall,
        pages: Object.fromEntries(
          Object.entries(timing.pages ?? {}).map(([key, value]) => [
            key,
            { label: value.label, p50: value.p50, p95: value.p95, p97_5: value.p97_5, max: value.max, passed: value.passed },
          ]),
        ),
        byRound: timing.byRound,
        loginToDashboard: timing.loginToDashboard,
      }
    : null,
  screenshots: screenshots.map((item) => item.name),
  screenshotsDetail: screenshots,
}

fs.writeFileSync(path.join(RESULTS_DIR, 'run-summary.json'), JSON.stringify(summary, null, 2))

console.log('\n========== E2E 运行摘要 ==========')
console.log(`runId: ${summary.runId}  今天: ${summary.today}  账期: ${summary.billingPeriod}`)
console.log(`结果: ${passed} passed, ${failed} failed, ${skipped} skipped (total ${specs.length})  ${stats.duration ? `用时 ${(stats.duration / 1000).toFixed(1)}s` : ''}`)
for (const [file, value] of Object.entries(byFile)) {
  console.log(`  - ${file}: ${value.passed}/${value.total} passed${value.failed ? `, ${value.failed} failed` : ''}`)
}
if (summary.failedSpecs.length) {
  console.log('失败用例:')
  for (const spec of summary.failedSpecs) console.log(`  ✗ [${spec.file}] ${spec.title}`)
}
console.log(`控制台错误: ${consoleEntries.length} 条（预期 ${summary.consoleErrors.expected}，未预期 ${unexpectedConsole.length}）`)
if (timing) {
  const o = timing.overall
  console.log(`页面跳转: p50=${o.p50}ms p95=${o.p95}ms p97.5=${o.p97_5}ms max=${o.max}ms，≤2000ms 占比 ${o.within2000Pct}%（样本 ${o.count}）`)
  if (timing.loginToDashboard) console.log(`登录→Dashboard: ${timing.loginToDashboard.samplesMs.join('ms, ')}ms`)
}
console.log(`截图: ${screenshots.length} 张（docs/screenshots）`)
console.log('==================================\n')
