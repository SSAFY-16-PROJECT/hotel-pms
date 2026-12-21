import { http } from './http'

export async function createReservation(idempotencyKey, body) {
  const { data } = await http.post('/reservations', body, {
    headers: { 'Idempotency-Key': idempotencyKey },
  })
  return data.data
}

export async function fetchReservations(params) {
  const { data } = await http.get('/reservations', { params })
  return data.data
}

export async function fetchReservation(key) {
  const path = /^\d+$/.test(String(key)) ? `/reservations/${key}` : `/reservations/by-no/${key}`
  const { data } = await http.get(path)
  return data.data
}

export async function fetchReservationHistory(id) {
  const { data } = await http.get(`/reservations/${id}/history`)
  return data.data
}

export async function fetchCancelQuote(id, hotelFault) {
  const { data } = await http.get(`/reservations/${id}/cancel-quote`, { params: { hotelFault } })
  return data.data
}

export async function cancelReservation(id, body) {
  const { data } = await http.post(`/reservations/${id}/cancel`, body)
  return data.data
}

export async function fetchChangeQuote(id, params) {
  const { data } = await http.get(`/reservations/${id}/change-quote`, { params })
  return data.data
}

export async function changeReservation(id, body) {
  const { data } = await http.patch(`/reservations/${id}`, body)
  return data.data
}
