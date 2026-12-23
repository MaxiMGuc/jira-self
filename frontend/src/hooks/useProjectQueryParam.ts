import { useSearchParams } from 'react-router-dom'

export function useProjectQueryParam(): [string, (value: string) => void] {
  const [params, setParams] = useSearchParams()
  const projectId = params.get('project') || 'ALL'

  function setProjectId(value: string) {
    const next = new URLSearchParams(params)
    if (!value || value === 'ALL') {
      next.delete('project')
    } else {
      next.set('project', value)
    }
    setParams(next, { replace: true })
  }

  return [projectId, setProjectId]
}
