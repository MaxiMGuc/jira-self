import axios from 'axios'
import type { Release, ReleaseFormData, ReleaseStatus, ReleaseTransitionAction } from '../types/release'
import type { ReleaseQuality } from '../types/releaseQuality'
import type { QualityGateSettings, ReleaseQualityGate } from '../types/releaseQualityGate'
import { isReleaseStatus } from '../utils/releaseDisplay'
import { resolveReleaseTransition } from '../utils/releaseLifecycle'
import { apiClient } from './apiClient'

type ReleaseApi = {
  id: number
  code: string
  version: string
  name: string
  description: string
  status: string
  targetDate: string
  releasedAt: string | null
  projectId: number
  projectCode: string
  projectName: string
  projectOwnerId: number | null
  createdByName: string
  createdAt: string
  updatedAt: string
}

export async function listReleases(projectCode?: string): Promise<Release[]> {
  const response = await apiClient.get<ReleaseApi[]>('/releases', {
    params: projectCode ? { projectCode } : undefined,
  })
  return response.data.map(toRelease)
}

export async function getReleaseById(code: string): Promise<Release | null> {
  try {
    const response = await apiClient.get<ReleaseApi>(`/releases/${encodeURIComponent(code)}`)
    return toRelease(response.data)
  } catch (error) {
    if (axios.isAxiosError(error) && error.response?.status === 404) {
      return null
    }
    throw error
  }
}

export async function createRelease(form: ReleaseFormData, projectDatabaseId: number): Promise<Release> {
  const response = await apiClient.post<ReleaseApi>('/releases', toWritablePayload(form, projectDatabaseId))
  return toRelease(response.data)
}

export async function updateRelease(code: string, form: ReleaseFormData): Promise<Release> {
  const response = await apiClient.put<ReleaseApi>(`/releases/${encodeURIComponent(code)}`, {
    version: form.version,
    name: form.name,
    description: form.description,
    targetDate: form.targetDate,
  })
  return toRelease(response.data)
}

export async function getReleaseQuality(code: string): Promise<ReleaseQuality> {
  const response = await apiClient.get<ReleaseQuality>(`/releases/${encodeURIComponent(code)}/quality`)
  return response.data
}

export async function getReleaseQualityGate(code: string): Promise<ReleaseQualityGate> {
  const response = await apiClient.get<ReleaseQualityGate>(
    `/releases/${encodeURIComponent(code)}/quality-gate`,
  )
  return response.data
}

export async function updateReleaseQualityGate(
  code: string,
  settings: QualityGateSettings,
): Promise<ReleaseQualityGate> {
  const response = await apiClient.put<ReleaseQualityGate>(
    `/releases/${encodeURIComponent(code)}/quality-gate`,
    settings,
  )
  return response.data
}

export async function changeReleaseStatus(
  code: string,
  action: ReleaseTransitionAction,
  currentStatus: ReleaseStatus,
): Promise<Release> {
  const transition = resolveReleaseTransition(currentStatus, action)
  if (!transition) {
    throw new Error('That status change is not allowed from the current state.')
  }
  const response = await apiClient.patch<ReleaseApi>(`/releases/${encodeURIComponent(code)}/status`, {
    status: transition.nextStatus,
  })
  return toRelease(response.data)
}

export function readReleaseApiError(error: unknown): string {
  if (axios.isAxiosError(error)) {
    const message = error.response?.data?.message
    if (typeof message === 'string' && isSafeClientMessage(message)) {
      return message
    }
    if (!error.response) {
      return 'Unable to reach the backend. Confirm that Spring Boot is running on port 8080.'
    }
  }
  return 'Unable to complete the release request.'
}

export function readReleaseConflictDetails(error: unknown): string[] {
  if (!axios.isAxiosError(error) || error.response?.status !== 409) {
    return []
  }
  const details = error.response.data?.details
  if (!Array.isArray(details)) {
    return []
  }
  return details.filter(
    (item): item is string => typeof item === 'string' && isSafeClientMessage(item),
  )
}

function toWritablePayload(form: ReleaseFormData, projectDatabaseId: number) {
  return {
    version: form.version,
    name: form.name,
    description: form.description,
    projectId: projectDatabaseId,
    targetDate: form.targetDate,
  }
}

function toRelease(row: ReleaseApi): Release {
  if (!isReleaseStatus(row.status)) {
    throw new Error('The backend returned an unknown release status.')
  }
  return {
    id: row.code,
    databaseId: row.id,
    version: row.version,
    name: row.name,
    description: row.description ?? '',
    projectId: row.projectCode,
    projectName: row.projectName,
    projectOwnerId: row.projectOwnerId,
    status: row.status,
    targetDate: row.targetDate,
    releasedAt: row.releasedAt,
    createdByName: row.createdByName,
    createdAt: row.createdAt,
    updatedAt: row.updatedAt,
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
