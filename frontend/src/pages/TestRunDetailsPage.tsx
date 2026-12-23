import { useCallback, useEffect, useMemo, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { TestResultStatusBadge, TestRunStatusBadge } from '../components/testRuns/TestRunBadges'
import { Alert } from '../components/ui/Alert'
import { Button } from '../components/ui/Button'
import { usePageTitle } from '../hooks/usePageTitle'
import { listProjects } from '../services/projectService'
import { cancelTestRun, completeTestRun, getTestRunById, readRunApiError } from '../services/testRunService'
import type { Project } from '../types/project'
import type { TestRun } from '../types/testRun'
import { formatIsoDateTime } from '../utils/bugDisplay'
import {
  bugDetailsPath,
  projectDetailsPath,
  releaseDetailsPath,
  ROUTE_PATHS,
  testResultExecutionPath,
  testSuiteDetailsPath,
} from '../utils/routes'
import { canCancelRuns, canCompleteRuns, canExecuteTests } from '../utils/testExecutionAccess'
import { calculateTestRunCounts, formatPassRate } from '../utils/testRunCounts'
import { getCompleteRunBlockReason } from '../utils/testRunLifecycle'
import './TestRunDetailsPage.css'

export function TestRunDetailsPage() {
  const { id } = useParams()
  const { user } = useAuth()
  const [run, setRun] = useState<TestRun | null>(null)
  const [project, setProject] = useState<Project | null>(null)
  const [isLoading, setIsLoading] = useState(true)
  const [notFound, setNotFound] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [isCompleting, setIsCompleting] = useState(false)
  const [isCancelling, setIsCancelling] = useState(false)
  const [actionError, setActionError] = useState<string | null>(null)

  usePageTitle(run?.id ?? 'Test Run')

  const load = useCallback(async () => {
    if (!id) {
      setNotFound(true)
      setIsLoading(false)
      return
    }
    setIsLoading(true)
    setError(null)
    try {
      const [nextRun, nextProjects] = await Promise.all([getTestRunById(id), listProjects()])
      if (!nextRun) {
        setRun(null)
        setNotFound(true)
        return
      }
      setRun(nextRun)
      setProject(nextProjects.find((item) => item.id === nextRun.projectId) ?? null)
      setNotFound(false)
    } catch (loadError) {
      setError(readRunApiError(loadError))
    } finally {
      setIsLoading(false)
    }
  }, [id])

  useEffect(() => {
    void load()
  }, [load])

  const counts = useMemo(() => calculateTestRunCounts(run?.results ?? []), [run])
  const completeBlock = run ? getCompleteRunBlockReason(run.status, run.results) : null
  const canExecute = canExecuteTests(user?.role) && run?.status === 'IN_PROGRESS'
  const showComplete = canCompleteRuns(user?.role) && run?.status === 'IN_PROGRESS'
  const showCancel = canCancelRuns(user?.role, project?.ownerId, user?.id) && run?.status === 'IN_PROGRESS'
  const completedCases = counts.passed + counts.failed + counts.blocked + counts.skipped

  async function handleComplete() {
    if (!run) {
      return
    }
    if (completeBlock) {
      setActionError(completeBlock)
      return
    }
    setIsCompleting(true)
    setActionError(null)
    try {
      await completeTestRun(run.id)
      await load()
    } catch (completeError) {
      setActionError(readRunApiError(completeError))
    } finally {
      setIsCompleting(false)
    }
  }

  async function handleCancel() {
    if (!run) {
      return
    }
    setIsCancelling(true)
    setActionError(null)
    try {
      await cancelTestRun(run.id)
      await load()
    } catch (cancelError) {
      setActionError(readRunApiError(cancelError))
    } finally {
      setIsCancelling(false)
    }
  }

  if (isLoading) {
    return <p className="tr-details__state">Loading test run…</p>
  }

  if (error) {
    return (
      <section>
        <h1 className="tr-details__title">Unable to load test run</h1>
        <Alert>{error}</Alert>
        <Link to={ROUTE_PATHS.testRuns}>Back to test runs</Link>
      </section>
    )
  }

  if (notFound || !run) {
    return (
      <section data-testid="test-run-not-found">
        <h1 className="tr-details__title">Test run not found</h1>
        <p className="tr-details__state">This test run does not exist in PostgreSQL.</p>
        <p>
          <Link to={ROUTE_PATHS.testRuns}>Back to test runs</Link>
        </p>
      </section>
    )
  }

  return (
    <section className="tr-details" data-testid="test-run-details">
      <p className="tr-details__crumb">
        <Link to={ROUTE_PATHS.testRuns}>Test Runs</Link>
        {' / '}
        {run.id}
      </p>
      <header className="tr-details__header">
        <div>
          <p className="tr-details__id">{run.id}</p>
          <h1 className="tr-details__title">{run.name}</h1>
          <TestRunStatusBadge status={run.status} />
        </div>
        <div className="tr-details__actions">
          {showComplete ? (
            <Button
              data-testid="complete-test-run"
              loading={isCompleting}
              loadingLabel="Completing…"
              onClick={() => void handleComplete()}
            >
              Complete Run
            </Button>
          ) : null}
          {showCancel ? (
            <Button
              variant="danger"
              data-testid="cancel-test-run"
              loading={isCancelling}
              loadingLabel="Cancelling…"
              onClick={() => void handleCancel()}
            >
              Cancel Run
            </Button>
          ) : null}
        </div>
      </header>
      {run.status === 'COMPLETED' ? (
        <p className="tr-details__hint">This run is completed. Results are read-only.</p>
      ) : null}
      {run.status === 'CANCELLED' ? (
        <p className="tr-details__hint">This run is cancelled. Results cannot be changed.</p>
      ) : null}
      {actionError ? <Alert testId="test-run-details-error">{actionError}</Alert> : null}

      <dl className="tr-details__meta">
        <div>
          <dt>Project</dt>
          <dd>
            {project ? (
              <Link to={projectDetailsPath(project.id)} data-testid="test-run-project-link">
                {project.name}
              </Link>
            ) : (
              <span>{run.projectName ?? run.projectId}</span>
            )}
          </dd>
        </div>
        <div>
          <dt>Test suite</dt>
          <dd>
            <Link to={testSuiteDetailsPath(run.testSuiteId)} data-testid="test-run-suite-link">
              {run.testSuiteId}
              {run.suiteName ? ` — ${run.suiteName}` : ''}
            </Link>
          </dd>
        </div>
        <div>
          <dt>Release</dt>
          <dd>
            {run.releaseCode ? (
              <Link to={releaseDetailsPath(run.releaseCode)} data-testid="test-run-release-link">
                {run.releaseCode}
                {run.releaseVersion ? ` — ${run.releaseVersion}` : ''}
                {run.releaseName ? ` (${run.releaseName})` : ''}
              </Link>
            ) : (
              <span data-testid="test-run-no-release">Not linked to a release</span>
            )}
          </dd>
        </div>
        <div>
          <dt>Created by</dt>
          <dd>{run.createdByName ?? '—'}</dd>
        </div>
        <div>
          <dt>Created</dt>
          <dd>{formatIsoDateTime(run.createdAt)}</dd>
        </div>
        <div>
          <dt>Started</dt>
          <dd>{run.startedAt ? formatIsoDateTime(run.startedAt) : '—'}</dd>
        </div>
        <div>
          <dt>Completed</dt>
          <dd>{run.completedAt ? formatIsoDateTime(run.completedAt) : '—'}</dd>
        </div>
      </dl>

      <section className="tr-summary" data-testid="test-run-summary">
        <h2>Summary</h2>
        <p className="tr-details__hint" data-testid="run-progress-copy">
          {completedCases} of {counts.total} test cases completed.
        </p>
        <div className="tr-summary__grid">
          <SummaryStat label="Total" value={counts.total} testId="run-total" />
          <SummaryStat label="Passed" value={counts.passed} tone="passed" testId="run-passed" />
          <SummaryStat label="Failed" value={counts.failed} tone="failed" testId="run-failed" />
          <SummaryStat label="Blocked" value={counts.blocked} tone="blocked" testId="run-blocked" />
          <SummaryStat label="Skipped" value={counts.skipped} testId="run-skipped" />
          <SummaryStat label="Not run" value={counts.notRun} testId="run-not-run" />
          <SummaryStat label="Pass rate" value={formatPassRate(counts.passRate)} testId="run-pass-rate" />
        </div>
        <p className="tr-details__hint">
          Pass rate is PASS ÷ (PASS + FAIL + BLOCKED + SKIPPED). Not run and in-progress results are excluded.
        </p>
        <div className="tr-progress" aria-label="Run progress">
          <ProgressSegment count={counts.passed} total={counts.total} tone="passed" />
          <ProgressSegment count={counts.failed} total={counts.total} tone="failed" />
          <ProgressSegment count={counts.blocked} total={counts.total} tone="blocked" />
          <ProgressSegment count={counts.skipped} total={counts.total} tone="skipped" />
          <ProgressSegment count={counts.notRun + counts.inProgress} total={counts.total} tone="not-run" />
        </div>
        {completeBlock && run.status === 'IN_PROGRESS' ? (
          <p className="tr-details__hint" data-testid="complete-run-hint">
            {completeBlock}
          </p>
        ) : null}
      </section>

      <section className="tr-details__section">
        <h2>Test cases in this run</h2>
        <p className="tr-details__hint">
          Titles, preconditions, expected results, and steps are snapshots taken when the run was created.
        </p>
        {run.results.length === 0 ? (
          <p className="tr-details__state" data-testid="test-run-empty-cases">
            This run has no test cases.
          </p>
        ) : (
          <ul className="tr-exec" data-testid="test-run-execution-list">
            {run.results.map((result) => (
              <li key={result.id} className="tr-exec__item" data-testid={`run-case-${result.testCaseId}`}>
                <div className="tr-exec__head">
                  <div>
                    <p className="tr-exec__code">{result.testCaseId}</p>
                    <p className="tr-exec__title">{result.caseTitle}</p>
                    {result.preconditions ? (
                      <p className="tr-exec__comment">Preconditions: {result.preconditions}</p>
                    ) : null}
                    {result.expectedResult ? (
                      <p className="tr-exec__comment">Expected: {result.expectedResult}</p>
                    ) : null}
                    <p className="tr-exec__comment">
                      {result.stepCount} step{result.stepCount === 1 ? '' : 's'}
                    </p>
                    {result.bugCode ? (
                      <p className="tr-exec__bug">
                        Linked bug: <Link to={bugDetailsPath(result.bugCode)}>{result.bugCode}</Link>
                      </p>
                    ) : null}
                  </div>
                  <TestResultStatusBadge status={result.status} />
                </div>
                <Link
                  className="tr-table__open"
                  to={testResultExecutionPath(run.id, result.id)}
                  data-testid={`execute-result-${result.id}`}
                >
                  {canExecute ? 'Execute' : 'Open execution'}
                </Link>
              </li>
            ))}
          </ul>
        )}
      </section>
    </section>
  )
}

function SummaryStat({
  label,
  value,
  tone,
  testId,
}: {
  label: string
  value: string | number
  tone?: 'passed' | 'failed' | 'blocked'
  testId: string
}) {
  return (
    <div className={`tr-stat${tone ? ` tr-stat--${tone}` : ''}`} data-testid={testId}>
      <p className="tr-stat__label">{label}</p>
      <p className="tr-stat__value">{value}</p>
    </div>
  )
}

function ProgressSegment({
  count,
  total,
  tone,
}: {
  count: number
  total: number
  tone: 'passed' | 'failed' | 'blocked' | 'skipped' | 'not-run'
}) {
  if (total === 0 || count === 0) {
    return null
  }
  return (
    <span
      className={`tr-progress__seg tr-progress__seg--${tone}`}
      style={{ flexGrow: count }}
      title={`${count}`}
    />
  )
}
