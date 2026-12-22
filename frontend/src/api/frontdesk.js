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

export async function changeRoom(reservationId, body) {
  const { data } = await http.post(`/reservations/${reservationId}/room-change`, body)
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

// FRT-01: 요약과 탭 목록(OP-01~04). 목록은 페이지 없이 배열
export async function fetchFrontSummary() {
  const { data } = await http.get('/front-desk/summary')
  return data.data
}

export async function fetchArrivals() {
  const { data } = await http.get('/front-desk/arrivals')
  return data.data
}

export async function fetchDepartures() {
  const { data } = await http.get('/front-desk/departures')
  return data.data
}

export async function fetchInHouse() {
  const { data } = await http.get('/front-desk/in-house')
  return data.data
}
