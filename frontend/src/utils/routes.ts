export const APP_NAME = 'DefectFlow'

export const ROUTE_PATHS = {
  login: '/login',
  register: '/register',
  dashboard: '/dashboard',
  projects: '/projects',
  bugs: '/bugs',
  testCases: '/test-cases',
  testSuites: '/test-suites',
  testRuns: '/test-runs',
  releases: '/releases',
  reports: '/reports',
  users: '/users',
  invitations: '/invitations',
} as const

export function projectDetailsPath(id: string): string {
  return `${ROUTE_PATHS.dashboard}/projects/${id}`
}

export function bugDetailsPath(id: string): string {
  return `${ROUTE_PATHS.bugs}/${id}`
}

export function testCaseDetailsPath(id: string): string {
  return `${ROUTE_PATHS.testCases}/${id}`
}

export function testSuiteDetailsPath(id: string): string {
  return `${ROUTE_PATHS.testSuites}/${id}`
}

export function testRunDetailsPath(id: string): string {
  return `${ROUTE_PATHS.testRuns}/${id}`
}

export function testResultExecutionPath(runCode: string, resultId: number): string {
  return `${ROUTE_PATHS.testRuns}/${runCode}/results/${resultId}`
}

export function releaseDetailsPath(id: string): string {
  return `${ROUTE_PATHS.releases}/${id}`
}

export function userDetailsPath(id: string): string {
  return `${ROUTE_PATHS.users}/${id}`
}

export function modulePathWithProject(path: string, projectCode?: string): string {
  if (!projectCode) {
    return path
  }
  return `${path}?project=${encodeURIComponent(projectCode)}`
}

export type AppRoutePath = (typeof ROUTE_PATHS)[keyof typeof ROUTE_PATHS]

export type NavItem = {
  path: AppRoutePath
  label: string
  testId: string
}

export type NavGroup = {
  id: string
  label?: string
  items: NavItem[]
}

const DASHBOARD_ITEM: NavItem = { path: ROUTE_PATHS.dashboard, label: 'Dashboard', testId: 'nav-dashboard' }
const BUGS_ITEM: NavItem = { path: ROUTE_PATHS.bugs, label: 'Bugs', testId: 'nav-bugs' }
const TEST_CASES_ITEM: NavItem = { path: ROUTE_PATHS.testCases, label: 'Test Cases', testId: 'nav-test-cases' }
const TEST_SUITES_ITEM: NavItem = { path: ROUTE_PATHS.testSuites, label: 'Test Suites', testId: 'nav-test-suites' }
const TEST_RUNS_ITEM: NavItem = { path: ROUTE_PATHS.testRuns, label: 'Test Runs', testId: 'nav-test-runs' }
const RELEASES_ITEM: NavItem = { path: ROUTE_PATHS.releases, label: 'Releases', testId: 'nav-releases' }
const REPORTS_ITEM: NavItem = { path: ROUTE_PATHS.reports, label: 'Reports', testId: 'nav-reports' }
const USERS_ITEM: NavItem = { path: ROUTE_PATHS.users, label: 'Users', testId: 'nav-users' }
const INVITATIONS_ITEM: NavItem = { path: ROUTE_PATHS.invitations, label: 'Invitations', testId: 'nav-invitations' }

export const APP_NAV_ITEMS: NavItem[] = [
  DASHBOARD_ITEM,
  BUGS_ITEM,
  TEST_CASES_ITEM,
  TEST_SUITES_ITEM,
  TEST_RUNS_ITEM,
  RELEASES_ITEM,
  REPORTS_ITEM,
  USERS_ITEM,
  INVITATIONS_ITEM,
]

const NAV_GROUPS: NavGroup[] = [
  { id: 'workspace', label: 'Workspace', items: [DASHBOARD_ITEM, BUGS_ITEM] },
  { id: 'testing', label: 'Testing', items: [TEST_CASES_ITEM, TEST_SUITES_ITEM, TEST_RUNS_ITEM] },
  { id: 'management', label: 'Management', items: [RELEASES_ITEM, REPORTS_ITEM] },
  { id: 'admin', items: [USERS_ITEM] },
  { id: 'account', items: [INVITATIONS_ITEM] },
]

export function navGroupsForRole(role: string): NavGroup[] {
  const allowed = allowedPathsForRole(role)
  return NAV_GROUPS.map((group) => ({
    ...group,
    items: group.items.filter((item) => allowed.has(item.path)),
  })).filter((group) => group.items.length > 0)
}

export function navItemsForRole(role: string): NavItem[] {
  return navGroupsForRole(role).flatMap((group) => group.items)
}

function allowedPathsForRole(role: string): Set<AppRoutePath> {
  const shared: AppRoutePath[] = [
    ROUTE_PATHS.dashboard,
    ROUTE_PATHS.bugs,
    ROUTE_PATHS.testCases,
    ROUTE_PATHS.testSuites,
    ROUTE_PATHS.testRuns,
    ROUTE_PATHS.releases,
    ROUTE_PATHS.reports,
  ]
  if (role === 'ADMIN') {
    return new Set([...shared, ROUTE_PATHS.users])
  }
  if (role === 'PROJECT_MANAGER') {
    return new Set(shared)
  }
  return new Set([...shared, ROUTE_PATHS.invitations])
}
