import axios from 'axios'
import type { Bug, BugComment, BugDraft, BugPriority, BugSeverity, BugStatus } from '../types/bug'
import type { Project } from '../types/project'
import { isBugPriority, isBugSeverity, isBugStatus } from '../utils/bugDisplay'
import { apiClient } from './apiClient'

type BugCommentApiResponse = {
  id: number
  body: string
  authorName: string
  createdAt: string
}

type BugApiResponse = {
  id: number
  code: string
  title: string
  description: string
  projectId: number
  projectName: string | null
  projectOwnerId: number | null
  status: string
  priority: string
  severity: string
  assigneeId: number | null
  assigneeName: string | null
  reporterId: number
  reporterName: string | null
  environment: string
  createdAt: string
  updatedAt: string
}

export async function listBackendBugs(projects: Project[]): Promise<Bug[]> {
  const response = await apiClient.get<BugApiResponse[]>('/bugs')
  return response.data.map((row) => toBug(row, projects))
}

export async function getBackendBugByCode(
  code: string,
  projects: Project[],
): Promise<Bug | null> {
  try {
    const response = await apiClient.get<BugApiResponse>(`/bugs/${encodeURIComponent(code)}`)
    return toBug(response.data, projects)
  } catch (error) {
    if (axios.isAxiosError(error) && error.response?.status === 404) {
      return null
    }
    throw error
  }
}

export async function createBackendBug(draft: BugDraft, projects: Project[]): Promise<Bug> {
  const body = toWritablePayload(draft, projects)
  const response = await apiClient.post<BugApiResponse>('/bugs', body)
  return toBug(response.data, projects)
}

export async function updateBackendBug(
  code: string,
  draft: BugDraft,
  projects: Project[],
): Promise<Bug> {
  const body = toWritablePayload(draft, projects)
  const response = await apiClient.put<BugApiResponse>(`/bugs/${encodeURIComponent(code)}`, body)
  return toBug(response.data, projects)
}

export async function assignBackendBugDeveloper(
  code: string,
  assigneeId: number | null,
  projects: Project[],
): Promise<Bug> {
  const response = await apiClient.patch<BugApiResponse>(
    `/bugs/${encodeURIComponent(code)}/assignee`,
    { assigneeId },
  )
  return toBug(response.data, projects)
}

export async function listBackendBugComments(code: string): Promise<BugComment[]> {
  const response = await apiClient.get<BugCommentApiResponse[]>(
    `/bugs/${encodeURIComponent(code)}/comments`,
  )
  return response.data.map((row) => toBugComment(row, code))
}

export async function createBackendBugComment(code: string, body: string): Promise<BugComment> {
  const response = await apiClient.post<BugCommentApiResponse>(
    `/bugs/${encodeURIComponent(code)}/comments`,
    { body },
  )
  return toBugComment(response.data, code)
}

export type BugHistoryItem = {
  id: number
  eventType: string
  fieldName: string | null
  oldValue: string | null
  newValue: string | null
  actorName: string
  createdAt: string
}

export async function listBugHistory(code: string): Promise<BugHistoryItem[]> {
  const response = await apiClient.get<BugHistoryItem[]>(`/bugs/${encodeURIComponent(code)}/history`)
  return response.data
}

export async function transitionBackendBugStatus(
  code: string,
  status: BugStatus,
  projects: Project[],
  reason?: string,
): Promise<Bug> {
  const response = await apiClient.patch<BugApiResponse>(
    `/bugs/${encodeURIComponent(code)}/status`,
    reason ? { status, reason } : { status },
  )
  return toBug(response.data, projects)
}

export function formatBugHistoryMessage(item: BugHistoryItem): string {
  if (item.eventType === 'STATUS_CHANGED') {
    return `Status changed from ${formatHistoryValue(item.oldValue, 'unknown')} to ${formatHistoryValue(item.newValue, 'unknown')}.`
  }
  if (item.eventType === 'ASSIGNED') {
    return `Assignee changed from ${formatHistoryValue(item.oldValue, 'unassigned')} to ${formatHistoryValue(item.newValue, 'unassigned')}.`
  }
  if (item.eventType === 'CREATED') {
    return item.newValue ? `Bug created: ${item.newValue}.` : 'Bug created.'
  }
  if (item.fieldName) {
    return `${item.fieldName} changed from ${formatHistoryValue(item.oldValue, 'empty')} to ${formatHistoryValue(item.newValue, 'empty')}.`
  }
  return item.eventType.replaceAll('_', ' ').toLowerCase()
}

function formatHistoryValue(value: string | null, emptyLabel: string): string {
  if (!value) {
    return emptyLabel
  }
  return value.replaceAll('_', ' ')
}

export function readBugApiError(error: unknown): string {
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
      return 'This bug was not found.'
    }
    if (error.response.status === 409) {
      return 'The request conflicts with existing data.'
    }
    if (error.response.status >= 500) {
      return 'The server could not complete this request.'
    }
  }
  return 'Unable to complete the bug request.'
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

function toWritablePayload(draft: BugDraft, projects: Project[]) {
  const project = projects.find((item) => item.id === draft.projectId)
  if (!project?.databaseId) {
    throw new Error('The selected project is not available in the database.')
  }
  return {
    title: draft.title,
    description: draft.description,
    projectId: project.databaseId,
    assigneeId: parseOptionalUserId(draft.assigneeId),
    priority: draft.priority,
    severity: draft.severity,
    environment: draft.environment,
  }
}

function parseOptionalUserId(value: string): number | null {
  const trimmed = value.trim()
  if (!trimmed) {
    return null
  }
  const parsed = Number(trimmed)
  if (!Number.isInteger(parsed) || parsed <= 0) {
    throw new Error('The selected assignee is not a valid backend user.')
  }
  return parsed
}

function toBugComment(row: BugCommentApiResponse, bugCode: string): BugComment {
  return {
    id: String(row.id),
    bugId: bugCode,
    authorId: '',
    authorName: row.authorName,
    body: row.body,
    createdAt: row.createdAt,
  }
}

function toBug(row: BugApiResponse, projects: Project[]): Bug {
  if (!isBugStatus(row.status)) {
    throw new Error('The backend returned an unknown bug status.')
  }
  if (!isBugPriority(row.priority)) {
    throw new Error('The backend returned an unknown bug priority.')
  }
  if (!isBugSeverity(row.severity)) {
    throw new Error('The backend returned an unknown bug severity.')
  }

  const project = projects.find((item) => item.databaseId === row.projectId)
  return {
    id: row.code,
    databaseId: row.id,
    title: row.title,
    description: row.description,
    projectId: project?.id ?? '',
    projectDatabaseId: row.projectId,
    projectName: row.projectName ?? project?.name,
    projectOwnerId: row.projectOwnerId ?? project?.ownerId ?? null,
    status: row.status as BugStatus,
    priority: row.priority as BugPriority,
    severity: row.severity as BugSeverity,
    assigneeId: row.assigneeId == null ? '' : String(row.assigneeId),
    reporterId: String(row.reporterId),
    assigneeName: row.assigneeName ?? undefined,
    reporterName: row.reporterName ?? undefined,
    environment: row.environment,
    createdAt: row.createdAt,
    updatedAt: row.updatedAt,
  }
}
