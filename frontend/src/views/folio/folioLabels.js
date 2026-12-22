import { formatDate, formatMoney } from '@/common/format'

// 항목 코드 라벨(FR-B7-02, D-26)
const CODE_LABELS = {
  ROOM: '객실료',
  EARLY_CHECKIN: '얼리 체크인',
  MINIBAR: '미니바',
  RESTAURANT: '레스토랑',
  LAUNDRY: '세탁',
  OTHER: '기타',
  CANCEL_FEE: '취소 위약금',
  NO_SHOW_FEE: '노쇼 위약금',
  EARLY_DEPARTURE_FEE: '조기 퇴실 위약금',
  PREPAID: '예약 선결제',
  PAYMENT: '결제',
  REFUND: '환불',
}

export const PAYMENT_METHODS = [
  { value: 'CASH', label: '현금' },
  { value: 'CARD', label: '카드' },
  { value: 'BANK_TRANSFER', label: '계좌이체' },
  { value: 'OTA_PREPAID', label: 'OTA 선결제' },
]

// 항목 추가 종류: 부대 매출 5개 + 보상·할인(조정 −, D-46)
export const COMPENSATION = 'COMPENSATION'
export const ADD_ITEM_KINDS = [
  { value: 'MINIBAR', label: '미니바' },
  { value: 'RESTAURANT', label: '레스토랑' },
  { value: 'LAUNDRY', label: '세탁' },
  { value: 'EARLY_CHECKIN', label: '얼리 체크인' },
  { value: 'OTHER', label: '기타' },
  { value: COMPENSATION, label: '보상·할인' },
]

const MAX_AMOUNT = 100_000_000

export function amountError(amount) {
  if (amount === null) {
    return ''
  }
  if (amount <= 0) {
    return '0원보다 큰 금액을 입력하십시오'
  }
  if (!Number.isInteger(amount)) {
    return '소수점 없이 원 단위로 입력하십시오'
  }
  return amount > MAX_AMOUNT ? '1억 원 이하로 입력하십시오' : ''
}

export function methodLabel(method) {
  return PAYMENT_METHODS.find((item) => item.value === method)?.label ?? ''
}

// 조정 라벨: 원 항목 있으면 되돌리기, 없으면 보상·할인
export function itemLabel(item) {
  if (item.code === 'ADJUSTMENT') {
    return item.refItemId ? '조정' : '보상·할인'
  }
  return CODE_LABELS[item.code] ?? item.code
}

// 다이얼로그 원 항목 한 줄: 2026.12.03 미니바 (맥주 2) · 12,000원
export function itemSummary(item) {
  const description = item.description ? ` (${item.description})` : ''
  const method = item.method ? ` (${methodLabel(item.method)})` : ''
  return `${formatDate(item.businessDate)} ${itemLabel(item)}${description}${method} · ${formatMoney(Math.abs(item.amount))}`
}
