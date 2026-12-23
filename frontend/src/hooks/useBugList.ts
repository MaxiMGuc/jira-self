import { useCallback, useEffect, useMemo, useState } from 'react'
import { listBackendBugs, readBugApiError } from '../services/backendBugService'
import { useProjectQueryParam } from './useProjectQueryParam'
import { listProjects, readProjectApiError } from '../services/projectService'
import type { Bug, BugPriority, BugSeverity, BugStatus, Person } from '../types/bug'
import type { Project } from '../types/project'
import { compareBugs, type BugSortKey } from '../utils/bugDisplay'
import type { SortDirection } from '../utils/projectDisplay'

export const BUGS_PAGE_SIZE = 8

export type BugListItem = Bug & {
  projectName: string
  assigneeName: string
  reporterName: string
}

export type BugFilters = {
  projectId: string
  status: string
  priority: string
  severity: string
  assigneeId: string
}

const EMPTY_FILTERS: BugFilters = {
  projectId: 'ALL',
  status: 'ALL',
  priority: 'ALL',
  severity: 'ALL',
  assigneeId: 'ALL',
}

export function useBugList() {
  const [bugs, setBugs] = useState<Bug[]>([])
  const [projects, setProjects] = useState<Project[]>([])
  const [people, setPeople] = useState<Person[]>([])
  const [isLoading, setIsLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [search, setSearch] = useState('')
  const [projectId, setProjectId] = useProjectQueryParam()
  const [filters, setFilters] = useState<BugFilters>(EMPTY_FILTERS)
  const [sortKey, setSortKey] = useState<BugSortKey>('updatedAt')
  const [sortDirection, setSortDirection] = useState<SortDirection>('desc')
  const [page, setPage] = useState(1)

  const reload = useCallback(async () => {
    setIsLoading(true)
    setError(null)
    try {
      const nextProjects = await listProjects()
      const nextBugs = await listBackendBugs(nextProjects)
      setProjects(nextProjects)
      setPeople(
        nextBugs.flatMap((bug) => {
          const rows: Person[] = []
          if (bug.assigneeId && bug.assigneeName) {
            rows.push({ id: bug.assigneeId, username: bug.assigneeId, displayName: bug.assigneeName })
          }
          if (bug.reporterId && bug.reporterName) {
            rows.push({ id: bug.reporterId, username: bug.reporterId, displayName: bug.reporterName })
          }
          return rows
        }),
      )
      setBugs(nextBugs)
    } catch (loadError) {
      setBugs([])
      setProjects([])
      setPeople([])
      setError(readCombinedLoadError(loadError))
    } finally {
      setIsLoading(false)
    }
  }, [])

  useEffect(() => {
    void reload()
  }, [reload])

  useEffect(() => {
    setPage(1)
  }, [search, filters, projectId])

  function changeSort(nextKey: BugSortKey) {
    if (nextKey === sortKey) {
      setSortDirection((current) => (current === 'asc' ? 'desc' : 'asc'))
      return
    }
    setSortKey(nextKey)
    setSortDirection(nextKey === 'title' || nextKey === 'id' ? 'asc' : 'desc')
  }

  function setFilter<K extends keyof BugFilters>(key: K, value: BugFilters[K]) {
    if (key === 'projectId') {
      setProjectId(String(value))
      return
    }
    setFilters((current) => ({ ...current, [key]: value }))
  }

  function resetFilters() {
    setSearch('')
    setProjectId('ALL')
    setFilters(EMPTY_FILTERS)
  }

  const namedBugs: BugListItem[] = useMemo(() => {
    return bugs.map((bug) => ({
      ...bug,
      projectName: resolveProjectLabel(bug, projects),
      assigneeName: bug.assigneeName ?? resolvePersonLabel(bug.assigneeId, people, 'Unassigned'),
      reporterName: bug.reporterName ?? resolvePersonLabel(bug.reporterId, people, `Missing reporter (id ${bug.reporterId})`),
    }))
  }, [bugs, people, projects])

  const filteredBugs = useMemo(() => {
    const query = search.trim().toLowerCase()
    return namedBugs.filter((bug) => {
      const matchesSearch =
        query.length === 0 ||
        bug.title.toLowerCase().includes(query) ||
        bug.id.toLowerCase().includes(query)
      return (
        matchesSearch &&
        (projectId === 'ALL' || bug.projectId === projectId) &&
        (filters.status === 'ALL' || bug.status === (filters.status as BugStatus)) &&
        (filters.priority === 'ALL' || bug.priority === (filters.priority as BugPriority)) &&
        (filters.severity === 'ALL' || bug.severity === (filters.severity as BugSeverity)) &&
        (filters.assigneeId === 'ALL' || bug.assigneeId === filters.assigneeId)
      )
    })
  }, [filters, namedBugs, projectId, search])

  const sortedBugs = useMemo(() => {
    return [...filteredBugs].sort((left, right) => compareBugs(left, right, sortKey, sortDirection))
  }, [filteredBugs, sortDirection, sortKey])

  const totalPages = Math.max(1, Math.ceil(sortedBugs.length / BUGS_PAGE_SIZE))
  const currentPage = Math.min(page, totalPages)
  const pageStart = (currentPage - 1) * BUGS_PAGE_SIZE
  const pagedBugs = sortedBugs.slice(pageStart, pageStart + BUGS_PAGE_SIZE)
  const hasActiveFilters =
    search.trim().length > 0
    || projectId !== 'ALL'
    || Object.values(filters).some((value) => value !== 'ALL')

  return {
    bugs,
    pagedBugs,
    filteredCount: filteredBugs.length,
    projects,
    people,
    isLoading,
    error,
    search,
    setSearch,
    filters: { ...filters, projectId },
    setFilter,
    resetFilters,
    hasActiveFilters,
    sortKey,
    sortDirection,
    changeSort,
    page: currentPage,
    totalPages,
    setPage,
    reload,
  }
}

function resolveProjectLabel(bug: Bug, projects: Project[]): string {
  const project = projects.find((item) => item.id === bug.projectId)
  if (project) {
    return project.name
  }
  if (bug.projectDatabaseId != null) {
    return `Missing project (id ${bug.projectDatabaseId})`
  }
  return 'Missing project'
}

function resolvePersonLabel(personId: string, people: Person[], emptyLabel: string): string {
  if (!personId) {
    return emptyLabel
  }
  return people.find((person) => person.id === personId)?.displayName ?? `Missing user (id ${personId})`
}

function readCombinedLoadError(error: unknown): string {
  const bugMessage = readBugApiError(error)
  if (bugMessage !== 'Unable to complete the bug request.') {
    return bugMessage
  }
  const projectMessage = readProjectApiError(error)
  if (projectMessage !== 'Unable to complete the project request.') {
    return projectMessage
  }
  return 'Unable to load bugs.'
}
