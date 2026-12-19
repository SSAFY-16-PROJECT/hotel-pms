import { EMPTY, formatDateRange, formatDateTime, formatTime } from '@/common/format'
import { methodLabel } from '@/views/folio/folioLabels'

// 다이얼로그 부제: STD · 12.04 (금) – 12.05 (토) · 1박 · 도착 13:00
export function staySubtitle({ roomTypeCode, checkInDate, checkOutDate, arrivalAt, eta }) {
  const parts = [roomTypeCode, formatDateRange(checkInDate, checkOutDate)]
  if (eta) {
    parts.push(`도착 ${formatTime(arrivalAt ?? eta)}`)
  }
  return parts.filter(Boolean).join(' · ')
}

// 선결제: "선결제 129,000원 (카드)", OTA는 "OTA 선결제"
export function prepaidMethodLabel(method) {
  return method === 'OTA_PREPAID' ? 'OTA 선결제' : methodLabel(method)
}

// 청소 진행: "박미숙 순서 2번째 · 13:40쯤 완료 예상"
export function housekeepingText(housekeeping) {
  if (!housekeeping) {
    return ''
  }
  if (!housekeeping.assigneeName) {
    return '청소 담당 미배정'
  }
  const done = housekeeping.expectedDoneAt
    ? ` · ${formatTime(housekeeping.expectedDoneAt)}쯤 완료 예상`
    : ''
  return `${housekeeping.assigneeName} 순서 ${housekeeping.queuePosition}번째${done}`
}

// 점검 자리: 마지막 청소 완료 시각·담당
export function lastCleanedText(room) {
  if (!room?.lastCleanedAt) {
    return EMPTY
  }
  return `${formatDateTime(room.lastCleanedAt)} ${room.lastCleanedBy ?? ''}`.trim()
}

// 퇴실 지연: "1:40"
export function lateText(minutes) {
  return `${Math.floor(minutes / 60)}:${String(minutes % 60).padStart(2, '0')}`
}

// 다시 불러오기 대상: 409(상태·버전 바뀜, 일 마감 중), 422(그사이 바뀐 조건)
export function isStale(error) {
  const status = error.response?.status
  return status === 409 || status === 422
}

// FRT-01 도착 칸: ETA, 없으면 미정
export function arrivalTimeText({ eta }) {
  if (!eta) {
    return '미정'
  }
  return formatTime(eta)
}

// 06:00 전 ETA는 체크인 다음 날 새벽 도착(D-29). 도착 목록은 체크인일 = 영업일이라 영업일과 비교
export function isNextDayArrival({ arrivalAt }, businessDate) {
  return Boolean(arrivalAt) && arrivalAt.slice(0, 10) !== businessDate
}

// 체크인 버튼 대신 보일 호실 상태: "이전 손님 퇴실 지연", "청소 필요(박미숙)"
export function roomWaitText(room) {
  if (room.previousGuestStaying) {
    return '이전 손님 퇴실 지연'
  }
  const label = room.hkStatus === 'CLEANING' ? '청소 중' : '청소 필요'
  const assignee = room.housekeeping?.assigneeName
  return assignee ? `${label}(${assignee})` : label
}

// 체크인 완료 그룹 행: "체크인 완료 3 · 모두 얼리 체크인"
export function checkedInGroupText(rows) {
  const early = rows.filter((row) => row.earlyCheckIn).length
  if (early === 0) {
    return `체크인 완료 ${rows.length}`
  }
  const earlyText = early === rows.length ? '모두 얼리 체크인' : `얼리 체크인 ${early}`
  return `체크인 완료 ${rows.length} · ${earlyText}`
}
