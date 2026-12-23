import type { NamedCount, TrendPoint } from '../../types/projectReport'
import './ReportCharts.css'

export function DistributionChart({
  title,
  items,
  testId,
}: {
  title: string
  items: NamedCount[]
  testId: string
}) {
  const max = Math.max(1, ...items.map((item) => item.count))
  const total = items.reduce((sum, item) => sum + item.count, 0)
  return (
    <article className="report-chart" data-testid={testId}>
      <h3>{title}</h3>
      {total === 0 ? (
        <p className="report-chart__empty">No data yet.</p>
      ) : (
        <ul className="report-chart__list">
          {items.map((item) => (
            <li key={item.key}>
              <span className="report-chart__label">{formatKey(item.key)}</span>
              <span className="report-chart__track">
                <span
                  className="report-chart__fill"
                  style={{ width: `${(item.count / max) * 100}%` }}
                />
              </span>
              <span className="report-chart__value">{item.count}</span>
            </li>
          ))}
        </ul>
      )}
    </article>
  )
}

export function TrendChart({
  title,
  points,
  testId,
}: {
  title: string
  points: TrendPoint[]
  testId: string
}) {
  const max = Math.max(1, ...points.map((point) => point.count))
  const total = points.reduce((sum, point) => sum + point.count, 0)
  return (
    <article className="report-chart" data-testid={testId}>
      <h3>{title}</h3>
      <p className="report-chart__hint">Created in the selected period. Current snapshot metrics are separate.</p>
      {total === 0 ? (
        <p className="report-chart__empty">No records were created in this period.</p>
      ) : null}
      <div className="report-trend" role="img" aria-label={title}>
        {points.map((point) => (
          <div key={point.date} className="report-trend__col" title={`${point.date}: ${point.count}`}>
            <span
              className="report-trend__bar"
              style={{ height: `${(point.count / max) * 100}%` }}
            />
          </div>
        ))}
      </div>
      <div className="report-trend__axis">
        <span>{points[0]?.date ?? ''}</span>
        <span>{points[points.length - 1]?.date ?? ''}</span>
      </div>
    </article>
  )
}

function formatKey(key: string) {
  return key.replaceAll('_', ' ')
}
