// 다시 불러오기 대상: 409(일 마감 중·이미 조정됨), 422(폴리오가 그사이 닫힘·한도 바뀜)
export function isStale(error) {
  const status = error.response?.status
  return status === 409 || status === 422
}
