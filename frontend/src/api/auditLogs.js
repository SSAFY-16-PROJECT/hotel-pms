import { http } from './http'

export async function fetchAuditLogs(params) {
  const { data } = await http.get('/audit-logs', { params })
  return data.data
}
