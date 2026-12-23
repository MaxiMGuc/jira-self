import { useCallback, useEffect, useState } from 'react'
import { useAuth } from '../../auth/AuthContext'
import { Alert } from '../ui/Alert'
import { Button } from '../ui/Button'
import { TextField } from '../ui/TextField'
import {
  cancelInvitation,
  inviteMember,
  listMembers,
  readMembershipApiError,
  removeMember,
  searchInvitees,
  type Invitee,
  type Membership,
} from '../../services/membershipService'
import type { Project } from '../../types/project'
import { canManageProject } from '../../utils/projectAccess'

type ProjectTeamPanelProps = {
  project: Project
  onTeamChange?: () => void
}

export function ProjectTeamPanel({ project, onTeamChange }: ProjectTeamPanelProps) {
  const { user } = useAuth()
  const canManage = canManageProject(user?.role, project.ownerId, user?.id)
  const [members, setMembers] = useState<Membership[]>([])
  const [query, setQuery] = useState('')
  const [results, setResults] = useState<Invitee[]>([])
  const [error, setError] = useState<string | null>(null)
  const [isLoading, setIsLoading] = useState(true)

  const reload = useCallback(async () => {
    if (!project.databaseId) {
      return
    }
    setIsLoading(true)
    setError(null)
    try {
      setMembers(await listMembers(project.databaseId))
    } catch (loadError) {
      setError(readMembershipApiError(loadError))
    } finally {
      setIsLoading(false)
    }
  }, [project.databaseId])

  useEffect(() => {
    void reload()
  }, [reload])

  async function handleSearch() {
    setError(null)
    try {
      setResults(await searchInvitees(query))
    } catch (searchError) {
      setError(readMembershipApiError(searchError))
    }
  }

  async function handleInvite(userId: number) {
    if (!project.databaseId) {
      return
    }
    setError(null)
    try {
      await inviteMember(project.databaseId, userId)
      setResults([])
      setQuery('')
      await reload()
      onTeamChange?.()
    } catch (inviteError) {
      setError(readMembershipApiError(inviteError))
    }
  }

  async function handleCancel(membership: Membership) {
    if (!project.databaseId) {
      return
    }
    setError(null)
    try {
      await cancelInvitation(project.databaseId, membership.id)
      await reload()
      onTeamChange?.()
    } catch (cancelError) {
      setError(readMembershipApiError(cancelError))
    }
  }

  async function handleRemove(membership: Membership) {
    if (!project.databaseId) {
      return
    }
    setError(null)
    try {
      await removeMember(project.databaseId, membership.userId)
      await reload()
      onTeamChange?.()
    } catch (removeError) {
      setError(readMembershipApiError(removeError))
    }
  }

  return (
    <section className="project-details__related" data-testid="project-team">
      <h2 className="project-details__related-title">Team</h2>
      <p className="project-details__related-copy">
        QA and developers join after they accept an invitation. Pending invitations do not grant project access.
      </p>
      {error ? <Alert>{error}</Alert> : null}
      {canManage ? (
        <div className="project-team__invite">
          <TextField
            id="team-search"
            label="Invite by name, username, or email"
            value={query}
            data-testid="team-search"
            onChange={(event) => setQuery(event.target.value)}
          />
          <Button data-testid="team-search-button" onClick={() => void handleSearch()}>
            Search
          </Button>
        </div>
      ) : null}
      {results.length > 0 ? (
        <ul data-testid="team-search-results">
          {results.map((item) => (
            <li key={item.id}>
              {item.fullName} · {item.username} · {item.email} · {item.role}{' '}
              <Button variant="ghost" onClick={() => void handleInvite(item.id)}>
                Invite
              </Button>
            </li>
          ))}
        </ul>
      ) : null}
      {isLoading ? <p>Loading team…</p> : null}
      {!isLoading && members.length === 0 ? <p data-testid="team-empty">No invitations yet.</p> : null}
      {members.length > 0 ? (
        <table className="usr-table" data-testid="team-table">
          <thead>
            <tr>
              <th>Member</th>
              <th>Role</th>
              <th>Status</th>
              <th>Invited by</th>
              {canManage ? <th>Actions</th> : null}
            </tr>
          </thead>
          <tbody>
            {members.map((member) => (
              <tr key={member.id}>
                <td>
                  {member.fullName} ({member.username})
                </td>
                <td>{member.role}</td>
                <td>{member.status}</td>
                <td>{member.invitedByName}</td>
                {canManage ? (
                  <td>
                    {member.status === 'PENDING' ? (
                      <Button variant="ghost" onClick={() => void handleCancel(member)}>
                        Cancel
                      </Button>
                    ) : (
                      <Button variant="danger" onClick={() => void handleRemove(member)}>
                        Remove
                      </Button>
                    )}
                  </td>
                ) : null}
              </tr>
            ))}
          </tbody>
        </table>
      ) : null}
    </section>
  )
}
