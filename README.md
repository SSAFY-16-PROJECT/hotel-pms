# 호텔 싸피 PMS

중소형 독립 호텔(30~100실)을 위한 클라우드 PMS

가상 호텔 "호텔 싸피"(80실)로 시연

## 주요 기능

- 이중 예약 없는 재고
  - 프론트 예약은 실제 객실 수를 넘지 않음
  - 초과는 OTA 통보에서만 생기고 오버부킹 건으로 관리
- 채널 연동
  - 모의 OTA(StayLink)와 재고, 요금을 실시간으로 주고받음
  - 같은 예약을 중복 없이 받음
- AI 운영 자동화
  - 객실 배정, 청소 배정, 관리자 질의응답을 AI가 제안
  - 관리자가 승인해야 반영

## 기술 스택

- 백엔드: Spring Boot 4, Java 21, PostgreSQL, Flyway, Spring AI
- 프론트: Vue 3, PrimeVue 4

## 로컬 실행

```bash
docker compose up -d
./mvnw -pl backend spring-boot:run
./mvnw -pl mock-ota spring-boot:run
cd frontend && npm install && npm run dev
```

- 모의 OTA 데모 콘솔: http://localhost:8081
- 서버를 처음 켜면 시드 데이터가 들어감(`db/seed`)
  - 호텔 설정, 객실 타입 4개, 요금제 2개, 호실 80실, 채널 매핑 8개, 모의 OTA 상품 8개
  - 채널 매핑 7개와 모의 OTA 상품 7개는 판매 중, HSD-STE-NR은 미매핑 시연용이라 꺼 둠
  - 요금과 재고는 객실 타입 화면의 생성 기능으로 채움
- 시드 계정 비밀번호는 모두 `hotel1234!`

| 아이디 | 역할 |
| --- | --- |
| admin1, admin2 | 관리자 |
| hk1 ~ hk5 | 하우스키핑 |
| system | 시스템(로그인 불가) |

- DB를 처음 상태로 되돌리기: DB 볼륨을 지운 뒤 서버를 다시 켬

```bash
docker compose down -v && docker compose up -d
```

## 팀

| 이름 | 담당 |
| --- | --- |
| 정기주 | 판매, 예약, 채널, 모의 OTA |
| 이종규 | 운영, AI, 일 마감, 하우스키핑 |
