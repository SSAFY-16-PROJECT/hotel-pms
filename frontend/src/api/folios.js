import { http } from './http'

export async function fetchFolio(reservationId) {
  const { data } = await http.get(`/reservations/${reservationId}/folio`)
  return data.data
}

export async function addFolioItem(folioId, body) {
  const { data } = await http.post(`/folios/${folioId}/items`, body)
  return data.data
}

export async function recordPayment(folioId, body) {
  const { data } = await http.post(`/folios/${folioId}/payments`, body)
  return data.data
}

export async function recordRefund(folioId, body) {
  const { data } = await http.post(`/folios/${folioId}/refunds`, body)
  return data.data
}

export async function adjustFolioItem(folioId, body) {
  const { data } = await http.post(`/folios/${folioId}/adjustments`, body)
  return data.data
}
