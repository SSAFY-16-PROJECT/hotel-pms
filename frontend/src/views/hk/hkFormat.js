import { formatTime } from '@/common/format'

// "13:00 도착 · 20분 남음", 지났으면 "13:00 도착 · 시각 지남"
export function arrivalText(arrival, now) {
  if (!arrival) {
    return ''
  }
  const minutes = Math.round((new Date(arrival.arrivalAt).getTime() - now.getTime()) / 60000)
  const time = `${formatTime(arrival.arrivalAt)} 도착`
  if (minutes <= 0) {
    return `${time} · 시각 지남`
  }
  const hours = Math.floor(minutes / 60)
  const rest = minutes % 60
  const left = hours === 0 ? `${rest}분` : rest === 0 ? `${hours}시간` : `${hours}시간 ${rest}분`
  return `${time} · ${left} 남음`
}

export function isWaiting(task) {
  return task.status === 'ASSIGNED'
}

export function isFinished(task) {
  return task.status === 'DONE' || task.status === 'SKIPPED'
}

// 네트워크가 끊기면 버튼 상태를 그대로 두고 다시 누르게 함
export function isNetworkError(error) {
  return !error.response
}
