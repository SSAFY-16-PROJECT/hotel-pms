import { countNights, formatMonthDay } from '@/common/format'

export const WEEKDAYS = [
  { code: 'MON', label: '월' },
  { code: 'TUE', label: '화' },
  { code: 'WED', label: '수' },
  { code: 'THU', label: '목' },
  { code: 'FRI', label: '금' },
  { code: 'SAT', label: '토' },
  { code: 'SUN', label: '일' },
]

const CODES_BY_DAY = ['SUN', 'MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT']

export function addDays(iso, days) {
  const [year, month, day] = iso.split('-').map(Number)
  return new Date(Date.UTC(year, month - 1, day + days)).toISOString().slice(0, 10)
}

export function weekdayCode(iso) {
  const [year, month, day] = iso.split('-').map(Number)
  return CODES_BY_DAY[new Date(Date.UTC(year, month - 1, day)).getUTCDay()]
}

export function isWeekend(iso) {
  const code = weekdayCode(iso)
  return code === 'SAT' || code === 'SUN'
}

export function countDays(from, to) {
  return countNights(from, to) + 1
}

export function weekdaysInRange(from, to) {
  const codes = new Set()
  for (let date = from; date <= to && codes.size < 7; date = addDays(date, 1)) {
    codes.add(weekdayCode(date))
  }
  return WEEKDAYS.filter((weekday) => codes.has(weekday.code))
}

export function formatSelection(from, to) {
  const range =
    from === to ? formatMonthDay(from) : `${formatMonthDay(from)} – ${formatMonthDay(to)}`
  return `${range} · ${countDays(from, to)}일`
}
