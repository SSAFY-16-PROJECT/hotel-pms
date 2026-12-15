export const EMPTY = '–'

const WEEKDAYS = ['일', '월', '화', '수', '목', '금', '토']
const DAY_MS = 24 * 60 * 60 * 1000
const MONEY = new Intl.NumberFormat('ko-KR')
const SEOUL = new Intl.DateTimeFormat('en-CA', {
  timeZone: 'Asia/Seoul',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

function pad(value) {
  return String(value).padStart(2, '0')
}

function parseDate(iso) {
  if (!iso) {
    return null
  }
  const [year, month, day] = iso.slice(0, 10).split('-').map(Number)
  const weekday = WEEKDAYS[new Date(Date.UTC(year, month - 1, day)).getUTCDay()]
  return { year, month, day, weekday }
}

function seoulParts(value) {
  return Object.fromEntries(
    SEOUL.formatToParts(new Date(value)).map((part) => [part.type, part.value]),
  )
}

function monthDay(date) {
  return `${pad(date.month)}.${pad(date.day)} (${date.weekday})`
}

export function formatDate(iso) {
  const date = parseDate(iso)
  return date ? `${date.year}.${monthDay(date)}` : EMPTY
}

export function formatShortDate(iso) {
  const date = parseDate(iso)
  return date ? `${pad(date.month)}.${pad(date.day)}` : EMPTY
}

export function countNights(from, to) {
  return Math.round((Date.parse(to.slice(0, 10)) - Date.parse(from.slice(0, 10))) / DAY_MS)
}

export function formatDateRange(from, to) {
  const start = parseDate(from)
  const end = parseDate(to)
  if (!start || !end) {
    return EMPTY
  }
  const range =
    start.year === end.year
      ? `${monthDay(start)} – ${monthDay(end)}`
      : `${formatDate(from)} – ${formatDate(to)}`
  return `${range} · ${countNights(from, to)}박`
}

export function formatTime(value) {
  if (!value) {
    return EMPTY
  }
  if (/^\d{2}:\d{2}/.test(value)) {
    return value.slice(0, 5)
  }
  const parts = seoulParts(value)
  return `${parts.hour}:${parts.minute}`
}

export function formatDateTime(value) {
  if (!value) {
    return EMPTY
  }
  const parts = seoulParts(value)
  return `${parts.year}.${parts.month}.${parts.day} ${parts.hour}:${parts.minute}`
}

export function formatBusinessDate(iso) {
  return `영업일 ${formatDate(iso)}`
}

export function formatMoney(amount) {
  if (amount === null || amount === undefined) {
    return EMPTY
  }
  const text = `${MONEY.format(Math.abs(amount))}원`
  return amount < 0 ? `−${text}` : text
}

export function formatPercent(percent) {
  if (percent === null || percent === undefined) {
    return EMPTY
  }
  return `${percent.toFixed(1)}%`
}

export function formatGuests(adults, children) {
  return `성인 ${adults} · 아동 ${children}`
}

export function formatCount(count, unit) {
  return count === null || count === undefined ? EMPTY : `${MONEY.format(count)}${unit}`
}

export function formatRoomCount(count) {
  return count === null || count === undefined ? EMPTY : `${count}실`
}

const REGION_NAMES = new Intl.DisplayNames(['ko'], { type: 'region' })

// 국내 번호(+82…)만 0으로 시작하는 표기로 바꾼다
export function formatPhone(phone) {
  if (!phone) {
    return EMPTY
  }
  if (!phone.startsWith('+82')) {
    return phone
  }
  const local = `0${phone.slice(3)}`
  if (local.length === 11) {
    return `${local.slice(0, 3)}-${local.slice(3, 7)}-${local.slice(7)}`
  }
  if (local.length === 10) {
    return `${local.slice(0, 3)}-${local.slice(3, 6)}-${local.slice(6)}`
  }
  return local
}

export function formatCountry(code) {
  if (!code) {
    return EMPTY
  }
  const name = REGION_NAMES.of(code)
  return name && name !== code ? `${name} (${code})` : code
}
