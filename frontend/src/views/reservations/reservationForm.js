import { formatMoney, formatShortDate, formatTime } from '@/common/format'

const WEEKDAY_LABELS = ['일', '월', '화', '수', '목', '금', '토']

export const NONE = 'NONE'

export const PAYMENT_METHODS = [
  { value: 'CARD', label: '카드' },
  { value: 'BANK_TRANSFER', label: '계좌이체' },
  { value: 'CASH', label: '현금' },
]

export const BOOKING_ROUTES = [
  { value: NONE, label: '선택 안 함' },
  { value: 'PHONE', label: '전화' },
  { value: 'WALK_IN', label: '방문(워크인)' },
  { value: 'EMAIL', label: '이메일' },
]

export const ETA_OPTIONS = [
  { value: NONE, label: '미정' },
  ...Array.from({ length: 48 }, (_, index) => {
    const time = `${String(Math.floor(index / 2)).padStart(2, '0')}:${index % 2 ? '30' : '00'}`
    return { value: time, label: time }
  }),
]

export function resultKey(result) {
  return `${result.roomTypeId}-${result.ratePlanId}`
}

export function cancelNotice(result) {
  if (!result) {
    return ''
  }
  if (result.cancelPolicy === 'NON_REFUNDABLE') {
    return '취소·노쇼 시 환불되지 않습니다.'
  }
  const deadline = result.freeCancelDeadline
  const date = deadline.slice(0, 10)
  const [year, month, day] = date.split('-').map(Number)
  const weekday = WEEKDAY_LABELS[new Date(Date.UTC(year, month - 1, day)).getUTCDay()]
  return `취소 기한 ${formatShortDate(date)} (${weekday}) ${formatTime(deadline)}. 이후 취소·노쇼는 첫 박 ${formatMoney(result.firstNightAmount)} 공제.`
}

export function newKey() {
  return crypto.randomUUID()
}

export function toIso(date) {
  const pad = (value) => String(value).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

export function toDate(iso) {
  const [year, month, day] = iso.split('-').map(Number)
  return new Date(year, month - 1, day)
}

export function addDays(iso, days) {
  const date = toDate(iso)
  date.setDate(date.getDate() + days)
  return toIso(date)
}
