import { useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { DistributionChart, TrendChart } from '../components/reports/ReportCharts'
import { Alert } from '../components/ui/Alert'
import { SelectField } from '../components/ui/SelectField'
import { StatCard } from '../components/ui/StatCard'
import { usePageTitle } from '../hooks/usePageTitle'
import { listProjects } from '../services/projectService'
import { getProjectReport, readReportApiError } from '../services/reportService'
import type { Project } from '../types/project'
import type { ProjectReport, ReportPeriodCode } from '../types/projectReport'
import { formatIsoDate } from '../utils/projectDisplay'
import { releaseDetailsPath } from '../utils/routes'
import './ReportsPage.css'

const PERIOD_OPTIONS = [
  { value: '7d', label: 'Last 7 days' },
  { value: '30d', label: 'Last 30 days' },
  { value: '90d', label: 'Last 90 days' },
]

export function ReportsPage() {
  usePageTitle('Reports')
  const [searchParams, setSearchParams] = useSearchParams()
  const [projects, setProjects] = useState<Project[]>([])
  const [report, setReport] = useState<ProjectReport | null>(null)
  const [isLoadingProjects, setIsLoadingProjects] = useState(true)
  const [isLoadingReport, setIsLoadingReport] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const projectCode = searchParams.get('project') ?? ''
  const period = toPeriod(searchParams.get('period'))

  useEffect(() => {
    let cancelled = false
    async function loadProjects() {
      setIsLoadingProjects(true)
      try {
        const nextProjects = await listProjects()
        if (cancelled) {
          return
        }
        setProjects(nextProjects)
        const selected = searchParams.get('project')
        if (!selected && nextProjects[0]) {
          setSearchParams({ project: nextProjects[0].id, period }, { replace: true })
        }
      } catch (loadError) {
        if (!cancelled) {
          setError(readReportApiError(loadError))
        }
      } finally {
        if (!cancelled) {
          setIsLoadingProjects(false)
        }
      }
    }
    void loadProjects()
    return () => {
      cancelled = true
    }
    // Load the visible project list once; period/project stay in the URL.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  useEffect(() => {
    if (!projectCode) {
      setReport(null)
      return
    }
    let cancelled = false
    async function loadReport() {
      setIsLoadingReport(true)
      setError(null)
      try {
        const nextReport = await getProjectReport(projectCode, period)
        if (!cancelled) {
          setReport(nextReport)
        }
      } catch (loadError) {
        if (!cancelled) {
          setReport(null)
          setError(readReportApiError(loadError))
        }
      } finally {
        if (!cancelled) {
          setIsLoadingReport(false)
        }
      }
    }
    void loadReport()
    return () => {
      cancelled = true
    }
  }, [projectCode, period])

  function updateQuery(nextProject: string, nextPeriod: ReportPeriodCode) {
    setSearchParams({ project: nextProject, period: nextPeriod })
  }

  return (
    <section className="reports" data-testid="reports-page">
      <header className="reports__header">
        <div>
          <h1>Project Reports</h1>
          <p className="reports__hint">
            Snapshot counts are the current project state. Trend charts count records created in the selected
            period. Pass rate is PASS ÷ (PASS + FAIL + BLOCKED + SKIPPED). Cancelled runs are excluded from
            result totals.
          </p>
        </div>
      </header>
      {isLoadingProjects ? <p className="reports__state">Loading projects…</p> : null}
      {!isLoadingProjects && projects.length === 0 ? (
        <p className="reports__state" data-testid="reports-empty-projects">
          No visible projects. Reports are available after you can view a project.
        </p>
      ) : null}
      {projects.length > 0 ? (
        <div className="reports__filters">
          <SelectField
            id="report-project"
            label="Project"
            value={projectCode}
            options={projects.map((project) => ({ value: project.id, label: `${project.name} (${project.id})` }))}
            onChange={(event) => updateQuery(event.target.value, period)}
          />
          <SelectField
            id="report-period"
            label="Trend period"
            value={period}
            options={PERIOD_OPTIONS}
            onChange={(event) => updateQuery(projectCode, toPeriod(event.target.value))}
          />
        </div>
      ) : null}
      {error ? <Alert testId="reports-error">{error}</Alert> : null}
      {isLoadingReport ? <p className="reports__state">Loading report…</p> : null}
      {!isLoadingReport && report ? <ReportBody report={report} /> : null}
    </section>
  )
}

function ReportBody({ report }: { report: ProjectReport }) {
  const { summary, bugs, testing, releases, trends } = report
  return (
    <>
      <section>
        <h2>Project Summary</h2>
        <p className="reports__hint">Current snapshot for {report.project.name}.</p>
        <div className="reports__stats">
          <StatCard label="Bugs" value={String(summary.totalBugs)} testId="report-total-bugs" />
          <StatCard label="Open bugs" value={String(summary.openBugs)} testId="report-open-bugs" />
          <StatCard label="Test cases" value={String(summary.totalTestCases)} testId="report-total-cases" />
          <StatCard label="Test suites" value={String(summary.totalTestSuites)} testId="report-total-suites" />
          <StatCard label="Test runs" value={String(summary.totalTestRuns)} testId="report-total-runs" />
          <StatCard label="Releases" value={String(summary.totalReleases)} testId="report-total-releases" />
        </div>
      </section>
      <section>
        <h2>Bug Analytics</h2>
        <div className="reports__stats reports__stats--compact">
          <StatCard label="Unassigned" value={String(bugs.unassigned)} testId="report-unassigned-bugs" />
        </div>
        <div className="reports__charts">
          <DistributionChart title="By status" items={bugs.byStatus} testId="report-bugs-status" />
          <DistributionChart title="By priority" items={bugs.byPriority} testId="report-bugs-priority" />
          <DistributionChart title="By severity" items={bugs.bySeverity} testId="report-bugs-severity" />
        </div>
        <TrendChart title="Bugs created" points={trends.bugsCreated} testId="report-bugs-trend" />
      </section>
      <section>
        <h2>Test Execution Analytics</h2>
        <div className="reports__stats">
          <StatCard
            label="Pass rate"
            value={testing.metrics.passRatePercent == null ? '—' : `${testing.metrics.passRatePercent}%`}
            testId="report-pass-rate"
          />
          <StatCard label="Executed" value={String(testing.metrics.totalExecuted)} testId="report-executed" />
          <StatCard label="Remaining" value={String(testing.metrics.remainingTests)} testId="report-remaining" />
        </div>
        <div className="reports__charts">
          <DistributionChart
            title="Test runs"
            items={[
              { key: 'IN_PROGRESS', count: testing.runs.inProgressRuns },
              { key: 'COMPLETED', count: testing.runs.completedRuns },
              { key: 'CANCELLED', count: testing.runs.cancelledRuns },
            ]}
            testId="report-run-status"
          />
          <DistributionChart
            title="Test results"
            items={[
              { key: 'PASS', count: testing.results.passed },
              { key: 'FAIL', count: testing.results.failed },
              { key: 'BLOCKED', count: testing.results.blocked },
              { key: 'SKIPPED', count: testing.results.skipped },
              { key: 'NOT_RUN', count: testing.results.notRun },
              { key: 'IN_PROGRESS', count: testing.results.inProgress },
            ]}
            testId="report-result-status"
          />
        </div>
        <TrendChart title="Test runs created" points={trends.testRunsCreated} testId="report-runs-trend" />
      </section>
      <section>
        <h2>Release Analytics</h2>
        <div className="reports__charts">
          <DistributionChart title="By release status" items={releases.byStatus} testId="report-release-status" />
          <DistributionChart
            title="By quality gate"
            items={releases.byQualityGate}
            testId="report-release-gates"
          />
        </div>
        {releases.items.length === 0 ? (
          <p className="reports__state">No releases in this project.</p>
        ) : (
          <div className="rel-table-wrap">
            <table className="reports-table" data-testid="report-releases-table">
              <thead>
                <tr>
                  <th>Release</th>
                  <th>Version</th>
                  <th>Status</th>
                  <th>Target</th>
                  <th>Quality gate</th>
                  <th>Pass rate</th>
                </tr>
              </thead>
              <tbody>
                {releases.items.map((item) => (
                  <tr key={item.releaseCode}>
                    <td>
                      <Link to={releaseDetailsPath(item.releaseCode)}>
                        {item.releaseCode} — {item.name}
                      </Link>
                    </td>
                    <td>{item.version}</td>
                    <td>{item.status.replaceAll('_', ' ')}</td>
                    <td>{formatIsoDate(item.targetDate)}</td>
                    <td>{item.qualityGateStatus.replaceAll('_', ' ')}</td>
                    <td>{item.passRatePercent == null ? '—' : `${item.passRatePercent}%`}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </>
  )
}

function toPeriod(value: string | null): ReportPeriodCode {
  if (value === '7d' || value === '90d' || value === '30d') {
    return value
  }
  return '30d'
}
