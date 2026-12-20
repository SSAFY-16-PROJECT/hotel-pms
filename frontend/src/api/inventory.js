import { http } from './http'

export async function fetchInventoryCalendar(params) {
  const { data } = await http.get('/inventory', { params })
  return data.data
}

export async function previewBulkRates(body) {
  const { data } = await http.post('/rates/bulk/preview', body)
  return data.data
}

export async function applyBulkRates(body) {
  const { data } = await http.post('/rates/bulk', body)
  return data.data
}

export async function updateStopSell(body) {
  const { data } = await http.put('/inventory/stop-sell', body)
  return data.data
}

export async function updateMinStay(body) {
  const { data } = await http.put('/inventory/min-stay', body)
  return data.data
}

export async function fetchAvailability(params) {
  const { data } = await http.get('/availability', { params })
  return data.data
}
