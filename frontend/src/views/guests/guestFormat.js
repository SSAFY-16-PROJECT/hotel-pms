import { EMPTY } from '@/common/format'

const REGION_NAMES = new Intl.DisplayNames(['ko'], { type: 'region' })
const NUMBER = new Intl.NumberFormat('ko-KR')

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

export function formatCount(count, unit) {
  return count === null || count === undefined ? EMPTY : `${NUMBER.format(count)}${unit}`
}
