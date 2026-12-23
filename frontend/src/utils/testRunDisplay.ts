import {
  TEST_RESULT_STATUSES,
  TEST_RUN_STATUSES,
  type TestResultStatus,
  type TestRun,
  type TestRunStatus,
} from '../types/testRun'
import type { SortDirection } from './projectDisplay'
import type { TestRunCounts } from './testRunCounts'

export type TestRunSortKey = 'name' | 'status' | 'createdAt' | 'total'

export type NamedTestRun = TestRun & {
  projectName: string
  suiteName: string
  counts: TestRunCounts
}

const STATUS_ORDER: Record<TestRunStatus, number> = {
  IN_PROGRESS: 0,
  COMPLETED: 1,
  CANCELLED: 2,
}

export function formatTestRunStatus(status: TestRunStatus): string {
  switch (status) {
    case 'IN_PROGRESS':
      return 'In progress'
    case 'COMPLETED':
      return 'Completed'
    case 'CANCELLED':
      return 'Cancelled'
  }
}

export function formatTestResultStatus(status: TestResultStatus): string {
  switch (status) {
    case 'PASS':
      return 'Pass'
    case 'FAIL':
      return 'Fail'
    case 'BLOCKED':
      return 'Blocked'
    case 'SKIPPED':
      return 'Skipped'
    case 'IN_PROGRESS':
      return 'In progress'
    case 'NOT_RUN':
      return 'Not run'
  }
}

export function isTestRunStatus(value: string): value is TestRunStatus {
  return (TEST_RUN_STATUSES as readonly string[]).includes(value)
}

export function isTestResultStatus(value: string): value is TestResultStatus {
  return (TEST_RESULT_STATUSES as readonly string[]).includes(value)
}

export function compareTestRuns(
  left: NamedTestRun,
  right: NamedTestRun,
  sortKey: TestRunSortKey,
  direction: SortDirection,
): number {
  const modifier = direction === 'asc' ? 1 : -1
  if (sortKey === 'total') {
    return (left.counts.total - right.counts.total) * modifier
  }
  if (sortKey === 'status') {
    return (STATUS_ORDER[left.status] - STATUS_ORDER[right.status]) * modifier
  }
  return left[sortKey].localeCompare(right[sortKey], undefined, { numeric: true, sensitivity: 'base' }) * modifier
}
