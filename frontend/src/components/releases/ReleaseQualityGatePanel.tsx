import { useEffect, useState, type FormEvent } from 'react'
import type { QualityGateSettings, ReleaseQualityGate } from '../../types/releaseQualityGate'
import { Button } from '../ui/Button'
import { StatCard } from '../ui/StatCard'
import { TextField } from '../ui/TextField'
import './ReleaseQualityGatePanel.css'

type ReleaseQualityGatePanelProps = {
  gate: ReleaseQualityGate | null
  isLoading: boolean
  error: string | null
  canEdit: boolean
  isSaving: boolean
  saveError: string | null
  onSave: (settings: QualityGateSettings) => Promise<void>
}

export function ReleaseQualityGatePanel({
  gate,
  isLoading,
  error,
  canEdit,
  isSaving,
  saveError,
  onSave,
}: ReleaseQualityGatePanelProps) {
  return (
    <section className="rel-gate" data-testid="release-quality-gate">
      <h2>Quality Gate</h2>
      <p className="rel-gate__hint">
        The backend evaluates linked test runs. Cancelled runs are listed separately and are excluded from
        result counts. Pass rate uses the exact ratio, not the rounded display value. A passed gate does not
        release the version automatically.
      </p>
      {isLoading ? <p className="rel-gate__state">Loading quality gate…</p> : null}
      {error ? (
        <p className="rel-gate__state" data-testid="release-quality-gate-error">
          {error}
        </p>
      ) : null}
      {!isLoading && !error && gate ? (
        <GateBody
          gate={gate}
          canEdit={canEdit}
          isSaving={isSaving}
          saveError={saveError}
          onSave={onSave}
        />
      ) : null}
    </section>
  )
}

function GateBody({
  gate,
  canEdit,
  isSaving,
  saveError,
  onSave,
}: {
  gate: ReleaseQualityGate
  canEdit: boolean
  isSaving: boolean
  saveError: string | null
  onSave: (settings: QualityGateSettings) => Promise<void>
}) {
  const { settings, evaluation } = gate
  const statusClass = evaluation.status.toLowerCase().replaceAll('_', '-')
  return (
    <>
      <p
        className={`rel-gate__status rel-gate__status--${statusClass}`}
        data-testid="quality-gate-status"
      >
        {formatGateStatus(evaluation.status)}
      </p>
      {evaluation.reason ? <p className="rel-gate__reason">{evaluation.reason}</p> : null}
      <div className="rel-gate__grid">
        <StatCard
          label="Required pass rate"
          value={`${settings.minimumPassRatePercent}%`}
          testId="gate-required-pass-rate"
        />
        <StatCard
          label="Actual pass rate"
          value={formatPassRate(evaluation.actualPassRate, evaluation.displayedPassRatePercent)}
          testId="gate-actual-pass-rate"
        />
        <StatCard label="Failed" value={String(evaluation.failed)} testId="gate-failed" />
        <StatCard label="Blocked" value={String(evaluation.blocked)} testId="gate-blocked" />
        <StatCard label="Not Run" value={String(evaluation.notRun)} testId="gate-not-run" />
        <StatCard
          label="In Progress Runs"
          value={String(evaluation.inProgressRuns)}
          testId="gate-in-progress-runs"
        />
        <StatCard
          label="Completed Runs"
          value={String(evaluation.completedRuns)}
          testId="gate-completed-runs"
        />
        <StatCard
          label="Cancelled Runs (excluded)"
          value={String(evaluation.cancelledRuns)}
          testId="gate-cancelled-runs"
        />
      </div>
      <h3 className="rel-gate__subtitle">Criteria</h3>
      <div className="rel-table-wrap">
        <table className="rel-gate-table" data-testid="quality-gate-criteria">
          <thead>
            <tr>
              <th>Criterion</th>
              <th>Actual</th>
              <th>Expected</th>
              <th>Result</th>
            </tr>
          </thead>
          <tbody>
            {evaluation.criteria.map((criterion) => (
              <tr key={criterion.code} data-testid={`gate-criterion-${criterion.code}`}>
                <td>{criterion.name}</td>
                <td>{formatActual(criterion.actualValue)}</td>
                <td>{formatExpected(criterion.code, criterion.expectedValue)}</td>
                <td>
                  <span className={`rel-gate-pill rel-gate-pill--${criterion.result.toLowerCase()}`}>
                    {criterion.result}
                  </span>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {canEdit ? (
        <GateSettingsForm settings={settings} isSaving={isSaving} saveError={saveError} onSave={onSave} />
      ) : (
        <p className="rel-gate__hint">You can view this gate. Only an administrator or the project owner can change thresholds.</p>
      )}
    </>
  )
}

function GateSettingsForm({
  settings,
  isSaving,
  saveError,
  onSave,
}: {
  settings: QualityGateSettings
  isSaving: boolean
  saveError: string | null
  onSave: (settings: QualityGateSettings) => Promise<void>
}) {
  const [form, setForm] = useState(toForm(settings))
  const [formError, setFormError] = useState<string | null>(null)

  useEffect(() => {
    setForm(toForm(settings))
  }, [settings])

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const parsed = parseForm(form)
    if ('error' in parsed) {
      setFormError(parsed.error)
      return
    }
    setFormError(null)
    await onSave(parsed.settings)
  }

  return (
    <form className="rel-gate-form" data-testid="quality-gate-form" onSubmit={(event) => void handleSubmit(event)}>
      <h3 className="rel-gate__subtitle">Edit thresholds</h3>
      {formError ? <p className="rel-gate__state">{formError}</p> : null}
      {saveError ? <p className="rel-gate__state">{saveError}</p> : null}
      <div className="rel-gate-form__grid">
        <TextField
          id="gate-min-pass-rate"
          label="Minimum pass rate (%)"
          type="number"
          min={0}
          max={100}
          value={form.minimumPassRatePercent}
          onChange={(event) => setForm({ ...form, minimumPassRatePercent: event.target.value })}
        />
        <TextField
          id="gate-max-failed"
          label="Maximum failed"
          type="number"
          min={0}
          value={form.maximumFailed}
          onChange={(event) => setForm({ ...form, maximumFailed: event.target.value })}
        />
        <TextField
          id="gate-max-blocked"
          label="Maximum blocked"
          type="number"
          min={0}
          value={form.maximumBlocked}
          onChange={(event) => setForm({ ...form, maximumBlocked: event.target.value })}
        />
        <TextField
          id="gate-max-not-run"
          label="Maximum not run"
          type="number"
          min={0}
          value={form.maximumNotRun}
          onChange={(event) => setForm({ ...form, maximumNotRun: event.target.value })}
        />
        <TextField
          id="gate-max-in-progress"
          label="Maximum in-progress runs"
          type="number"
          min={0}
          value={form.maximumInProgressRuns}
          onChange={(event) => setForm({ ...form, maximumInProgressRuns: event.target.value })}
        />
        <TextField
          id="gate-min-completed"
          label="Minimum completed runs"
          type="number"
          min={0}
          value={form.minimumCompletedRuns}
          onChange={(event) => setForm({ ...form, minimumCompletedRuns: event.target.value })}
        />
      </div>
      <Button type="submit" loading={isSaving} loadingLabel="Saving…" data-testid="save-quality-gate">
        Save quality gate
      </Button>
    </form>
  )
}

function toForm(settings: QualityGateSettings) {
  return {
    minimumPassRatePercent: String(settings.minimumPassRatePercent),
    maximumFailed: String(settings.maximumFailed),
    maximumBlocked: String(settings.maximumBlocked),
    maximumNotRun: String(settings.maximumNotRun),
    maximumInProgressRuns: String(settings.maximumInProgressRuns),
    minimumCompletedRuns: String(settings.minimumCompletedRuns),
  }
}

function parseForm(form: ReturnType<typeof toForm>): { settings: QualityGateSettings } | { error: string } {
  const minimumPassRatePercent = Number(form.minimumPassRatePercent)
  const maximumFailed = Number(form.maximumFailed)
  const maximumBlocked = Number(form.maximumBlocked)
  const maximumNotRun = Number(form.maximumNotRun)
  const maximumInProgressRuns = Number(form.maximumInProgressRuns)
  const minimumCompletedRuns = Number(form.minimumCompletedRuns)
  if (
    !Number.isInteger(minimumPassRatePercent)
    || minimumPassRatePercent < 0
    || minimumPassRatePercent > 100
  ) {
    return { error: 'Minimum pass rate must be a whole number from 0 to 100.' }
  }
  const counts = [maximumFailed, maximumBlocked, maximumNotRun, maximumInProgressRuns, minimumCompletedRuns]
  if (counts.some((value) => !Number.isInteger(value) || value < 0)) {
    return { error: 'Limits cannot be negative and must be whole numbers.' }
  }
  return {
    settings: {
      minimumPassRatePercent,
      maximumFailed,
      maximumBlocked,
      maximumNotRun,
      maximumInProgressRuns,
      minimumCompletedRuns,
    },
  }
}

function formatGateStatus(status: string) {
  if (status === 'NOT_EVALUATED') {
    return 'NOT EVALUATED'
  }
  return status
}

function formatPassRate(actual: number | null, displayed: number | null) {
  if (actual == null) {
    return '—'
  }
  const exact = Number.isInteger(actual) ? String(actual) : actual.toFixed(2)
  return displayed == null ? `${exact}%` : `${exact}% (display ${displayed}%)`
}

function formatActual(value: number | null) {
  if (value == null) {
    return '—'
  }
  return Number.isInteger(value) ? String(value) : value.toFixed(4).replace(/0+$/, '').replace(/\.$/, '')
}

function formatExpected(code: string, value: number) {
  if (code === 'MINIMUM_PASS_RATE') {
    return `≥ ${value}`
  }
  if (code === 'MINIMUM_COMPLETED_RUNS') {
    return `≥ ${value}`
  }
  return `≤ ${value}`
}
