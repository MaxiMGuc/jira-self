import { StatCard } from '../ui/StatCard'
import type { ReleaseQuality } from '../../types/releaseQuality'
import './ReleaseQualityOverview.css'

type ReleaseQualityOverviewProps = {
  quality: ReleaseQuality | null
  isLoading: boolean
  error: string | null
}

export function ReleaseQualityOverview({ quality, isLoading, error }: ReleaseQualityOverviewProps) {
  return (
    <section className="rel-quality" data-testid="release-quality-overview">
      <h2>Quality Overview</h2>
      <p className="rel-quality__hint">
        Statistics use only test runs linked to this release. Pass rate is PASS ÷ (PASS + FAIL + BLOCKED +
        SKIPPED). Not run and in-progress results are excluded. This is not a release-readiness verdict.
      </p>
      {isLoading ? <p className="rel-quality__state">Loading quality overview…</p> : null}
      {error ? <p className="rel-quality__state" data-testid="release-quality-error">{error}</p> : null}
      {!isLoading && !error && quality ? <QualityBody quality={quality} /> : null}
    </section>
  )
}

function QualityBody({ quality }: { quality: ReleaseQuality }) {
  const { runs, results, metrics } = quality
  const empty = runs.totalRuns === 0
  return (
    <>
      {empty ? (
        <p className="rel-quality__state" data-testid="release-quality-empty">
          No linked test runs yet. Quality metrics stay empty until a run is created for this release.
        </p>
      ) : (
        <p className="rel-quality__hint">
          <a href="#release-test-runs">Open linked test runs</a>
        </p>
      )}
      <h3 className="rel-quality__subtitle">Run Overview</h3>
      <div className="rel-quality__grid">
        <StatCard label="Total Runs" value={String(runs.totalRuns)} testId="quality-total-runs" />
        <StatCard label="In Progress" value={String(runs.inProgressRuns)} testId="quality-in-progress-runs" />
        <StatCard label="Completed" value={String(runs.completedRuns)} testId="quality-completed-runs" />
        <StatCard label="Cancelled" value={String(runs.cancelledRuns)} testId="quality-cancelled-runs" />
      </div>
      <h3 className="rel-quality__subtitle">Execution Results</h3>
      <div className="rel-quality__grid rel-quality__grid--results">
        <ResultStat label="Passed" value={results.passed} tone="passed" testId="quality-passed" />
        <ResultStat label="Failed" value={results.failed} tone="failed" testId="quality-failed" />
        <ResultStat label="Blocked" value={results.blocked} tone="blocked" testId="quality-blocked" />
        <ResultStat label="Skipped" value={results.skipped} testId="quality-skipped" />
        <ResultStat label="Not Run" value={results.notRun} testId="quality-not-run" />
        <ResultStat label="In Progress" value={results.inProgress} testId="quality-in-progress-results" />
      </div>
      <div className="rel-quality__bar" aria-label="Result distribution">
        <BarSegment count={results.passed} total={results.totalResults} tone="passed" />
        <BarSegment count={results.failed} total={results.totalResults} tone="failed" />
        <BarSegment count={results.blocked} total={results.totalResults} tone="blocked" />
        <BarSegment count={results.skipped} total={results.totalResults} tone="skipped" />
        <BarSegment count={results.notRun + results.inProgress} total={results.totalResults} tone="not-run" />
      </div>
      <h3 className="rel-quality__subtitle">Quality Metrics</h3>
      <div className="rel-quality__grid">
        <StatCard
          label="Pass Rate"
          value={metrics.passRatePercent == null ? '—' : `${metrics.passRatePercent}%`}
          testId="quality-pass-rate"
        />
        <StatCard label="Executed" value={String(metrics.totalExecuted)} testId="quality-executed" />
        <StatCard label="Remaining" value={String(metrics.remainingTests)} testId="quality-remaining" />
      </div>
    </>
  )
}

function ResultStat({
  label,
  value,
  tone,
  testId,
}: {
  label: string
  value: number
  tone?: 'passed' | 'failed' | 'blocked'
  testId: string
}) {
  return (
    <div className={`rel-quality-stat${tone ? ` rel-quality-stat--${tone}` : ''}`} data-testid={testId}>
      <p className="rel-quality-stat__label">{label}</p>
      <p className="rel-quality-stat__value">{value}</p>
    </div>
  )
}

function BarSegment({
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
      className={`rel-quality-bar__seg rel-quality-bar__seg--${tone}`}
      style={{ flexGrow: count }}
    />
  )
}
