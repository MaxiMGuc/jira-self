import axios from 'axios'
import type { Membership } from './membershipService'
import type { User, UserRole, UserStatus } from '../types/user'
import { isUserRole, isUserStatus } from '../utils/userDisplay'
import { apiClient } from './apiClient'

type UserApiResponse = {
  id: number
  code: string
  username: string
  fullName: string
  email: string
  role: string
  status: string
  createdAt: string
  updatedAt: string
}

export async function listUsers(): Promise<User[]> {
  const response = await apiClient.get<UserApiResponse[]>('/users')
  return response.data.map(toUser)
}

export async function getUserById(id: string): Promise<User | null> {
  try {
    const response = await apiClient.get<UserApiResponse>(`/users/${id}`)
    return toUser(response.data)
  } catch (error) {
    if (axios.isAxiosError(error) && error.response?.status === 404) {
      return null
    }
    throw error
  }
}

export async function changeUserRole(id: string, role: UserRole): Promise<User> {
  const response = await apiClient.patch<UserApiResponse>(`/users/${id}/role`, { role })
  return toUser(response.data)
}

export async function setUserStatus(id: string, status: UserStatus): Promise<User> {
  const response = await apiClient.patch<UserApiResponse>(`/users/${id}/status`, { status })
  return toUser(response.data)
}

export async function listUserMemberships(id: string): Promise<Membership[]> {
  const response = await apiClient.get<Membership[]>(`/users/${id}/memberships`)
  return response.data
}

export function readUserApiError(error: unknown): string {
  if (axios.isAxiosError(error)) {
    const message = error.response?.data?.message
    if (typeof message === 'string' && message.trim()) {
      return message
    }
    if (error.response?.status === 403) {
      return 'You cannot access the administrative user directory.'
    }
    if (!error.response) {
      return 'Unable to reach the backend. Confirm that Spring Boot is running on port 8080.'
    }
  }
  return 'Unable to complete the user request.'
}

function toUser(row: UserApiResponse): User {
  if (!isUserRole(row.role) || !isUserStatus(row.status)) {
    throw new Error('The backend returned an unknown user role or status.')
  }
  return {
    id: String(row.id),
    username: row.username,
    fullName: row.fullName,
    email: row.email,
    role: row.role,
    status: row.status,
    createdAt: row.createdAt,
    updatedAt: row.updatedAt,
  }
}
