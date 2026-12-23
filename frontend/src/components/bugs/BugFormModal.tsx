import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { listProjectDevelopers, readMembershipApiError, type Invitee } from '../../services/membershipService'
import {
  BUG_DESCRIPTION_MAX_LENGTH,
  BUG_ENVIRONMENT_MAX_LENGTH,
  BUG_PRIORITIES,
  BUG_SEVERITIES,
  BUG_TITLE_MAX_LENGTH,
  type Bug,
  type BugDraft,
  type BugPriority,
  type BugSeverity,
  type Person,
} from '../../types/bug'
import type { Project } from '../../types/project'
import type { SessionUser } from '../../types/user'
import {
  formatBugPriority,
  formatBugSeverity,
  isBugPriority,
  isBugSeverity,
} from '../../utils/bugDisplay'
import { canAssignDeveloper } from '../../utils/bugLifecycle'
import { Alert } from '../ui/Alert'
import { Button } from '../ui/Button'
import { Modal } from '../ui/Modal'
import { SelectField } from '../ui/SelectField'
import { TextAreaField } from '../ui/TextAreaField'
import { TextField } from '../ui/TextField'
import './BugFormModal.css'

type BugFormModalProps = {
  isOpen: boolean
  title: string
  bug: Bug | null
  initialDraft?: Partial<BugDraft>
  lockProject?: boolean
  projects: Project[]
  people: Person[]
  currentUser: SessionUser | null
  isSubmitting: boolean
  submitError?: string | null
  onClose: () => void
  onSubmit: (draft: BugDraft) => Promise<void>
}

type FormErrors = {
  title?: string
  description?: string
  projectId?: string
  priority?: string
  severity?: string
  assigneeId?: string
  environment?: string
}

export function BugFormModal({
  isOpen,
  title,
  bug,
  initialDraft,
  lockProject = false,
  projects,
  currentUser,
  isSubmitting,
  submitError,
  onClose,
  onSubmit,
}: BugFormModalProps) {
  const [draftTitle, setDraftTitle] = useState('')
  const [description, setDescription] = useState('')
  const [projectId, setProjectId] = useState('')
  const [priority, setPriority] = useState<BugPriority>('MEDIUM')
  const [severity, setSeverity] = useState<BugSeverity>('MAJOR')
  const [assigneeId, setAssigneeId] = useState('')
  const [environment, setEnvironment] = useState('')
  const [errors, setErrors] = useState<FormErrors>({})
  const [developers, setDevelopers] = useState<Invitee[]>([])
  const [developersLoading, setDevelopersLoading] = useState(false)
  const [developersError, setDevelopersError] = useState<string | null>(null)

  const selectedProject = projects.find((item) => item.id === projectId) ?? null
  const canAssign = canAssignDeveloper(currentUser?.role, selectedProject, currentUser?.id)
  const isDeveloperViewer = currentUser?.role === 'DEVELOPER'
  const isQaReporter = currentUser?.role === 'QA'

  useEffect(() => {
    if (!isOpen) {
      return
    }
    setDraftTitle(bug?.title ?? initialDraft?.title ?? '')
    setDescription(bug?.description ?? initialDraft?.description ?? '')
    setProjectId(bug?.projectId ?? initialDraft?.projectId ?? projects[0]?.id ?? '')
    setPriority(bug?.priority ?? initialDraft?.priority ?? 'MEDIUM')
    setSeverity(bug?.severity ?? initialDraft?.severity ?? 'MAJOR')
    setAssigneeId(bug?.assigneeId ?? initialDraft?.assigneeId ?? '')
    setEnvironment(bug?.environment ?? initialDraft?.environment ?? '')
    setErrors({})
    setDevelopersError(null)
  }, [bug, initialDraft, isOpen, projects])

  useEffect(() => {
    if (!isOpen || !canAssign) {
      setDevelopers([])
      setDevelopersLoading(false)
      setDevelopersError(null)
      return
    }
    if (!selectedProject?.databaseId) {
      setDevelopers([])
      setDevelopersLoading(false)
      setDevelopersError(null)
      return
    }
    let cancelled = false
    setDevelopersLoading(true)
    setDevelopersError(null)
    void listProjectDevelopers(selectedProject.databaseId)
      .then((rows) => {
        if (cancelled) {
          return
        }
        setDevelopers(rows)
        setAssigneeId((current) => {
          if (!current) {
            return ''
          }
          return rows.some((person) => String(person.id) === current) ? current : ''
        })
      })
      .catch((error: unknown) => {
        if (!cancelled) {
          setDevelopers([])
          setDevelopersError(readMembershipApiError(error))
        }
      })
      .finally(() => {
        if (!cancelled) {
          setDevelopersLoading(false)
        }
      })
    return () => {
      cancelled = true
    }
  }, [canAssign, isOpen, selectedProject?.databaseId])

  const assigneeStillEligible = useMemo(
    () => !assigneeId || developers.some((person) => String(person.id) === assigneeId),
    [assigneeId, developers],
  )

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const nextAssigneeId = canAssign ? assigneeId : (bug?.assigneeId ?? '')
    const nextErrors = validateBugForm({
      title: draftTitle,
      description,
      projectId,
      priority,
      severity,
      assigneeId: nextAssigneeId,
      environment,
    })
    setErrors(nextErrors)
    if (Object.keys(nextErrors).length > 0) {
      return
    }
    await onSubmit({
      title: draftTitle.trim(),
      description: description.trim(),
      projectId,
      priority,
      severity,
      assigneeId: nextAssigneeId,
      environment: environment.trim(),
    })
  }

  return (
    <Modal title={title} isOpen={isOpen} onClose={onClose} testId="bug-form-modal">
      {submitError ? <Alert>{submitError}</Alert> : null}
      <form className="bug-form" onSubmit={handleSubmit} noValidate>
        <TextField
          id="bug-title"
          label="Title"
          value={draftTitle}
          maxLength={BUG_TITLE_MAX_LENGTH}
          error={errors.title}
          disabled={isSubmitting}
          data-testid="bug-title-input"
          onChange={(event) => setDraftTitle(event.target.value)}
        />
        <TextAreaField
          id="bug-description"
          label="Description"
          value={description}
          maxLength={BUG_DESCRIPTION_MAX_LENGTH}
          error={errors.description}
          disabled={isSubmitting}
          data-testid="bug-description-input"
          onChange={(event) => setDescription(event.target.value)}
        />
        <SelectField
          id="bug-project"
          label="Project"
          value={projectId}
          error={errors.projectId}
          disabled={isSubmitting || lockProject}
          data-testid="bug-project-input"
          options={projects.map((project) => ({ value: project.id, label: project.name }))}
          onChange={(event) => setProjectId(event.target.value)}
        />
        <div className="bug-form__row">
          <SelectField
            id="bug-priority"
            label="Priority"
            value={priority}
            error={errors.priority}
            disabled={isSubmitting}
            data-testid="bug-priority-input"
            options={BUG_PRIORITIES.map((item) => ({
              value: item,
              label: formatBugPriority(item),
            }))}
            onChange={(event) => {
              if (isBugPriority(event.target.value)) {
                setPriority(event.target.value)
              }
            }}
          />
          <SelectField
            id="bug-severity"
            label="Severity"
            value={severity}
            error={errors.severity}
            disabled={isSubmitting}
            data-testid="bug-severity-input"
            options={BUG_SEVERITIES.map((item) => ({
              value: item,
              label: formatBugSeverity(item),
            }))}
            onChange={(event) => {
              if (isBugSeverity(event.target.value)) {
                setSeverity(event.target.value)
              }
            }}
          />
        </div>
        {canAssign ? (
          <>
            <SelectField
              id="bug-assignee"
              label="Assignee"
              value={assigneeId}
              error={errors.assigneeId}
              disabled={isSubmitting || developersLoading || !selectedProject?.databaseId}
              data-testid="bug-assignee-input"
              options={[
                { value: '', label: 'Unassigned' },
                ...developers.map((person) => ({
                  value: String(person.id),
                  label: `${person.fullName} (${person.username})`,
                })),
              ]}
              onChange={(event) => setAssigneeId(event.target.value)}
            />
            {!selectedProject ? (
              <p className="bug-form__hint">Select a project to load eligible developers.</p>
            ) : null}
            {selectedProject && developersLoading ? (
              <p className="bug-form__hint">Loading developers…</p>
            ) : null}
            {developersError ? <Alert>{developersError}</Alert> : null}
            {selectedProject && !developersLoading && !developersError && developers.length === 0 ? (
              <p className="bug-form__hint" data-testid="bug-no-developers">
                No active developers in this project. Invite a developer and wait until they accept the invitation.
              </p>
            ) : null}
            {selectedProject && !developersLoading && assigneeId && !assigneeStillEligible ? (
              <p className="bug-form__hint">
                The previous assignee is no longer eligible for this project. Choose an active developer or leave the bug unassigned.
              </p>
            ) : null}
          </>
        ) : isQaReporter ? (
          <p className="bug-form__hint" data-testid="bug-qa-assignee-hint">
            The project manager assigns a developer after this bug is reported. Create the bug unassigned.
          </p>
        ) : isDeveloperViewer ? (
          <p className="bug-form__hint" data-testid="bug-developer-assignee">
            Assigned developer: {bug?.assigneeName ?? 'Unassigned'}. Developers cannot assign bugs.
          </p>
        ) : (
          <p className="bug-form__hint">
            Only an administrator or the owning project manager can assign a developer.
          </p>
        )}
        <TextField
          id="bug-environment"
          label="Environment"
          value={environment}
          maxLength={BUG_ENVIRONMENT_MAX_LENGTH}
          error={errors.environment}
          disabled={isSubmitting}
          data-testid="bug-environment-input"
          onChange={(event) => setEnvironment(event.target.value)}
        />
        <p className="bug-form__hint">
          Code, reporter, and status cannot be changed from this form. New bugs
          start as OPEN. Use lifecycle actions to change status.
        </p>
        <div className="ui-modal-actions">
          <Button variant="ghost" disabled={isSubmitting} onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" loading={isSubmitting} loadingLabel="Saving…" data-testid="bug-form-submit">
            Save
          </Button>
        </div>
      </form>
    </Modal>
  )
}

function validateBugForm(draft: BugDraft): FormErrors {
  const errors: FormErrors = {}
  if (!draft.title.trim()) {
    errors.title = 'Enter a bug title.'
  } else if (draft.title.trim().length > BUG_TITLE_MAX_LENGTH) {
    errors.title = `Title must be ${BUG_TITLE_MAX_LENGTH} characters or fewer.`
  }
  if (!draft.description.trim()) {
    errors.description = 'Enter a description.'
  } else if (draft.description.trim().length > BUG_DESCRIPTION_MAX_LENGTH) {
    errors.description = `Description must be ${BUG_DESCRIPTION_MAX_LENGTH} characters or fewer.`
  }
  if (!draft.projectId) {
    errors.projectId = 'Select a project.'
  }
  if (!isBugPriority(draft.priority)) {
    errors.priority = 'Select a valid priority.'
  }
  if (!isBugSeverity(draft.severity)) {
    errors.severity = 'Select a valid severity.'
  }
  if (draft.environment.trim().length > BUG_ENVIRONMENT_MAX_LENGTH) {
    errors.environment = `Environment must be ${BUG_ENVIRONMENT_MAX_LENGTH} characters or fewer.`
  }
  return errors
}
