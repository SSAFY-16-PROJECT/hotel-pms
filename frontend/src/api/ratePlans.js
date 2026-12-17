import { http } from './http'

export async function fetchRatePlans() {
  const { data } = await http.get('/rate-plans')
  return data.data
}
