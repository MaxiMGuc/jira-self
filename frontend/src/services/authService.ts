import axios from 'axios'
import type { SessionUser, UserRole } from '../types/user'
import { apiClient, ensureCsrfCookie } from './apiClient'

type AuthUserResponse = {
  id: number
  code: string
  username: string
  fullName: string
  email: string
  role: UserRole
  status: string
}

export type RegisterPayload = {
  fullName: string
  username: string
  email: string
  password: string
  confirmPassword: string
  role: 'QA' | 'DEVELOPER' | 'PROJECT_MANAGER'
}

export async function fetchCurrentUser(): Promise<SessionUser | null> {
  await ensureCsrfCookie()
  try {
    const response = await apiClient.get<AuthUserResponse>('/auth/me')
    return toSessionUser(response.data)
  } catch (error) {
    if (axios.isAxiosError(error) && (error.response?.status === 401 || error.response?.status === 403)) {
      return null
    }
    throw error
  }
}

export async function login(identifier: string, password: string): Promise<SessionUser> {
  await ensureCsrfCookie()
  const response = await apiClient.post<AuthUserResponse>('/auth/login', { identifier, password })
  return toSessionUser(response.data)
}

export async function register(payload: RegisterPayload): Promise<void> {
  await ensureCsrfCookie()
  await apiClient.post('/auth/register', payload)
}

export async function logout(): Promise<void> {
  await ensureCsrfCookie()
  await apiClient.post('/auth/logout')
}

export function readAuthApiError(error: unknown): string {
  if (axios.isAxiosError(error)) {
    const message = error.response?.data?.message
    if (typeof message === 'string' && message.trim()) {
      return message
    }
    if (!error.response) {
      return 'Unable to reach the backend. Confirm that Spring Boot is running on port 8080.'
    }
  }
  return 'Unable to complete the request.'
}

function toSessionUser(row: AuthUserResponse): SessionUser {
  return {
    id: String(row.id),
    username: row.username,
    displayName: row.fullName,
    email: row.email,
    role: row.role,
  }
}
