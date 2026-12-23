import { Navigate, Outlet, useLocation } from 'react-router-dom'
import { ROUTE_PATHS } from '../utils/routes'
import { useAuth } from './AuthContext'

export function ProtectedRoute() {
  const { user, isReady } = useAuth()
  const location = useLocation()

  if (!isReady) {
    return <p className="auth-loading">Checking session…</p>
  }

  if (!user) {
    return (
      <Navigate
        to={ROUTE_PATHS.login}
        replace
        state={{ from: `${location.pathname}${location.search}` }}
      />
    )
  }

  return <Outlet />
}
