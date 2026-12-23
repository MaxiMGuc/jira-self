import { NavLink } from 'react-router-dom'
import { useAuth } from '../../auth/AuthContext'
import { APP_NAME, navGroupsForRole } from '../../utils/routes'
import './Sidebar.css'

type SidebarProps = {
  isOpen: boolean
  onNavigate: () => void
}

export function Sidebar({ isOpen, onNavigate }: SidebarProps) {
  const { user } = useAuth()
  const groups = navGroupsForRole(user?.role ?? 'QA')
  return (
    <aside
      id="app-sidebar"
      className={`sidebar${isOpen ? ' sidebar--open' : ''}`}
      data-testid="app-sidebar"
      aria-label="Main navigation"
    >
      <div className="sidebar__brand">
        <span className="sidebar__logo" aria-hidden="true">
          DF
        </span>
        <span className="sidebar__title">{APP_NAME}</span>
      </div>
      <nav className="sidebar__nav">
        {groups.map((group) => (
          <div key={group.id} className="sidebar__group" data-testid={`nav-group-${group.id}`}>
            {group.label ? <p className="sidebar__group-label">{group.label}</p> : null}
            {group.items.map((item) => (
              <NavLink
                key={item.path}
                to={item.path}
                data-testid={item.testId}
                className={({ isActive }) =>
                  `sidebar__link${isActive ? ' sidebar__link--active' : ''}`
                }
                onClick={onNavigate}
              >
                {item.label}
              </NavLink>
            ))}
          </div>
        ))}
      </nav>
    </aside>
  )
}
