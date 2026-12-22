import { formatMoney, formatPercent, formatShortDate } from '@/common/format'

const RECONCILE_LABELS = { SOLD_COUNT: '판매 수', OUT_OF_ORDER_COUNT: '고장 수' }

export function planRows(plan) {
  return [
    {
      label: '노쇼 처리',
      value: `${plan.noShowCount}건 · 위약금 ${formatMoney(plan.noShowPenaltyTotal)}`,
    },
    { label: '객실료 전기', value: `투숙 중 ${plan.roomChargeCount}실` },
    { label: '연박 정비 생성', value: `${plan.stayoverTaskCount}실` },
    { label: '제안 만료', value: `${plan.proposalExpireCount}건` },
  ]
}

export function occupancyText(plan) {
  return formatPercent(plan.expectedOccupancy * 100)
}

export function blockedText(status, isEveryNoShowConfirmed) {
  if (status.blockReason === 'RUNNING') {
    return '실행 중입니다'
  }
  if (status.blockReason === 'ALREADY_DONE') {
    return '이미 마감한 영업일입니다'
  }
  if (status.blockReason === 'DEPARTURES_REMAIN') {
    const [first] = status.departures
    const others = status.departures.length - 1
    const target = first.roomNo ?? first.guestName
    return `${target}${others > 0 ? ` 외 ${others}건` : ''} 체크아웃 후 실행 가능`
  }
  if (status.blockReason === 'CLEANING_IN_PROGRESS') {
    const others = status.cleanings.length - 1
    return `${status.cleanings[0].roomNo}${others > 0 ? ` 외 ${others}건` : ''} 청소를 끝낸 뒤 실행 가능`
  }
  return isEveryNoShowConfirmed ? '' : '노쇼 처리를 확인하십시오'
}

export function reconcileText(warning) {
  return `${warning.roomTypeCode} ${formatShortDate(warning.stayDate)} ${RECONCILE_LABELS[warning.kind]}: 재고 ${warning.actual}, 실제 ${warning.expected}`
}
