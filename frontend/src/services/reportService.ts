import axios from 'axios'
import type { ProjectReport, ReportPeriodCode } from '../types/projectReport'
import { apiClient } from './apiClient'

export async function getProjectReport(
  projectCode: string,
  period: ReportPeriodCode,
): Promise<ProjectReport> {
  const response = await apiClient.get<ProjectReport>('/reports/overview', {
    params: { projectCode, period },
  })
  return response.data
}

export function readReportApiError(error: unknown): string {
  if (axios.isAxiosError(error)) {
    const message = error.response?.data?.message
    if (typeof message === 'string' && message.trim() && !looksUnsafe(message)) {
      return message
    }
    if (!error.response) {
      return 'Unable to reach the backend. Confirm that Spring Boot is running on port 8080.'
    }
  }
  return 'Unable to load the project report.'
}

function looksUnsafe(message: string) {
  const lower = message.toLowerCase()
  return (
    lower.includes('sql')
    || lower.includes('exception')
    || lower.includes('hibernate')
    || lower.includes('stack trace')
    || lower.includes('org.springframework')
  )
}
