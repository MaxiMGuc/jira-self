import axios from 'axios'
import type { TestSuite, TestSuiteFormData } from '../types/testSuite'
import { apiClient } from './apiClient'

type SuiteApi = {
  id: number
  code: string
  name: string
  description: string
  projectId: number
  projectCode: string
  projectName: string
  createdByName: string
  createdAt: string
  updatedAt: string
  testCaseIds: string[]
  testCases: Array<{ id: number; code: string; title: string; position: number }>
}

export async function listTestSuites(projectCode?: string): Promise<TestSuite[]> {
  const response = await apiClient.get<SuiteApi[]>('/test-suites', {
    params: projectCode ? { projectCode } : undefined,
  })
  return response.data.map(toSuite)
}

export async function getTestSuiteById(code: string): Promise<TestSuite | null> {
  try {
    const response = await apiClient.get<SuiteApi>(`/test-suites/${encodeURIComponent(code)}`)
    return toSuite(response.data)
  } catch (error) {
    if (axios.isAxiosError(error) && error.response?.status === 404) {
      return null
    }
    throw error
  }
}

export async function createTestSuite(
  form: TestSuiteFormData,
  projectDatabaseId: number,
  testCaseDatabaseIds: number[] = [],
): Promise<TestSuite> {
  const response = await apiClient.post<SuiteApi>('/test-suites', {
    name: form.name,
    description: form.description,
    projectId: projectDatabaseId,
    testCaseIds: testCaseDatabaseIds,
  })
  return toSuite(response.data)
}

export async function updateTestSuite(
  code: string,
  form: TestSuiteFormData,
  testCaseDatabaseIds?: number[],
): Promise<TestSuite> {
  const response = await apiClient.put<SuiteApi>(`/test-suites/${encodeURIComponent(code)}`, {
    name: form.name,
    description: form.description,
    testCaseIds: testCaseDatabaseIds,
  })
  return toSuite(response.data)
}

export async function deleteTestSuite(code: string): Promise<void> {
  await apiClient.delete(`/test-suites/${encodeURIComponent(code)}`)
}

export async function listTestSuitesForTestCase(code: string): Promise<TestSuite[]> {
  const suites = await listTestSuites()
  return suites.filter((suite) => suite.testCaseIds.includes(code))
}

export function readSuiteApiError(error: unknown): string {
  if (axios.isAxiosError(error)) {
    const message = error.response?.data?.message
    if (typeof message === 'string' && message.trim()) {
      return message
    }
    if (!error.response) {
      return 'Unable to reach the backend. Confirm that Spring Boot is running on port 8080.'
    }
  }
  return 'Unable to complete the test suite request.'
}

function toSuite(row: SuiteApi): TestSuite {
  return {
    id: row.code,
    databaseId: row.id,
    name: row.name,
    description: row.description,
    projectId: row.projectCode,
    projectName: row.projectName,
    createdByName: row.createdByName,
    testCaseIds: row.testCaseIds ?? [],
    testCases: row.testCases,
    createdAt: row.createdAt,
    updatedAt: row.updatedAt,
  }
}
