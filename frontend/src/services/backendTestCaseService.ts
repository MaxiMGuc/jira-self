import axios from 'axios'
import type { Bug } from '../types/bug'
import type { Project } from '../types/project'
import type {
  TestCase,
  TestCaseDraft,
  TestCasePriority,
  TestCaseStatus,
  TestStep,
} from '../types/testCase'
import { isTestCasePriority, isTestCaseStatus } from '../utils/testCaseDisplay'
import { apiClient } from './apiClient'

type TestStepApiResponse = {
  id: number
  stepNumber: number
  action: string
  expectedResult: string
}

type TestCaseApiResponse = {
  id: number
  code: string
  title: string
  description: string
  preconditions: string
  expectedResult: string
  priority: string
  status: string
  projectId: number
  authorId: number
  authorName: string | null
  relatedBugId: number | null
  createdAt: string
  updatedAt: string
  steps: TestStepApiResponse[]
}

export async function listBackendTestCases(projects: Project[], bugs: Bug[]): Promise<TestCase[]> {
  const response = await apiClient.get<TestCaseApiResponse[]>('/test-cases')
  return response.data.map((row) => toTestCase(row, projects, bugs))
}

export async function getBackendTestCaseByCode(
  code: string,
  projects: Project[],
  bugs: Bug[],
): Promise<TestCase | null> {
  try {
    const response = await apiClient.get<TestCaseApiResponse>(
      `/test-cases/${encodeURIComponent(code)}`,
    )
    return toTestCase(response.data, projects, bugs)
  } catch (error) {
    if (axios.isAxiosError(error) && error.response?.status === 404) {
      return null
    }
    throw error
  }
}

export async function createBackendTestCase(
  draft: TestCaseDraft,
  projects: Project[],
  bugs: Bug[],
): Promise<TestCase> {
  const body = toWritablePayload(draft, projects, bugs)
  const response = await apiClient.post<TestCaseApiResponse>('/test-cases', body)
  return toTestCase(response.data, projects, bugs)
}

export async function updateBackendTestCase(
  code: string,
  draft: TestCaseDraft,
  projects: Project[],
  bugs: Bug[],
): Promise<TestCase> {
  const body = toWritablePayload(draft, projects, bugs)
  const response = await apiClient.put<TestCaseApiResponse>(
    `/test-cases/${encodeURIComponent(code)}`,
    body,
  )
  return toTestCase(response.data, projects, bugs)
}

export async function transitionBackendTestCaseStatus(
  code: string,
  status: TestCaseStatus,
  projects: Project[],
  bugs: Bug[],
): Promise<TestCase> {
  const response = await apiClient.patch<TestCaseApiResponse>(
    `/test-cases/${encodeURIComponent(code)}/status`,
    { status },
  )
  return toTestCase(response.data, projects, bugs)
}

export async function deleteBackendTestCase(code: string): Promise<void> {
  await apiClient.delete(`/test-cases/${encodeURIComponent(code)}`)
}

export function readTestCaseApiError(error: unknown): string {
  if (error instanceof Error && !axios.isAxiosError(error) && error.message) {
    return error.message
  }
  if (axios.isAxiosError(error)) {
    const message = error.response?.data?.message
    if (typeof message === 'string' && isSafeClientMessage(message)) {
      return message
    }
    if (!error.response) {
      return 'Unable to reach the backend. Confirm that Spring Boot is running on port 8080.'
    }
    if (error.response.status === 400) {
      return 'The request is not valid.'
    }
    if (error.response.status === 404) {
      return 'This test case was not found.'
    }
    if (error.response.status === 409) {
      return 'The request conflicts with existing data.'
    }
    if (error.response.status >= 500) {
      return 'The server could not complete this request.'
    }
  }
  return 'Unable to complete the test case request.'
}

function toWritablePayload(draft: TestCaseDraft, projects: Project[], bugs: Bug[]) {
  const project = projects.find((item) => item.id === draft.projectId)
  if (!project?.databaseId) {
    throw new Error('The selected project is not available in the database.')
  }
  return {
    title: draft.title,
    description: draft.description,
    preconditions: draft.preconditions,
    expectedResult: draft.expectedResult,
    priority: draft.priority,
    projectId: project.databaseId,
    relatedBugId: parseOptionalRelatedBugId(draft.relatedBugId, bugs),
    steps: draft.steps
      .filter((step) => step.action.trim() || step.expectedResult.trim())
      .map((step, index) => ({
        stepNumber: index + 1,
        action: step.action.trim(),
        expectedResult: step.expectedResult.trim(),
      })),
  }
}

function parseOptionalRelatedBugId(value: string | null, bugs: Bug[]): number | null {
  if (!value) {
    return null
  }
  const bug = bugs.find((item) => item.id === value)
  if (!bug?.databaseId) {
    throw new Error('The selected related bug is not available in the database.')
  }
  return bug.databaseId
}

function toTestCase(row: TestCaseApiResponse, projects: Project[], bugs: Bug[]): TestCase {
  if (!isTestCaseStatus(row.status)) {
    throw new Error('The backend returned an unknown test case status.')
  }
  if (!isTestCasePriority(row.priority)) {
    throw new Error('The backend returned an unknown test case priority.')
  }
  const project = projects.find((item) => item.databaseId === row.projectId)
  const relatedBug = bugs.find((item) => item.databaseId === row.relatedBugId)
  return {
    id: row.code,
    databaseId: row.id,
    title: row.title,
    description: row.description,
    preconditions: row.preconditions,
    steps: (row.steps ?? []).map(toStep),
    expectedResult: row.expectedResult,
    priority: row.priority as TestCasePriority,
    status: row.status as TestCaseStatus,
    projectId: project?.id ?? '',
    authorId: String(row.authorId),
    authorName: row.authorName ?? undefined,
    relatedBugId: relatedBug?.id ?? null,
    createdAt: row.createdAt,
    updatedAt: row.updatedAt,
  }
}

function toStep(row: TestStepApiResponse): TestStep {
  return {
    stepNumber: row.stepNumber,
    action: row.action,
    expectedResult: row.expectedResult,
  }
}

function isSafeClientMessage(message: string): boolean {
  const trimmed = message.trim()
  if (!trimmed) {
    return false
  }
  const lower = trimmed.toLowerCase()
  return (
    !lower.includes('sql') &&
    !lower.includes('exception') &&
    !lower.includes('hibernate') &&
    !lower.includes('stack trace') &&
    !lower.includes('org.springframework')
  )
}
