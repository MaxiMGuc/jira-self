import { useCallback, useEffect, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import axios from 'axios'
import { useAuth } from '../auth/AuthContext'
import { BugPipeline } from '../components/bugs/BugPipeline'
import { ProjectFormModal } from '../components/projects/ProjectFormModal'
import { ProjectTeamPanel } from '../components/projects/ProjectTeamPanel'
import { Alert } from '../components/ui/Alert'
import { Button } from '../components/ui/Button'
import { ConfirmDialog } from '../components/ui/ConfirmDialog'
import { StatCard } from '../components/ui/StatCard'
import { StatusBadge } from '../components/ui/StatusBadge'
import { usePageTitle } from '../hooks/usePageTitle'
import { listBackendBugs } from '../services/backendBugService'
import { getDashboard, type DashboardData } from '../services/dashboardService'
import {
  deleteProject,
  listProjects,
  readProjectApiError,
  updateProject,
} from '../services/projectService'
import { listUsers } from '../services/userService'
import type { Bug } from '../types/bug'
import type { Project, ProjectDraft } from '../types/project'
import { canManageProject } from '../utils/projectAccess'
import { formatIsoDate } from '../utils/projectDisplay'
import { modulePathWithProject, ROUTE_PATHS, testRunDetailsPath } from '../utils/routes'
import { isTestRunStatus } from '../utils/testRunDisplay'
import { TestRunStatusBadge } from '../components/testRuns/TestRunBadges'
import './ProjectDetailsPage.css'
import './DashboardPage.css'

const RELATED_MODULES = [
  { label: 'Bugs', path: ROUTE_PATHS.bugs },
  { label: 'Test Cases', path: ROUTE_PATHS.testCases },
  { label: 'Test Suites', path: ROUTE_PATHS.testSuites },
  { label: 'Test Runs', path: ROUTE_PATHS.testRuns },
  { label: 'Releases', path: ROUTE_PATHS.releases },
] as const

export function ProjectDetailsPage() {
  const { id } = useParams()
  const navigate = useNavigate()
  const { user } = useAuth()
  const [project, setProject] = useState<Project | null>(null)
  const [bugs, setBugs] = useState<Bug[]>([])
  const [stats, setStats] = useState<DashboardData | null>(null)
  const [isLoading, setIsLoading] = useState(true)
  const [notFound, setNotFound] = useState(false)
  const [forbidden, setForbidden] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [isEditing, setIsEditing] = useState(false)
  const [isSaving, setIsSaving] = useState(false)
  const [isDeleting, setIsDeleting] = useState(false)
  const [confirmDelete, setConfirmDelete] = useState(false)
  const [actionError, setActionError] = useState<string | null>(null)
  const [ownerOptions, setOwnerOptions] = useState<Array<{ value: string; label: string }>>([])

  usePageTitle(project?.name ?? 'Project')

  const loadWorkspace = useCallback(async () => {
    if (!id) {
      setNotFound(true)
      setIsLoading(false)
      return
    }

    setIsLoading(true)
    setNotFound(false)
    setForbidden(false)
    setError(null)
    try {
      const [projects, dashboard] = await Promise.all([
        listProjects(),
        getDashboard(id),
      ])
      const current = projects.find((item) => item.id === id) ?? null
      if (!current) {
        setProject(null)
        setBugs([])
        setStats(null)
        setNotFound(true)
        return
      }
      const allBugs = await listBackendBugs(projects)
      setProject(current)
      setBugs(allBugs.filter((bug) => bug.projectId === current.id))
      setStats(dashboard)
    } catch (loadError) {
      setProject(null)
      setBugs([])
      setStats(null)
      if (axios.isAxiosError(loadError) && loadError.response?.status === 403) {
        setForbidden(true)
        return
      }
      if (axios.isAxiosError(loadError) && loadError.response?.status === 404) {
        setNotFound(true)
        return
      }
      setError(readProjectApiError(loadError))
    } finally {
      setIsLoading(false)
    }
  }, [id])

  useEffect(() => {
    void loadWorkspace()
  }, [loadWorkspace])

  useEffect(() => {
    if (user?.role !== 'ADMIN') {
      return
    }
    let cancelled = false
    async function loadOwners() {
      try {
        const users = await listUsers()
        if (!cancelled) {
          setOwnerOptions(
            users
              .filter((item) => item.role === 'PROJECT_MANAGER' && item.status === 'ACTIVE')
              .map((item) => ({ value: item.id, label: `${item.fullName} (${item.username})` })),
          )
        }
      } catch {
        if (!cancelled) {
          setOwnerOptions([])
        }
      }
    }
    void loadOwners()
    return () => {
      cancelled = true
    }
  }, [user?.role])

  async function handleSave(draft: ProjectDraft) {
    if (!project) {
      return
    }
    setIsSaving(true)
    setActionError(null)
    try {
      await updateProject(project, draft)
      setIsEditing(false)
      await loadWorkspace()
    } catch (saveError) {
      setActionError(readProjectApiError(saveError))
    } finally {
      setIsSaving(false)
    }
  }

  async function handleDelete() {
    if (!project) {
      return
    }
    setIsDeleting(true)
    setActionError(null)
    try {
      await deleteProject(project)
      navigate(ROUTE_PATHS.dashboard, { replace: true })
    } catch (deleteError) {
      setActionError(readProjectApiError(deleteError))
      setConfirmDelete(false)
    } finally {
      setIsDeleting(false)
    }
  }

  if (isLoading) {
    return <p className="project-details__state">Loading project dashboard…</p>
  }

  if (forbidden) {
    return (
      <section data-testid="project-forbidden">
        <h1 className="project-details__title">Access denied</h1>
        <p className="project-details__state">You do not have access to this project dashboard.</p>
        <p>
          <Link to={ROUTE_PATHS.dashboard}>Back to Dashboard</Link>
        </p>
      </section>
    )
  }

  if (error) {
    return (
      <section data-testid="project-load-error">
        <h1 className="project-details__title">Unable to load project</h1>
        <Alert>{error}</Alert>
        <p>
          <Link to={ROUTE_PATHS.dashboard}>Back to Dashboard</Link>
        </p>
      </section>
    )
  }

  if (notFound || !project) {
    return (
      <section data-testid="project-not-found">
        <h1 className="project-details__title">Project not found</h1>
        <p className="project-details__state">No project with this code exists in PostgreSQL.</p>
        <p>
          <Link to={ROUTE_PATHS.dashboard}>Back to Dashboard</Link>
        </p>
      </section>
    )
  }

  const canManage = canManageProject(user?.role, project.ownerId, user?.id)
  const statisticCards = cardsForProjectStats(stats?.stats ?? {})

  return (
    <section className="project-details" data-testid="project-details">
      <p className="project-details__crumb">
        <Link to={ROUTE_PATHS.dashboard} data-testid="back-to-dashboard">
          Dashboard
        </Link>
        <span> / {project.id}</span>
      </p>
      <header className="project-details__header">
        <div>
          <p className="project-card__code">{project.id}</p>
          <h1 className="project-details__title">{project.name}</h1>
          <p className="project-details__description">{project.description || 'No description.'}</p>
        </div>
        <div className="project-details__header-actions">
          <StatusBadge status={project.status} />
          {canManage ? (
            <>
              <Button
                variant="ghost"
                data-testid="edit-project"
                onClick={() => {
                  setActionError(null)
                  setIsEditing(true)
                }}
              >
                Edit Project
              </Button>
              <Button variant="danger" data-testid="delete-project" onClick={() => setConfirmDelete(true)}>
                Delete
              </Button>
            </>
          ) : null}
        </div>
      </header>
      {actionError ? <Alert testId="project-action-error">{actionError}</Alert> : null}
      <dl className="project-details__meta">
        <div>
          <dt>Code</dt>
          <dd data-testid="project-code">{project.id}</dd>
        </div>
        <div>
          <dt>Status</dt>
          <dd>
            <StatusBadge status={project.status} />
          </dd>
        </div>
        <div>
          <dt>Project manager</dt>
          <dd>{project.ownerName || 'Unassigned'}</dd>
        </div>
        <div>
          <dt>Team</dt>
          <dd data-testid="project-team-count">{project.activeMemberCount ?? 0} active members</dd>
        </div>
        <div>
          <dt>Created</dt>
          <dd>{formatIsoDate(project.createdAt)}</dd>
        </div>
        <div>
          <dt>Updated</dt>
          <dd>{formatIsoDate(project.updatedAt)}</dd>
        </div>
      </dl>

      <BugPipeline bugs={bugs} />

      <section className="dashboard__activity" data-testid="project-statistics">
        <h2 className="dashboard__activity-title">Project Statistics</h2>
        {statisticCards.length === 0 ? (
          <p className="dashboard__state">No project statistics are available yet.</p>
        ) : (
          <div className="dashboard__grid">
            {statisticCards.map((card) => (
              <StatCard key={card.testId} label={card.label} value={String(card.value)} testId={card.testId} />
            ))}
          </div>
        )}
        <p className="project-details__related-copy">
          Pass rate is PASS ÷ (PASS + FAIL + BLOCKED + SKIPPED) for this project. Not run and in-progress
          results are excluded.
        </p>
      </section>

      <section className="dashboard__activity" data-testid="recent-test-runs">
        <h2 className="dashboard__activity-title">Recent Test Runs</h2>
        {(stats?.recentTestRuns ?? []).length === 0 ? (
          <p className="dashboard__state">No test runs for this project yet.</p>
        ) : (
          <ul className="project-details__run-list">
            {(stats?.recentTestRuns ?? []).map((item) => (
              <li key={item.code} className="project-details__run-item">
                <Link to={testRunDetailsPath(item.code)}>
                  {item.code} — {item.name}
                </Link>
                {isTestRunStatus(item.status) ? <TestRunStatusBadge status={item.status} /> : <span>{item.status}</span>}
                <span>{formatIsoDate(item.createdAt)}</span>
              </li>
            ))}
          </ul>
        )}
      </section>

      <ProjectTeamPanel project={project} onTeamChange={() => void loadWorkspace()} />

      <section className="project-details__related">
        <h2 className="project-details__related-title">Related modules</h2>
        <p className="project-details__related-copy">
          Bugs, test cases, test suites, test runs, and releases for this project use the Spring Boot API.
        </p>
        <div className="project-details__related-grid">
          {RELATED_MODULES.map((module) => (
            <Link
              key={module.path}
              className="project-details__related-card"
              to={modulePathWithProject(module.path, project.id)}
            >
              {module.label}
            </Link>
          ))}
        </div>
      </section>

      <ProjectFormModal
        isOpen={isEditing}
        title="Edit project"
        project={project}
        isSubmitting={isSaving}
        submitError={actionError}
        showOwnerField={user?.role === 'ADMIN'}
        ownerOptions={ownerOptions}
        onClose={() => setIsEditing(false)}
        onSubmit={handleSave}
      />
      <ConfirmDialog
        isOpen={confirmDelete}
        title="Delete project"
        message={`Delete “${project.name}”? The project is removed only if the API confirms it and no related records exist.`}
        confirmLabel="Delete"
        isBusy={isDeleting}
        onCancel={() => setConfirmDelete(false)}
        onConfirm={() => {
          void handleDelete()
        }}
      />
    </section>
  )
}

function cardsForProjectStats(
  stats: Record<string, number | null>,
): Array<{ label: string; value: number | string; testId: string }> {
  return [
    { label: 'Total Bugs', value: stats.bugCount ?? 0, testId: 'stat-total-bugs' },
    { label: 'Open Bugs', value: stats.openCount ?? 0, testId: 'stat-open-bugs' },
    { label: 'In Progress', value: stats.inProgressCount ?? 0, testId: 'stat-in-progress' },
    { label: 'Fixed', value: stats.fixedCount ?? 0, testId: 'stat-fixed' },
    { label: 'Ready for QA', value: stats.readyForQaCount ?? 0, testId: 'stat-ready-for-qa' },
    { label: 'Reopened', value: stats.reopenedCount ?? 0, testId: 'stat-reopened' },
    { label: 'Verified', value: stats.verifiedCount ?? 0, testId: 'stat-verified' },
    { label: 'Closed', value: stats.closedCount ?? 0, testId: 'stat-closed' },
    { label: 'Total Test Cases', value: stats.testCaseCount ?? 0, testId: 'stat-test-cases' },
    { label: 'Total Test Suites', value: stats.testSuiteCount ?? 0, testId: 'stat-test-suites' },
    { label: 'Total Test Runs', value: stats.testRunCount ?? 0, testId: 'stat-test-runs' },
    { label: 'In Progress Runs', value: stats.inProgressRunCount ?? 0, testId: 'stat-in-progress-runs' },
    { label: 'Completed Runs', value: stats.completedRunCount ?? 0, testId: 'stat-completed-runs' },
    { label: 'Passed Test Cases', value: stats.passedResultCount ?? 0, testId: 'stat-passed-results' },
    { label: 'Failed Test Cases', value: stats.failedResultCount ?? 0, testId: 'stat-failed-results' },
    { label: 'Blocked Test Cases', value: stats.blockedResultCount ?? 0, testId: 'stat-blocked-results' },
    { label: 'Pass Rate', value: stats.passRatePercent == null ? '—' : `${stats.passRatePercent}%`, testId: 'stat-pass-rate' },
    { label: 'Active Team Members', value: stats.activeTeamMemberCount ?? 0, testId: 'stat-team' },
  ]
}
