import { http } from './http'

export async function fetchGuests(params) {
  const { data } = await http.get('/guests', { params })
  return data.data
}

export async function fetchGuest(id) {
  const { data } = await http.get(`/guests/${id}`)
  return data.data
}

export async function updateGuest(id, body) {
  const { data } = await http.put(`/guests/${id}`, body)
  return data.data
}

export async function fetchGuestContact(id) {
  const { data } = await http.get(`/guests/${id}/contact`)
  return data.data
}
