import { useCallback, useEffect, useMemo, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { BugFormModal } from '../components/bugs/BugFormModal'
import { TestResultStatusBadge, TestRunStatusBadge } from '../components/testRuns/TestRunBadges'
import { Alert } from '../components/ui/Alert'
import { Button } from '../components/ui/Button'
import { SelectField } from '../components/ui/SelectField'
import { TextAreaField } from '../components/ui/TextAreaField'
import { usePageTitle } from '../hooks/usePageTitle'
import { listProjects } from '../services/projectService'
import {
  createBugFromResult,
  getTestResult,
  getTestRunById,
  readRunApiError,
  updateTestResult,
  updateTestStepResult,
} from '../services/testRunService'
import type { BugDraft } from '../types/bug'
import type { Project } from '../types/project'
import {
  TEST_RESULT_STATUSES,
  TEST_RUN_COMMENT_MAX_LENGTH,
  type TestResultStatus,
  type TestRun,
  type TestRunResult,
  type TestStepResult,
} from '../types/testRun'
import { formatIsoDateTime } from '../utils/bugDisplay'
import { bugDetailsPath, ROUTE_PATHS, testRunDetailsPath } from '../utils/routes'
import { canCreateBugFromFailure, canExecuteTests } from '../utils/testExecutionAccess'
import { formatTestResultStatus } from '../utils/testRunDisplay'
import './TestRunDetailsPage.css'

const EXECUTABLE_STATUSES: TestResultStatus[] = ['PASS', 'FAIL', 'BLOCKED', 'SKIPPED']

export function TestResultExecutionPage() {
  const { id, resultId } = useParams()
  const { user } = useAuth()
  const numericResultId = Number(resultId)
  const [run, setRun] = useState<TestRun | null>(null)
  const [result, setResult] = useState<TestRunResult | null>(null)
  const [projects, setProjects] = useState<Project[]>([])
  const [isLoading, setIsLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [actionError, setActionError] = useState<string | null>(null)
  const [overallStatus, setOverallStatus] = useState<TestResultStatus>('NOT_RUN')
  const [actualResult, setActualResult] = useState('')
  const [comment, setComment] = useState('')
  const [isSaving, setIsSaving] = useState(false)
  const [savingStepId, setSavingStepId] = useState<number | null>(null)
  const [isBugOpen, setIsBugOpen] = useState(false)
  const [isCreatingBug, setIsCreatingBug] = useState(false)

  usePageTitle(result?.testCaseId ?? 'Test execution')

  const load = useCallback(async () => {
    if (!id || !Number.isFinite(numericResultId)) {
      setError('This execution record was not found.')
      setIsLoading(false)
      return
    }
    setIsLoading(true)
    setError(null)
    try {
      const [nextRun, nextResult, nextProjects] = await Promise.all([
        getTestRunById(id),
        getTestResult(id, numericResultId),
        listProjects(),
      ])
      if (!nextRun) {
        setError('This test run was not found.')
        return
      }
      setRun(nextRun)
      setResult(nextResult)
      setProjects(nextProjects)
      setOverallStatus(nextResult.status)
      setActualResult(nextResult.actualResult)
      setComment(nextResult.comment)
    } catch (loadError) {
      setError(readRunApiError(loadError))
    } finally {
      setIsLoading(false)
    }
  }, [id, numericResultId])

  useEffect(() => {
    void load()
  }, [load])

  const canEdit = canExecuteTests(user?.role) && run?.status === 'IN_PROGRESS'
  const canCreateBug = canCreateBugFromFailure(user?.role) && result?.status === 'FAIL' && !result.bugCode
  const bugDraft = useMemo(() => buildBugDraft(run, result), [run, result])

  async function handleSaveOverall() {
    if (!id || !result) {
      return
    }
    setIsSaving(true)
    setActionError(null)
    try {
      const updated = await updateTestResult(id, result.id, overallStatus, actualResult, comment)
      setResult(updated)
    } catch (saveError) {
      setActionError(readRunApiError(saveError))
    } finally {
      setIsSaving(false)
    }
  }

  async function handleSaveStep(step: TestStepResult, status: TestResultStatus, actual: string, note: string) {
    if (!id || !result) {
      return
    }
    setSavingStepId(step.id)
    setActionError(null)
    try {
      const updated = await updateTestStepResult(id, result.id, step.id, status, actual, note)
      setResult(updated)
      setOverallStatus(updated.status)
    } catch (saveError) {
      setActionError(readRunApiError(saveError))
    } finally {
      setSavingStepId(null)
    }
  }

  async function handleCreateBug(draft: BugDraft) {
    if (!id || !result) {
      return
    }
    setIsCreatingBug(true)
    setActionError(null)
    try {
      await createBugFromResult(id, result.id, draft)
      setIsBugOpen(false)
      await load()
    } catch (bugError) {
      setActionError(readRunApiError(bugError))
    } finally {
      setIsCreatingBug(false)
    }
  }

  if (isLoading) {
    return <p className="tr-details__state">Loading execution…</p>
  }

  if (error || !run || !result) {
    return (
      <section>
        <h1 className="tr-details__title">Unable to open execution</h1>
        {error ? <Alert>{error}</Alert> : null}
        <Link to={id ? testRunDetailsPath(id) : ROUTE_PATHS.testRuns}>Back to test run</Link>
      </section>
    )
  }

  return (
    <section className="tr-details" data-testid="test-result-execution">
      <p className="tr-details__crumb">
        <Link to={ROUTE_PATHS.testRuns}>Test Runs</Link>
        {' / '}
        <Link to={testRunDetailsPath(run.id)}>{run.id}</Link>
        {' / '}
        {result.testCaseId}
      </p>
      <header className="tr-details__header">
        <div>
          <p className="tr-details__id">{result.testCaseId}</p>
          <h1 className="tr-details__title">{result.caseTitle}</h1>
          <TestRunStatusBadge status={run.status} />
        </div>
        <TestResultStatusBadge status={result.status} />
      </header>
      {actionError ? <Alert testId="execution-error">{actionError}</Alert> : null}

      <dl className="tr-details__meta">
        <div>
          <dt>Preconditions</dt>
          <dd>{result.preconditions || '—'}</dd>
        </div>
        <div>
          <dt>Expected result</dt>
          <dd>{result.expectedResult || '—'}</dd>
        </div>
        <div>
          <dt>Executed by</dt>
          <dd>{result.executedByName ?? '—'}</dd>
        </div>
        <div>
          <dt>Executed at</dt>
          <dd>{result.executedAt ? formatIsoDateTime(result.executedAt) : '—'}</dd>
        </div>
      </dl>

      {result.bugCode ? (
        <p className="tr-exec__bug">
          Linked bug: <Link to={bugDetailsPath(result.bugCode)}>{result.bugCode}</Link>
        </p>
      ) : null}

      <section className="tr-details__section">
        <h2>Steps</h2>
        {result.steps.length === 0 ? (
          <p className="tr-details__state">This snapshot has no steps.</p>
        ) : (
          <ul className="tr-exec">
            {result.steps.map((step) => (
              <StepCard
                key={step.id}
                step={step}
                canEdit={canEdit}
                isSaving={savingStepId === step.id}
                onSave={handleSaveStep}
              />
            ))}
          </ul>
        )}
      </section>

      <section className="tr-details__section">
        <h2>Overall result</h2>
        {canEdit ? (
          <>
            <SelectField
              id="overall-result"
              label="Result"
              value={overallStatus}
              data-testid="overall-result"
              options={TEST_RESULT_STATUSES.map((status) => ({
                value: status,
                label: formatTestResultStatus(status),
              }))}
              onChange={(event) => setOverallStatus(event.target.value as TestResultStatus)}
            />
            <TextAreaField
              id="overall-actual"
              label="Actual result"
              rows={3}
              value={actualResult}
              onChange={(event) => setActualResult(event.target.value)}
            />
            <TextAreaField
              id="overall-comment"
              label="Comment"
              rows={2}
              maxLength={TEST_RUN_COMMENT_MAX_LENGTH}
              value={comment}
              onChange={(event) => setComment(event.target.value)}
            />
            <Button
              data-testid="save-overall-result"
              loading={isSaving}
              loadingLabel="Saving…"
              onClick={() => void handleSaveOverall()}
            >
              Save overall result
            </Button>
          </>
        ) : (
          <>
            <p className="tr-exec__comment">Actual result: {result.actualResult || '—'}</p>
            <p className="tr-exec__comment">Comment: {result.comment || '—'}</p>
          </>
        )}
        {canCreateBug ? (
          <div className="tr-details__actions">
            <Button data-testid="create-bug-from-fail" onClick={() => setIsBugOpen(true)}>
              Create Bug
            </Button>
          </div>
        ) : null}
      </section>

      <BugFormModal
        isOpen={isBugOpen}
        title="Create bug from failed test"
        bug={null}
        initialDraft={bugDraft}
        lockProject
        projects={projects}
        people={[]}
        currentUser={user}
        isSubmitting={isCreatingBug}
        submitError={actionError}
        onClose={() => setIsBugOpen(false)}
        onSubmit={handleCreateBug}
      />
    </section>
  )
}

function StepCard({
  step,
  canEdit,
  isSaving,
  onSave,
}: {
  step: TestStepResult
  canEdit: boolean
  isSaving: boolean
  onSave: (step: TestStepResult, status: TestResultStatus, actual: string, comment: string) => Promise<void>
}) {
  const [status, setStatus] = useState<TestResultStatus>(step.status)
  const [actual, setActual] = useState(step.actualResult)
  const [comment, setComment] = useState(step.comment)

  useEffect(() => {
    setStatus(step.status)
    setActual(step.actualResult)
    setComment(step.comment)
  }, [step])

  return (
    <li className="tr-exec__item" data-testid={`step-result-${step.id}`}>
      <div className="tr-exec__head">
        <div>
          <p className="tr-exec__code">Step {step.stepNumber}</p>
          <p className="tr-exec__title">{step.action}</p>
          <p className="tr-exec__comment">Expected: {step.expectedResult || '—'}</p>
        </div>
        <TestResultStatusBadge status={step.status} />
      </div>
      {canEdit ? (
        <>
          <SelectField
            id={`step-status-${step.id}`}
            label="Step result"
            value={status}
            options={EXECUTABLE_STATUSES.map((item) => ({
              value: item,
              label: formatTestResultStatus(item),
            }))}
            onChange={(event) => setStatus(event.target.value as TestResultStatus)}
          />
          <TextAreaField
            id={`step-actual-${step.id}`}
            label="Actual result"
            rows={2}
            value={actual}
            onChange={(event) => setActual(event.target.value)}
          />
          <TextAreaField
            id={`step-comment-${step.id}`}
            label="Comment"
            rows={2}
            maxLength={TEST_RUN_COMMENT_MAX_LENGTH}
            value={comment}
            onChange={(event) => setComment(event.target.value)}
          />
          <Button
            loading={isSaving}
            loadingLabel="Saving…"
            onClick={() => void onSave(step, status, actual, comment)}
          >
            Save step
          </Button>
        </>
      ) : (
        <>
          <p className="tr-exec__comment">Actual result: {step.actualResult || '—'}</p>
          <p className="tr-exec__comment">Comment: {step.comment || '—'}</p>
        </>
      )}
    </li>
  )
}

function buildBugDraft(run: TestRun | null, result: TestRunResult | null): Partial<BugDraft> {
  if (!run || !result) {
    return {}
  }
  const failedSteps = result.steps.filter((step) => step.status === 'FAIL')
  const stepText = failedSteps
    .map(
      (step) =>
        `Step ${step.stepNumber}: ${step.action}\nExpected: ${step.expectedResult}\nActual: ${step.actualResult}`,
    )
    .join('\n\n')
  return {
    title: `Failed ${result.testCaseId}: ${result.caseTitle}`,
    description: [
      `Failed during test run ${run.id} (${run.name}).`,
      `Test case: ${result.testCaseId} — ${result.caseTitle}`,
      result.expectedResult ? `Expected result: ${result.expectedResult}` : null,
      result.actualResult ? `Actual result: ${result.actualResult}` : null,
      result.comment ? `Comment: ${result.comment}` : null,
      stepText ? `Failing steps:\n${stepText}` : null,
    ]
      .filter(Boolean)
      .join('\n\n'),
    projectId: run.projectId,
    priority: 'HIGH',
    severity: 'MAJOR',
    assigneeId: '',
    environment: '',
  }
}
