import { formatTime } from '@/common/format'
import { lateText } from '@/views/frontdesk/frontdeskFormat'

// 타일에는 한글 상태만(UI 규칙). 코드는 범례·툴팁
export function tileLabel(room) {
  switch (room.statusCode) {
    case 'OOO':
      return '고장'
    case 'OC':
      return '투숙 중'
    case 'OD':
      return '투숙 중 · 정비 전'
    case 'VI':
      return '준비됨'
    case 'VC':
      return '점검 전'
    default:
      return room.hkStatus === 'CLEANING' ? '청소 중' : '청소 필요'
  }
}

// 배경 틴트는 청소 필요·청소 중과 고장에만
export function tileTone(room) {
  if (room.statusCode === 'OOO') {
    return 'ooo'
  }
  if (room.hkStatus === 'DIRTY' || room.hkStatus === 'CLEANING') {
    return 'dirty'
  }
  if (room.statusCode === 'VI') {
    return 'ready'
  }
  return room.statusCode === 'VC' ? 'clean' : ''
}

export const FILTERS = [
  { key: '', label: '전체', count: 'all', match: () => true },
  {
    key: 'arrival',
    label: '도착 객실 미준비',
    count: 'arrivalNotReady',
    match: (room) => room.arrivalNotReady,
  },
  { key: 'late', label: '퇴실 지연', count: 'lateDeparture', match: (room) => room.lateDeparture },
  {
    key: 'cleaning',
    label: '청소 필요',
    count: 'needsCleaning',
    match: (room) =>
      room.statusCode !== 'OOO' && (room.hkStatus === 'DIRTY' || room.hkStatus === 'CLEANING'),
  },
  { key: 'ooo', label: '고장', count: 'outOfOrder', match: (room) => room.statusCode === 'OOO' },
]

export const LEGEND = [
  { code: 'VI', label: '준비됨' },
  { code: 'VC', label: '점검 전' },
  { code: 'VD', label: '청소 필요' },
  { code: 'OC', label: '투숙 중' },
  { code: 'OD', label: '투숙 중 정비 전' },
  { code: 'OOO', label: '고장' },
]

function minutesBetween(from, to) {
  return Math.round((new Date(to).getTime() - new Date(from).getTime()) / 60000)
}

function durationText(minutes) {
  const hours = Math.floor(minutes / 60)
  const rest = minutes % 60
  if (hours === 0) {
    return `${rest}분`
  }
  return rest === 0 ? `${hours}시간` : `${hours}시간 ${rest}분`
}

// "도착까지 20분 · 우선 청소", 도착 시각이 지났으면 "도착 시각 지남 · 우선 청소"
export function arrivalRiskText(room, asOf) {
  if (!room.arrivalNotReady || !room.arrival) {
    return ''
  }
  const minutes = minutesBetween(asOf, room.arrival.arrivalAt)
  const lead = minutes > 0 ? `도착까지 ${durationText(minutes)}` : '도착 시각 지남'
  return `${lead} · 우선 청소`
}

// "퇴실 지연 1:40"
export function lateDepartureText(room, asOf) {
  if (!room.lateDeparture || !room.inHouse) {
    return ''
  }
  return `퇴실 지연 ${lateText(Math.max(minutesBetween(room.inHouse.checkOutDueAt, asOf), 0))}`
}

export function arrivalText(arrival) {
  return arrival ? `${arrival.guestName ?? ''} ${formatTime(arrival.arrivalAt)} 도착`.trim() : ''
}

// 메모는 여러 줄일 수 있어 마지막 줄만 타일에
export function lastMemoLine(memo) {
  if (!memo) {
    return ''
  }
  const lines = memo.split('\n').filter((line) => line.trim())
  return lines.at(-1) ?? ''
}
