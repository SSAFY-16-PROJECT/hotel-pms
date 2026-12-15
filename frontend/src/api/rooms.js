import { http } from './http'

export async function fetchRooms() {
  const { data } = await http.get('/rooms')
  return data.data
}

export async function createRoom(body) {
  const { data } = await http.post('/rooms', body)
  return data.data
}

export async function updateRoom(id, body) {
  const { data } = await http.put(`/rooms/${id}`, body)
  return data.data
}

export async function fetchOutOfOrderImpact(id, params) {
  const { data } = await http.get(`/rooms/${id}/out-of-order/impact`, { params })
  return data.data
}

export async function registerOutOfOrder(id, body) {
  const { data } = await http.post(`/rooms/${id}/out-of-order`, body)
  return data.data
}

export async function releaseOutOfOrder(id, oooId) {
  const { data } = await http.post(`/rooms/${id}/out-of-order/${oooId}/release`)
  return data.data
}
