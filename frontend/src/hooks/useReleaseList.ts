import { useCallback, useEffect, useMemo, useState } from 'react'
import { listProjects, readProjectApiError } from '../services/projectService'
import { useProjectQueryParam } from './useProjectQueryParam'
import { listReleases, readReleaseApiError } from '../services/releaseService'
import type { Project } from '../types/project'
import type { ReleaseStatus } from '../types/release'
import type { SortDirection } from '../utils/projectDisplay'
import { compareReleases, type NamedRelease, type ReleaseSortKey } from '../utils/releaseDisplay'

export const RELEASES_PAGE_SIZE = 8

export function useReleaseList() {
  const [releases, setReleases] = useState<NamedRelease[]>([])
  const [projects, setProjects] = useState<Project[]>([])
  const [isLoading, setIsLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [search, setSearch] = useState('')
  const [projectId, setProjectId] = useProjectQueryParam()
  const [status, setStatus] = useState<'ALL' | ReleaseStatus>('ALL')
  const [sortKey, setSortKey] = useState<ReleaseSortKey>('createdAt')
  const [sortDirection, setSortDirection] = useState<SortDirection>('desc')
  const [page, setPage] = useState(1)

  const reload = useCallback(async () => {
    setIsLoading(true)
    setError(null)
    try {
      const nextProjects = await listProjects()
      const selectedProject = nextProjects.find((project) => project.id === projectId)
      const nextReleases = await listReleases(
        projectId !== 'ALL' && selectedProject ? selectedProject.id : undefined,
      )
      setProjects(nextProjects)
      setReleases(
        nextReleases.map((release) => ({
          ...release,
          projectName: release.projectName
            ?? nextProjects.find((project) => project.id === release.projectId)?.name
            ?? 'Unknown project',
        })),
      )
    } catch (loadError) {
      setReleases([])
      setProjects([])
      setError(readCombinedLoadError(loadError))
    } finally {
      setIsLoading(false)
    }
  }, [projectId])

  useEffect(() => {
    void reload()
  }, [reload])

  useEffect(() => {
    setPage(1)
  }, [search, projectId, status])

  function changeSort(nextKey: ReleaseSortKey) {
    if (nextKey === sortKey) {
      setSortDirection((current) => (current === 'asc' ? 'desc' : 'asc'))
      return
    }
    setSortKey(nextKey)
    setSortDirection(
      nextKey === 'name' || nextKey === 'version' || nextKey === 'project' || nextKey === 'status'
        ? 'asc'
        : 'desc',
    )
  }

  function resetFilters() {
    setSearch('')
    setProjectId('ALL')
    setStatus('ALL')
  }

  const filteredReleases = useMemo(() => {
    const query = search.trim().toLowerCase()
    return releases.filter((release) => {
      const matchesSearch =
        query.length === 0 ||
        release.name.toLowerCase().includes(query) ||
        release.version.toLowerCase().includes(query) ||
        release.id.toLowerCase().includes(query)
      const matchesStatus = status === 'ALL' || release.status === status
      return matchesSearch && matchesStatus
    })
  }, [releases, search, status])

  const sortedReleases = useMemo(() => {
    return [...filteredReleases].sort((left, right) =>
      compareReleases(left, right, sortKey, sortDirection),
    )
  }, [filteredReleases, sortDirection, sortKey])

  const totalPages = Math.max(1, Math.ceil(sortedReleases.length / RELEASES_PAGE_SIZE))
  const currentPage = Math.min(page, totalPages)
  const pageStart = (currentPage - 1) * RELEASES_PAGE_SIZE
  const pagedReleases = sortedReleases.slice(pageStart, pageStart + RELEASES_PAGE_SIZE)
  const hasActiveFilters = search.trim().length > 0 || projectId !== 'ALL' || status !== 'ALL'

  return {
    releases,
    pagedReleases,
    filteredCount: filteredReleases.length,
    projects,
    isLoading,
    error,
    search,
    setSearch,
    projectId,
    setProjectId,
    status,
    setStatus,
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

function readCombinedLoadError(error: unknown): string {
  const releaseMessage = readReleaseApiError(error)
  if (releaseMessage !== 'Unable to complete the release request.') {
    return releaseMessage
  }
  const projectMessage = readProjectApiError(error)
  if (projectMessage !== 'Unable to complete the project request.') {
    return projectMessage
  }
  return releaseMessage
}
