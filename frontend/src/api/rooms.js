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
