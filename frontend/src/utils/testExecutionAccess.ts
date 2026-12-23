import type { UserRole } from '../types/user'

export function canManageSuites(
  role: UserRole | undefined,
  ownerId: number | null | undefined,
  userId: string | undefined,
): boolean {
  if (role === 'ADMIN' || role === 'QA') {
    return true
  }
  return role === 'PROJECT_MANAGER' && ownerId != null && userId != null && String(ownerId) === userId
}

export function canCreateRuns(
  role: UserRole | undefined,
  ownerId: number | null | undefined,
  userId: string | undefined,
): boolean {
  return canManageSuites(role, ownerId, userId)
}

export function canExecuteTests(role: UserRole | undefined): boolean {
  return role === 'ADMIN' || role === 'QA'
}

export function canCancelRuns(
  role: UserRole | undefined,
  ownerId: number | null | undefined,
  userId: string | undefined,
): boolean {
  if (role === 'ADMIN') {
    return true
  }
  return role === 'PROJECT_MANAGER' && ownerId != null && userId != null && String(ownerId) === userId
}

export function canCompleteRuns(role: UserRole | undefined): boolean {
  return role === 'ADMIN' || role === 'QA'
}

export function canCreateBugFromFailure(role: UserRole | undefined): boolean {
  return role === 'ADMIN' || role === 'PROJECT_MANAGER' || role === 'QA'
}
