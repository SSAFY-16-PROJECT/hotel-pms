import { http } from './http'

export async function fetchHousekeepingTasks(params) {
  const { data } = await http.get('/housekeeping/tasks', { params })
  return data.data
}

export async function saveHousekeepingAssignments(body) {
  const { data } = await http.put('/housekeeping/tasks/assignments', body)
  return data.data
}
