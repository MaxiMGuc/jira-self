export type TestSuite = {
  id: string
  databaseId?: number
  name: string
  description: string
  projectId: string
  projectName?: string
  createdByName?: string
  testCaseIds: string[]
  testCases?: Array<{ id: number; code: string; title: string; position: number }>
  createdAt: string
  updatedAt: string
}

export type TestSuiteFormData = {
  name: string
  description: string
  projectId: string
  testCaseDatabaseIds?: number[]
}

export const TEST_SUITE_NAME_MAX_LENGTH = 80
export const TEST_SUITE_DESCRIPTION_MAX_LENGTH = 1000
