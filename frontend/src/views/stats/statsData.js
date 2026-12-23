import { fetchInventoryCalendar } from '@/api/inventory'
import { fetchReservations } from '@/api/reservations'
import { fetchRoomTypes } from '@/api/roomTypes'

const PAGE_SIZE = 200
const DAY_MS = 24 * 60 * 60 * 1000
const WEEKDAYS = ['일', '월', '화', '수', '목', '금', '토']

export const SOURCES = [
  { code: 'FRONT', label: '프론트', color: '#1d5c99' },
  { code: 'MOCK_OTA', label: 'OTA', color: '#f47230' },
]

export const SERIES_COLOR = SOURCES[0].color

export function addDays(iso, days) {
  return new Date(Date.parse(`${iso}T00:00:00Z`) + days * DAY_MS).toISOString().slice(0, 10)
}

export function weekdayOf(iso) {
  return WEEKDAYS[new Date(`${iso}T00:00:00Z`).getUTCDay()]
}

export function isWeekend(iso) {
  const day = new Date(`${iso}T00:00:00Z`).getUTCDay()
  return day === 0 || day === 6
}

export function smoothPath(points) {
  return points
    .map(([x, y], index) => {
      if (index === 0) {
        return `M${x.toFixed(1)},${y.toFixed(1)}`
      }
      const middle = ((points[index - 1][0] + x) / 2).toFixed(1)
      return `C${middle},${points[index - 1][1].toFixed(1)} ${middle},${y.toFixed(1)} ${x.toFixed(1)},${y.toFixed(1)}`
    })
    .join(' ')
}

async function fetchAllReservations(from, to) {
  const rows = []
  let page = 0
  let totalPages = 1
  while (page < totalPages) {
    const result = await fetchReservations({ from, to, page, size: PAGE_SIZE })
    rows.push(...result.content)
    totalPages = result.totalPages
    page += 1
  }
  return rows
}

async function loadPeriod(typeCodes, from, to) {
  const [calendars, reservations] = await Promise.all([
    Promise.all(typeCodes.map((type) => fetchInventoryCalendar({ type, from, to }))),
    fetchAllReservations(from, to),
  ])
  return summarize(typeCodes, calendars, reservations, from, to)
}

function rate(sold, rooms) {
  return rooms > 0 ? (sold / rooms) * 100 : null
}

function average(values) {
  const known = values.filter((value) => value !== null)
  return known.length > 0 ? known.reduce((sum, value) => sum + value, 0) / known.length : null
}

function summarize(typeCodes, calendars, reservations, from, to) {
  const dates = []
  for (let date = from; date <= to; date = addDays(date, 1)) {
    dates.push(date)
  }
  const cells = typeCodes.map((code, index) => {
    const byDate = new Map(calendars[index].days.map((day) => [day.date, day]))
    return { code, days: dates.map((date) => byDate.get(date) ?? null) }
  })
  const days = dates.map((date, index) => {
    const known = cells.map((cell) => cell.days[index]).filter(Boolean)
    const sold = known.reduce((sum, day) => sum + day.soldCount, 0)
    const rooms = known.reduce((sum, day) => sum + day.actualRooms, 0)
    const outOfOrder = known.reduce((sum, day) => sum + day.outOfOrderCount, 0)
    return { date, sold, rooms, outOfOrder, occupancy: rate(sold, rooms) }
  })
  const types = cells.map((cell) => ({
    code: cell.code,
    values: cell.days.map((day) => (day ? rate(day.soldCount, day.actualRooms) : null)),
  }))

  const active = reservations.filter((row) => row.status !== 'CANCELLED')
  const cancelled = reservations.length - active.length
  const arrivals = dates.map((date) => {
    const rows = active.filter((row) => row.checkInDate === date)
    return Object.fromEntries(
      SOURCES.map((source) => [
        source.code,
        rows.filter((row) => row.source === source.code).length,
      ]),
    )
  })
  const cancels = dates.map(
    (date) =>
      reservations.filter((row) => row.status === 'CANCELLED' && row.checkInDate === date).length,
  )
  const sold = days.reduce((sum, day) => sum + day.sold, 0)
  const rooms = days.reduce((sum, day) => sum + day.rooms, 0)
  const known = days.filter((day) => day.occupancy !== null)
  const byOccupancy = [...known].sort((a, b) => a.occupancy - b.occupancy)

  return {
    from,
    to,
    dates,
    days,
    types,
    hasData: rooms > 0,
    arrivals,
    cancels,
    occupancy: rate(sold, rooms),
    weekendOccupancy: average(
      days.filter((day) => isWeekend(day.date)).map((day) => day.occupancy),
    ),
    weekdayOccupancy: average(
      days.filter((day) => !isWeekend(day.date)).map((day) => day.occupancy),
    ),
    best: byOccupancy.at(-1) ?? null,
    worst: byOccupancy[0] ?? null,
    soldNights: sold,
    outOfOrderPerDay:
      average(days.map((day) => (day.occupancy === null ? null : day.outOfOrder))) ?? 0,
    reservationCount: reservations.length,
    arrivalCount: active.length,
    cancelRate: reservations.length > 0 ? (cancelled / reservations.length) * 100 : null,
    noShowCount: reservations.filter((row) => row.status === 'NO_SHOW').length,
    averageNights:
      active.length > 0 ? active.reduce((sum, row) => sum + row.nights, 0) / active.length : null,
    sources: SOURCES.map((source) => ({
      ...source,
      count: active.filter((row) => row.source === source.code).length,
    })),
  }
}

export async function loadStats(businessDate, days) {
  const from = addDays(businessDate, -(days - 1))
  const typeCodes = (await fetchRoomTypes()).map((type) => type.code)
  const [current, previous] = await Promise.all([
    loadPeriod(typeCodes, from, businessDate),
    loadPeriod(typeCodes, addDays(from, -days), addDays(from, -1)),
  ])
  return { current, previous }
}
