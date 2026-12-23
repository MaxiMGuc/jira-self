import { useCallback, useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { ChangeRoleModal } from '../components/users/ChangeRoleModal'
import { UserRoleBadge, UserStatusBadge } from '../components/users/UserBadges'
import { Alert } from '../components/ui/Alert'
import { Button } from '../components/ui/Button'
import { ConfirmDialog } from '../components/ui/ConfirmDialog'
import { usePageTitle } from '../hooks/usePageTitle'
import type { Membership } from '../services/membershipService'
import {
  changeUserRole,
  getUserById,
  listUserMemberships,
  readUserApiError,
  setUserStatus,
} from '../services/userService'
import type { User, UserRole } from '../types/user'
import { formatIsoDateTime } from '../utils/bugDisplay'
import { projectDetailsPath, ROUTE_PATHS } from '../utils/routes'
import { formatUserRole } from '../utils/userDisplay'
import './UserDetailsPage.css'

export function UserDetailsPage() {
  const { id } = useParams()
  const { user: currentUser } = useAuth()
  const [user, setUser] = useState<User | null>(null)
  const [memberships, setMemberships] = useState<Membership[]>([])
  const [isLoading, setIsLoading] = useState(true)
  const [notFound, setNotFound] = useState(false)
  const [forbidden, setForbidden] = useState(false)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [isChangingRole, setIsChangingRole] = useState(false)
  const [isSavingRole, setIsSavingRole] = useState(false)
  const [isUpdatingStatus, setIsUpdatingStatus] = useState(false)
  const [confirmDeactivate, setConfirmDeactivate] = useState(false)
  const [actionError, setActionError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  usePageTitle(user?.username ?? 'User')

  const load = useCallback(async () => {
    if (!id) {
      setNotFound(true)
      setIsLoading(false)
      return
    }
    setIsLoading(true)
    setLoadError(null)
    setForbidden(false)
    try {
      const [nextUser, nextMemberships] = await Promise.all([getUserById(id), listUserMemberships(id)])
      if (!nextUser) {
        setUser(null)
        setMemberships([])
        setNotFound(true)
        return
      }
      setUser(nextUser)
      setMemberships(nextMemberships)
      setNotFound(false)
    } catch (error) {
      setUser(null)
      setMemberships([])
      const message = readUserApiError(error)
      if (message.includes('administrative user directory')) {
        setForbidden(true)
      } else {
        setLoadError(message)
      }
    } finally {
      setIsLoading(false)
    }
  }, [id])

  useEffect(() => {
    void load()
  }, [load])

  async function handleChangeRole(role: UserRole) {
    if (!user) {
      return
    }
    setIsSavingRole(true)
    setActionError(null)
    try {
      await changeUserRole(user.id, role)
      setIsChangingRole(false)
      setNotice(`Role is now ${formatUserRole(role)}.`)
      await load()
    } catch (error) {
      setActionError(readUserApiError(error))
    } finally {
      setIsSavingRole(false)
    }
  }

  async function handleActivate() {
    if (!user) {
      return
    }
    setIsUpdatingStatus(true)
    setActionError(null)
    try {
      await setUserStatus(user.id, 'ACTIVE')
      setNotice(`${user.username} is active.`)
      await load()
    } catch (error) {
      setActionError(readUserApiError(error))
    } finally {
      setIsUpdatingStatus(false)
    }
  }

  async function handleDeactivate() {
    if (!user) {
      return
    }
    setIsUpdatingStatus(true)
    setActionError(null)
    try {
      await setUserStatus(user.id, 'INACTIVE')
      setConfirmDeactivate(false)
      setNotice(`${user.username} is inactive and cannot sign in.`)
      await load()
    } catch (error) {
      setActionError(readUserApiError(error))
    } finally {
      setIsUpdatingStatus(false)
    }
  }

  if (isLoading) {
    return <p className="usr-details__state">Loading user…</p>
  }

  if (forbidden) {
    return (
      <section data-testid="user-forbidden">
        <h1 className="usr-details__title">Access denied</h1>
        <p className="usr-details__state">Ordinary accounts cannot open the administrative user directory.</p>
        <Link to={ROUTE_PATHS.dashboard}>Back to dashboard</Link>
      </section>
    )
  }

  if (loadError) {
    return (
      <section>
        <h1 className="usr-details__title">Unable to load user</h1>
        <Alert>{loadError}</Alert>
        <Link to={ROUTE_PATHS.users}>Back to users</Link>
      </section>
    )
  }

  if (notFound || !user) {
    return (
      <section data-testid="user-not-found">
        <h1 className="usr-details__title">User not found</h1>
        <p className="usr-details__state">This user was not found in PostgreSQL.</p>
        <p>
          <Link to={ROUTE_PATHS.users}>Back to users</Link>
        </p>
      </section>
    )
  }

  const isSelf = currentUser?.id === user.id
  const activeMemberships = memberships.filter((item) => item.status === 'ACTIVE')
  const pendingMemberships = memberships.filter((item) => item.status === 'PENDING')

  return (
    <section className="usr-details" data-testid="user-details">
      <p className="usr-details__crumb">
        <Link to={ROUTE_PATHS.users}>Users</Link>
        {' / '}
        {user.username}
      </p>
      <header className="usr-details__header">
        <div>
          <p className="usr-details__id">{user.username}</p>
          <h1 className="usr-details__title">{user.fullName}</h1>
          <div className="usr-details__badges">
            <UserRoleBadge role={user.role} />
            <UserStatusBadge status={user.status} />
          </div>
        </div>
        <div className="usr-details__actions">
          {isSelf ? null : (
            <Button
              variant="ghost"
              data-testid="change-role-details"
              onClick={() => {
                setActionError(null)
                setNotice(null)
                setIsChangingRole(true)
              }}
            >
              Change role
            </Button>
          )}
          {user.status === 'ACTIVE' ? (
            <Button
              variant="danger"
              disabled={isUpdatingStatus || isSelf}
              data-testid="deactivate-user-details"
              onClick={() => {
                setNotice(null)
                setConfirmDeactivate(true)
              }}
            >
              Deactivate
            </Button>
          ) : (
            <Button
              variant="primary"
              disabled={isUpdatingStatus}
              loading={isUpdatingStatus}
              loadingLabel="Activating…"
              data-testid="activate-user-details"
              onClick={() => {
                setNotice(null)
                void handleActivate()
              }}
            >
              Activate
            </Button>
          )}
        </div>
      </header>
      {notice && !actionError ? <Alert tone="success" testId="user-details-notice">{notice}</Alert> : null}
      {actionError && !isChangingRole ? <Alert testId="user-details-error">{actionError}</Alert> : null}

      <dl className="usr-details__meta">
        <div>
          <dt>Username</dt>
          <dd>{user.username}</dd>
        </div>
        <div>
          <dt>Email</dt>
          <dd>{user.email}</dd>
        </div>
        <div>
          <dt>Created</dt>
          <dd>{formatIsoDateTime(user.createdAt)}</dd>
        </div>
        <div>
          <dt>Updated</dt>
          <dd>{user.updatedAt ? formatIsoDateTime(user.updatedAt) : '—'}</dd>
        </div>
        <div>
          <dt>Account status</dt>
          <dd>
            <UserStatusBadge status={user.status} />
          </dd>
        </div>
      </dl>

      <section className="usr-assignments" data-testid="user-assignments">
        <h2>Active projects</h2>
        {activeMemberships.length === 0 ? (
          <p className="usr-details__hint">This account is not an ACTIVE member of any project.</p>
        ) : (
          <ul className="usr-assignment-list">
            {activeMemberships.map((item) => (
              <li key={item.id}>
                {item.projectCode ? (
                  <Link to={projectDetailsPath(item.projectCode)}>
                    {item.projectCode} — {item.projectName}
                  </Link>
                ) : (
                  <span>{item.projectName}</span>
                )}
              </li>
            ))}
          </ul>
        )}
        <h2>Pending invitations</h2>
        {pendingMemberships.length === 0 ? (
          <p className="usr-details__hint">No pending project invitations.</p>
        ) : (
          <ul className="usr-assignment-list">
            {pendingMemberships.map((item) => (
              <li key={item.id}>
                {item.projectName} (pending)
              </li>
            ))}
          </ul>
        )}
      </section>

      <ChangeRoleModal
        isOpen={isChangingRole}
        user={user}
        isSubmitting={isSavingRole}
        submitError={actionError}
        onClose={() => setIsChangingRole(false)}
        onSubmit={handleChangeRole}
      />
      <ConfirmDialog
        isOpen={confirmDeactivate}
        title="Deactivate user"
        message={`Deactivate “${user.username}”? The account will not be able to sign in. The last active administrator cannot be deactivated.`}
        confirmLabel="Deactivate"
        loadingLabel="Deactivating…"
        isBusy={isUpdatingStatus}
        testId="deactivate-user-details-confirm"
        onCancel={() => setConfirmDeactivate(false)}
        onConfirm={() => {
          void handleDeactivate()
        }}
      />
    </section>
  )
}
