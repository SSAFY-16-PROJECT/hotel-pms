export function cancelPolicyText(ratePlan) {
  if (ratePlan.cancelPolicy === 'NON_REFUNDABLE') {
    return '환불 불가'
  }
  return `체크인 ${ratePlan.freeCancelDays}일 전 23:59까지 무료`
}
