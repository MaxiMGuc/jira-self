export type ReleaseQuality = {
  releaseCode: string
  runs: {
    totalRuns: number
    inProgressRuns: number
    completedRuns: number
    cancelledRuns: number
  }
  results: {
    totalResults: number
    passed: number
    failed: number
    blocked: number
    skipped: number
    notRun: number
    inProgress: number
  }
  metrics: {
    passRatePercent: number | null
    totalExecuted: number
    remainingTests: number
  }
}
