// 비서 첫 화면과 입력창 위의 대표 작업. prompt는 바로 보내고, template은 입력창에 채워 고치게 함
export const QUICK_ACTIONS = [
  {
    group: 'query',
    icon: 'pi pi-sign-in',
    title: '오늘 도착',
    prompt: '오늘 도착 예약 몇 건이고 아직 방 배정 안 된 건 몇 건이야?',
  },
  {
    group: 'query',
    icon: 'pi pi-sign-out',
    title: '체크아웃 남은 손님',
    prompt: '오늘 체크아웃 아직 안 한 손님 있어?',
  },
  {
    group: 'query',
    icon: 'pi pi-check-square',
    title: '청소 진행',
    prompt: '오늘 청소 얼마나 남았어? 담당자별로 알려줘',
  },
  {
    group: 'query',
    icon: 'pi pi-th-large',
    title: '객실 상태',
    prompt: '지금 객실 청소 상태 요약해 줘',
  },
  {
    group: 'query',
    icon: 'pi pi-calendar',
    title: '주말 남은 객실',
    prompt: '이번 주말 타입별 남은 객실 알려줘',
  },
  {
    group: 'query',
    icon: 'pi pi-chart-bar',
    title: '채널별 실적',
    prompt: '이번 달 채널별 예약 수와 매출 비교해 줘',
  },
  {
    group: 'query',
    icon: 'pi pi-exclamation-triangle',
    title: '판매 중지·오버부킹',
    prompt: '다음 주 판매 중지된 날짜와 처리 안 된 오버부킹 있어?',
  },
  {
    group: 'proposal',
    icon: 'pi pi-key',
    title: '오늘 도착 객실 배정',
    prompt: '오늘 도착 손님들 방 배정해 줘',
  },
  {
    group: 'proposal',
    icon: 'pi pi-wrench',
    title: '호실 고장 처리',
    template: '000호 고장, 오늘부터 내일까지 판매 막아 줘',
    select: [0, 3],
  },
  {
    group: 'proposal',
    icon: 'pi pi-arrow-right-arrow-left',
    title: '객실 변경',
    template: 'R000000-0000 예약을 다른 호실로 옮겨 줘',
    select: [0, 12],
  },
]

export const ACTION_GROUPS = [
  { key: 'query', title: '현황 보기', description: '찾은 결과를 표와 화면 링크로 보여 드립니다' },
  {
    key: 'proposal',
    title: '제안 만들기',
    description: '바로 바꾸지 않고 승인함에 제안으로 올립니다',
  },
]
