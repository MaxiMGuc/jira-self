export const QUALITY_GATE_STATUSES = ['PASSED', 'FAILED', 'NOT_EVALUATED'] as const
export type QualityGateStatus = (typeof QUALITY_GATE_STATUSES)[number]

export type QualityGateSettings = {
  minimumPassRatePercent: number
  maximumFailed: number
  maximumBlocked: number
  maximumNotRun: number
  maximumInProgressRuns: number
  minimumCompletedRuns: number
}

export type QualityGateCriterion = {
  code: string
  name: string
  actualValue: number | null
  expectedValue: number
  result: 'PASSED' | 'FAILED'
}

export type ReleaseQualityGate = {
  releaseCode: string
  settings: QualityGateSettings
  evaluation: {
    status: QualityGateStatus
    reason: string | null
    actualPassRate: number | null
    displayedPassRatePercent: number | null
    failed: number
    blocked: number
    notRun: number
    inProgressRuns: number
    completedRuns: number
    cancelledRuns: number
    criteria: QualityGateCriterion[]
  }
}

export function isQualityGateStatus(value: string): value is QualityGateStatus {
  return QUALITY_GATE_STATUSES.includes(value as QualityGateStatus)
}
