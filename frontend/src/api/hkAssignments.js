import { http } from './http'

export async function createHkAssignProposals() {
  const { data } = await http.post('/ai/hk-assignments')
  return data.data
}
