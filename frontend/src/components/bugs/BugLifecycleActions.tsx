import { useState, type FormEvent } from 'react'
import type { Bug, BugTransitionAction } from '../../types/bug'
import type { UserRole } from '../../types/user'
import {
  getVisibleBugTransitions,
  type BugTransition,
} from '../../utils/bugLifecycle'
import { Button } from '../ui/Button'
import { ConfirmDialog } from '../ui/ConfirmDialog'
import { Modal } from '../ui/Modal'
import { TextAreaField } from '../ui/TextAreaField'
import './BugLifecycleActions.css'

type BugLifecycleActionsProps = {
  bug: Bug
  role: UserRole | undefined
  isProjectOwner: boolean
  isAssignedDeveloper: boolean
  isBusy: boolean
  onTransition: (action: BugTransitionAction, reason?: string) => Promise<void>
}

export function BugLifecycleActions({
  bug,
  role,
  isProjectOwner,
  isAssignedDeveloper,
  isBusy,
  onTransition,
}: BugLifecycleActionsProps) {
  const transitions = role
    ? getVisibleBugTransitions(bug.status, {
        role,
        isProjectOwner,
        isAssignedDeveloper,
      })
    : []
  const [pending, setPending] = useState<BugTransition | null>(null)
  const [reopenTarget, setReopenTarget] = useState<BugTransition | null>(null)
  const [reopenReason, setReopenReason] = useState('')
  const [reopenError, setReopenError] = useState<string | null>(null)

  if (transitions.length === 0) {
    return (
      <p className="bug-lifecycle__empty">
        No lifecycle actions are available for your role and this bug status.
      </p>
    )
  }

  return (
    <div className="bug-lifecycle" data-testid="bug-lifecycle">
      {transitions.map((transition) => (
        <Button
          key={transition.action}
          variant={transition.action === 'REOPEN' || transition.action === 'CLOSE' ? 'danger' : 'primary'}
          disabled={isBusy}
          data-testid={`bug-transition-${transition.action}`}
          onClick={() => {
            if (transition.requiresReason) {
              setReopenReason('')
              setReopenError(null)
              setReopenTarget(transition)
              return
            }
            if (transition.requiresConfirmation) {
              setPending(transition)
              return
            }
            void onTransition(transition.action)
          }}
        >
          {transition.label}
        </Button>
      ))}
      <ConfirmDialog
        isOpen={Boolean(pending)}
        title="Change status"
        message={
          pending
            ? `Change this bug from ${bug.status.replaceAll('_', ' ')} to ${pending.nextStatus.replaceAll('_', ' ')}?`
            : ''
        }
        confirmLabel={pending?.label ?? 'Confirm'}
        confirmVariant={pending?.action === 'CLOSE' || pending?.action === 'REOPEN' ? 'danger' : 'primary'}
        loadingLabel="Updating…"
        isBusy={isBusy}
        testId="bug-transition-confirm"
        onCancel={() => setPending(null)}
        onConfirm={() => {
          if (!pending) {
            return
          }
          const action = pending.action
          setPending(null)
          void onTransition(action)
        }}
      />
      <Modal
        title="Reopen Bug"
        isOpen={Boolean(reopenTarget)}
        onClose={() => {
          if (!isBusy) {
            setReopenTarget(null)
          }
        }}
        testId="bug-reopen-modal"
      >
        <form
          className="bug-reopen-form"
          onSubmit={(event: FormEvent<HTMLFormElement>) => {
            event.preventDefault()
            const trimmed = reopenReason.trim()
            if (!trimmed) {
              setReopenError('Enter a reason for reopening this bug.')
              return
            }
            const action = reopenTarget?.action
            if (!action) {
              return
            }
            setReopenTarget(null)
            void onTransition(action, trimmed)
          }}
        >
          <p className="bug-lifecycle__empty">
            Explain why this closed defect should be reopened. The existing bug
            code, comments, and history are kept.
          </p>
          <TextAreaField
            id="bug-reopen-reason"
            label="Reopening reason"
            value={reopenReason}
            maxLength={1000}
            error={reopenError ?? undefined}
            disabled={isBusy}
            data-testid="bug-reopen-reason"
            onChange={(event) => {
              setReopenReason(event.target.value)
              if (reopenError) {
                setReopenError(null)
              }
            }}
          />
          <div className="ui-modal-actions">
            <Button variant="ghost" disabled={isBusy} onClick={() => setReopenTarget(null)}>
              Cancel
            </Button>
            <Button
              type="submit"
              variant="danger"
              loading={isBusy}
              loadingLabel="Reopening…"
              data-testid="bug-reopen-submit"
            >
              Reopen Bug
            </Button>
          </div>
        </form>
      </Modal>
    </div>
  )
}
