import { Link } from 'react-router-dom'
import { BUG_STATUSES, type Bug } from '../../types/bug'
import { bugDetailsPath } from '../../utils/routes'
import { formatBugStatus, formatIsoDateTime } from '../../utils/bugDisplay'
import { BugPriorityBadge, BugSeverityBadge } from './BugBadges'
import './BugPipeline.css'

type BugPipelineProps = {
  bugs: Bug[]
}

export function BugPipeline({ bugs }: BugPipelineProps) {
  return (
    <section className="bug-pipeline" data-testid="bug-pipeline">
      <header className="bug-pipeline__header">
        <h2 className="bug-pipeline__title">Bug Pipeline</h2>
        <p className="bug-pipeline__copy">Defects for this project, grouped by lifecycle status.</p>
      </header>
      <div className="bug-pipeline__board">
        {BUG_STATUSES.map((status) => {
          const columnBugs = bugs.filter((bug) => bug.status === status)
          return (
            <section
              key={status}
              className="bug-pipeline__column"
              data-testid={`pipeline-column-${status}`}
            >
              <header className="bug-pipeline__column-head">
                <h3>{formatBugStatus(status)}</h3>
                <span data-testid={`pipeline-count-${status}`}>{columnBugs.length}</span>
              </header>
              <div className="bug-pipeline__cards">
                {columnBugs.length === 0 ? (
                  <p className="bug-pipeline__empty">No bugs</p>
                ) : (
                  columnBugs.map((bug) => (
                    <Link
                      key={bug.id}
                      className="bug-pipeline__card"
                      to={bugDetailsPath(bug.id)}
                      data-testid={`pipeline-card-${bug.id}`}
                    >
                      <p className="bug-pipeline__code">{bug.id}</p>
                      <p className="bug-pipeline__bug-title">{bug.title}</p>
                      <div className="bug-pipeline__meta">
                        <BugPriorityBadge priority={bug.priority} />
                        <BugSeverityBadge severity={bug.severity} />
                      </div>
                      <p className="bug-pipeline__assignee">
                        {bug.assigneeName || 'Unassigned'}
                      </p>
                      <p className="bug-pipeline__date">{formatIsoDateTime(bug.updatedAt)}</p>
                    </Link>
                  ))
                )}
              </div>
            </section>
          )
        })}
      </div>
    </section>
  )
}
