import {
  EMPTY,
  formatDate,
  formatDateTime,
  formatMoney,
  formatPercent,
  formatShortDate,
} from '@/common/format'
import { findStatus } from '@/common/status'
import { KIND_LABEL } from '@/views/proposals/proposalFormat'
import { methodText } from '@/views/reservations/reservationLabels'
import { featureLabels } from '@/views/rooms/roomFeatures'

export const ACTION_LABELS = {
  CREATE: '생성',
  UPDATE: '변경',
  STATUS_CHANGE: '상태 변경',
  APPROVE: '제안 승인',
  REJECT: '제안 거절',
  VIEW_PII: '연락처 보기',
  WAIVE_PENALTY: '위약금 면제',
  RELEASE: '해제',
  CANCEL_HOTEL_FAULT: '호텔 사정 취소',
}

export const TARGET_LABELS = {
  RESERVATION: '예약',
  ROOM_ASSIGNMENT: '객실 배정',
  FOLIO_ITEM: '폴리오',
  GUEST: '게스트',
  ROOM: '호실',
  ROOM_OUT_OF_ORDER: '객실 고장',
  HOUSEKEEPING_TASK: '청소 작업',
  ROOM_TYPE: '객실 타입',
  RATE_PLAN: '요금제',
  INVENTORY: '재고',
  DAILY_RATE: '요금',
  AI_PROPOSAL: 'AI 제안',
  HOTEL_SETTING: '호텔 설정',
}

const FIELD_LABELS = {
  active: '사용',
  adults: '성인',
  amount: '금액',
  applyResult: '적용 결과',
  assigneeId: '담당자',
  baseOccupancy: '기준 인원',
  baseRates: '기본 요금',
  bookedGuestName: '예약 이름',
  cancelPolicy: '취소 정책',
  checkInDate: '체크인',
  checkInTime: '체크인 시각',
  checkOutDate: '체크아웃',
  checkOutTime: '체크아웃 시각',
  children: '아동',
  code: '코드',
  commissionAmount: '수수료',
  currentBusinessDate: '영업일',
  description: '설명',
  email: '이메일',
  endDate: '종료일',
  features: '특징',
  floor: '층',
  freeCancelDays: '무료 취소 기한',
  guestId: '게스트 번호',
  hkStatus: '청소 상태',
  hotelCode: '호텔 코드',
  itemType: '항목',
  kind: '종류',
  maxOccupancy: '최대 인원',
  memo: '메모',
  minStay: '최소 숙박',
  name: '이름',
  nameEn: '영문 이름',
  nameKo: '한글 이름',
  nationality: '국적',
  nightAuditTime: '일 마감 시각',
  onSale: '판매',
  otaReservationNo: 'OTA 예약번호',
  overbookRate: '오버부킹 허용률',
  paymentMethod: '결제 수단',
  penaltyAmount: '위약금',
  phone: '연락처',
  preferenceMemo: '선호 메모',
  rank: '순서',
  ratePlanId: '요금제',
  reason: '사유',
  refundAmount: '환불',
  refundMethod: '환불 수단',
  releasedAt: '해제 시각',
  reservationNo: '예약번호',
  roomNo: '호실',
  roomTypeId: '객실 타입',
  seq: '순번',
  startDate: '시작일',
  status: '상태',
  stopSell: '판매 중지',
  totalAmount: '총액',
}

const HIDDEN_FIELDS = [
  'aiProposalId',
  'approvedPayload',
  'batchId',
  'folioId',
  'itemId',
  'otaRevision',
  'refItemId',
  'reservationId',
  'roomId',
  'taskId',
  'version',
]

const ITEM_TYPE_LABELS = {
  ROOM_CHARGE: '객실료',
  INCIDENTAL: '부대 매출',
  FEE: '위약금',
  PAYMENT: '결제',
  REFUND: '환불',
  ADJUSTMENT: '조정',
}

const STATUS_TYPES = {
  RESERVATION: 'reservation',
  HOUSEKEEPING_TASK: 'housekeepingTask',
  AI_PROPOSAL: 'aiProposal',
}

const REJECT_FIELDS = ['reason', 'memo']
const DATE_FIELDS = ['checkInDate', 'checkOutDate', 'startDate', 'endDate', 'currentBusinessDate']
const MONEY_FIELDS = ['totalAmount', 'penaltyAmount', 'refundAmount', 'commissionAmount', 'amount']
const FIRST_FIELDS = ['status', 'assigneeId', 'checkInDate', 'checkOutDate', 'roomTypeId']
const SUMMARY_COUNT = 2

export function actionLabel(action) {
  return ACTION_LABELS[action] ?? action
}

function valueText(log, field, value, names) {
  if (value === null || value === undefined || value === '') {
    return EMPTY
  }
  if (DATE_FIELDS.includes(field)) {
    return formatDate(value)
  }
  if (MONEY_FIELDS.includes(field)) {
    return formatMoney(value)
  }
  switch (field) {
    case 'status':
      return findStatus(STATUS_TYPES[log.targetType], value).label
    case 'hkStatus':
      return findStatus('roomClean', value).label
    case 'roomTypeId':
      return names.roomTypes[value] ?? String(value)
    case 'ratePlanId':
      return names.ratePlans[value] ?? String(value)
    case 'assigneeId':
      return names.users[value] ?? String(value)
    case 'paymentMethod':
    case 'refundMethod':
      return methodText(value)
    case 'itemType':
      return ITEM_TYPE_LABELS[value] ?? value
    case 'kind':
      return KIND_LABEL[value] ?? value
    case 'cancelPolicy':
      return value === 'NON_REFUNDABLE' ? '환불 불가' : '무료 취소'
    case 'features':
      return value.length ? featureLabels(value) : EMPTY
    case 'releasedAt':
      return formatDateTime(value)
    case 'overbookRate':
      return formatPercent(value * 100)
    case 'freeCancelDays':
      return `${value}일 전`
    case 'minStay':
      return `${value}박`
    case 'onSale':
      return value ? '판매 중' : '판매 중단'
    case 'active':
      return value ? '사용' : '사용 안 함'
    case 'stopSell':
      return value ? '중지' : '판매'
    default:
      return typeof value === 'object' ? JSON.stringify(value) : String(value)
  }
}

function dailyRows(log, names) {
  const field = log.targetType === 'DAILY_RATE' ? 'rates' : 'days'
  const before = log.before?.[field] ?? []
  const after = log.after?.[field] ?? []
  return after.map((entry, index) => {
    const value = Object.keys(entry).find((key) => !['date', 'ratePlanId'].includes(key))
    const plan = entry.ratePlanId ? ` ${names.ratePlans[entry.ratePlanId] ?? ''}` : ''
    return {
      key: `${entry.date}-${entry.ratePlanId ?? value}`,
      label: `${formatShortDate(entry.date)}${plan}`,
      before: valueText(log, value, before[index]?.[value], names),
      after: valueText(log, value, entry[value], names),
    }
  })
}

function baseRateRows(log, names) {
  const labels = log.targetType === 'ROOM_TYPE' ? names.ratePlans : names.roomTypes
  return Object.entries(log.after.baseRates).map(([id, amount]) => ({
    key: `baseRates-${id}`,
    label: `기본 요금 ${labels[id] ?? id}`,
    before: EMPTY,
    after: formatMoney(amount),
  }))
}

function isDaily(log) {
  return ['DAILY_RATE', 'INVENTORY'].includes(log.targetType)
}

function fieldOrder(field) {
  const index = FIRST_FIELDS.indexOf(field)
  return index < 0 ? FIRST_FIELDS.length : index
}

function changedFields(log) {
  const before = log.before ?? {}
  const after = log.after ?? {}
  return [...new Set([...Object.keys(before), ...Object.keys(after)])]
    .filter((field) => !HIDDEN_FIELDS.includes(field))
    .filter((field) => !(log.action === 'CREATE' && field === 'guestId'))
    .filter((field) => !(log.action === 'REJECT' && REJECT_FIELDS.includes(field)))
    .filter(
      (field) => JSON.stringify(before[field] ?? null) !== JSON.stringify(after[field] ?? null),
    )
    .sort((a, b) => fieldOrder(a) - fieldOrder(b))
}

export function detailRows(log, names) {
  if (isDaily(log)) {
    return dailyRows(log, names)
  }
  return changedFields(log).flatMap((field) =>
    field === 'baseRates'
      ? baseRateRows(log, names)
      : {
          key: field,
          label: FIELD_LABELS[field] ?? field,
          before: valueText(log, field, log.before?.[field], names),
          after: valueText(log, field, log.after?.[field], names),
        },
  )
}

function dateRange(from, to) {
  return from && to ? `${formatShortDate(from)} – ${formatShortDate(to)}` : ''
}

function dailySummary(log) {
  const entries = log.after?.rates ?? log.after?.days ?? []
  if (entries.length === 0) {
    return ''
  }
  const dates = entries.map((entry) => entry.date).sort()
  const first = dates[0]
  const last = dates[dates.length - 1]
  const period = first === last ? formatShortDate(first) : dateRange(first, last)
  const [entry] = entries
  if (log.targetType === 'DAILY_RATE') {
    return `요금 변경 ${period}`
  }
  if (entry.minStay !== undefined) {
    return `최소 숙박 ${entry.minStay}박 ${period}`
  }
  return `${entry.stopSell ? '판매 중지' : '판매 재개'} ${period}`
}

export function summaryText(log, names) {
  const before = log.before ?? {}
  const after = log.after ?? {}
  if (isDaily(log)) {
    return dailySummary(log)
  }
  if (log.targetType === 'ROOM_ASSIGNMENT') {
    const period = dateRange(after.startDate ?? before.startDate, after.endDate ?? before.endDate)
    return [log.roomNo && `${log.roomNo}호`, period].filter(Boolean).join(' ')
  }
  if (log.targetType === 'ROOM_OUT_OF_ORDER' && log.action === 'CREATE') {
    return dateRange(after.startDate, after.endDate)
  }
  if (log.targetType === 'RESERVATION' && log.action === 'CREATE') {
    const type = names.roomTypes[after.roomTypeId] ?? ''
    return `${after.bookedGuestName ?? ''} ${type} ${dateRange(after.checkInDate, after.checkOutDate)}`.trim()
  }
  if (after.itemType) {
    return `${ITEM_TYPE_LABELS[after.itemType] ?? after.itemType} ${formatMoney(after.amount)}`
  }
  if (log.targetType === 'AI_PROPOSAL') {
    const place = [log.reservationNo, log.roomNo && `${log.roomNo}호`].filter(Boolean).join(' ')
    return [KIND_LABEL[after.kind], place, after.applyResult].filter(Boolean).join(' ')
  }
  if (log.action === 'CREATE') {
    return ''
  }
  const fields = changedFields(log).filter((field) => field in after)
  const texts = fields.slice(0, SUMMARY_COUNT).map((field) => {
    const from = valueText(log, field, before[field], names)
    const to = valueText(log, field, after[field], names)
    return `${FIELD_LABELS[field] ?? field} ${from === EMPTY ? to : `${from} → ${to}`}`
  })
  const rest = fields.length - texts.length
  return texts.join(', ') + (rest > 0 ? ` 외 ${rest}개` : '')
}

export function targetLink(log) {
  if (log.targetType === 'AI_PROPOSAL') {
    return { path: '/proposals', query: { id: log.targetId } }
  }
  if (log.targetType === 'GUEST') {
    return `/guests/${log.targetId}`
  }
  if (log.reservationNo) {
    return `/reservations/${log.reservationNo}`
  }
  if (log.roomNo) {
    return { path: '/rooms/status', query: { room: log.roomNo } }
  }
  return null
}
