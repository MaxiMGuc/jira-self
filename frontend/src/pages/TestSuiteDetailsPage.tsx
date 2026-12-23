import { useCallback, useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { AddTestCasesModal } from '../components/testSuites/AddTestCasesModal'
import { TestSuiteFormModal } from '../components/testSuites/TestSuiteFormModal'
import { TestCasePriorityBadge, TestCaseStatusBadge } from '../components/testCases/TestCaseBadges'
import { Alert } from '../components/ui/Alert'
import { Button } from '../components/ui/Button'
import { ConfirmDialog } from '../components/ui/ConfirmDialog'
import { usePageTitle } from '../hooks/usePageTitle'
import { listBackendTestCases } from '../services/backendTestCaseService'
import { listProjects } from '../services/projectService'
import {
  getTestSuiteById,
  readSuiteApiError,
  updateTestSuite,
} from '../services/testSuiteService'
import type { Project } from '../types/project'
import type { TestCase } from '../types/testCase'
import type { TestSuite, TestSuiteFormData } from '../types/testSuite'
import { formatIsoDateTime } from '../utils/bugDisplay'
import { projectDetailsPath, ROUTE_PATHS, testCaseDetailsPath } from '../utils/routes'
import { canManageSuites } from '../utils/testExecutionAccess'
import './TestSuiteDetailsPage.css'

export function TestSuiteDetailsPage() {
  const { id } = useParams()
  const { user } = useAuth()
  const [suite, setSuite] = useState<TestSuite | null>(null)
  const [project, setProject] = useState<Project | null>(null)
  const [projects, setProjects] = useState<Project[]>([])
  const [allCases, setAllCases] = useState<TestCase[]>([])
  const [isLoading, setIsLoading] = useState(true)
  const [notFound, setNotFound] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [isEditing, setIsEditing] = useState(false)
  const [isSaving, setIsSaving] = useState(false)
  const [saveError, setSaveError] = useState<string | null>(null)
  const [isAdding, setIsAdding] = useState(false)
  const [isAddOpen, setIsAddOpen] = useState(false)
  const [membershipError, setMembershipError] = useState<string | null>(null)
  const [toRemove, setToRemove] = useState<TestCase | null>(null)
  const [isRemoving, setIsRemoving] = useState(false)

  usePageTitle(suite?.id ?? 'Test Suite')

  const load = useCallback(async () => {
    if (!id) {
      setNotFound(true)
      setIsLoading(false)
      return
    }
    setIsLoading(true)
    setError(null)
    try {
      const nextProjects = await listProjects()
      const [nextSuite, nextCases] = await Promise.all([
        getTestSuiteById(id),
        listBackendTestCases(nextProjects, []),
      ])
      if (!nextSuite) {
        setSuite(null)
        setNotFound(true)
        return
      }
      setSuite(nextSuite)
      setProjects(nextProjects)
      setAllCases(nextCases)
      setProject(nextProjects.find((item) => item.id === nextSuite.projectId) ?? null)
      setNotFound(false)
    } catch (loadError) {
      setError(readSuiteApiError(loadError))
    } finally {
      setIsLoading(false)
    }
  }, [id])

  useEffect(() => {
    void load()
  }, [load])

  async function saveMembership(nextDatabaseIds: number[]) {
    if (!suite) {
      return
    }
    await updateTestSuite(
      suite.id,
      { name: suite.name, description: suite.description, projectId: suite.projectId },
      nextDatabaseIds,
    )
    await load()
  }

  function memberDatabaseIds(): number[] {
    return (suite?.testCases ?? []).map((item) => item.id)
  }

  async function handleSave(form: TestSuiteFormData) {
    if (!suite) {
      return
    }
    setIsSaving(true)
    setSaveError(null)
    try {
      await updateTestSuite(suite.id, form, memberDatabaseIds())
      setIsEditing(false)
      await load()
    } catch (saveErr) {
      setSaveError(readSuiteApiError(saveErr))
    } finally {
      setIsSaving(false)
    }
  }

  async function handleAdd(testCaseDatabaseIds: number[]) {
    if (!suite) {
      return
    }
    setIsAdding(true)
    setMembershipError(null)
    try {
      await saveMembership([...memberDatabaseIds(), ...testCaseDatabaseIds])
      setIsAddOpen(false)
    } catch (addError) {
      setMembershipError(readSuiteApiError(addError))
    } finally {
      setIsAdding(false)
    }
  }

  async function handleRemove() {
    if (!suite || !toRemove) {
      return
    }
    setIsRemoving(true)
    setMembershipError(null)
    try {
      const remaining = (suite.testCases ?? [])
        .filter((item) => item.code !== toRemove.id)
        .map((item) => item.id)
      await saveMembership(remaining)
      setToRemove(null)
    } catch (removeError) {
      setMembershipError(readSuiteApiError(removeError))
    } finally {
      setIsRemoving(false)
    }
  }

  if (isLoading) {
    return <p className="ts-details__state">Loading test suite…</p>
  }

  if (error) {
    return (
      <section>
        <h1 className="ts-details__title">Unable to load suite</h1>
        <Alert>{error}</Alert>
        <Link to={ROUTE_PATHS.testSuites}>Back to test suites</Link>
      </section>
    )
  }

  if (notFound || !suite) {
    return (
      <section data-testid="test-suite-not-found">
        <h1 className="ts-details__title">Test suite not found</h1>
        <p className="ts-details__state">This test suite does not exist in PostgreSQL.</p>
        <p>
          <Link to={ROUTE_PATHS.testSuites}>Back to test suites</Link>
        </p>
      </section>
    )
  }

  const canManage = canManageSuites(user?.role, project?.ownerId, user?.id)
  const projectCases = allCases.filter((item) => item.projectId === suite.projectId)
  const members = [...(suite.testCases ?? [])].sort((left, right) => left.position - right.position)

  return (
    <section className="ts-details" data-testid="test-suite-details">
      <p className="ts-details__crumb">
        <Link to={ROUTE_PATHS.testSuites}>Test Suites</Link>
        {' / '}
        {suite.id}
      </p>
      <header className="ts-details__header">
        <div>
          <p className="ts-details__id">{suite.id}</p>
          <h1 className="ts-details__title">{suite.name}</h1>
          <p className="ts-details__description">{suite.description || 'No description provided.'}</p>
        </div>
        {canManage ? (
          <Button
            variant="ghost"
            data-testid="edit-test-suite-details"
            onClick={() => {
              setSaveError(null)
              setIsEditing(true)
            }}
          >
            Edit
          </Button>
        ) : null}
      </header>

      <dl className="ts-details__meta">
        <div>
          <dt>Project</dt>
          <dd>
            {project ? (
              <Link to={projectDetailsPath(project.id)} data-testid="test-suite-project-link">
                {project.name}
              </Link>
            ) : (
              <span>Unknown project</span>
            )}
          </dd>
        </div>
        <div>
          <dt>Test cases</dt>
          <dd data-testid="test-suite-case-count">{suite.testCaseIds.length}</dd>
        </div>
        <div>
          <dt>Created</dt>
          <dd>{formatIsoDateTime(suite.createdAt)}</dd>
        </div>
        <div>
          <dt>Updated</dt>
          <dd>{formatIsoDateTime(suite.updatedAt)}</dd>
        </div>
      </dl>

      <section className="ts-details__section">
        {membershipError ? <Alert>{membershipError}</Alert> : null}
        <div className="ts-details__section-head">
          <div>
            <h2>Test cases in this suite</h2>
            <p className="ts-details__hint">
              Editing this list does not change historical test runs created from the suite.
            </p>
          </div>
          {canManage ? (
            <Button data-testid="open-add-test-cases" onClick={() => setIsAddOpen(true)}>
              Add Test Cases
            </Button>
          ) : null}
        </div>

        {members.length === 0 ? (
          <div className="ts-details__empty" data-testid="test-suite-empty-cases">
            <p>No test cases in this suite yet.</p>
          </div>
        ) : (
          <div className="ts-table-wrap">
            <table className="ts-member-table" data-testid="suite-test-cases-table">
              <thead>
                <tr>
                  <th>ID</th>
                  <th>Title</th>
                  <th>Status</th>
                  <th>Priority</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {members.map((member) => {
                  const catalog = allCases.find((item) => item.id === member.code) ?? null
                  return (
                    <tr key={member.id} data-testid={`suite-case-row-${member.code}`}>
                      <td>
                        <Link to={testCaseDetailsPath(member.code)}>{member.code}</Link>
                      </td>
                      <td>
                        <Link to={testCaseDetailsPath(member.code)}>{member.title}</Link>
                      </td>
                      <td>
                        {catalog ? <TestCaseStatusBadge status={catalog.status} /> : '—'}
                      </td>
                      <td>
                        {catalog ? <TestCasePriorityBadge priority={catalog.priority} /> : '—'}
                      </td>
                      <td>
                        <div className="ts-table__actions">
                          <Link className="ts-table__open" to={testCaseDetailsPath(member.code)}>
                            Open
                          </Link>
                          {canManage && catalog ? (
                            <Button variant="danger" onClick={() => setToRemove(catalog)}>
                              Remove
                            </Button>
                          ) : null}
                        </div>
                      </td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <TestSuiteFormModal
        isOpen={isEditing}
        title="Edit test suite"
        suite={suite}
        projects={projects}
        testCases={allCases}
        isLoadingTestCases={false}
        testCaseLoadError={null}
        isSubmitting={isSaving}
        submitError={saveError}
        onClose={() => setIsEditing(false)}
        onSubmit={handleSave}
      />
      <AddTestCasesModal
        isOpen={isAddOpen}
        projectName={project?.name ?? 'Unknown project'}
        includedDatabaseIds={memberDatabaseIds()}
        candidates={projectCases}
        isSubmitting={isAdding}
        submitError={membershipError}
        onClose={() => setIsAddOpen(false)}
        onAdd={handleAdd}
      />
      <ConfirmDialog
        isOpen={Boolean(toRemove)}
        title="Remove from suite"
        message={`Remove “${toRemove?.id ?? ''}” from this suite? The test case itself will not be deleted.`}
        confirmLabel="Remove"
        isBusy={isRemoving}
        onCancel={() => setToRemove(null)}
        onConfirm={() => {
          void handleRemove()
        }}
      />
    </section>
  )
}
