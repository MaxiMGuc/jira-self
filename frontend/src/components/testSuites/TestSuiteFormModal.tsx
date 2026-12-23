import { useEffect, useMemo, useState, type FormEvent } from 'react'
import type { Project } from '../../types/project'
import type { TestCase } from '../../types/testCase'
import {
  TEST_SUITE_DESCRIPTION_MAX_LENGTH,
  TEST_SUITE_NAME_MAX_LENGTH,
  type TestSuite,
  type TestSuiteFormData,
} from '../../types/testSuite'
import { Alert } from '../ui/Alert'
import { Button } from '../ui/Button'
import { Modal } from '../ui/Modal'
import { SelectField } from '../ui/SelectField'
import { TextAreaField } from '../ui/TextAreaField'
import { TextField } from '../ui/TextField'
import { formatTestCasePriority, formatTestCaseStatus } from '../../utils/testCaseDisplay'
import './TestSuiteFormModal.css'

type TestSuiteFormModalProps = {
  isOpen: boolean
  title: string
  suite: TestSuite | null
  projects: Project[]
  testCases: TestCase[]
  isLoadingTestCases: boolean
  testCaseLoadError: string | null
  isSubmitting: boolean
  submitError?: string | null
  onClose: () => void
  onSubmit: (form: TestSuiteFormData) => Promise<void>
}

type FormErrors = {
  name?: string
  description?: string
  projectId?: string
}

export function TestSuiteFormModal({
  isOpen,
  title,
  suite,
  projects,
  testCases,
  isLoadingTestCases,
  testCaseLoadError,
  isSubmitting,
  submitError,
  onClose,
  onSubmit,
}: TestSuiteFormModalProps) {
  const [name, setName] = useState('')
  const [description, setDescription] = useState('')
  const [projectId, setProjectId] = useState('')
  const [caseSearch, setCaseSearch] = useState('')
  const [selectedCaseDatabaseIds, setSelectedCaseDatabaseIds] = useState<number[]>([])
  const [errors, setErrors] = useState<FormErrors>({})

  useEffect(() => {
    if (!isOpen) {
      return
    }
    setName(suite?.name ?? '')
    setDescription(suite?.description ?? '')
    setProjectId(suite?.projectId ?? projects[0]?.id ?? '')
    setCaseSearch('')
    setSelectedCaseDatabaseIds([])
    setErrors({})
  }, [isOpen, projects, suite])

  const projectChanged = Boolean(suite && suite.projectId !== projectId)
  const availableCases = useMemo(() => {
    const query = caseSearch.trim().toLowerCase()
    return testCases.filter((testCase) => {
      const matchesProject = testCase.projectId === projectId
      const matchesSearch =
        query.length === 0 ||
        testCase.id.toLowerCase().includes(query) ||
        testCase.title.toLowerCase().includes(query)
      return matchesProject && matchesSearch
    })
  }, [caseSearch, projectId, testCases])

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const nextErrors = validateSuiteForm(name, description, projectId)
    setErrors(nextErrors)
    if (Object.keys(nextErrors).length > 0) {
      return
    }
    await onSubmit({
      name: name.trim(),
      description: description.trim(),
      projectId,
      testCaseDatabaseIds: suite ? undefined : selectedCaseDatabaseIds,
    })
  }

  return (
    <Modal title={title} isOpen={isOpen} onClose={onClose} testId="test-suite-form-modal">
      {submitError ? <Alert>{submitError}</Alert> : null}
      {testCaseLoadError && !suite ? <Alert>{testCaseLoadError}</Alert> : null}
      <form className="ts-form" onSubmit={handleSubmit} noValidate>
        <TextField
          id="test-suite-name"
          label="Name"
          value={name}
          maxLength={TEST_SUITE_NAME_MAX_LENGTH}
          error={errors.name}
          data-testid="test-suite-name"
          onChange={(event) => setName(event.target.value)}
        />
        <TextAreaField
          id="test-suite-description"
          label="Description"
          rows={3}
          value={description}
          maxLength={TEST_SUITE_DESCRIPTION_MAX_LENGTH}
          error={errors.description}
          data-testid="test-suite-description"
          onChange={(event) => setDescription(event.target.value)}
        />
        <SelectField
          id="test-suite-project"
          label="Project"
          value={projectId}
          error={errors.projectId}
          data-testid="test-suite-project"
          options={projects.map((project) => ({ value: project.id, label: project.name }))}
          onChange={(event) => {
            const nextProjectId = event.target.value
            setProjectId(nextProjectId)
            setSelectedCaseDatabaseIds((current) =>
              current.filter((databaseId) =>
                testCases.some(
                  (testCase) => testCase.databaseId === databaseId && testCase.projectId === nextProjectId,
                ),
              ),
            )
          }}
        />
        {projectChanged ? (
          <p className="ts-form__hint">
            Changing the project keeps only test cases that belong to the new project. Other cases stay
            in the catalog and are removed from this suite.
          </p>
        ) : (
          <p className="ts-form__hint">
            {suite ? 'Manage this suite’s cases from its details page.' : 'Choose existing test cases for this suite.'}
          </p>
        )}
        {!suite ? (
          <section className="ts-form__cases" aria-label="Test cases for suite">
            <div className="ts-form__cases-head">
              <span>Test cases</span>
              <span>{selectedCaseDatabaseIds.length} selected</span>
            </div>
            <TextField
              id="test-suite-case-search"
              label="Search test cases"
              placeholder="Search by ID or title"
              value={caseSearch}
              onChange={(event) => setCaseSearch(event.target.value)}
            />
            {isLoadingTestCases ? (
              <p className="ts-form__cases-empty">Loading test cases…</p>
            ) : availableCases.length === 0 ? (
              <p className="ts-form__cases-empty">
                {testCaseLoadError
                  ? 'Test cases could not be loaded. You can create an empty suite and add cases from its details.'
                  : testCases.some((testCase) => testCase.projectId === projectId)
                    ? 'No test cases match the search.'
                    : 'This project has no test cases yet.'}
              </p>
            ) : (
              <ul className="ts-form__cases-list" data-testid="create-suite-test-cases">
                {availableCases.map((testCase) => (
                  <li key={testCase.id}>
                    <label className="ts-form__case-option">
                      <input
                        type="checkbox"
                        checked={
                          testCase.databaseId != null && selectedCaseDatabaseIds.includes(testCase.databaseId)
                        }
                        data-testid={`create-suite-case-${testCase.id}`}
                        disabled={testCase.databaseId == null}
                        onChange={() => {
                          if (testCase.databaseId == null) {
                            return
                          }
                          setSelectedCaseDatabaseIds((current) =>
                            current.includes(testCase.databaseId!)
                              ? current.filter((id) => id !== testCase.databaseId)
                              : [...current, testCase.databaseId!],
                          )
                        }}
                      />
                      <span className="ts-form__case-copy">
                        <strong>{testCase.id}</strong>
                        <span>{testCase.title}</span>
                        <small>{formatTestCaseStatus(testCase.status)} · {formatTestCasePriority(testCase.priority)}</small>
                      </span>
                    </label>
                  </li>
                ))}
              </ul>
            )}
          </section>
        ) : null}
        <div className="ui-modal-actions">
          <Button variant="ghost" type="button" disabled={isSubmitting} onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" loading={isSubmitting} loadingLabel="Saving…" data-testid="save-test-suite">
            Save
          </Button>
        </div>
      </form>
    </Modal>
  )
}

function validateSuiteForm(name: string, description: string, projectId: string): FormErrors {
  const errors: FormErrors = {}
  const trimmedName = name.trim()
  const trimmedDescription = description.trim()
  if (!trimmedName) {
    errors.name = 'Name is required.'
  } else if (trimmedName.length > TEST_SUITE_NAME_MAX_LENGTH) {
    errors.name = `Name must be ${TEST_SUITE_NAME_MAX_LENGTH} characters or fewer.`
  }
  if (trimmedDescription.length > TEST_SUITE_DESCRIPTION_MAX_LENGTH) {
    errors.description = `Description must be ${TEST_SUITE_DESCRIPTION_MAX_LENGTH} characters or fewer.`
  }
  if (!projectId) {
    errors.projectId = 'Select a project.'
  }
  return errors
}
