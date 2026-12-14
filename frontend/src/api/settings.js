import { http } from './http'

export async function fetchHotelSetting() {
  const { data } = await http.get('/settings/hotel')
  return data.data
}

export async function updateHotelSetting(body) {
  const { data } = await http.put('/settings/hotel', body)
  return data.data
}

export async function fetchUsers() {
  const { data } = await http.get('/users')
  return data.data
}
