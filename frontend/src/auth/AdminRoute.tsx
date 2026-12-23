import { Navigate } from 'react-router-dom'
import { ROUTE_PATHS } from '../utils/routes'
import { useAuth } from './AuthContext'

export function AdminRoute({ children }: { children: React.ReactNode }) {
  const { user } = useAuth()
  if (user?.role !== 'ADMIN') {
    return <Navigate to={ROUTE_PATHS.dashboard} replace />
  }
  return children
}
