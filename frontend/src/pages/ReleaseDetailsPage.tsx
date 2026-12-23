import { useCallback, useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { ReleaseFormModal } from '../components/releases/ReleaseFormModal'
import { ReleaseLifecycleActions } from '../components/releases/ReleaseLifecycleActions'
import { ReleaseQualityGatePanel } from '../components/releases/ReleaseQualityGatePanel'
import { ReleaseQualityOverview } from '../components/releases/ReleaseQualityOverview'
import { ReleaseStatusBadge } from '../components/releases/ReleaseBadges'
import { TestRunFormModal, type TestRunSuiteOption } from '../components/testRuns/TestRunFormModal'
import { TestRunStatusBadge } from '../components/testRuns/TestRunBadges'
import { Alert } from '../components/ui/Alert'
import { Button } from '../components/ui/Button'
import { usePageTitle } from '../hooks/usePageTitle'
import { listBackendBugs, readBugApiError } from '../services/backendBugService'
import { listProjects } from '../services/projectService'
import {
  changeReleaseStatus,
  getReleaseById,
  getReleaseQuality,
  getReleaseQualityGate,
  readReleaseApiError,
  readReleaseConflictDetails,
  updateRelease,
  updateReleaseQualityGate,
} from '../services/releaseService'
import { createTestRun, listTestRuns, readRunApiError } from '../services/testRunService'
import { listTestSuites } from '../services/testSuiteService'
import type { Project } from '../types/project'
import type { Release, ReleaseFormData, ReleaseTransitionAction } from '../types/release'
import type { ReleaseQuality } from '../types/releaseQuality'
import type { QualityGateSettings, ReleaseQualityGate } from '../types/releaseQualityGate'
import type { TestRun, TestRunFormData } from '../types/testRun'
import type { TestSuite } from '../types/testSuite'
import { formatIsoDateTime } from '../utils/bugDisplay'
import { canManageReleases } from '../utils/projectAccess'
import { formatIsoDate } from '../utils/projectDisplay'
import { formatReleaseDate } from '../utils/releaseDisplay'
import {
  projectDetailsPath,
  ROUTE_PATHS,
  testRunDetailsPath,
  testSuiteDetailsPath,
} from '../utils/routes'
import { canCreateRuns } from '../utils/testExecutionAccess'
import './ReleaseDetailsPage.css'

export function ReleaseDetailsPage() {
  const { id } = useParams()
  const { user } = useAuth()
  const [release, setRelease] = useState<Release | null>(null)
  const [project, setProject] = useState<Project | null>(null)
  const [projects, setProjects] = useState<Project[]>([])
  const [bugCount, setBugCount] = useState(0)
  const [linkedRuns, setLinkedRuns] = useState<TestRun[]>([])
  const [quality, setQuality] = useState<ReleaseQuality | null>(null)
  const [qualityError, setQualityError] = useState<string | null>(null)
  const [qualityGate, setQualityGate] = useState<ReleaseQualityGate | null>(null)
  const [qualityGateError, setQualityGateError] = useState<string | null>(null)
  const [isSavingGate, setIsSavingGate] = useState(false)
  const [gateSaveError, setGateSaveError] = useState<string | null>(null)
  const [gateBlockReasons, setGateBlockReasons] = useState<string[]>([])
  const [suites, setSuites] = useState<TestSuite[]>([])
  const [isLoading, setIsLoading] = useState(true)
  const [notFound, setNotFound] = useState(false)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [isEditing, setIsEditing] = useState(false)
  const [isSaving, setIsSaving] = useState(false)
  const [isTransitioning, setIsTransitioning] = useState(false)
  const [actionError, setActionError] = useState<string | null>(null)
  const [isCreateRunOpen, setIsCreateRunOpen] = useState(false)
  const [isCreatingRun, setIsCreatingRun] = useState(false)

  usePageTitle(release?.id ?? 'Release')

  const load = useCallback(async () => {
    if (!id) {
      setNotFound(true)
      setIsLoading(false)
      return
    }
    setIsLoading(true)
    setLoadError(null)
    setNotFound(false)
    try {
      const nextProjects = await listProjects()
      const nextRelease = await getReleaseById(id)
      if (!nextRelease) {
        setRelease(null)
        setProject(null)
        setProjects([])
        setLinkedRuns([])
        setQuality(null)
        setQualityError(null)
        setQualityGate(null)
        setQualityGateError(null)
        setSuites([])
        setNotFound(true)
        return
      }
      const [nextBugs, nextRuns, nextSuites, qualityOutcome, gateOutcome] = await Promise.all([
        listBackendBugs(nextProjects),
        listTestRuns(undefined, nextRelease.id),
        listTestSuites(nextRelease.projectId),
        getReleaseQuality(nextRelease.id)
          .then((nextQuality) => ({ quality: nextQuality, error: null }))
          .catch((error: unknown) => ({ quality: null, error: readReleaseApiError(error) })),
        getReleaseQualityGate(nextRelease.id)
          .then((nextGate) => ({ gate: nextGate, error: null }))
          .catch((error: unknown) => ({ gate: null, error: readReleaseApiError(error) })),
      ])
      setRelease(nextRelease)
      setProjects(nextProjects)
      setProject(nextProjects.find((item) => item.id === nextRelease.projectId) ?? null)
      setBugCount(nextBugs.filter((item) => item.projectId === nextRelease.projectId).length)
      setLinkedRuns(nextRuns)
      setQuality(qualityOutcome.quality)
      setQualityError(qualityOutcome.error)
      setQualityGate(gateOutcome.gate)
      setQualityGateError(gateOutcome.error)
      setSuites(nextSuites)
    } catch (error) {
      setRelease(null)
      setLoadError(readCombinedDetailsError(error))
    } finally {
      setIsLoading(false)
    }
  }, [id])

  useEffect(() => {
    void load()
  }, [load])

  async function handleSave(form: ReleaseFormData) {
    if (!release) {
      return
    }
    setIsSaving(true)
    setActionError(null)
    try {
      await updateRelease(release.id, form)
      setIsEditing(false)
      await load()
    } catch (error) {
      setActionError(readReleaseApiError(error))
    } finally {
      setIsSaving(false)
    }
  }

  async function handleSaveGate(settings: QualityGateSettings) {
    if (!release) {
      return
    }
    setIsSavingGate(true)
    setGateSaveError(null)
    try {
      const nextGate = await updateReleaseQualityGate(release.id, settings)
      setQualityGate(nextGate)
    } catch (error) {
      setGateSaveError(readReleaseApiError(error))
    } finally {
      setIsSavingGate(false)
    }
  }

  async function handleTransition(action: ReleaseTransitionAction) {
    if (!release) {
      return
    }
    setIsTransitioning(true)
    setActionError(null)
    setGateBlockReasons([])
    try {
      await changeReleaseStatus(release.id, action, release.status)
      await load()
    } catch (error) {
      setActionError(readReleaseApiError(error))
      setGateBlockReasons(readReleaseConflictDetails(error))
    } finally {
      setIsTransitioning(false)
    }
  }

  if (isLoading) {
    return <p className="rel-details__state">Loading release…</p>
  }

  if (loadError) {
    return (
      <section data-testid="release-load-error">
        <h1 className="rel-details__title">Unable to load release</h1>
        <Alert>{loadError}</Alert>
        <p>
          <Link to={ROUTE_PATHS.releases}>Back to releases</Link>
        </p>
      </section>
    )
  }

  if (notFound || !release) {
    return (
      <section data-testid="release-not-found">
        <h1 className="rel-details__title">Release not found</h1>
        <p className="rel-details__state">This release does not exist in the database.</p>
        <p>
          <Link to={ROUTE_PATHS.releases}>Back to releases</Link>
        </p>
      </section>
    )
  }

  const currentRelease = release
  const canManage = canManageReleases(user?.role, currentRelease.projectOwnerId ?? project?.ownerId, user?.id)
  const canCreateReleaseRun =
    canCreateRuns(user?.role, currentRelease.projectOwnerId ?? project?.ownerId, user?.id)
    && (currentRelease.status === 'PLANNED' || currentRelease.status === 'IN_PROGRESS')
  const suiteOptions: TestRunSuiteOption[] = suites.map((suite) => ({
    suite,
    projectName: project?.name ?? currentRelease.projectName ?? 'Unknown project',
    testCaseCount: suite.testCaseIds.length,
  }))

  async function handleCreateRun(form: TestRunFormData) {
    setIsCreatingRun(true)
    setActionError(null)
    try {
      await createTestRun({ ...form, releaseCode: currentRelease.id })
      setIsCreateRunOpen(false)
      await load()
    } catch (error) {
      setActionError(readRunApiError(error))
    } finally {
      setIsCreatingRun(false)
    }
  }

  return (
    <section className="rel-details" data-testid="release-details">
      <p className="rel-details__crumb">
        <Link to={ROUTE_PATHS.releases}>Releases</Link>
        {' / '}
        {release.id}
      </p>
      <header className="rel-details__header">
        <div>
          <p className="rel-details__id">{release.id}</p>
          <h1 className="rel-details__title">{release.name}</h1>
          <p className="rel-details__description">{release.description || 'No description provided.'}</p>
          <ReleaseStatusBadge status={release.status} />
        </div>
        {canManage ? (
          <Button
            variant="ghost"
            data-testid="edit-release-details"
            onClick={() => {
              setActionError(null)
              setIsEditing(true)
            }}
          >
            Edit
          </Button>
        ) : null}
      </header>
      {actionError ? <Alert testId="release-details-error">{actionError}</Alert> : null}
      {gateBlockReasons.length > 0 ? (
        <div className="rel-gate-block" data-testid="release-gate-block-reasons">
          <p className="rel-gate-block__title">Quality gate blocked this release</p>
          <ul>
            {gateBlockReasons.map((reason) => (
              <li key={reason}>{reason}</li>
            ))}
          </ul>
        </div>
      ) : null}

      <dl className="rel-details__meta">
        <div>
          <dt>Version</dt>
          <dd data-testid="release-version-value">{release.version}</dd>
        </div>
        <div>
          <dt>Project</dt>
          <dd>
            {project ? (
              <Link to={projectDetailsPath(project.id)} data-testid="release-project-link">
                {project.name}
              </Link>
            ) : (
              <span data-testid="release-missing-project">{release.projectName ?? 'Unknown project'}</span>
            )}
          </dd>
        </div>
        <div>
          <dt>Target date</dt>
          <dd>{formatReleaseDate(release.targetDate)}</dd>
        </div>
        <div>
          <dt>Released at</dt>
          <dd>{release.releasedAt ? formatIsoDateTime(release.releasedAt) : '—'}</dd>
        </div>
        <div>
          <dt>Created by</dt>
          <dd>{release.createdByName ?? '—'}</dd>
        </div>
        <div>
          <dt>Created</dt>
          <dd>{formatIsoDateTime(release.createdAt)}</dd>
        </div>
        <div>
          <dt>Updated</dt>
          <dd>{formatIsoDateTime(release.updatedAt)}</dd>
        </div>
      </dl>

      <ReleaseQualityOverview quality={quality} isLoading={false} error={qualityError} />

      <ReleaseQualityGatePanel
        gate={qualityGate}
        isLoading={false}
        error={qualityGateError}
        canEdit={canManage}
        isSaving={isSavingGate}
        saveError={gateSaveError}
        onSave={handleSaveGate}
      />

      <section className="rel-details__section">
        <h2>Change status</h2>
        {canManage ? (
          <>
            <p className="rel-details__hint">Only the next valid status is offered. The backend rejects invalid jumps.</p>
            <ReleaseLifecycleActions
              release={release}
              isBusy={isTransitioning}
              onTransition={handleTransition}
            />
          </>
        ) : (
          <p className="rel-details__hint">You can view this release. Only an administrator or the project owner can change its status.</p>
        )}
      </section>

      <section className="rel-details__section" data-testid="release-test-runs">
        <div className="rel-runs__header">
          <div>
            <h2>Test Runs</h2>
            <p className="rel-details__hint">
              Runs created for this release. Historical results stay on the run even if the suite changes later.
            </p>
          </div>
          {canCreateReleaseRun ? (
            <Button
              data-testid="create-release-test-run"
              onClick={() => {
                setActionError(null)
                setIsCreateRunOpen(true)
              }}
            >
              Create Test Run
            </Button>
          ) : null}
        </div>
        {linkedRuns.length === 0 ? (
          <p className="rel-details__state" data-testid="release-runs-empty">
            No test runs are linked to this release yet.
          </p>
        ) : (
          <div className="rel-table-wrap">
            <table className="rel-runs-table" data-testid="release-runs-table">
              <thead>
                <tr>
                  <th>ID</th>
                  <th>Test suite</th>
                  <th>Status</th>
                  <th>Created</th>
                  <th>Created by</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {linkedRuns.map((run) => (
                  <tr key={run.id} data-testid={`release-run-row-${run.id}`}>
                    <td>
                      <Link to={testRunDetailsPath(run.id)}>{run.id}</Link>
                    </td>
                    <td>
                      <Link to={testSuiteDetailsPath(run.testSuiteId)}>
                        {run.testSuiteId}
                        {run.suiteName ? ` — ${run.suiteName}` : ''}
                      </Link>
                    </td>
                    <td>
                      <TestRunStatusBadge status={run.status} />
                    </td>
                    <td>{formatIsoDate(run.createdAt)}</td>
                    <td>{run.createdByName ?? '—'}</td>
                    <td>
                      <Link to={testRunDetailsPath(run.id)} data-testid={`open-release-run-${run.id}`}>
                        Open
                      </Link>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <section className="rel-related" data-testid="release-related">
        <h2>Related information</h2>
        <p className="rel-details__hint">
          Bug counts still belong to the project, not to this release.
        </p>
        <div className="rel-related__grid">
          <article className="rel-related__card">
            <h3>Bugs</h3>
            <p className="rel-related__value" data-testid="release-bug-count">
              {bugCount}
            </p>
            <p>
              <Link to={ROUTE_PATHS.bugs}>Open Bugs</Link>
            </p>
          </article>
        </div>
      </section>

      <TestRunFormModal
        isOpen={isCreateRunOpen}
        suites={suiteOptions}
        projects={projects}
        lockedRelease={{ code: release.id, version: release.version, name: release.name }}
        isSubmitting={isCreatingRun}
        submitError={actionError}
        onClose={() => setIsCreateRunOpen(false)}
        onSubmit={handleCreateRun}
      />

      <ReleaseFormModal
        isOpen={isEditing}
        title="Edit release"
        release={release}
        projects={projects}
        isSubmitting={isSaving}
        submitError={actionError}
        onClose={() => setIsEditing(false)}
        onSubmit={handleSave}
      />
    </section>
  )
}

function readCombinedDetailsError(error: unknown): string {
  const releaseMessage = readReleaseApiError(error)
  if (releaseMessage !== 'Unable to complete the release request.') {
    return releaseMessage
  }
  const runMessage = readRunApiError(error)
  if (runMessage !== 'Unable to complete the test run request.') {
    return runMessage
  }
  return readBugApiError(error)
}
