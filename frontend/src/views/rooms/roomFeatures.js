export const ROOM_FEATURES = [
  { code: 'HIGH_FLOOR', label: '고층' },
  { code: 'LOW_FLOOR', label: '저층' },
  { code: 'NEAR_ELEVATOR', label: '엘리베이터 근처' },
  { code: 'FAR_ELEVATOR', label: '엘리베이터 원거리' },
  { code: 'CORNER', label: '코너' },
  { code: 'AWAY_FROM_ROAD', label: '도로 반대편' },
  { code: 'CITY_VIEW', label: '시티뷰' },
  { code: 'BATHTUB', label: '욕조' },
]

const LABEL = Object.fromEntries(ROOM_FEATURES.map((feature) => [feature.code, feature.label]))

const CONFLICTS = [
  ['HIGH_FLOOR', 'LOW_FLOOR'],
  ['NEAR_ELEVATOR', 'FAR_ELEVATOR'],
]

export function featureLabels(codes) {
  return codes.map((code) => LABEL[code] ?? code).join(', ')
}

export function hasFeatureConflict(codes) {
  return CONFLICTS.some((pair) => pair.every((code) => codes.includes(code)))
}
