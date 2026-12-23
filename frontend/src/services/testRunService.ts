import axios from 'axios'
import type { BugDraft } from '../types/bug'
import type { TestResultStatus, TestRun, TestRunFormData, TestRunResult, TestStepResult } from '../types/testRun'
import { isTestResultStatus, isTestRunStatus } from '../utils/testRunDisplay'
import { apiClient } from './apiClient'

type StepApi = {
  id: number
  stepNumber: number
  action: string
  expectedResult: string
  status: string
  actualResult: string
  comment: string
  executedByName: string | null
  executedAt: string | null
}

type ResultApi = {
  id: number
  caseCode: string
  caseTitle: string
  preconditions: string
  expectedResult: string
  status: string
  actualResult: string
  comment: string
  executedByName: string | null
  executedAt: string | null
  bugCode: string | null
  stepCount: number
  steps: StepApi[]
}

type RunApi = {
  id: number
  code: string
  name: string
  status: string
  projectId: number
  projectCode: string
  projectName: string
  suiteCode: string
  suiteName: string
  releaseCode: string | null
  releaseVersion: string | null
  releaseName: string | null
  createdByName: string
  createdAt: string
  startedAt: string | null
  completedAt: string | null
  totalCount: number
  passCount: number
  failCount: number
  blockedCount: number
  skippedCount: number
  notRunCount: number
  inProgressCount: number
  results: ResultApi[]
}

export async function listTestRuns(projectCode?: string, releaseCode?: string): Promise<TestRun[]> {
  const response = await apiClient.get<RunApi[]>('/test-runs', {
    params: {
      ...(projectCode ? { projectCode } : {}),
      ...(releaseCode ? { releaseCode } : {}),
    },
  })
  return response.data.map(toRun)
}

export async function getTestRunById(code: string): Promise<TestRun | null> {
  try {
    const response = await apiClient.get<RunApi>(`/test-runs/${encodeURIComponent(code)}`)
    return toRun(response.data)
  } catch (error) {
    if (axios.isAxiosError(error) && error.response?.status === 404) {
      return null
    }
    throw error
  }
}

export async function createTestRun(form: TestRunFormData): Promise<TestRun> {
  const response = await apiClient.post<RunApi>('/test-runs', {
    name: form.name,
    suiteCode: form.testSuiteId,
    ...(form.releaseCode ? { releaseCode: form.releaseCode } : {}),
  })
  return toRun(response.data)
}

export async function completeTestRun(code: string): Promise<TestRun> {
  const response = await apiClient.patch<RunApi>(`/test-runs/${encodeURIComponent(code)}/status`, {
    status: 'COMPLETED',
  })
  return toRun(response.data)
}

export async function cancelTestRun(code: string): Promise<TestRun> {
  const response = await apiClient.patch<RunApi>(`/test-runs/${encodeURIComponent(code)}/status`, {
    status: 'CANCELLED',
  })
  return toRun(response.data)
}

export async function getTestResult(runCode: string, resultId: number): Promise<TestRunResult> {
  const response = await apiClient.get<ResultApi>(
    `/test-runs/${encodeURIComponent(runCode)}/results/${resultId}`,
  )
  return toResult(response.data)
}

export async function updateTestResult(
  runCode: string,
  resultId: number,
  status: TestResultStatus,
  actualResult: string,
  comment: string,
): Promise<TestRunResult> {
  const response = await apiClient.patch<ResultApi>(
    `/test-runs/${encodeURIComponent(runCode)}/results/${resultId}`,
    { status, actualResult, comment },
  )
  return toResult(response.data)
}

export async function updateTestStepResult(
  runCode: string,
  resultId: number,
  stepId: number,
  status: TestResultStatus,
  actualResult: string,
  comment: string,
): Promise<TestRunResult> {
  const response = await apiClient.patch<ResultApi>(
    `/test-runs/${encodeURIComponent(runCode)}/results/${resultId}/steps/${stepId}`,
    { status, actualResult, comment },
  )
  return toResult(response.data)
}

export async function createBugFromResult(runCode: string, resultId: number, draft: BugDraft): Promise<{ code: string }> {
  const response = await apiClient.post<{ code: string }>(
    `/test-runs/${encodeURIComponent(runCode)}/results/${resultId}/bug`,
    {
      title: draft.title,
      description: draft.description,
      priority: draft.priority,
      severity: draft.severity,
      environment: draft.environment,
    },
  )
  return response.data
}

export function readRunApiError(error: unknown): string {
  if (axios.isAxiosError(error)) {
    const message = error.response?.data?.message
    if (typeof message === 'string' && message.trim()) {
      return message
    }
    if (!error.response) {
      return 'Unable to reach the backend. Confirm that Spring Boot is running on port 8080.'
    }
  }
  return 'Unable to complete the test run request.'
}

function toRun(row: RunApi): TestRun {
  if (!isTestRunStatus(row.status)) {
    throw new Error('The backend returned an unknown test run status.')
  }
  const results = (row.results ?? []).map(toResult)
  return {
    id: row.code,
    databaseId: row.id,
    name: row.name,
    projectId: row.projectCode,
    projectName: row.projectName,
    testSuiteId: row.suiteCode,
    suiteName: row.suiteName,
    releaseCode: row.releaseCode,
    releaseVersion: row.releaseVersion,
    releaseName: row.releaseName,
    createdByName: row.createdByName,
    status: row.status,
    testCaseIds: results.map((item) => item.testCaseId),
    results,
    totalCount: row.totalCount,
    passCount: row.passCount,
    failCount: row.failCount,
    blockedCount: row.blockedCount,
    skippedCount: row.skippedCount,
    notRunCount: row.notRunCount,
    inProgressCount: row.inProgressCount,
    createdAt: row.createdAt,
    startedAt: row.startedAt,
    completedAt: row.completedAt,
  }
}

function toResult(row: ResultApi): TestRunResult {
  if (!isTestResultStatus(row.status)) {
    throw new Error('The backend returned an unknown test result status.')
  }
  return {
    id: row.id,
    testCaseId: row.caseCode,
    caseTitle: row.caseTitle,
    preconditions: row.preconditions,
    expectedResult: row.expectedResult,
    status: row.status,
    actualResult: row.actualResult,
    comment: row.comment,
    executedByName: row.executedByName,
    executedAt: row.executedAt,
    bugCode: row.bugCode,
    stepCount: row.stepCount,
    steps: (row.steps ?? []).map(toStep),
  }
}

function toStep(row: StepApi): TestStepResult {
  if (!isTestResultStatus(row.status)) {
    throw new Error('The backend returned an unknown step result status.')
  }
  return {
    id: row.id,
    stepNumber: row.stepNumber,
    action: row.action,
    expectedResult: row.expectedResult,
    status: row.status,
    actualResult: row.actualResult,
    comment: row.comment,
    executedByName: row.executedByName,
    executedAt: row.executedAt,
  }
}
