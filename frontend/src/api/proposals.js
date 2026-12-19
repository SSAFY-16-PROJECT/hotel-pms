import { http } from './http'

// AP-03 승인 대기 건수(사이드바 배지, 종류 탭 숫자, 맥락 한 줄)
export async function fetchProposalSummary() {
  const { data } = await http.get('/proposals/summary')
  return data.data
}

// AP-04 목록. status는 배열로 받아 쉼표로 보냄
export async function fetchProposals({ status, ...params }) {
  const { data } = await http.get('/proposals', {
    params: { ...params, status: status?.join(',') },
  })
  return data.data
}

// AP-05 상세
export async function fetchProposal(id) {
  const { data } = await http.get(`/proposals/${id}`)
  return data.data
}

// AP-06 한 건 승인. body: { roomId } 또는 { assigneeId }, 고치지 않으면 빈 본문
export async function approveProposal(id, body = {}) {
  const { data } = await http.post(`/proposals/${id}/approve`, body)
  return data.data
}

// AP-07 여러 건 승인
export async function approveProposals(ids) {
  const { data } = await http.post('/proposals/approve', { ids })
  return data.data
}

// AP-08 거절
export async function rejectProposals(body) {
  const { data } = await http.post('/proposals/reject', body)
  return data.data
}
