import { http } from './http'

export async function createReservation(idempotencyKey, body) {
  const { data } = await http.post('/reservations', body, {
    headers: { 'Idempotency-Key': idempotencyKey },
  })
  return data.data
}
