import { useCallback, useEffect, useState } from 'react'
import { Alert } from '../components/ui/Alert'
import { Button } from '../components/ui/Button'
import { usePageTitle } from '../hooks/usePageTitle'
import {
  acceptInvitation,
  declineInvitation,
  listMyInvitations,
  readMembershipApiError,
  type Membership,
} from '../services/membershipService'
import './UsersPage.css'

export function InvitationsPage() {
  usePageTitle('Invitations')
  const [items, setItems] = useState<Membership[]>([])
  const [isLoading, setIsLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<number | null>(null)

  const reload = useCallback(async () => {
    setIsLoading(true)
    setError(null)
    try {
      setItems(await listMyInvitations())
    } catch (loadError) {
      setError(readMembershipApiError(loadError))
    } finally {
      setIsLoading(false)
    }
  }, [])

  useEffect(() => {
    void reload()
  }, [reload])

  async function respond(id: number, action: 'accept' | 'decline') {
    setBusyId(id)
    setError(null)
    try {
      if (action === 'accept') {
        await acceptInvitation(id)
      } else {
        await declineInvitation(id)
      }
      await reload()
    } catch (respondError) {
      setError(readMembershipApiError(respondError))
    } finally {
      setBusyId(null)
    }
  }

  return (
    <section className="usr-page" data-testid="invitations-page">
      <header className="usr-page__header">
        <div>
          <h1 className="usr-page__title">Invitations</h1>
          <p className="usr-page__subtitle">Accept or decline project invitations sent to your account.</p>
        </div>
      </header>
      {error ? <Alert>{error}</Alert> : null}
      {isLoading ? <p className="usr-page__state">Loading invitations…</p> : null}
      {!isLoading && items.length === 0 ? (
        <p className="usr-page__state" data-testid="invitations-empty">
          You have no pending invitations.
        </p>
      ) : null}
      {items.length > 0 ? (
        <div className="usr-table-wrap">
          <table className="usr-table" data-testid="invitations-table">
            <thead>
              <tr>
                <th>Project</th>
                <th>Invited by</th>
                <th>Status</th>
                <th>Actions</th>
              </tr>
            </thead>
            <tbody>
              {items.map((item) => (
                <tr key={item.id}>
                  <td>{item.projectName}</td>
                  <td>{item.invitedByName}</td>
                  <td>{item.status}</td>
                  <td>
                    <Button
                      disabled={busyId === item.id}
                      data-testid={`accept-invite-${item.id}`}
                      onClick={() => void respond(item.id, 'accept')}
                    >
                      Accept
                    </Button>{' '}
                    <Button
                      variant="ghost"
                      disabled={busyId === item.id}
                      data-testid={`decline-invite-${item.id}`}
                      onClick={() => void respond(item.id, 'decline')}
                    >
                      Decline
                    </Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : null}
    </section>
  )
}
