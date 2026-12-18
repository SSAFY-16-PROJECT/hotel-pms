import { http } from './http'

export async function fetchStay(reservationId) {
  const { data } = await http.get(`/reservations/${reservationId}/stay`)
  return data.data
}

export async function fetchRoomCandidates(reservationId) {
  const { data } = await http.get(`/reservations/${reservationId}/room-candidates`)
  return data.data
}

export async function assignRoom(reservationId, body) {
  const { data } = await http.put(`/reservations/${reservationId}/assignment`, body)
  return data.data
}

export async function checkIn(reservationId, body) {
  const { data } = await http.post(`/reservations/${reservationId}/check-in`, body)
  return data.data
}

export async function checkOut(reservationId, body) {
  const { data } = await http.post(`/reservations/${reservationId}/check-out`, body)
  return data.data
}

export async function fetchReceipt(folioId) {
  const { data } = await http.get(`/folios/${folioId}/receipt`)
  return data.data
}
