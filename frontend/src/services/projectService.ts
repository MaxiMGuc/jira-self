import axios from 'axios'
import { isProjectStatus } from '../utils/projectDisplay'
import type { Project, ProjectDraft } from '../types/project'
import { apiClient } from './apiClient'

type ProjectApiResponse = {
  id: number
  code: string
  name: string
  description: string
  status: string
  ownerId: number | null
  ownerName: string | null
  createdAt: string
  updatedAt: string
  activeMemberCount?: number
  bugCount?: number
  testCaseCount?: number
}

export async function listProjects(): Promise<Project[]> {
  const response = await apiClient.get<ProjectApiResponse[]>('/projects')
  return response.data.map(toProject)
}

export async function getProjectById(code: string): Promise<Project | null> {
  const projects = await listProjects()
  return projects.find((project) => project.id === code) ?? null
}

export async function createProject(draft: ProjectDraft): Promise<Project> {
  const response = await apiClient.post<ProjectApiResponse>('/projects', {
    name: draft.name,
    description: draft.description,
    status: draft.status,
    ownerId: draft.ownerId,
  })
  return toProject(response.data)
}

export async function updateProject(project: Project, draft: ProjectDraft): Promise<Project> {
  const databaseId = requireDatabaseId(project)
  const response = await apiClient.put<ProjectApiResponse>(`/projects/${databaseId}`, {
    name: draft.name,
    description: draft.description,
    status: draft.status,
    ownerId: draft.ownerId,
  })
  return toProject(response.data)
}

export async function deleteProject(project: Project): Promise<void> {
  const databaseId = requireDatabaseId(project)
  await apiClient.delete(`/projects/${databaseId}`)
}

export function readProjectApiError(error: unknown): string {
  if (axios.isAxiosError(error)) {
    const message = error.response?.data?.message
    if (typeof message === 'string' && message.trim()) {
      return message
    }
    if (!error.response) {
      return 'Unable to reach the backend. Confirm that Spring Boot is running on port 8080.'
    }
    if (error.response.status === 403) {
      return 'You do not have access to this project.'
    }
    if (error.response.status === 404) {
      return 'This project no longer exists.'
    }
    if (error.response.status === 409) {
      return 'The project cannot be changed because related records still exist.'
    }
    if (error.response.status >= 500) {
      return 'The server could not complete this request.'
    }
  }
  return 'Unable to complete the project request.'
}

function requireDatabaseId(project: Project): number {
  if (project.databaseId == null) {
    throw new Error('This project has no database id.')
  }
  return project.databaseId
}

function toProject(row: ProjectApiResponse): Project {
  if (!isProjectStatus(row.status)) {
    throw new Error('The backend returned an unknown project status.')
  }
  return {
    id: row.code,
    databaseId: row.id,
    name: row.name,
    description: row.description,
    status: row.status,
    ownerId: row.ownerId ?? null,
    ownerName: row.ownerName ?? undefined,
    createdAt: row.createdAt,
    updatedAt: row.updatedAt,
    activeMemberCount: row.activeMemberCount ?? 0,
    bugCount: row.bugCount ?? 0,
    testCaseCount: row.testCaseCount ?? 0,
  }
}
