import { formatMoney, formatPercent, formatShortDate, formatTime } from '@/common/format'
import { isNextDayArrival } from '@/views/frontdesk/frontdeskFormat'

const RECONCILE_LABELS = {
  SOLD_COUNT: { count: '판매 수', source: '실제 예약' },
  OUT_OF_ORDER_COUNT: { count: '고장 수', source: '고장 등록' },
}

export function planRows(plan) {
  return [
    {
      label: '노쇼 처리',
      value: `${plan.noShowCount}건 · 위약금 ${formatMoney(plan.noShowPenaltyTotal)}`,
    },
    { label: '객실료 전기', value: `투숙 중 ${plan.roomChargeCount}실` },
    { label: '연박 정비 생성', value: `${plan.stayoverTaskCount}실` },
    { label: '오버부킹 만료', value: `${plan.overbookingExpireCount}건` },
    { label: '제안 만료', value: `${plan.proposalExpireCount}건` },
  ]
}

export function occupancyText(plan) {
  return formatPercent(plan.expectedOccupancy * 100)
}

export function planSteps(status) {
  const plan = status.plan
  return [
    {
      label: '노쇼 처리',
      value: `${plan.noShowCount}건`,
      note: `위약금 ${formatMoney(plan.noShowPenaltyTotal)}`,
    },
    { label: '객실료 전기', value: `${plan.roomChargeCount}실`, note: '투숙 중' },
    { label: '연박 정비 생성', value: `${plan.stayoverTaskCount}실` },
    { label: '오버부킹 만료', value: `${plan.overbookingExpireCount}건` },
    { label: '제안 만료', value: `${plan.proposalExpireCount}건` },
    {
      label: '영업일 넘김',
      value: `${formatShortDate(status.businessDate)} → ${formatShortDate(status.nextBusinessDate)}`,
      note: `예상 점유율 ${occupancyText(plan)}`,
    },
  ]
}

const HARD_BLOCKS = ['DEPARTURES_REMAIN', 'CLEANING_IN_PROGRESS', 'ROOM_RATE_MISSING']

export function blockedSeverity(status) {
  if (!status.blockReason) {
    return 'warn'
  }
  return HARD_BLOCKS.includes(status.blockReason) ? 'error' : 'secondary'
}

export function arrivalText(arrival, businessDate) {
  if (!arrival.eta) {
    return '도착 예정 미정'
  }
  return isNextDayArrival(arrival, businessDate)
    ? `${formatShortDate(arrival.arrivalAt)} 새벽 ${formatTime(arrival.eta)} 도착 예정`
    : `도착 예정 ${formatTime(arrival.eta)}`
}

export function notYetDue(status) {
  return status.arrivals.filter(
    (arrival) => arrival.arrivalAt && Date.parse(arrival.arrivalAt) > Date.parse(status.now),
  )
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
  if (status.blockReason === 'ROOM_RATE_MISSING') {
    return '객실료 요금이 없는 예약이 있어 실행할 수 없음'
  }
  return isEveryNoShowConfirmed ? '' : '노쇼 처리를 확인하십시오'
}

export function reconcileText(warning) {
  const { count, source } = RECONCILE_LABELS[warning.kind]
  return `${warning.roomTypeCode} ${formatShortDate(warning.stayDate)} ${count}가 맞지 않습니다. 요금·재고 ${warning.actual}실, ${source} ${warning.expected}실`
}
