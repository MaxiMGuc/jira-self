import type { BugStatus, BugTransitionAction } from '../types/bug'
import type { UserRole } from '../types/user'

export type BugTransition = {
  action: BugTransitionAction
  label: string
  nextStatus: BugStatus
  requiresConfirmation: boolean
  requiresReason?: boolean
}

export type BugTransitionActor = {
  role: UserRole
  isProjectOwner: boolean
  isAssignedDeveloper: boolean
}

const TRANSITIONS: Record<BugStatus, BugTransition[]> = {
  OPEN: [
    {
      action: 'START_PROGRESS',
      label: 'Start progress',
      nextStatus: 'IN_PROGRESS',
      requiresConfirmation: false,
    },
  ],
  IN_PROGRESS: [
    {
      action: 'MARK_FIXED',
      label: 'Mark as fixed',
      nextStatus: 'FIXED',
      requiresConfirmation: false,
    },
  ],
  FIXED: [
    {
      action: 'SEND_TO_QA',
      label: 'Send to QA',
      nextStatus: 'READY_FOR_QA',
      requiresConfirmation: false,
    },
  ],
  READY_FOR_QA: [
    {
      action: 'VERIFY',
      label: 'Verify',
      nextStatus: 'VERIFIED',
      requiresConfirmation: true,
    },
    {
      action: 'REOPEN',
      label: 'Reopen',
      nextStatus: 'REOPENED',
      requiresConfirmation: true,
    },
  ],
  REOPENED: [
    {
      action: 'START_PROGRESS',
      label: 'Start progress',
      nextStatus: 'IN_PROGRESS',
      requiresConfirmation: false,
    },
  ],
  VERIFIED: [
    {
      action: 'CLOSE',
      label: 'Close',
      nextStatus: 'CLOSED',
      requiresConfirmation: true,
    },
  ],
  CLOSED: [
    {
      action: 'REOPEN',
      label: 'Reopen Bug',
      nextStatus: 'REOPENED',
      requiresConfirmation: false,
      requiresReason: true,
    },
  ],
}

export function getAllowedBugTransitions(status: BugStatus): BugTransition[] {
  return TRANSITIONS[status]
}

export function getVisibleBugTransitions(
  status: BugStatus,
  actor: BugTransitionActor,
): BugTransition[] {
  const transitions = getAllowedBugTransitions(status)
  if (actor.role === 'ADMIN' || actor.isProjectOwner) {
    return transitions
  }
  if (actor.role === 'QA') {
    return transitions.filter(
      (item) =>
        (status === 'READY_FOR_QA' && (item.nextStatus === 'VERIFIED' || item.nextStatus === 'REOPENED'))
        || (status === 'VERIFIED' && item.nextStatus === 'CLOSED')
        || (status === 'CLOSED' && item.nextStatus === 'REOPENED'),
    )
  }
  if (actor.role === 'DEVELOPER' && actor.isAssignedDeveloper) {
    return transitions.filter(
      (item) =>
        ((status === 'OPEN' || status === 'REOPENED') && item.nextStatus === 'IN_PROGRESS')
        || (status === 'IN_PROGRESS' && item.nextStatus === 'FIXED')
        || (status === 'FIXED' && item.nextStatus === 'READY_FOR_QA'),
    )
  }
  return []
}

export function canAssignDeveloper(
  role: UserRole | undefined,
  project: { ownerId?: number | null } | null,
  userId: string | undefined,
): boolean {
  if (!role || !userId) {
    return false
  }
  if (role === 'ADMIN') {
    return true
  }
  return (
    role === 'PROJECT_MANAGER'
    && project?.ownerId != null
    && String(project.ownerId) === userId
  )
}

export function resolveBugTransition(
  status: BugStatus,
  action: BugTransitionAction,
): BugTransition | null {
  return TRANSITIONS[status].find((item) => item.action === action) ?? null
}
