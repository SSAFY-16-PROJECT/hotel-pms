import { http } from './http'

const MOBILE = { skipNetworkErrorNotify: true }

export async function fetchHousekeepingTasks(params) {
  const { data } = await http.get('/housekeeping/tasks', { params })
  return data.data
}

export async function saveHousekeepingAssignments(body) {
  const { data } = await http.put('/housekeeping/tasks/assignments', body)
  return data.data
}

export async function fetchMyTasks() {
  const { data } = await http.get('/hk/tasks', MOBILE)
  return data.data
}

export async function startTask(id) {
  const { data } = await http.post(`/hk/tasks/${id}/start`, null, MOBILE)
  return data.data
}

export async function finishTask(id) {
  const { data } = await http.post(`/hk/tasks/${id}/done`, null, MOBILE)
  return data.data
}

export async function skipTask(id, reason) {
  const { data } = await http.post(`/hk/tasks/${id}/skip`, { reason }, MOBILE)
  return data.data
}

export async function reportIssue(roomId, memo) {
  const { data } = await http.post(`/rooms/${roomId}/issue-reports`, { memo }, MOBILE)
  return data.data
}
