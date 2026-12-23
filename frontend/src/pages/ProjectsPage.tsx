import { Navigate } from 'react-router-dom'
import { ROUTE_PATHS } from '../utils/routes'

export function ProjectsPage() {
  return <Navigate to={ROUTE_PATHS.dashboard} replace />
}
