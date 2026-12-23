export const TEST_RUN_STATUSES = ['IN_PROGRESS', 'COMPLETED', 'CANCELLED'] as const
export type TestRunStatus = (typeof TEST_RUN_STATUSES)[number]

export const TEST_RESULT_STATUSES = [
  'NOT_RUN',
  'IN_PROGRESS',
  'PASS',
  'FAIL',
  'BLOCKED',
  'SKIPPED',
] as const
export type TestResultStatus = (typeof TEST_RESULT_STATUSES)[number]

export type TestStepResult = {
  id: number
  stepNumber: number
  action: string
  expectedResult: string
  status: TestResultStatus
  actualResult: string
  comment: string
  executedByName?: string | null
  executedAt?: string | null
}

export type TestRunResult = {
  id: number
  testCaseId: string
  caseTitle: string
  preconditions: string
  expectedResult: string
  status: TestResultStatus
  actualResult: string
  comment: string
  executedByName?: string | null
  executedAt?: string | null
  bugCode?: string | null
  stepCount: number
  steps: TestStepResult[]
}

export type TestRun = {
  id: string
  databaseId?: number
  name: string
  projectId: string
  projectName?: string
  testSuiteId: string
  suiteName?: string
  releaseCode?: string | null
  releaseVersion?: string | null
  releaseName?: string | null
  createdByName?: string
  status: TestRunStatus
  testCaseIds: string[]
  results: TestRunResult[]
  totalCount: number
  passCount: number
  failCount: number
  blockedCount: number
  skippedCount: number
  notRunCount: number
  inProgressCount: number
  createdAt: string
  startedAt: string | null
  completedAt: string | null
}

export type TestRunFormData = {
  name: string
  projectId: string
  testSuiteId: string
  releaseCode?: string
}

export const TEST_RUN_NAME_MAX_LENGTH = 80
export const TEST_RUN_COMMENT_MAX_LENGTH = 1000
