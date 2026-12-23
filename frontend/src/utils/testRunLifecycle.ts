import type { TestRunResult, TestRunStatus } from '../types/testRun'
import { calculateTestRunCounts } from './testRunCounts'

export function canUpdateTestRunResults(status: TestRunStatus): boolean {
  return status === 'IN_PROGRESS'
}

export function getCompleteRunBlockReason(status: TestRunStatus, results: TestRunResult[]): string | null {
  if (status !== 'IN_PROGRESS') {
    return status === 'COMPLETED'
      ? 'This run is already completed.'
      : 'This run cannot be completed in its current status.'
  }
  const { notRun, inProgress } = calculateTestRunCounts(results)
  if (notRun > 0 || inProgress > 0) {
    return 'Cannot complete this run while any test result is Not run or In progress.'
  }
  return null
}
