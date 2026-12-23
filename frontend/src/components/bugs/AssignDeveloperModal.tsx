import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { listProjectDevelopers, readMembershipApiError, type Invitee } from '../../services/membershipService'
import type { Bug } from '../../types/bug'
import { Alert } from '../ui/Alert'
import { Button } from '../ui/Button'
import { Modal } from '../ui/Modal'
import { SelectField } from '../ui/SelectField'
import { TextField } from '../ui/TextField'
import './BugFormModal.css'

type AssignDeveloperModalProps = {
  isOpen: boolean
  bug: Bug
  projectName: string
  projectDatabaseId: number | undefined
  isSubmitting: boolean
  submitError?: string | null
  onClose: () => void
  onAssign: (assigneeId: number | null) => Promise<void>
}

export function AssignDeveloperModal({
  isOpen,
  bug,
  projectName,
  projectDatabaseId,
  isSubmitting,
  submitError,
  onClose,
  onAssign,
}: AssignDeveloperModalProps) {
  const [developers, setDevelopers] = useState<Invitee[]>([])
  const [isLoading, setIsLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [query, setQuery] = useState('')
  const [selectedId, setSelectedId] = useState(bug.assigneeId)

  useEffect(() => {
    if (!isOpen) {
      return
    }
    setSelectedId(bug.assigneeId)
    setQuery('')
    setLoadError(null)
    if (!projectDatabaseId) {
      setDevelopers([])
      setLoadError('This bug is not linked to a database project.')
      return
    }
    let cancelled = false
    setIsLoading(true)
    void listProjectDevelopers(projectDatabaseId)
      .then((rows) => {
        if (!cancelled) {
          setDevelopers(rows)
        }
      })
      .catch((error: unknown) => {
        if (!cancelled) {
          setDevelopers([])
          setLoadError(readMembershipApiError(error))
        }
      })
      .finally(() => {
        if (!cancelled) {
          setIsLoading(false)
        }
      })
    return () => {
      cancelled = true
    }
  }, [bug.assigneeId, isOpen, projectDatabaseId])

  const filtered = useMemo(() => {
    const needle = query.trim().toLowerCase()
    if (!needle) {
      return developers
    }
    return developers.filter((person) => {
      const haystack = `${person.fullName} ${person.username} ${person.email}`.toLowerCase()
      return haystack.includes(needle)
    })
  }, [developers, query])

  const selected = developers.find((person) => String(person.id) === selectedId) ?? null

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const nextId = selectedId.trim() ? Number(selectedId) : null
    if (nextId != null && (!Number.isInteger(nextId) || nextId <= 0)) {
      return
    }
    await onAssign(nextId)
  }

  return (
    <Modal title="Assign Developer" isOpen={isOpen} onClose={onClose} testId="assign-developer-modal">
      <form className="bug-form" onSubmit={handleSubmit}>
        <dl className="bug-assign-meta">
          <div>
            <dt>Bug</dt>
            <dd>
              {bug.id} · {bug.title}
            </dd>
          </div>
          <div>
            <dt>Project</dt>
            <dd>{projectName}</dd>
          </div>
        </dl>
        {submitError ? <Alert>{submitError}</Alert> : null}
        {loadError ? <Alert>{loadError}</Alert> : null}
        {isLoading ? <p className="bug-form__hint">Loading developers…</p> : null}
        {!isLoading && !loadError && developers.length === 0 ? (
          <p className="bug-form__hint" data-testid="assign-no-developers">
            No active developers in this project. Invite a developer and wait until they accept the invitation.
          </p>
        ) : null}
        {!isLoading && developers.length > 0 ? (
          <>
            <TextField
              id="assign-developer-search"
              label="Search"
              placeholder="Search by name, username, or email"
              value={query}
              disabled={isSubmitting}
              data-testid="assign-developer-search"
              onChange={(event) => setQuery(event.target.value)}
            />
            <SelectField
              id="assign-developer"
              label="Developer"
              value={selectedId}
              disabled={isSubmitting}
              data-testid="assign-developer-select"
              options={[
                { value: '', label: 'Unassigned' },
                ...filtered.map((person) => ({
                  value: String(person.id),
                  label: `${person.fullName} (${person.username} · ${person.email})`,
                })),
              ]}
              onChange={(event) => setSelectedId(event.target.value)}
            />
            {selected ? (
              <p className="bug-form__hint" data-testid="assign-developer-selected">
                Selected: {selected.fullName} · {selected.username} · {selected.email}
              </p>
            ) : (
              <p className="bug-form__hint">The bug will be saved as unassigned.</p>
            )}
          </>
        ) : null}
        <div className="ui-modal-actions">
          <Button variant="ghost" disabled={isSubmitting} onClick={onClose}>
            Cancel
          </Button>
          <Button
            type="submit"
            loading={isSubmitting}
            loadingLabel="Saving…"
            disabled={isLoading || Boolean(loadError)}
            data-testid="assign-developer-submit"
          >
            {selectedId ? 'Assign Developer' : 'Unassign'}
          </Button>
        </div>
      </form>
    </Modal>
  )
}
