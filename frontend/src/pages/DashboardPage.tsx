import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { ProjectFormModal } from '../components/projects/ProjectFormModal'
import { Alert } from '../components/ui/Alert'
import { Button } from '../components/ui/Button'
import { ConfirmDialog } from '../components/ui/ConfirmDialog'
import { SelectField } from '../components/ui/SelectField'
import { StatusBadge } from '../components/ui/StatusBadge'
import { TextField } from '../components/ui/TextField'
import { PROJECTS_PAGE_SIZE, useProjectList } from '../hooks/useProjectList'
import { usePageTitle } from '../hooks/usePageTitle'
import { createProject, deleteProject, readProjectApiError, updateProject } from '../services/projectService'
import { listUsers } from '../services/userService'
import { PROJECT_STATUSES, type Project, type ProjectDraft } from '../types/project'
import { canCreateProject, canManageProject } from '../utils/projectAccess'
import { formatIsoDate, formatProjectStatus, isProjectStatus } from '../utils/projectDisplay'
import { projectDetailsPath } from '../utils/routes'
import './DashboardPage.css'
import './ProjectsPage.css'

export function DashboardPage() {
  usePageTitle('Dashboard')
  const { user } = useAuth()
  const list = useProjectList()
  const canCreate = canCreateProject(user?.role)
  const [formMode, setFormMode] = useState<'closed' | 'create' | 'edit'>('closed')
  const [selectedProject, setSelectedProject] = useState<Project | null>(null)
  const [isSaving, setIsSaving] = useState(false)
  const [projectToDelete, setProjectToDelete] = useState<Project | null>(null)
  const [isDeleting, setIsDeleting] = useState(false)
  const [actionError, setActionError] = useState<string | null>(null)
  const [ownerOptions, setOwnerOptions] = useState<Array<{ value: string; label: string }>>([])

  useEffect(() => {
    if (user?.role !== 'ADMIN') {
      return
    }
    let cancelled = false
    async function loadOwners() {
      try {
        const users = await listUsers()
        if (cancelled) {
          return
        }
        setOwnerOptions(
          users
            .filter((item) => item.role === 'PROJECT_MANAGER' && item.status === 'ACTIVE')
            .map((item) => ({ value: item.id, label: `${item.fullName} (${item.username})` })),
        )
      } catch {
        if (!cancelled) {
          setOwnerOptions([])
        }
      }
    }
    void loadOwners()
    return () => {
      cancelled = true
    }
  }, [user?.role])

  async function handleSave(draft: ProjectDraft) {
    setIsSaving(true)
    setActionError(null)
    try {
      if (formMode === 'edit' && selectedProject) {
        await updateProject(selectedProject, draft)
      } else {
        await createProject(draft)
        list.setPage(1)
      }
      setFormMode('closed')
      setSelectedProject(null)
      await list.reload()
    } catch (error) {
      setActionError(readProjectApiError(error))
    } finally {
      setIsSaving(false)
    }
  }

  async function handleDelete() {
    if (!projectToDelete) {
      return
    }
    setIsDeleting(true)
    setActionError(null)
    try {
      await deleteProject(projectToDelete)
      setProjectToDelete(null)
      await list.reload()
    } catch (error) {
      setActionError(readProjectApiError(error))
    } finally {
      setIsDeleting(false)
    }
  }

  const showEmptyCatalog = !list.isLoading && list.projects.length === 0
  const showNoResults = !list.isLoading && list.projects.length > 0 && list.filteredCount === 0
  const sectionTitle = user?.role === 'ADMIN' ? 'All Projects' : 'My Projects'

  return (
    <section className="dashboard" data-testid="dashboard-page">
      <header className="dashboard__header dashboard__header--split">
        <div>
          <h1 className="dashboard__title">Dashboard</h1>
          <p className="dashboard__subtitle">
            Open a project workspace to see its bug pipeline and statistics.
          </p>
        </div>
        {canCreate ? (
          <Button
            data-testid="create-project"
            onClick={() => {
              setSelectedProject(null)
              setActionError(null)
              setFormMode('create')
            }}
          >
            Create Project
          </Button>
        ) : null}
      </header>

      <section className="dashboard__projects" data-testid="dashboard-projects">
        <h2 className="dashboard__section-title">{sectionTitle}</h2>
        <div className="projects-page__toolbar">
          <TextField
            id="project-search"
            label="Search"
            placeholder="Search by name or code"
            value={list.search}
            data-testid="project-search"
            onChange={(event) => list.setSearch(event.target.value)}
          />
          <SelectField
            id="project-status-filter"
            label="Status"
            value={list.statusFilter}
            data-testid="project-status-filter"
            options={[
              { value: 'ALL', label: 'All statuses' },
              ...PROJECT_STATUSES.map((status) => ({
                value: status,
                label: formatProjectStatus(status),
              })),
            ]}
            onChange={(event) => {
              const value = event.target.value
              if (value === 'ALL' || isProjectStatus(value)) {
                list.setStatusFilter(value)
              }
            }}
          />
          <SelectField
            id="project-sort"
            label="Sort"
            value={`${list.sortKey}:${list.sortDirection}`}
            data-testid="project-sort"
            options={[
              { value: 'name:asc', label: 'Name A–Z' },
              { value: 'name:desc', label: 'Name Z–A' },
              { value: 'createdAt:desc', label: 'Newest first' },
              { value: 'createdAt:asc', label: 'Oldest first' },
            ]}
            onChange={(event) => {
              const [key, direction] = event.target.value.split(':')
              if (key === 'name' || key === 'createdAt') {
                list.setSort(key, direction === 'desc' ? 'desc' : 'asc')
              }
            }}
          />
        </div>

        {list.error ? <Alert>{list.error}</Alert> : null}
        {actionError ? <Alert testId="project-action-error">{actionError}</Alert> : null}

        {list.isLoading ? <p className="dashboard__state">Loading projects…</p> : null}
        {showEmptyCatalog ? (
          <p className="dashboard__state" data-testid="projects-empty">
            {canCreate
              ? 'No projects yet. Create the first project to open a workspace.'
              : 'No projects are available yet. Accept an invitation to join a team.'}
          </p>
        ) : null}
        {showNoResults ? (
          <p className="dashboard__state" data-testid="projects-no-results">
            No projects match the current search or filter.
          </p>
        ) : null}

        {!list.isLoading && list.filteredCount > 0 ? (
          <>
            <div className="project-card-grid" data-testid="project-card-grid">
              {list.pagedProjects.map((project) => {
                const canManage = canManageProject(user?.role, project.ownerId, user?.id)
                return (
                  <article
                    key={project.id}
                    className="project-card"
                    data-testid={`project-card-${project.id}`}
                  >
                    <Link className="project-card__main" to={projectDetailsPath(project.id)}>
                      <p className="project-card__code">{project.id}</p>
                      <h3 className="project-card__name">{project.name}</h3>
                      {project.description ? (
                        <p className="project-card__description">{project.description}</p>
                      ) : null}
                      <dl className="project-card__stats">
                        <div>
                          <dt>Status</dt>
                          <dd>
                            <StatusBadge status={project.status} />
                          </dd>
                        </div>
                        <div>
                          <dt>Owner</dt>
                          <dd>{project.ownerName || 'Unassigned'}</dd>
                        </div>
                        <div>
                          <dt>Team</dt>
                          <dd>{project.activeMemberCount ?? 0}</dd>
                        </div>
                        <div>
                          <dt>Bugs</dt>
                          <dd>{project.bugCount ?? 0}</dd>
                        </div>
                        <div>
                          <dt>Test cases</dt>
                          <dd>{project.testCaseCount ?? 0}</dd>
                        </div>
                      </dl>
                    </Link>
                    <div className="project-card__footer">
                      <span className="project-card__dates">
                        Created {formatIsoDate(project.createdAt)}
                      </span>
                      {canManage ? (
                        <div className="project-card__actions">
                          <Button
                            variant="ghost"
                            data-testid={`edit-project-${project.id}`}
                            onClick={() => {
                              setSelectedProject(project)
                              setActionError(null)
                              setFormMode('edit')
                            }}
                          >
                            Edit
                          </Button>
                          <Button
                            variant="danger"
                            data-testid={`delete-project-${project.id}`}
                            onClick={() => setProjectToDelete(project)}
                          >
                            Delete
                          </Button>
                        </div>
                      ) : null}
                    </div>
                  </article>
                )
              })}
            </div>
            <div className="projects-pagination" data-testid="projects-pagination">
              <Button
                variant="ghost"
                disabled={list.page <= 1}
                data-testid="projects-prev-page"
                onClick={() => list.setPage(list.page - 1)}
              >
                Previous
              </Button>
              <p className="projects-pagination__status">
                Page {list.page} of {list.totalPages} · {list.filteredCount} projects
                {list.filteredCount > PROJECTS_PAGE_SIZE ? ` · ${PROJECTS_PAGE_SIZE} per page` : ''}
              </p>
              <Button
                variant="ghost"
                disabled={list.page >= list.totalPages}
                data-testid="projects-next-page"
                onClick={() => list.setPage(list.page + 1)}
              >
                Next
              </Button>
            </div>
          </>
        ) : null}
      </section>

      <ProjectFormModal
        isOpen={formMode !== 'closed'}
        title={formMode === 'edit' ? 'Edit project' : 'Create project'}
        project={formMode === 'edit' ? selectedProject : null}
        isSubmitting={isSaving}
        submitError={actionError}
        showOwnerField={user?.role === 'ADMIN'}
        ownerOptions={ownerOptions}
        onClose={() => setFormMode('closed')}
        onSubmit={handleSave}
      />
      <ConfirmDialog
        isOpen={Boolean(projectToDelete)}
        title="Delete project"
        message={`Delete “${projectToDelete?.name ?? ''}”? The project is removed only if the API confirms it and no related records exist.`}
        confirmLabel="Delete"
        isBusy={isDeleting}
        onCancel={() => setProjectToDelete(null)}
        onConfirm={() => {
          void handleDelete()
        }}
      />
    </section>
  )
}
