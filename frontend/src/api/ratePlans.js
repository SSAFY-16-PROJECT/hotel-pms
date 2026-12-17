import { http } from './http'

export async function fetchRatePlans() {
  const { data } = await http.get('/rate-plans')
  return data.data
}

export async function createRatePlan(body) {
  const { data } = await http.post('/rate-plans', body)
  return data.data
}

export async function updateRatePlan(id, body) {
  const { data } = await http.put(`/rate-plans/${id}`, body)
  return data.data
}
