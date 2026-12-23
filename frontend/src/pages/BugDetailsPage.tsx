import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link, useParams } from 'react-router-dom'
import { AssignDeveloperModal } from '../components/bugs/AssignDeveloperModal'
import { BugPriorityBadge, BugSeverityBadge, BugStatusBadge } from '../components/bugs/BugBadges'
import { BugFormModal } from '../components/bugs/BugFormModal'
import { BugLifecycleActions } from '../components/bugs/BugLifecycleActions'
import { Alert } from '../components/ui/Alert'
import { Button } from '../components/ui/Button'
import { TextAreaField } from '../components/ui/TextAreaField'
import {
  assignBackendBugDeveloper,
  createBackendBugComment,
  formatBugHistoryMessage,
  getBackendBugByCode,
  listBackendBugComments,
  listBugHistory,
  readBugApiError,
  transitionBackendBugStatus,
  updateBackendBug,
  type BugHistoryItem,
} from '../services/backendBugService'
import { listProjects } from '../services/projectService'
import { useAuth } from '../auth/AuthContext'
import { usePageTitle } from '../hooks/usePageTitle'
import {
  BUG_COMMENT_MAX_LENGTH,
  type Bug,
  type BugComment,
  type BugDraft,
  type BugTransitionAction,
  type Person,
} from '../types/bug'
import type { Project } from '../types/project'
import { formatIsoDateTime } from '../utils/bugDisplay'
import { formatIsoDate } from '../utils/projectDisplay'
import { canAssignDeveloper, resolveBugTransition } from '../utils/bugLifecycle'
import { projectDetailsPath, ROUTE_PATHS } from '../utils/routes'
import './BugDetailsPage.css'

export function BugDetailsPage() {
  const { user } = useAuth()
  const { id } = useParams()
  const [bug, setBug] = useState<Bug | null>(null)
  const [project, setProject] = useState<Project | null>(null)
  const [projects, setProjects] = useState<Project[]>([])
  const [people, setPeople] = useState<Person[]>([])
  const [comments, setComments] = useState<BugComment[]>([])
  const [history, setHistory] = useState<BugHistoryItem[]>([])
  const [isLoading, setIsLoading] = useState(true)
  const [notFound, setNotFound] = useState(false)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [isEditing, setIsEditing] = useState(false)
  const [isAssignOpen, setIsAssignOpen] = useState(false)
  const [isAssigning, setIsAssigning] = useState(false)
  const [assignSuccess, setAssignSuccess] = useState<string | null>(null)
  const [isSaving, setIsSaving] = useState(false)
  const [isTransitioning, setIsTransitioning] = useState(false)
  const [actionError, setActionError] = useState<string | null>(null)
  const [commentsLoading, setCommentsLoading] = useState(false)
  const [commentsError, setCommentsError] = useState<string | null>(null)
  const [commentBody, setCommentBody] = useState('')
  const [commentFieldError, setCommentFieldError] = useState<string | null>(null)
  const [isSubmittingComment, setIsSubmittingComment] = useState(false)

  usePageTitle(bug?.id ?? 'Bug')

  const load = useCallback(async (options?: { silent?: boolean }) => {
    if (!id) {
      setNotFound(true)
      setIsLoading(false)
      return
    }
    if (!options?.silent) {
      setIsLoading(true)
    }
    setLoadError(null)
    setNotFound(false)
    try {
      const nextProjects = await listProjects()
      const nextBug = await getBackendBugByCode(id, nextProjects)
      if (!nextBug) {
        setBug(null)
        setProject(null)
        setProjects([])
        setPeople([])
        setComments([])
        setNotFound(true)
        return
      }
      setBug(nextBug)
      setProjects(nextProjects)
      setPeople([])
      setProject(nextProjects.find((item) => item.id === nextBug.projectId) ?? null)
      try {
        setHistory(await listBugHistory(nextBug.id))
      } catch {
        setHistory([])
      }
      await loadComments(id)
    } catch (error) {
      setBug(null)
      setComments([])
      setLoadError(readBugApiError(error))
    } finally {
      setIsLoading(false)
    }
  }, [id])

  useEffect(() => {
    void load()
  }, [load])

  async function handleSave(draft: BugDraft) {
    if (!bug) {
      return
    }
    setIsSaving(true)
    setActionError(null)
    try {
      const updated = await updateBackendBug(bug.id, draft, projects)
      setBug(updated)
      setProject(projects.find((item) => item.id === updated.projectId) ?? null)
      setIsEditing(false)
      await load({ silent: true })
    } catch (error) {
      setActionError(readBugApiError(error))
    } finally {
      setIsSaving(false)
    }
  }

  async function loadComments(code: string) {
    setCommentsLoading(true)
    setCommentsError(null)
    try {
      const nextComments = await listBackendBugComments(code)
      setComments(nextComments)
    } catch (error) {
      setComments([])
      setCommentsError(readBugApiError(error))
    } finally {
      setCommentsLoading(false)
    }
  }

  async function handleAddComment(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!bug || isSubmittingComment) {
      return
    }
    const trimmed = commentBody.trim()
    if (!trimmed) {
      setCommentFieldError('Enter a comment.')
      return
    }
    if (trimmed.length > BUG_COMMENT_MAX_LENGTH) {
      setCommentFieldError(`Comment must be ${BUG_COMMENT_MAX_LENGTH} characters or fewer.`)
      return
    }
    setIsSubmittingComment(true)
    setCommentFieldError(null)
    setCommentsError(null)
    try {
      await createBackendBugComment(bug.id, trimmed)
      setCommentBody('')
      await loadComments(bug.id)
    } catch (error) {
      setCommentsError(readBugApiError(error))
    } finally {
      setIsSubmittingComment(false)
    }
  }

  async function handleAssign(assigneeId: number | null) {
    if (!bug) {
      return
    }
    setIsAssigning(true)
    setActionError(null)
    setAssignSuccess(null)
    try {
      const updated = await assignBackendBugDeveloper(bug.id, assigneeId, projects)
      setBug(updated)
      setIsAssignOpen(false)
      setAssignSuccess(
        updated.assigneeName
          ? `${updated.assigneeName} was assigned to this bug.`
          : 'The developer assignment was cleared.',
      )
      try {
        setHistory(await listBugHistory(updated.id))
      } catch {
        /* keep existing history if refresh fails */
      }
    } catch (error) {
      setActionError(readBugApiError(error))
    } finally {
      setIsAssigning(false)
    }
  }

  async function handleTransition(action: BugTransitionAction, reason?: string) {
    if (!bug) {
      return
    }
    const transition = resolveBugTransition(bug.status, action)
    if (!transition) {
      setActionError('This status change is not allowed for the current bug state.')
      return
    }
    setIsTransitioning(true)
    setActionError(null)
    try {
      const updated = await transitionBackendBugStatus(bug.id, transition.nextStatus, projects, reason)
      setBug(updated)
      await load({ silent: true })
    } catch (error) {
      setActionError(readBugApiError(error))
      await load({ silent: true })
    } finally {
      setIsTransitioning(false)
    }
  }

  if (isLoading) {
    return <p className="bug-details__state">Loading bug…</p>
  }

  if (loadError) {
    return (
      <section data-testid="bug-load-error">
        <h1 className="bug-details__title">Unable to load bug</h1>
        <Alert>{loadError}</Alert>
        <p>
          <Link to={ROUTE_PATHS.bugs}>Back to bugs</Link>
        </p>
      </section>
    )
  }

  if (notFound || !bug) {
    return (
      <section data-testid="bug-not-found">
        <h1 className="bug-details__title">Bug not found</h1>
        <p className="bug-details__state">This bug does not exist in the database.</p>
        <p>
          <Link to={ROUTE_PATHS.bugs}>Back to bugs</Link>
        </p>
      </section>
    )
  }

  const assigneeName = bug.assigneeName ?? (bug.assigneeId ? `User ${bug.assigneeId}` : 'Unassigned')
  const reporterName = bug.reporterName ?? `User ${bug.reporterId}`
  const projectOwnerId = bug.projectOwnerId ?? project?.ownerId ?? null
  const canAssign = canAssignDeveloper(user?.role, { ownerId: projectOwnerId }, user?.id)
  const isProjectOwner = Boolean(user && projectOwnerId != null && String(projectOwnerId) === user.id)

  return (
    <section className="bug-details" data-testid="bug-details">
      <p className="bug-details__crumb">
        <Link to={ROUTE_PATHS.bugs}>Bugs</Link>
        {' / '}
        {bug.id}
      </p>
      <header className="bug-details__header">
        <div>
          <p className="bug-details__id">{bug.id}</p>
          <h1 className="bug-details__title">{bug.title}</h1>
          <p className="bug-details__description">{bug.description}</p>
        </div>
        <div className="bug-details__actions">
          {canAssign ? (
            <Button
              data-testid="assign-developer"
              disabled={isSaving || isTransitioning || isAssigning}
              onClick={() => {
                setActionError(null)
                setAssignSuccess(null)
                setIsAssignOpen(true)
              }}
            >
              {bug.assigneeId ? 'Change Assignee' : 'Assign Developer'}
            </Button>
          ) : null}
          <Button
            variant="ghost"
            data-testid="edit-bug-details"
            disabled={isSaving || isTransitioning || isAssigning}
            onClick={() => {
              setActionError(null)
              setIsEditing(true)
            }}
          >
            Edit
          </Button>
        </div>
      </header>
      {assignSuccess && !isAssignOpen ? (
        <Alert tone="success" testId="bug-assign-success">
          {assignSuccess}
        </Alert>
      ) : null}
      {actionError && !isEditing && !isAssignOpen ? <Alert testId="bug-details-error">{actionError}</Alert> : null}

      <dl className="bug-details__meta">
        <div>
          <dt>Status</dt>
          <dd>
            <BugStatusBadge status={bug.status} />
          </dd>
        </div>
        <div>
          <dt>Priority</dt>
          <dd>
            <BugPriorityBadge priority={bug.priority} />
          </dd>
        </div>
        <div>
          <dt>Severity</dt>
          <dd>
            <BugSeverityBadge severity={bug.severity} />
          </dd>
        </div>
        <div>
          <dt>Project</dt>
          <dd>
            {project ? (
              <Link to={projectDetailsPath(project.id)}>{project.name}</Link>
            ) : (
              `Missing project (id ${bug.projectDatabaseId ?? 'unknown'})`
            )}
          </dd>
        </div>
        <div>
          <dt>Assignee</dt>
          <dd data-testid="bug-assignee-value">{assigneeName}</dd>
        </div>
        <div>
          <dt>Reporter</dt>
          <dd>{reporterName}</dd>
        </div>
        <div>
          <dt>Environment</dt>
          <dd>{bug.environment || 'Not specified'}</dd>
        </div>
        <div>
          <dt>Created</dt>
          <dd>{formatIsoDate(bug.createdAt)}</dd>
        </div>
        <div>
          <dt>Updated</dt>
          <dd>{formatIsoDate(bug.updatedAt)}</dd>
        </div>
      </dl>

      <section className="bug-details__section">
        <h2>Change status</h2>
        <p className="bug-details__hint">
          Only the next valid status is offered. The backend rejects any other
          transition.
        </p>
        <BugLifecycleActions
          bug={bug}
          role={user?.role}
          isProjectOwner={isProjectOwner}
          isAssignedDeveloper={Boolean(user && bug.assigneeId === user.id)}
          isBusy={isTransitioning || isSaving}
          onTransition={handleTransition}
        />
      </section>

      <section className="bug-details__section" data-testid="bug-comments">
        <h2>Comments</h2>
        {commentsError ? <Alert testId="bug-comments-error">{commentsError}</Alert> : null}
        {commentsLoading ? <p className="bug-details__state">Loading comments…</p> : null}
        {!commentsLoading && comments.length === 0 && !commentsError ? (
          <p className="bug-details__state" data-testid="bug-comments-empty">
            No comments yet.
          </p>
        ) : null}
        {!commentsLoading && comments.length > 0 ? (
          <ul className="bug-comments">
            {comments.map((comment) => (
              <li key={comment.id} className="bug-comments__item" data-testid={`bug-comment-${comment.id}`}>
                <div className="bug-comments__meta">
                  <span>{comment.authorName}</span>
                  <span>{formatIsoDateTime(comment.createdAt)}</span>
                </div>
                <p className="bug-comments__body">{comment.body}</p>
              </li>
            ))}
          </ul>
        ) : null}
        <form className="bug-comments__form" onSubmit={handleAddComment} noValidate>
          <TextAreaField
            id="bug-comment"
            label="Add a comment"
            value={commentBody}
            maxLength={BUG_COMMENT_MAX_LENGTH}
            error={commentFieldError ?? undefined}
            disabled={isSubmittingComment}
            data-testid="bug-comment-input"
            onChange={(event) => setCommentBody(event.target.value)}
          />
          <Button
            type="submit"
            loading={isSubmittingComment}
            loadingLabel="Posting…"
            data-testid="bug-comment-submit"
          >
            Add comment
          </Button>
        </form>
      </section>

      <section className="bug-details__section" data-testid="bug-history">
        <h2>History</h2>
        {history.length === 0 ? (
          <p className="bug-details__placeholder">No history events yet.</p>
        ) : (
          <ul className="bug-history">
            {history.map((item: BugHistoryItem) => (
              <li key={item.id} className="bug-history__item" data-testid={`bug-history-${item.id}`}>
                <span className="bug-history__dot" />
                <div>
                  <p className="bug-history__message">{formatBugHistoryMessage(item)}</p>
                  <p className="bug-history__meta">
                    {item.actorName} · {formatIsoDateTime(item.createdAt)}
                  </p>
                </div>
              </li>
            ))}
          </ul>
        )}
      </section>

      <section className="bug-details__section">
        <h2>Related test cases</h2>
        <p className="bug-details__placeholder">
          Related test cases are not listed here yet. Test Cases themselves are
          stored in PostgreSQL.
        </p>
      </section>
      <section className="bug-details__section">
        <h2>Release</h2>
        <p className="bug-details__placeholder">
          This bug is not linked to a release. Releases are managed in the
          Releases module.
        </p>
      </section>

      <BugFormModal
        isOpen={isEditing}
        title="Edit bug"
        bug={bug}
        projects={projects}
        people={people}
        currentUser={user}
        isSubmitting={isSaving}
        submitError={actionError}
        onClose={() => setIsEditing(false)}
        onSubmit={handleSave}
      />
      <AssignDeveloperModal
        isOpen={isAssignOpen}
        bug={bug}
        projectName={project?.name ?? bug.projectName ?? 'Unknown project'}
        projectDatabaseId={bug.projectDatabaseId}
        isSubmitting={isAssigning}
        submitError={actionError}
        onClose={() => setIsAssignOpen(false)}
        onAssign={handleAssign}
      />
    </section>
  )
}
