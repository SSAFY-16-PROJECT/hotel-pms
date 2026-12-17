export function cancelPolicyText(ratePlan) {
  if (ratePlan.cancelPolicy === 'NON_REFUNDABLE') {
    return '환불 불가'
  }
  return `체크인 ${ratePlan.freeCancelDays}일 전 23:59까지 무료`
}

export function nonRefundableAmount(freeCancelAmount) {
  if (freeCancelAmount === null || freeCancelAmount === undefined) {
    return null
  }
  return Math.round((freeCancelAmount * 9) / 10000) * 1000
}

export function rateToPercent(rate) {
  return Number((rate * 100).toFixed(1))
}

export function percentToRate(percent) {
  return Number((percent / 100).toFixed(3))
}
