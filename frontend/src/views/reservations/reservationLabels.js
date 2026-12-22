import { findStatus } from '@/common/status'
import { EMPTY, formatDate, formatMoney } from '@/common/format'

export const PAYMENT_METHOD_LABELS = {
  CARD: '카드',
  BANK_TRANSFER: '계좌이체',
  CASH: '현금',
  OTA_PREPAID: 'OTA 선결제',
}

const ACTION_LABELS = {
  CREATE: '생성',
  UPDATE: '변경',
  STATUS_CHANGE: '상태 변경',
  CANCEL_HOTEL_FAULT: '호텔 사정 취소',
  RELEASE: '해제',
  APPROVE: '승인',
  REJECT: '반려',
  WAIVE_PENALTY: '위약금 면제',
}

const FIELD_LABELS = {
  checkInDate: '체크인',
  checkOutDate: '체크아웃',
  adults: '성인',
  children: '아동',
  roomTypeId: '객실 타입',
  totalAmount: '총액',
  status: '상태',
  penaltyAmount: '위약금',
  refundAmount: '환불',
  refundMethod: '환불 수단',
}

const DATE_FIELDS = ['checkInDate', 'checkOutDate']
const MONEY_FIELDS = ['totalAmount', 'penaltyAmount', 'refundAmount']

export function methodText(method) {
  return PAYMENT_METHOD_LABELS[method] ?? method ?? EMPTY
}

export function actionText(item) {
  const action = ACTION_LABELS[item.action] ?? item.action
  return item.targetType === 'ROOM_ASSIGNMENT' ? `배정 ${action}` : `예약 ${action}`
}

function valueText(field, value, typeCodes) {
  if (value === null || value === undefined) {
    return EMPTY
  }
  if (DATE_FIELDS.includes(field)) {
    return formatDate(value)
  }
  if (MONEY_FIELDS.includes(field)) {
    return formatMoney(value)
  }
  if (field === 'status') {
    return findStatus('reservation', value).label
  }
  if (field === 'roomTypeId') {
    return typeCodes[value] ?? String(value)
  }
  if (field === 'refundMethod') {
    return methodText(value)
  }
  return String(value)
}

export function changeLines(item, typeCodes) {
  if (item.targetType === 'ROOM_ASSIGNMENT') {
    const after = Object.fromEntries(item.changes.map((change) => [change.field, change.after]))
    const before = Object.fromEntries(item.changes.map((change) => [change.field, change.before]))
    const roomNo = after.roomNo
    const start = after.startDate ?? before.startDate
    const end = after.endDate ?? before.endDate
    const period = start && end ? `${formatDate(start)} – ${formatDate(end)}` : ''
    return [[roomNo ? `${roomNo}호` : '', period].filter(Boolean).join(' · ')]
  }
  if (item.action === 'CREATE') {
    return []
  }
  return item.changes
    .filter((change) => FIELD_LABELS[change.field])
    .map(
      (change) =>
        `${FIELD_LABELS[change.field]} ${valueText(change.field, change.before, typeCodes)} → ${valueText(change.field, change.after, typeCodes)}`,
    )
}
