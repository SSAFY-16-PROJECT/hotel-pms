import { EMPTY, formatTime } from '@/common/format'
import { findStatus } from '@/common/status'

export function isDoneTask(task) {
  return task.status === 'DONE' || task.status === 'SKIPPED'
}

export const STATUS_TABS = [
  { key: '', label: '전체', count: 'all', match: () => true },
  {
    key: 'unassigned',
    label: '미배정',
    count: 'unassigned',
    match: (task) => task.status === 'UNASSIGNED',
  },
  {
    key: 'inProgress',
    label: '진행 중',
    count: 'inProgress',
    match: (task) => task.status === 'IN_PROGRESS',
  },
  {
    key: 'done',
    label: '완료',
    count: 'done',
    match: isDoneTask,
  },
]

export function isEditableTask(task) {
  return task.status === 'UNASSIGNED' || task.status === 'ASSIGNED'
}

// "우선" 칸: 13:00 도착 / 퇴실 / –
export function priorityText(priority) {
  if (priority.kind === 'ARRIVAL') {
    return `${formatTime(priority.arrivalAt)} 도착`
  }
  return priority.kind === 'CHECKOUT' ? '퇴실' : EMPTY
}

// "건너뜀 · 방해 금지"
export function skipText(task) {
  if (task.status !== 'SKIPPED' || !task.skipReason) {
    return ''
  }
  return findStatus('housekeepingSkipReason', task.skipReason).label
}

// "9–10층, 2층": 이어지는 층은 묶음
export function floorsText(floors) {
  if (!floors || floors.length === 0) {
    return ''
  }
  const ranges = []
  for (const floor of floors) {
    const last = ranges.at(-1)
    if (last && floor === last[1] + 1) {
      last[1] = floor
    } else {
      ranges.push([floor, floor])
    }
  }
  return ranges.map(([from, to]) => (from === to ? `${from}층` : `${from}–${to}층`)).join(', ')
}

export function toIso(date) {
  const pad = (value) => String(value).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

export function toDate(iso) {
  const [year, month, day] = iso.split('-').map(Number)
  return new Date(year, month - 1, day)
}
