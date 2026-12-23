export const PROJECT_STATUSES = ['ACTIVE', 'ON_HOLD', 'ARCHIVED'] as const

export type ProjectStatus = (typeof PROJECT_STATUSES)[number]

export type Project = {
  /** Public project code used in routes, for example `PRJ-1`. */
  id: string
  /** PostgreSQL identity. Present for API-backed projects. */
  databaseId?: number
  name: string
  description: string
  status: ProjectStatus
  ownerId?: number | null
  ownerName?: string
  createdAt: string
  updatedAt: string
  activeMemberCount?: number
  bugCount?: number
  testCaseCount?: number
}

export type ProjectDraft = {
  name: string
  description: string
  status: ProjectStatus
  ownerId?: number | null
}

export const PROJECT_NAME_MAX_LENGTH = 80
export const PROJECT_DESCRIPTION_MAX_LENGTH = 1000
