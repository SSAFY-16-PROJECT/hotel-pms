export const STATUS = {
  reservation: {
    CONFIRMED: { label: '확정', severity: 'info' },
    IN_HOUSE: { label: '투숙 중', severity: 'success' },
    CHECKED_OUT: { label: '체크아웃', severity: 'secondary' },
    CANCELLED: { label: '취소', severity: 'secondary' },
    NO_SHOW: { label: '노쇼', severity: 'danger' },
  },
  roomCode: {
    VI: { label: 'VI · 바로 판매 가능', severity: 'success' },
    VC: { label: 'VC · 점검 대기', severity: 'info' },
    VD: { label: 'VD · 청소 필요', severity: 'warn' },
    OC: { label: 'OC · 투숙 중', severity: 'secondary' },
    OD: { label: 'OD · 투숙 중 정비 전', severity: 'secondary' },
    OOO: { label: 'OOO · 고장', severity: 'danger' },
  },
  roomClean: {
    DIRTY: { label: '청소 필요', severity: 'warn' },
    CLEANING: { label: '청소 중', severity: 'info' },
    CLEAN: { label: '청소 완료', severity: 'success' },
    INSPECTED: { label: '점검 완료', severity: 'success' },
  },
  housekeepingTask: {
    UNASSIGNED: { label: '미배정', severity: 'secondary' },
    ASSIGNED: { label: '배정됨', severity: 'info' },
    IN_PROGRESS: { label: '진행 중', severity: 'info' },
    DONE: { label: '완료', severity: 'success' },
    SKIPPED: { label: '건너뜀', severity: 'warn' },
  },
  housekeepingSkipReason: {
    DND: { label: '방해 금지', severity: 'secondary' },
    REFUSED: { label: '정비 거절', severity: 'secondary' },
    SUPERSEDED: { label: '퇴실 정비로 대체', severity: 'secondary' },
  },
  housekeepingTaskType: {
    CHECKOUT: { label: '퇴실 정비', severity: 'secondary' },
    STAYOVER: { label: '연박 정비', severity: 'secondary' },
  },
  channelMapping: {
    UNMAPPED: { label: '미매핑', severity: 'danger' },
    INACTIVE: { label: '비활성', severity: 'secondary' },
    ACTIVE: { label: '판매 중', severity: 'success' },
    CLOSED: { label: '판매 중지', severity: 'warn' },
  },
  outbox: {
    PENDING: { label: '대기', severity: 'info' },
    SENDING: { label: '전송 중', severity: 'info' },
    SENT: { label: '전송 완료', severity: 'success' },
    RETRY_WAIT: { label: '재시도 대기', severity: 'warn' },
    FAILED: { label: '실패', severity: 'danger' },
    SKIPPED: { label: '건너뜀', severity: 'secondary' },
  },
  inbound: {
    RECEIVED: { label: '처리 중', severity: 'info' },
    PROCESSED: { label: '처리 완료', severity: 'success' },
    DUPLICATE: { label: '중복 무시', severity: 'secondary' },
    ON_HOLD: { label: '보류', severity: 'warn' },
    FAILED: { label: '실패', severity: 'danger' },
  },
  aiProposal: {
    PROPOSED: { label: '승인 대기', severity: 'warn' },
    APPROVED: { label: '적용 중', severity: 'info' },
    APPLIED: { label: '적용 완료', severity: 'success' },
    APPLY_FAILED: { label: '적용 실패', severity: 'danger' },
    REJECTED: { label: '거절', severity: 'secondary' },
    EXPIRED: { label: '만료', severity: 'secondary' },
  },
  // 승인함 객실 배정 '확인' 열. 행마다 색 하나(UI 규칙 1)
  proposalCheck: {
    PASS: { label: '통과', severity: 'info' },
    CLEANING_NEEDED: { label: '청소 대기', severity: 'warn' },
    UPGRADE: { label: '업그레이드', severity: 'info' },
  },
  overbooking: {
    OPEN: { label: '처리 필요', severity: 'danger' },
    RESOLVED: { label: '해소', severity: 'success' },
    EXPIRED: { label: '만료', severity: 'secondary' },
  },
  nightAudit: {
    RUNNING: { label: '실행 중', severity: 'info' },
    DONE: { label: '완료', severity: 'success' },
    FAILED: { label: '실패', severity: 'danger' },
  },
  folio: {
    OPEN: { label: '열림', severity: 'info' },
    CLOSED: { label: '닫힘', severity: 'secondary' },
  },
  sale: {
    ON: { label: '판매 중', severity: 'success' },
    OFF: { label: '판매 중단', severity: 'secondary' },
  },
  ari: {
    PENDING: { label: '대기', severity: 'secondary' },
    SENDING: { label: '대기', severity: 'secondary' },
    RETRY_WAIT: { label: '재시도', severity: 'warn' },
    FAILED: { label: '실패', severity: 'danger' },
  },
  reservationSource: {
    FRONT: { label: '프론트', severity: 'secondary' },
    MOCK_OTA: { label: 'OTA', severity: 'secondary' },
  },
}

export function findStatus(type, code) {
  return STATUS[type]?.[code] ?? { label: code ?? '–', severity: 'secondary' }
}
