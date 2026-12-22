import { http } from './http'

export async function fetchNightAuditStatus() {
  const { data } = await http.get('/night-audit/status')
  return data.data
}

export async function runNightAudit(body) {
  const { data } = await http.post('/night-audit/run', body)
  return data.data
}
