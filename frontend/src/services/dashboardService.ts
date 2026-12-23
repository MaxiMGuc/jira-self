import { apiClient } from './apiClient'

export type DashboardActivity = {
  bugCode: string
  eventType: string
  fieldName: string | null
  actorName: string
  createdAt: string
}

export type DashboardTestRun = {
  code: string
  name: string
  status: string
  createdAt: string
}

export type DashboardData = {
  role: string
  stats: Record<string, number | null>
  recentActivity: DashboardActivity[]
  recentTestRuns?: DashboardTestRun[]
}

export async function getDashboard(projectCode?: string): Promise<DashboardData> {
  const response = await apiClient.get<DashboardData>('/dashboard', {
    params: projectCode ? { projectCode } : undefined,
  })
  return response.data
}
