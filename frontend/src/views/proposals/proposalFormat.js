import { EMPTY, countNights, formatShortDate, formatTime } from '@/common/format'

// AI-01 승인함: 종류 탭 네 개 + 처리 완료
export const PROPOSAL_KINDS = [
  { kind: 'ROOM_ASSIGN', label: '객실 배정' },
  { kind: 'HK_ASSIGN', label: '청소 배정' },
  { kind: 'OUT_OF_ORDER', label: '고장 처리' },
  { kind: 'ROOM_MOVE', label: '객실 변경' },
]

export const DONE_TAB = 'DONE'

export const KIND_LABEL = Object.fromEntries(PROPOSAL_KINDS.map((item) => [item.kind, item.label]))

// 종류 탭은 대기 + 지난 실패(현재 영업일만), 처리 완료 탭은 끝난 상태 전부
export const OPEN_STATUSES = ['PROPOSED', 'APPLY_FAILED']
export const DONE_STATUSES = ['APPLIED', 'REJECTED', 'EXPIRED', 'APPLY_FAILED']

// 기준 시각이 이만큼 지나면 앰버 안내
const STALE_MINUTES = 10

const EMPTY_TEXT = {
  ROOM_ASSIGN: '승인 대기 중인 객실 배정 제안이 없습니다',
  HK_ASSIGN: '승인 대기 중인 청소 배정 제안이 없습니다',
  OUT_OF_ORDER: '승인 대기 중인 고장 처리 제안이 없습니다',
  ROOM_MOVE: '승인 대기 중인 객실 변경 제안이 없습니다',
  [DONE_TAB]: '처리한 제안이 없습니다',
}

export function emptyText(tab) {
  return EMPTY_TEXT[tab]
}

// 맥락 한 줄: 무엇을 기준으로 누가 요청했는지. 예: "12.04 도착 미배정 4건 · 12:31 김지훈 요청"
export function contextText(kind, batch) {
  if (!batch) {
    return ''
  }
  const date = formatShortDate(batch.targetBusinessDate)
  const subject = {
    ROOM_ASSIGN: `${date} 도착 미배정 ${batch.proposedCount}건`,
    HK_ASSIGN: `${date} 청소 ${batch.proposedCount}건`,
    OUT_OF_ORDER: `${date} 비서 요청 ${batch.proposedCount}건`,
    ROOM_MOVE: `${date} 비서 요청 ${batch.proposedCount}건`,
  }[kind]
  const who = batch.requestedByName ? ` ${batch.requestedByName} 요청` : ''
  return `${subject} · ${formatTime(batch.createdAt)}${who}`
}

export function isStaleBatch(batch, now = Date.now()) {
  return Boolean(batch) && now - Date.parse(batch.createdAt) > STALE_MINUTES * 60 * 1000
}

export function alternativesText(detail) {
  const rooms = detail.alternatives ?? []
  return rooms.length ? `대안 ${rooms.map((room) => room.roomNo).join(', ')}` : '대안 없음'
}

export function roomText(roomNo) {
  return roomNo ? `${roomNo}호` : EMPTY
}

export function periodText(startDate, endDate) {
  if (!startDate || !endDate) {
    return EMPTY
  }
  return `${formatShortDate(startDate)} – ${formatShortDate(endDate)} · ${countNights(startDate, endDate) + 1}일`
}

// 처리 완료 탭 '대상' 열
export function targetText(item) {
  const detail = item.detail ?? {}
  switch (item.kind) {
    case 'ROOM_ASSIGN':
      return `${detail.reservationNo ?? EMPTY} · ${detail.guestName ?? EMPTY} → ${roomText(detail.approvedRoomNo ?? detail.roomNo)}`
    case 'HK_ASSIGN':
      return `${roomText(detail.roomNo)} · ${detail.approvedAssigneeName ?? detail.assigneeName ?? EMPTY}`
    case 'OUT_OF_ORDER':
      return `${roomText(detail.roomNo)} · ${periodText(detail.startDate, detail.endDate)}`
    case 'ROOM_MOVE':
      return `${detail.reservationNo ?? EMPTY} · ${roomText(detail.fromRoomNo)} → ${roomText(detail.approvedRoomNo ?? detail.roomNo)}`
    default:
      return EMPTY
  }
}

// AI-P01 거절 사유(AP-08 reason)
export const REJECT_REASONS = [
  { value: 'GUEST_REQUEST_MISMATCH', label: '게스트 요청과 다름' },
  { value: 'ROOM_STATUS', label: '호실 상태 문제' },
  { value: 'MANUAL_ASSIGN', label: '다른 호실로 직접 배정' },
  { value: 'OTHER', label: '기타' },
]

const READINESS_LABEL = { READY: '즉시', AFTER_CLEANING: '청소 후' }
const CHECK_LABEL = { TYPE: '타입', DATES: '기간', OUT_OF_ORDER: '고장', CLEAN: '청소' }

export function readinessText(readiness) {
  return READINESS_LABEL[readiness] ?? EMPTY
}

export function passedText(passed) {
  return passed.length ? passed.map((code) => CHECK_LABEL[code] ?? code).join('·') : '없음'
}

// "903 청소 필요(박미숙 2번째)"
export function cleaningText(cleaning) {
  const who = cleaning.assigneeName
    ? `${cleaning.assigneeName}${cleaning.seq ? ` ${cleaning.seq}번째` : ''}`
    : '담당자 미배정'
  return `${cleaning.roomNo} 청소 필요(${who})`
}

// 상세 패널 제목: "박지훈 → 903"
export function panelTitle(item) {
  const detail = item.detail ?? {}
  switch (item.kind) {
    case 'ROOM_ASSIGN':
      return `${detail.guestName ?? EMPTY} → ${detail.approvedRoomNo ?? detail.roomNo ?? EMPTY}`
    case 'HK_ASSIGN':
      return `${roomText(detail.roomNo)} → ${detail.approvedAssigneeName ?? detail.assigneeName ?? EMPTY}`
    case 'OUT_OF_ORDER':
      return `${roomText(detail.roomNo)} 고장 처리`
    case 'ROOM_MOVE':
      return `${detail.guestName ?? EMPTY} · ${detail.fromRoomNo ?? EMPTY} → ${detail.approvedRoomNo ?? detail.roomNo ?? EMPTY}`
    default:
      return EMPTY
  }
}
