import type { TestRunResult } from '../types/testRun'

export type TestRunCounts = {
  total: number
  passed: number
  failed: number
  blocked: number
  skipped: number
  notRun: number
  inProgress: number
  passRate: number
}

export function countsFromRunTotals(run: {
  totalCount: number
  passCount: number
  failCount: number
  blockedCount: number
  skippedCount: number
  notRunCount: number
  inProgressCount: number
}): TestRunCounts {
  const completed = run.passCount + run.failCount + run.blockedCount + run.skippedCount
  return {
    total: run.totalCount,
    passed: run.passCount,
    failed: run.failCount,
    blocked: run.blockedCount,
    skipped: run.skippedCount,
    notRun: run.notRunCount,
    inProgress: run.inProgressCount,
    passRate: completed === 0 ? 0 : Math.round((run.passCount / completed) * 100),
  }
}

export function calculateTestRunCounts(results: TestRunResult[]): TestRunCounts {
  const total = results.length
  const passed = results.filter((item) => item.status === 'PASS').length
  const failed = results.filter((item) => item.status === 'FAIL').length
  const blocked = results.filter((item) => item.status === 'BLOCKED').length
  const skipped = results.filter((item) => item.status === 'SKIPPED').length
  const notRun = results.filter((item) => item.status === 'NOT_RUN').length
  const inProgress = results.filter((item) => item.status === 'IN_PROGRESS').length
  const completed = passed + failed + blocked + skipped
  const passRate = completed === 0 ? 0 : Math.round((passed / completed) * 100)

  return { total, passed, failed, blocked, skipped, notRun, inProgress, passRate }
}

export function formatPassRate(passRate: number): string {
  return `${passRate}%`
}
