import { http } from './http'

export async function fetchRoomTypes() {
  const { data } = await http.get('/room-types')
  return data.data
}

export async function createRoomType(body) {
  const { data } = await http.post('/room-types', body)
  return data.data
}

export async function updateRoomType(id, body) {
  const { data } = await http.put(`/room-types/${id}`, body)
  return data.data
}
