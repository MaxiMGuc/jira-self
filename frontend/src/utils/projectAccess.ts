import type { UserRole } from '../types/user'

export function canCreateProject(role: UserRole | undefined): boolean {
  return role === 'ADMIN' || role === 'PROJECT_MANAGER'
}

export function canManageProject(
  role: UserRole | undefined,
  ownerId: number | null | undefined,
  userId: string | undefined,
): boolean {
  if (role === 'ADMIN') {
    return true
  }
  return (
    role === 'PROJECT_MANAGER' &&
    ownerId != null &&
    userId != null &&
    String(ownerId) === userId
  )
}

export function canManageReleases(
  role: UserRole | undefined,
  ownerId: number | null | undefined,
  userId: string | undefined,
): boolean {
  return canManageProject(role, ownerId, userId)
}
