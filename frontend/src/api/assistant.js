import { http } from './http'

// AP-09 오늘 영업일 대화 기록
export async function fetchAssistantMessages() {
  const { data } = await http.get('/assistant/messages')
  return data.data
}

// AP-10 보내기. 503(I011·I013) 문구는 화면이 기록에 보이므로 공통 알림을 끔
export async function sendAssistantMessage(content) {
  const { data } = await http.post(
    '/assistant/messages',
    { content },
    { skipServerErrorNotify: true },
  )
  return data.data
}
