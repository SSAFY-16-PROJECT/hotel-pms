import { http } from './http'

// AP-01 객실 배정 제안 만들기. 대상은 현재 영업일 도착, 요청 본문 없음
export async function createRoomAssignProposals() {
  const { data } = await http.post('/ai/room-assignments')
  return data.data
}
