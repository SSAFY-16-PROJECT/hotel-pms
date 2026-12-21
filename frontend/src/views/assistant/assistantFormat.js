import { EMPTY, formatMonthDay } from '@/common/format'
import { roomText } from '@/views/proposals/proposalFormat'

// 결과 표 칸 종류. 서버 표(AnswerTable)의 key로 정함
const STATUS_TYPE = { status: 'reservation', hkStatus: 'roomClean', source: 'reservationSource' }
const MONEY_KEYS = new Set(['amountDue', 'balance', 'revenue', 'totalAmount'])
const DATE_KEYS = new Set(['checkInDate', 'checkOutDate', 'date'])

export function cellKind(column) {
  if (column.linkType) {
    return 'link'
  }
  if (STATUS_TYPE[column.key]) {
    return 'status'
  }
  if (MONEY_KEYS.has(column.key)) {
    return 'money'
  }
  if (DATE_KEYS.has(column.key)) {
    return 'date'
  }
  return 'text'
}

// 숫자·금액 칸은 오른쪽 정렬
export function isNumberColumn(column, rows) {
  if (MONEY_KEYS.has(column.key)) {
    return true
  }
  const value = rows.find((row) => row[column.key] !== null && row[column.key] !== undefined)?.[
    column.key
  ]
  return typeof value === 'number'
}

// 금액 칸은 값에 "원"이 붙으므로 머리의 "(원)"을 뺌
export function columnLabel(column) {
  return MONEY_KEYS.has(column.key) ? column.label.replace(/\(원\)$/, '') : column.label
}

export function statusType(column) {
  return STATUS_TYPE[column.key]
}

export function cellText(value) {
  if (value === null || value === undefined || value === '') {
    return EMPTY
  }
  if (typeof value === 'boolean') {
    return value ? '예' : EMPTY
  }
  return String(value)
}

export function cellLink(column, value) {
  if (!value) {
    return null
  }
  return column.linkType === 'RESERVATION'
    ? `/reservations/${value}`
    : { path: '/rooms/status', query: { room: value } }
}

const KIND_TITLE = {
  OUT_OF_ORDER: '고장 처리',
  ROOM_MOVE: '객실 변경',
  ROOM_ASSIGN: '객실 배정',
  HK_ASSIGN: '청소 배정',
}
const MOVE_CAUSE = { OUT_OF_ORDER: '호실 고장', REQUEST: '요청' }

// 카드 제목: "고장 처리 · 1003 STE", "객실 변경 · R261204-0011"
export function cardTitle(item) {
  const detail = item.detail ?? {}
  const kind = KIND_TITLE[item.kind] ?? item.kind
  switch (item.kind) {
    case 'OUT_OF_ORDER':
      return `${kind} · ${detail.roomNo ?? EMPTY} ${detail.roomTypeCode ?? ''}`.trim()
    case 'ROOM_MOVE':
    case 'ROOM_ASSIGN':
      return `${kind} · ${detail.reservationNo ?? EMPTY}`
    default:
      return kind
  }
}

export function moveCauseText(cause) {
  return MOVE_CAUSE[cause] ?? EMPTY
}

export function resumeText(resumeDate) {
  return resumeDate ? `${formatMonthDay(resumeDate)}부터 판매` : EMPTY
}

// 고장 처리 영향 예약 한 줄: "R261202-0011 · SATO KEN → 객실 변경 제안"
export function affectedText(reservation) {
  const move = reservation.roomMoveProposalId ? '객실 변경 제안' : '옮길 호실 없음'
  return `${reservation.reservationNo ?? EMPTY} · ${reservation.guestName ?? EMPTY} → ${move}`
}

export function moveText(detail) {
  return `${roomText(detail.fromRoomNo)} → ${roomText(detail.approvedRoomNo ?? detail.roomNo)}`
}
