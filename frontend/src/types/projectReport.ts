export const REPORT_PERIODS = ['7d', '30d', '90d'] as const
export type ReportPeriodCode = (typeof REPORT_PERIODS)[number]

export type NamedCount = {
  key: string
  count: number
}

export type TrendPoint = {
  date: string
  count: number
}

export type ProjectReport = {
  project: {
    code: string
    name: string
    status: string
  }
  generatedAt: string
  period: {
    code: ReportPeriodCode
    from: string
    to: string
    bucket: 'DAY' | 'WEEK'
  }
  summary: {
    totalBugs: number
    openBugs: number
    totalTestCases: number
    totalTestSuites: number
    totalTestRuns: number
    totalReleases: number
  }
  bugs: {
    total: number
    open: number
    unassigned: number
    byStatus: NamedCount[]
    byPriority: NamedCount[]
    bySeverity: NamedCount[]
  }
  testing: {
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
  releases: {
    byStatus: NamedCount[]
    byQualityGate: NamedCount[]
    items: Array<{
      releaseCode: string
      version: string
      name: string
      status: string
      targetDate: string
      releasedAt: string | null
      qualityGateStatus: string
      passRatePercent: number | null
    }>
  }
  trends: {
    bugsCreated: TrendPoint[]
    testRunsCreated: TrendPoint[]
  }
}
