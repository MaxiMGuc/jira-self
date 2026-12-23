import axios from 'axios'
import { apiClient } from './apiClient'

export type Membership = {
  id: number
  projectId: number
  projectCode?: string
  projectName: string
  userId: number
  username: string
  fullName: string
  email: string
  role: string
  invitedByName: string
  status: string
  createdAt: string
  respondedAt: string | null
}

export type Invitee = {
  id: number
  username: string
  fullName: string
  email: string
  role: string
}

export async function listMembers(projectId: number): Promise<Membership[]> {
  const response = await apiClient.get<Membership[]>(`/projects/${projectId}/members`)
  return response.data
}

export async function listProjectDevelopers(projectId: number): Promise<Invitee[]> {
  const response = await apiClient.get<Invitee[]>(`/projects/${projectId}/developers`)
  return response.data
}

export async function searchInvitees(query: string): Promise<Invitee[]> {
  const response = await apiClient.get<Invitee[]>('/users/search', { params: { q: query } })
  return response.data
}

export async function inviteMember(projectId: number, userId: number): Promise<Membership> {
  const response = await apiClient.post<Membership>(`/projects/${projectId}/invitations`, { userId })
  return response.data
}

export async function cancelInvitation(projectId: number, membershipId: number): Promise<void> {
  await apiClient.post(`/projects/${projectId}/invitations/${membershipId}/cancel`)
}

export async function removeMember(projectId: number, userId: number): Promise<void> {
  await apiClient.delete(`/projects/${projectId}/members/${userId}`)
}

export async function listMyInvitations(): Promise<Membership[]> {
  const response = await apiClient.get<Membership[]>('/invitations')
  return response.data
}

export async function acceptInvitation(id: number): Promise<void> {
  await apiClient.post(`/invitations/${id}/accept`)
}

export async function declineInvitation(id: number): Promise<void> {
  await apiClient.post(`/invitations/${id}/decline`)
}

export function readMembershipApiError(error: unknown): string {
  if (axios.isAxiosError(error)) {
    const message = error.response?.data?.message
    if (typeof message === 'string' && message.trim()) {
      return message
    }
    if (!error.response) {
      return 'Unable to reach the backend. Confirm that Spring Boot is running on port 8080.'
    }
  }
  return 'Unable to complete the team request.'
}
