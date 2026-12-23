export const RELEASE_STATUSES = ['PLANNED', 'IN_PROGRESS', 'RELEASED', 'CANCELLED'] as const
export type ReleaseStatus = (typeof RELEASE_STATUSES)[number]

export const RELEASE_TRANSITION_ACTIONS = ['START', 'MARK_RELEASED', 'CANCEL'] as const
export type ReleaseTransitionAction = (typeof RELEASE_TRANSITION_ACTIONS)[number]

export type Release = {
  id: string
  databaseId?: number
  version: string
  name: string
  description: string
  projectId: string
  projectName?: string
  projectOwnerId?: number | null
  status: ReleaseStatus
  targetDate: string
  releasedAt: string | null
  createdByName?: string
  createdAt: string
  updatedAt: string
}

export type ReleaseFormData = {
  version: string
  name: string
  description: string
  projectId: string
  targetDate: string
}

export const RELEASE_NAME_MAX_LENGTH = 80
export const RELEASE_VERSION_MAX_LENGTH = 40
export const RELEASE_DESCRIPTION_MAX_LENGTH = 1000
