# API 명세서

호텔 싸피 PMS와 모의 OTA(StayLink)의 HTTP API. 화면 정의서(05)의 요소·이벤트, 요구사항 명세서(01), ERD(03), 계약 인터페이스(08), 백엔드 공통(09)을 근거로 쓴다. 요구사항 명세서의 "메시지 필드와 메서드 입출력의 세부는 API 명세서에서 정한다"에 해당하는 문서다.

- 기준일: 2026-12-14 (v1.0)
- 상태 표시: **구현됨**(main 또는 열린 PR에 코드가 있음), **계획**(아직 코드 없음), **2차**(1차 개발 제외, 참고용)
- API를 만들거나 바꿀 때는 이 문서를 먼저 고치고 같은 PR에 넣는다. 새 API는 아래 전체 목록표에도 한 줄 넣는다

## 파일

평소에는 아래 전체 목록표로 찾고, 만들 때 그 장 파일을 연다.

| 파일 | 내용 | API |
| --- | --- | --- |
| [0. 공통 규칙](0_공통_규칙.md) | 주소, 응답 형식, 상태·오류 코드, 값 형식, 페이지, 버전, 권한, 감사 로그, 쓰는 틀 | – |
| [1. 공통 API (CM)](1_공통.md) | 로그인, 호텔 설정, 계정, 감사 로그 | 7 |
| [2. 판매 API (SA)](2_판매.md) | 객실 타입, 요금제, 요금·재고, 가용성, 예약 | 21 |
| [3. 채널 API (CH)](3_채널.md) | 매핑, 수신, 전송, 재동기화, 오버부킹, PMS ↔ StayLink 메시지 | 23 |
| [4. 운영 API (OP) 1: 프론트·배정·폴리오·게스트](4_운영_프론트.md) | 프론트, 배정, 체크인·아웃, 연장·조기 퇴실, 폴리오, 게스트 | 24 |
| [4. 운영 API (OP) 2: 객실·청소·하우스키핑·일 마감](4_운영_객실.md) | 객실 상태, 고장, 호실, 청소 배정, 하우스키핑, 일 마감 | 20 |
| [5. AI API (AP)](5_AI.md) | 제안 만들기, 승인함, 비서 | 10 |
| [6. 모의 OTA API (OT)](6_모의OTA.md) | StayLink 검색·예약, 예약 통보, 데모 콘솔 | 18 |

이 README의 7장(화면별 API 목록)과 8장(문서와 다르게 정한 것, 남은 일)은 아래에 있다.

## 전체 API 목록 (123개)

상태: 구현됨, 계획, 2차. 화면은 7장 화면별 목록에서 거꾸로 모은 것이다.


**1.1 인증**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [CM-01](1_공통.md#cm-01-로그인) | 로그인 | `POST /api/auth/login` | COM-02 | 함께 | 구현됨 |
| [CM-02](1_공통.md#cm-02-로그아웃) | 로그아웃 | `POST /api/auth/logout` | COM-01, HKM-01 | 함께 | 구현됨 |
| [CM-03](1_공통.md#cm-03-내-정보) | 내 정보 | `GET /api/auth/me` | COM-01 | 함께 | 구현됨 |

**1.2 설정과 계정**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [CM-04](1_공통.md#cm-04-호텔-설정-조회) | 호텔 설정 조회 | `GET /api/settings/hotel` | COM-01, SET-01 | 함께 | 구현됨 |
| [CM-05](1_공통.md#cm-05-호텔-설정-저장) | 호텔 설정 저장 | `PUT /api/settings/hotel` | SET-01 | 함께 | 구현됨 |
| [CM-06](1_공통.md#cm-06-계정-목록) | 계정 목록 | `GET /api/users` | AI-01, SET-02 | 함께 | 구현됨 |

**1.3 감사 로그**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [CM-07](1_공통.md#cm-07-감사-로그-검색) | 감사 로그 검색 | `GET /api/audit-logs` | RSV-03, SET-03 | 함께 | 구현됨 |

**2.1 객실 타입**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [SA-01](2_판매.md#sa-01-객실-타입-목록) | 객실 타입 목록 | `GET /api/room-types` | SAL-01, SAL-02, RSV-P01, ROM-01, ROM-03, ROM-P03 | 정기주 | 구현됨 |
| [SA-02](2_판매.md#sa-02-객실-타입-등록) | 객실 타입 등록 | `POST /api/room-types` | SAL-P04 | 정기주 | 구현됨 |
| [SA-03](2_판매.md#sa-03-객실-타입-수정) | 객실 타입 수정 | `PUT /api/room-types/{id}` | SAL-P04 | 정기주 | 구현됨 |

**2.2 요금제**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [SA-04](2_판매.md#sa-04-요금제-목록) | 요금제 목록 | `GET /api/rate-plans` | SAL-02, SAL-P01 | 정기주 | 구현됨 |
| [SA-05](2_판매.md#sa-05-요금제-등록) | 요금제 등록 | `POST /api/rate-plans` | SAL-P05 | 정기주 | 구현됨 |
| [SA-06](2_판매.md#sa-06-요금제-수정) | 요금제 수정 | `PUT /api/rate-plans/{id}` | SAL-P05 | 정기주 | 구현됨 |

**2.3 요금·재고**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [SA-07](2_판매.md#sa-07-요금재고-달력-조회) | 요금·재고 달력 조회 | `GET /api/inventory` | SAL-01 | 정기주 | 구현됨 |
| [SA-08](2_판매.md#sa-08-요금-일괄-변경-미리보기) | 요금 일괄 변경 미리보기 | `POST /api/rates/bulk/preview` | SAL-P01 | 정기주 | 구현됨 |
| [SA-09](2_판매.md#sa-09-요금-일괄-변경) | 요금 일괄 변경 | `POST /api/rates/bulk` | SAL-P01 | 정기주 | 구현됨 |
| [SA-10](2_판매.md#sa-10-판매-중지-설정) | 판매 중지 설정 | `PUT /api/inventory/stop-sell` | SAL-P02 | 정기주 | 구현됨 |
| [SA-11](2_판매.md#sa-11-최소-숙박-설정) | 최소 숙박 설정 | `PUT /api/inventory/min-stay` | SAL-P03 | 정기주 | 구현됨 |

**2.4 가용성**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [SA-12](2_판매.md#sa-12-가용성-조회) | 가용성 조회 | `GET /api/availability` | RSV-02 | 정기주 | 구현됨 |

**2.5 예약**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [SA-13](2_판매.md#sa-13-예약-목록) | 예약 목록 | `GET /api/reservations` | RSV-01 | 정기주 | 계획 |
| [SA-14](2_판매.md#sa-14-예약-상세) | 예약 상세 | `GET /api/reservations/{id}` | RSV-03 | 정기주 | 계획 |
| [SA-15](2_판매.md#sa-15-예약번호로-찾기) | 예약번호로 찾기 | `GET /api/reservations/by-no/{reservationNo}` | RSV-03 | 정기주 | 계획 |
| [SA-16](2_판매.md#sa-16-예약-생성) | 예약 생성 | `POST /api/reservations` | RSV-02 | 정기주 | 계획 |
| [SA-17](2_판매.md#sa-17-예약-변경-견적) | 예약 변경 견적 | `GET /api/reservations/{id}/change-quote` | RSV-P01 | 정기주 | 계획 |
| [SA-18](2_판매.md#sa-18-예약-변경) | 예약 변경 | `PATCH /api/reservations/{id}` | RSV-P01 | 정기주 | 계획 |
| [SA-19](2_판매.md#sa-19-예약-취소-견적) | 예약 취소 견적 | `GET /api/reservations/{id}/cancel-quote` | RSV-P02 | 정기주 | 계획 |
| [SA-20](2_판매.md#sa-20-예약-취소) | 예약 취소 | `POST /api/reservations/{id}/cancel` | RSV-P02 | 정기주 | 계획 |
| [SA-21](2_판매.md#sa-21-예약-변경-이력) | 예약 변경 이력 | `GET /api/reservations/{id}/history` | RSV-03 | 정기주 | 계획 |

**3.1 채널 요약**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [CH-01](3_채널.md#ch-01-채널-요약) | 채널 요약 | `GET /api/channel/summary` | CHN-01, CHN-02, CHN-03, CHN-04, CHN-P01 | 정기주 | 계획 |
| [CH-02](3_채널.md#ch-02-채널-배지-건수) | 채널 배지 건수 | `GET /api/channel/badge-count` | COM-01 | 정기주 | 계획 |

**3.2 채널 매핑**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [CH-03](3_채널.md#ch-03-매핑-목록) | 매핑 목록 | `GET /api/channel-mappings` | CHN-01, CHN-P01 | 정기주 | 계획 |
| [CH-04](3_채널.md#ch-04-매핑-상세) | 매핑 상세 | `GET /api/channel-mappings/{id}` | CHN-01 | 정기주 | 계획 |
| [CH-05](3_채널.md#ch-05-연결할-pms-상품-목록) | 연결할 PMS 상품 목록 | `GET /api/channel-mappings/candidates` | CHN-01 | 정기주 | 계획 |
| [CH-06](3_채널.md#ch-06-pms-상품-연결) | PMS 상품 연결 | `POST /api/channel-mappings/{id}/map` | CHN-01 | 정기주 | 계획 |
| [CH-07](3_채널.md#ch-07-판매-시작재개) | 판매 시작·재개 | `POST /api/channel-mappings/{id}/activate` | CHN-01 | 정기주 | 계획 |
| [CH-08](3_채널.md#ch-08-판매-중지) | 판매 중지 | `POST /api/channel-mappings/{id}/close` | CHN-01 | 정기주 | 계획 |
| [CH-09](3_채널.md#ch-09-연결-해제) | 연결 해제 | `POST /api/channel-mappings/{id}/unmap` | CHN-01 | 정기주 | 계획 |

**3.3 수신 로그**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [CH-10](3_채널.md#ch-10-수신-로그-목록) | 수신 로그 목록 | `GET /api/inbound-messages` | CHN-02 | 정기주 | 계획 |
| [CH-11](3_채널.md#ch-11-수신-메시지-상세) | 수신 메시지 상세 | `GET /api/inbound-messages/{id}` | CHN-02, CHN-P03 | 정기주 | 계획 |
| [CH-12](3_채널.md#ch-12-다시-처리) | 다시 처리 | `POST /api/inbound-messages/{id}/reprocess` | CHN-02 | 정기주 | 계획 |
| [CH-13](3_채널.md#ch-13-보류-통보-반영) | 보류 통보 반영 | `POST /api/inbound-messages/{id}/apply` | CHN-P03 | 정기주 | 계획 |

**3.4 전송 대기**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [CH-14](3_채널.md#ch-14-전송-메시지-목록) | 전송 메시지 목록 | `GET /api/outbox-messages` | CHN-03 | 정기주 | 계획 |
| [CH-15](3_채널.md#ch-15-선택-다시-보내기) | 선택 다시 보내기 | `POST /api/outbox-messages/retry` | CHN-03 | 정기주 | 계획 |
| [CH-16](3_채널.md#ch-16-한-건-다시-보내기) | 한 건 다시 보내기 | `POST /api/outbox-messages/{id}/retry` | CHN-03 | 정기주 | 계획 |
| [CH-17](3_채널.md#ch-17-전체-재동기화) | 전체 재동기화 | `POST /api/channel/resync` | CHN-P01 | 정기주 | 계획 |

**3.5 오버부킹**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [CH-18](3_채널.md#ch-18-오버부킹-건-목록) | 오버부킹 건 목록 | `GET /api/overbooking-cases` | CHN-04 | 정기주 | 계획 |
| [CH-19](3_채널.md#ch-19-오버부킹-건-상세) | 오버부킹 건 상세 | `GET /api/overbooking-cases/{id}` | CHN-04 | 정기주 | 계획 |
| [CH-20](3_채널.md#ch-20-업그레이드로-해소) | 업그레이드로 해소 | `POST /api/overbooking-cases/{id}/upgrade` | CHN-04 | 정기주 | 계획 |

**3.6 PMS ↔ StayLink 메시지**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [CH-21](3_채널.md#ch-21-예약-통보-받기-reservation_notif) | 예약 통보 받기 (RESERVATION_NOTIF) | `POST /api/ota/reservation-notifs` | SET-01 | 정기주 | 구현됨 |
| [CH-22](3_채널.md#ch-22-재고요금-보내기-ari_update) | 재고·요금 보내기 (ARI_UPDATE) | `POST /api/channel/ari-updates` (모의 OTA) | 서버끼리 | 정기주 | 구현됨 |
| [CH-23](3_채널.md#ch-23-상품-정보-보내기-content_upsert) | 상품 정보 보내기 (CONTENT_UPSERT) | `POST /api/channel/content-upserts` (모의 OTA) | 서버끼리 | 정기주 | 2차 |

**4.1 프론트 목록**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [OP-01](4_운영_프론트.md#op-01-프론트-요약) | 프론트 요약 | `GET /api/front-desk/summary` | FRT-01 | 이종규 | 구현됨 |
| [OP-02](4_운영_프론트.md#op-02-오늘-도착-목록) | 오늘 도착 목록 | `GET /api/front-desk/arrivals` | FRT-01 | 이종규 | 구현됨 |
| [OP-03](4_운영_프론트.md#op-03-오늘-출발-목록) | 오늘 출발 목록 | `GET /api/front-desk/departures` | FRT-01 | 이종규 | 구현됨 |
| [OP-04](4_운영_프론트.md#op-04-투숙-중-목록) | 투숙 중 목록 | `GET /api/front-desk/in-house` | FRT-01 | 이종규 | 구현됨 |

**4.2 예약 운영 정보**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [OP-05](4_운영_프론트.md#op-05-예약-운영-정보) | 예약 운영 정보 | `GET /api/reservations/{id}/stay` | RSV-03, RSV-P03, FRT-P02, FRT-P03 | 이종규 | 구현됨 |

**4.3 호실 배정**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [OP-06](4_운영_프론트.md#op-06-배정-후보-호실) | 배정 후보 호실 | `GET /api/reservations/{id}/room-candidates` | RSV-P04, FRT-P01 | 이종규 | 구현됨 |
| [OP-07](4_운영_프론트.md#op-07-호실-배정) | 호실 배정 | `PUT /api/reservations/{id}/assignment` | FRT-P01 | 이종규 | 구현됨 |

**4.4 체크인·체크아웃**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [OP-08](4_운영_프론트.md#op-08-체크인) | 체크인 | `POST /api/reservations/{id}/check-in` | FRT-P02 | 이종규 | 구현됨 |
| [OP-09](4_운영_프론트.md#op-09-체크아웃) | 체크아웃 | `POST /api/reservations/{id}/check-out` | FRT-P03 | 이종규 | 구현됨 |

**4.5 연장·조기 퇴실·객실 변경**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [OP-10](4_운영_프론트.md#op-10-연장-계산) | 연장 계산 | `GET /api/reservations/{id}/extend-quote` | RSV-P03 | 이종규 | 계획 |
| [OP-11](4_운영_프론트.md#op-11-연장) | 연장 | `POST /api/reservations/{id}/extend` | RSV-P03 | 이종규 | 계획 |
| [OP-12](4_운영_프론트.md#op-12-조기-퇴실-계산) | 조기 퇴실 계산 | `GET /api/reservations/{id}/early-departure-quote` | RSV-P03 | 이종규 | 계획 |
| [OP-13](4_운영_프론트.md#op-13-조기-퇴실) | 조기 퇴실 | `POST /api/reservations/{id}/early-departure` | RSV-P03 | 이종규 | 계획 |
| [OP-14](4_운영_프론트.md#op-14-투숙-중-객실-변경) | 투숙 중 객실 변경 | `POST /api/reservations/{id}/room-change` | RSV-P04 | 이종규 | 구현됨 |

**4.6 폴리오**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [OP-15](4_운영_프론트.md#op-15-폴리오-조회) | 폴리오 조회 | `GET /api/reservations/{id}/folio` | RSV-03, RSV-P06, RSV-P07, FRT-P03 | 이종규 | 계획 |
| [OP-16](4_운영_프론트.md#op-16-폴리오-항목-추가) | 폴리오 항목 추가 | `POST /api/folios/{id}/items` | RSV-P05 | 이종규 | 계획 |
| [OP-17](4_운영_프론트.md#op-17-결제-입력) | 결제 입력 | `POST /api/folios/{id}/payments` | RSV-P06 | 이종규 | 계획 |
| [OP-18](4_운영_프론트.md#op-18-환불-입력) | 환불 입력 | `POST /api/folios/{id}/refunds` | RSV-P07 | 이종규 | 계획 |
| [OP-19](4_운영_프론트.md#op-19-항목-조정) | 항목 조정 | `POST /api/folios/{id}/adjustments` | RSV-P08 | 이종규 | 계획 |
| [OP-20](4_운영_프론트.md#op-20-영수증) | 영수증 | `GET /api/folios/{id}/receipt` | RSV-03, FRT-P03 | 이종규 | 구현됨 |

**4.7 게스트**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [OP-21](4_운영_프론트.md#op-21-게스트-목록찾기) | 게스트 목록·찾기 | `GET /api/guests` | RSV-02, GST-01 | 이종규 | 계획 |
| [OP-22](4_운영_프론트.md#op-22-게스트-상세) | 게스트 상세 | `GET /api/guests/{id}` | GST-02 | 이종규 | 계획 |
| [OP-23](4_운영_프론트.md#op-23-게스트-수정) | 게스트 수정 | `PUT /api/guests/{id}` | GST-02 | 이종규 | 계획 |
| [OP-24](4_운영_프론트.md#op-24-연락처-전체-보기) | 연락처 전체 보기 | `GET /api/guests/{id}/contact` | RSV-P09 | 이종규 | 계획 |

**4.8 객실 상태**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [OP-50](4_운영_객실.md#op-50-객실-상태-조회) | 객실 상태 조회 | `GET /api/rooms/status` | ROM-01 | 이종규 | 구현됨 |
| [OP-51](4_운영_객실.md#op-51-청소-상태-변경) | 청소 상태 변경 | `PATCH /api/rooms/{id}/hk-status` | ROM-P02 | 이종규 | 구현됨 |

**4.9 고장**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [OP-52](4_운영_객실.md#op-52-고장-영향-계산) | 고장 영향 계산 | `GET /api/rooms/{id}/out-of-order/impact` | ROM-P01 | 이종규 | 구현됨 |
| [OP-53](4_운영_객실.md#op-53-고장-등록) | 고장 등록 | `POST /api/rooms/{id}/out-of-order` | ROM-P01 | 이종규 | 구현됨 |
| [OP-54](4_운영_객실.md#op-54-고장-해제) | 고장 해제 | `POST /api/rooms/{id}/out-of-order/{oooId}/release` | ROM-P01 | 이종규 | 구현됨 |

**4.10 호실**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [OP-55](4_운영_객실.md#op-55-호실-목록) | 호실 목록 | `GET /api/rooms` | ROM-03, ROM-P03 | 이종규 | 구현됨 |
| [OP-56](4_운영_객실.md#op-56-호실-등록) | 호실 등록 | `POST /api/rooms` | ROM-P03 | 이종규 | 구현됨 |
| [OP-57](4_운영_객실.md#op-57-호실-수정) | 호실 수정 | `PUT /api/rooms/{id}` | ROM-P03 | 이종규 | 구현됨 |

**4.11 청소 배정**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [OP-58](4_운영_객실.md#op-58-청소-작업-목록) | 청소 작업 목록 | `GET /api/housekeeping/tasks` | ROM-02 | 이종규 | 구현됨 |
| [OP-59](4_운영_객실.md#op-59-청소-배정-저장) | 청소 배정 저장 | `PUT /api/housekeeping/tasks/assignments` | ROM-02 | 이종규 | 구현됨 |

**4.12 하우스키핑**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [OP-60](4_운영_객실.md#op-60-내-청소-목록) | 내 청소 목록 | `GET /api/hk/tasks` | HKM-01 | 이종규 | 구현됨 |
| [OP-61](4_운영_객실.md#op-61-청소-시작) | 청소 시작 | `POST /api/hk/tasks/{id}/start` | HKM-01 | 이종규 | 구현됨 |
| [OP-62](4_운영_객실.md#op-62-청소-완료) | 청소 완료 | `POST /api/hk/tasks/{id}/done` | HKM-01 | 이종규 | 구현됨 |
| [OP-63](4_운영_객실.md#op-63-청소-건너뛰기) | 청소 건너뛰기 | `POST /api/hk/tasks/{id}/skip` | HKM-P01 | 이종규 | 구현됨 |
| [OP-64](4_운영_객실.md#op-64-고장-알리기) | 고장 알리기 | `POST /api/rooms/{id}/issue-reports` | HKM-P02 | 이종규 | 구현됨 |

**4.13 일 마감**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [OP-65](4_운영_객실.md#op-65-일-마감-점검) | 일 마감 점검 | `GET /api/night-audit/status` | NA-01, NA-P01 | 이종규 | 구현됨 |
| [OP-66](4_운영_객실.md#op-66-일-마감-실행) | 일 마감 실행 | `POST /api/night-audit/run` | NA-P01 | 이종규 | 구현됨 |
| [OP-67](4_운영_객실.md#op-67-일-마감-기록-목록) | 일 마감 기록 목록 | `GET /api/night-audit/runs` | NA-01, NA-02 | 이종규 | 계획 |
| [OP-68](4_운영_객실.md#op-68-일-마감-실행-결과) | 일 마감 실행 결과 | `GET /api/night-audit/runs/{id}` | NA-02 | 이종규 | 계획 |

**4.14 경영 대시보드 (2차)**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [OP-69](4_운영_객실.md#op-69-리포트-요약) | 리포트 요약 | `GET /api/reports/summary` | MGT-01 | 이종규 | 2차 |

**5.2 제안 만들기**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [AP-01](5_AI.md#ap-01-객실-배정-제안-만들기) | 객실 배정 제안 만들기 | `POST /api/ai/room-assignments` | FRT-01 | 이종규 | 구현됨 |
| [AP-02](5_AI.md#ap-02-청소-배정-제안-만들기) | 청소 배정 제안 만들기 | `POST /api/ai/hk-assignments` | ROM-01, ROM-02 | 이종규 | 구현됨 |

**5.3 승인함**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [AP-03](5_AI.md#ap-03-승인-대기-건수) | 승인 대기 건수 | `GET /api/proposals/summary` | COM-01, FRT-01, AI-01 | 이종규 | 구현됨 |
| [AP-04](5_AI.md#ap-04-제안-목록) | 제안 목록 | `GET /api/proposals` | AI-01 | 이종규 | 구현됨 |
| [AP-05](5_AI.md#ap-05-제안-상세) | 제안 상세 | `GET /api/proposals/{id}` | AI-01, AI-02 | 이종규 | 구현됨 |
| [AP-06](5_AI.md#ap-06-제안-승인) | 제안 승인 | `POST /api/proposals/{id}/approve` | AI-01 | 이종규 | 구현됨 |
| [AP-07](5_AI.md#ap-07-여러-건-승인) | 여러 건 승인 | `POST /api/proposals/approve` | AI-01 | 이종규 | 구현됨 |
| [AP-08](5_AI.md#ap-08-거절) | 거절 | `POST /api/proposals/reject` | AI-P01 | 이종규 | 구현됨 |

**5.4 비서**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [AP-09](5_AI.md#ap-09-비서-기록) | 비서 기록 | `GET /api/assistant/messages` | AI-02 | 이종규 | 구현됨 |
| [AP-10](5_AI.md#ap-10-비서에게-보내기) | 비서에게 보내기 | `POST /api/assistant/messages` | AI-02 | 이종규 | 구현됨 |

**6.1 숙소 검색**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [OT-01](6_모의OTA.md#ot-01-숙소-검색) | 숙소 검색 | `GET /api/search` | OTA-01 | 정기주 | 2차 |

**6.2 예약**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [OT-02](6_모의OTA.md#ot-02-예약하기) | 예약하기 | `POST /api/bookings` | OTA-01 | 정기주 | 구현됨 |
| [OT-03](6_모의OTA.md#ot-03-예약-조회) | 예약 조회 | `GET /api/bookings/{otaReservationNo}` | OTA-02, OTA-P01, OTA-P02 | 정기주 | 구현됨 |
| [OT-04](6_모의OTA.md#ot-04-예약-내역) | 예약 내역 | `GET /api/bookings` | OTA-03 | 정기주 | 2차 |
| [OT-05](6_모의OTA.md#ot-05-변경-금액-계산) | 변경 금액 계산 | `GET /api/bookings/{otaReservationNo}/change-quote` | OTA-P01 | 정기주 | 2차 |
| [OT-06](6_모의OTA.md#ot-06-예약-변경) | 예약 변경 | `PUT /api/bookings/{otaReservationNo}` | OTA-P01, OTA-04 | 정기주 | 2차 |
| [OT-07](6_모의OTA.md#ot-07-취소-환불액-계산) | 취소 환불액 계산 | `GET /api/bookings/{otaReservationNo}/cancel-quote` | OTA-P02 | 정기주 | 2차 |
| [OT-08](6_모의OTA.md#ot-08-예약-취소) | 예약 취소 | `POST /api/bookings/{otaReservationNo}/cancel` | OTA-P02 | 정기주 | 구현됨 |

**6.4 데모 콘솔**

| ID | 이름 | 메서드와 경로 | 화면 | 담당 | 상태 |
| --- | --- | --- | --- | --- | --- |
| [OT-09](6_모의OTA.md#ot-09-콘솔-설정-조회) | 콘솔 설정 조회 | `GET /api/console/settings` | OTA-04 | 정기주 | 구현됨 |
| [OT-10](6_모의OTA.md#ot-10-콘솔-설정-바꾸기) | 콘솔 설정 바꾸기 | `PATCH /api/console/settings` | OTA-04 | 정기주 | 2차 |
| [OT-11](6_모의OTA.md#ot-11-보낸-메시지-로그) | 보낸 메시지 로그 | `GET /api/console/messages` | OTA-04 | 정기주 | 구현됨 |
| [OT-12](6_모의OTA.md#ot-12-메시지-내용-보기) | 메시지 내용 보기 | `GET /api/console/messages/{messageId}` | OTA-04 | 정기주 | 구현됨 |
| [OT-13](6_모의OTA.md#ot-13-같은-메시지-다시-보내기) | 같은 메시지 다시 보내기 | `POST /api/console/messages/{messageId}/resend` | OTA-04 | 정기주 | 구현됨 |
| [OT-14](6_모의OTA.md#ot-14-잡아-둔-메시지-보내기) | 잡아 둔 메시지 보내기 | `POST /api/console/messages/{messageId}/release` | OTA-04 | 정기주 | 2차 |
| [OT-15](6_모의OTA.md#ot-15-동시-예약) | 동시 예약 | `POST /api/console/concurrent-bookings` | OTA-04 | 정기주 | 구현됨 |
| [OT-16](6_모의OTA.md#ot-16-받은-재고요금-로그) | 받은 재고·요금 로그 | `GET /api/console/ari-log` | OTA-04 | 정기주 | 2차 |
| [OT-17](6_모의OTA.md#ot-17-상품-목록) | 상품 목록 | `GET /api/console/products` | OTA-04 | 정기주 | 구현됨 |
| [OT-18](6_모의OTA.md#ot-18-강제-활성) | 강제 활성 | `POST /api/console/products/{productCode}/force-activate` | OTA-04 | 정기주 | 2차 |
| [OT-19](6_모의OTA.md#ot-19-상품별-남은-방) | 상품별 남은 방 | `GET /api/console/ari` | OTA-04 | 정기주 | 구현됨 |

---

## 7. 화면별 API 목록

화면을 열 때와 동작할 때 부르는 API. 경로와 내용은 각 장에 있다. "2차"는 1차 개발 제외 화면이다.

| 화면 | 이름 | API |
| --- | --- | --- |
| COM-01 | 공통 레이아웃 (상단바·사이드바) | CM-02, CM-04, CM-03, CH-02, AP-03 |
| COM-02 | 로그인 | CM-01 |
| COM-04 | 알림 센터 (2차) | 2차 |
| SAL-01 | 요금·재고 달력 | SA-07, SA-01 |
| SAL-02 | 객실 타입·요금제 | SA-01, SA-04 |
| SAL-P01 | 요금 변경 (일괄) | SA-08, SA-09, SA-04 |
| SAL-P02 | 판매 중지 설정 | SA-10 |
| SAL-P03 | 최소 숙박 설정 | SA-11 |
| SAL-P04 | 객실 타입 등록·수정 | SA-02, SA-03 |
| SAL-P05 | 요금제 등록·수정 | SA-05, SA-06 |
| RSV-01 | 예약 목록 | SA-13 |
| RSV-02 | 새 예약 | SA-12, SA-16, OP-21 |
| RSV-03 | 예약 상세 (정보·폴리오·변경 이력) | SA-15, SA-14, SA-21, CM-07, OP-15, OP-20, OP-05 |
| RSV-P01 | 예약 변경 다이얼로그 | SA-17, SA-18, SA-01 |
| RSV-P02 | 예약 취소 확인 | SA-19, SA-20 |
| RSV-P03 | 연장·조기 퇴실 다이얼로그 | OP-05, OP-10, OP-11, OP-12, OP-13 |
| RSV-P04 | 객실 변경 다이얼로그 (투숙 중) | OP-06, OP-14 |
| RSV-P05 | 폴리오 항목 추가 | OP-16 |
| RSV-P06 | 결제 입력 | OP-15, OP-17 |
| RSV-P07 | 환불 입력 | OP-15, OP-18 |
| RSV-P08 | 항목 조정 | OP-19 |
| RSV-P09 | 연락처 전체 보기 확인 | OP-24 |
| FRT-01 | 프론트 (도착·출발·투숙 중) | OP-01, OP-02, OP-03, OP-04, AP-01, AP-03 |
| FRT-P01 | 호실 배정 다이얼로그 | OP-06, OP-07 |
| FRT-P02 | 체크인 다이얼로그 | OP-05, OP-08 |
| FRT-P03 | 체크아웃·영수증 다이얼로그 | OP-05, OP-15, OP-09, OP-20 |
| ROM-01 | 객실 상태 | SA-01, OP-50, AP-02 |
| ROM-02 | 청소 배정 (하우스키핑 관리) | OP-58, OP-59, AP-02 |
| ROM-03 | 호실 관리 | SA-01, OP-55 |
| ROM-P01 | 고장 등록·해제 다이얼로그 | OP-52, OP-53, OP-54 |
| ROM-P02 | 청소 상태 변경 | OP-51 |
| ROM-P03 | 호실 등록·수정 | SA-01, OP-55, OP-56, OP-57 |
| HKM-01 | 내 청소 목록 (하우스키핑 휴대폰) | OP-60, OP-61, OP-62, CM-02 |
| HKM-P01 | 작업 더보기 (바텀시트) | OP-63 |
| HKM-P02 | 고장 알리기 | OP-64 |
| CHN-01 | 채널 — 매핑 | CH-01, CH-03, CH-04, CH-05, CH-06, CH-07, CH-08, CH-09 |
| CHN-02 | 채널 — 수신 로그 | CH-01, CH-10, CH-11, CH-12 |
| CHN-03 | 채널 — 전송 대기 (전송 상태) | CH-01, CH-14, CH-15, CH-16 |
| CHN-04 | 채널 — 오버부킹 | CH-01, CH-18, CH-19, CH-20 |
| CHN-P01 | 전체 재동기화 확인 | CH-01, CH-03, CH-17 |
| CHN-P03 | 보류 통보 반영 확인 | CH-11, CH-13 |
| AI-01 | 승인함 | AP-03, AP-04, AP-05, AP-06, AP-07, CM-06 |
| AI-02 | 비서 (질문·요청) | AP-09, AP-10, AP-05 |
| AI-P01 | 거절 사유 | AP-08 |
| NA-01 | 일 마감 | OP-65, OP-67 |
| NA-02 | 일 마감 기록·결과 | OP-67, OP-68 |
| NA-P01 | 일 마감 실행 확인 | OP-65, OP-66 |
| GST-01 | 게스트 목록 | OP-21 |
| GST-02 | 게스트 상세 | OP-22, OP-23 |
| SET-01 | 설정 — 호텔 | CM-04, CM-05 |
| SET-02 | 설정 — 계정 | CM-06 |
| SET-03 | 설정 — 감사 로그 | CM-07 |
| SET-P01 | 계정 등록·수정 (2차) | 2차 |
| MGT-01 | 경영 대시보드 (2차) | 2차, OP-69 |
| OTA-01 | StayLink — 숙소 검색·예약 | OT-01, OT-02 |
| OTA-02 | StayLink — 예약 완료 | OT-03 |
| OTA-03 | StayLink — 예약 내역 | OT-04 |
| OTA-04 | StayLink — 데모 콘솔 | OT-09, OT-10, OT-11, OT-12, OT-13, OT-14, OT-15, OT-16, OT-17, OT-18, OT-19 |
| OTA-P01 | StayLink — 예약 변경 | OT-03, OT-05, OT-06 |
| OTA-P02 | StayLink — 예약 취소 | OT-03, OT-07, OT-08 |

서버끼리 주고받는 API(화면 없음): CH-21 예약 통보 받기(StayLink → PMS), CH-22 재고·요금 보내기, CH-23 상품 정보 보내기(PMS → StayLink, 2차)

## 8. 문서와 다르게 정한 것, 남은 일

이 문서를 쓰면서 나온 것 가운데 다른 문서나 상대 영역의 확인이 필요한 것만 모은다. 각 API 안에서 새로 정한 값(재시도 간격, 상한, 만료 시간 등)은 그 API의 규칙 칸에 있다.

### 8.1 새로 필요한 계약

지금 계약(08 ①~⑫)은 쓰기 위주라 화면에 보일 값을 읽을 방법이 모자란다. 새 계약 4개(⑬~⑯)와 기존 계약에 더할 메서드다. 08에 같은 내용을 옮겨 두었다.

12/20에 #14에서 ⑯ 전체와 ⑪ `findFolioSummary`·`recordPenalty`를 더 넣었다. 운영 쪽 파일이라 PR에서 이종규가 확인한다.

12/18 기준 코드에 넣은 것: ⑬ 전체, ⑭ `findReservations`(#26), ⑭ `findByGuest`·`countStays`(#27), ⑭ `findFrontDesk`·`findStaying`(#30), ⑭ `previewNoShow`(#33), ⑤ 묶음 `findNightRates`(#30), ③ `findCounts`(#26), ⑫ 두 줄 모두(#27), ② `touchForAssignment`(#29). 동작과 구현 위치는 08 3장 끝 '코드 반영 현황'에 있다.

새 계약

| 번호 | 계약 | 만드는 사람 → 부르는 사람 | 메서드 | 쓰는 API |
| --- | --- | --- | --- | --- |
| ⑬ | `RoomTypeQueryContract` | 정기주 → 이종규 | `findRoomTypes()` → `RoomTypeItem(id, code, nameKo, rank, maxOccupancy, onSale)`, 순위 순 | OP-06, OP-50~58, AP-01 업그레이드 후보 |
| ⑭ | `ReservationQueryContract` | 정기주 → 이종규 | `findReservation(id)`, `findReservations(ids)`, `findFrontDesk(businessDate)`, `findStaying(from, to)`, `findByGuest(guestId)`, `countStays(guestIds)`, `previewNoShow(id, businessDate)` | OP-01~24, OP-50·52·58·60·65, AP-03~07 만료 검사 |
| ⑮ | `NightAuditSupportContract` | 정기주 → 이종규 | `expireOverbookings(stayDate)`, `openNextDay(closedDate)`, `reconcileInventory(fromDate, expectedOutOfOrder)`, `purgeSentOutbox(businessDate)` | OP-66 ④⑥⑧⑩ |
| ⑯ | `AssignmentQueryContract` | 이종규 → 정기주 | `findCurrentAssignments(reservationIds)` → `CurrentAssignment(reservationId, roomId, roomNo, hkStatus, startDate, endDate)`, `previewDatesChange(reservationId, roomTypeId, checkInDate, checkOutDate)` → `AssignmentPreview(roomNo, effect, releaseReason, conflictDate)`(미배정이면 빈 값) | SA-13·14·17, CH-11·13·18~20 |

- ⑭ `ReservationView`: reservationId, reservationNo, status, source, otaReservationNo, guestId, bookedGuestName, bookedRoomTypeId, roomTypeId, ratePlanCode, checkInDate, checkOutDate, adults, children, specialRequest, eta, cancelPolicy, totalAmount, version. ⑦ `findArrivals`는 AI-1 입력으로 그대로 둔다
- ⑭ `previewNoShow`: 노쇼 위약금·환불 미리보기(NA-01). 계산은 ① `markNoShow`와 같은 곳(판매)
- ⑮ 셋은 모두 판매·채널 데이터라 일 마감(운영)이 직접 고치지 않게 한다

기존 계약에 더할 것

| 계약 | 더할 것 | 이유 | 쓰는 API |
| --- | --- | --- | --- |
| ② | `quoteExtendStay`, `quoteDepartEarly` | 연장 요금·조기 퇴실 위약금 미리보기. 계산은 판매 한 곳(BR-17) | OP-10, OP-12 |
| ② | `departEarly`에 `waivePenalty` 입력, 결과에 위약금·환불액 | 면제 체크, 결과 표시 | OP-13 |
| ② | `touchForAssignment` | 타입이 같은 배정·객실 변경도 예약 버전을 올린다(FR-AI0-05) | OP-07, OP-14 |
| ② | Command에 `reason` | 판매 쪽 감사 로그 사유에 제안 번호(D-38) | AP-06, AP-07 |
| ② | `upgrade`의 상위 타입 판단을 처음 예약한 타입(booked) 기준으로 | 업그레이드한 뒤 다시 바꿀 때 | OP-07, OP-14 |
| ⑤ | `findNightRates(Collection<Long> reservationIds)` → 예약 id별 박별 요금 | 투숙 중 목록의 받을 금액을 예약마다 읽지 않게(최대 80건, 30초 주기). 일 마감 객실료 전기도 | OP-04, OP-66 |
| ③ | `findCounts(roomTypeId, from, to)` → 날짜별 `roomCount, outOfOrderCount, soldCount` | 고장 영향 계산. ⑧은 100건 상한 | OP-52, OP-53 |
| ③ | 안에서 Outbox 적재와 오버부킹 재계산까지 한다고 명시. `SOLD_OUT` 거부에 상세 `{roomTypeCode, dates}` | 0.2 상세 data | OP-53~57 |
| ④ | EventType `STAY_EXTENDED`, `STAY_SHORTENED`. 연장할 호실이 비어 있지 않으면 거부 `ROOM_OCCUPIED` | 투숙 중 OTA 변경 반영(D-54) | CH-13 |
| ⑧ | `findOverbookings(stayDate)`(상태 무관), `ReservationSearch.reservationNo` | 일 마감 결과, 비서의 예약번호 질문 | OP-65, AP-10 |
| ⑪ | `findFolioSummary(reservationId)` → 선결제 합계·수단, 가승인, 잔액, 상태 | 예약 상세·취소 견적 | SA-14, SA-19, SA-20 |
| ⑪ | `recordPenalty(PenaltyCommand)`: 폴리오를 닫지 않고 위약금 항목만 | 도착 전 부분 취소, OTA 조기 퇴실 | SA-18, CH-13 |
| ⑫ | `GuestInput(nameKo, nameEn, phone, nationality, email)` | guest는 이름이 두 칸 | SA-16, CH-21, OP-08 |
| ⑫ | `searchGuestIds(q)`, `findGuestBriefs(ids)` → 이름·국적·가린 연락처·이메일 | 예약 목록 검색과 표시 | SA-13, SA-14 |

판매에 부탁할 거부 메시지(화면에 그대로 나감)

- `upgrade` NO_INVENTORY: "상위 타입에 남은 객실이 없습니다."
- `revertUpgrade` NO_INVENTORY: "원래 타입에 남은 객실이 없어 되돌릴 수 없습니다."
- `extendStay` NO_INVENTORY: "12.05에 DLX 남은 객실이 없습니다." 형식

### 8.2 다른 문서에서 고칠 곳

화면 정의서(05). 주소·쿼리 이름·상태 코드·요청 본문만 바뀐 줄은 05도 고쳤다. 새로 더한 API와 동작이 바뀐 줄은 화면을 만들 때 이 문서를 따른다.

| 화면 | 화면 정의서 | 이 문서 |
| --- | --- | --- |
| SET-01 | 수신 주소 `/api/channel/inbound` | `POST /api/ota/reservation-notifs`(CH-21) |
| RSV-02, RSV-P01, FRT-P01 | 매진 409 | 422 S003 |
| RSV-02 | 가용성 쿼리 `checkIn`, `checkOut` | `checkInDate`, `checkOutDate` |
| SAL-P04, SAL-P05, ROM-P03 | `POST|PUT /api/room-types` 등 | 등록 POST, 수정 `PUT /{id}` |
| SAL-P01 | `PUT /api/rates/bulk` | `POST`, 미리보기 `POST /api/rates/bulk/preview` 추가 |
| RSV-P02 | 취소만 | 취소 견적 `GET /api/reservations/{id}/cancel-quote` 추가 |
| RSV-01 | URL 필터 | `type`, `date` 추가(SAL-01에서 넘어올 때), 정렬은 도착일 그룹 안에서 화면이 |
| CHN-01 | `POST /api/channel-mappings` | `POST /api/channel-mappings/{id}/map`, 재처리는 서버가 함께 |
| CHN-02, CHN-03, CHN-04, CHN-P03 | `/api/inbound`, `/api/outbox`, `/api/overbooking` | `/api/inbound-messages`, `/api/outbox-messages`, `/api/overbooking-cases` |
| RSV-P03 | 조기 퇴실 날짜를 고름 | 영업일 고정(계약 ②) |
| RSV-P05 | 필드 `type` | `itemType` |
| RSV-P08 | `amount`를 보냄 | 빼고 서버가 원 항목의 반대 부호로 |
| RSV-P09 | `?full=true` | 뺌 |
| FRT-01 | "이름 확인 필요"를 화면이 계산 | 서버가 `nameCheckNeeded`로 |
| FRT-P02 | 점검 시각·직원 | 마지막 청소 완료 시각·담당(ERD에 점검 칸 없음) |
| FRT-01, ROM-01 | AI 제안 요청에 `{date}` | 본문 없음(0.5 영업일 규칙) |
| AI-P01 | 거절 사유 필수 | 그대로. UC-22 "사유(선택)"를 고칠 것 |
| OTA-04 | 메시지 ID `msg_…`, "변경 먼저 보내기" 한 버튼 | UUID. 잡아 두기 → 변경 → 보내기 세 단계(OT-10, OT-06, OT-14) |
| OTA-01 | 이메일 오류 문구 없음 | "이메일을 입력해 주세요", "이메일을 확인해 주세요" |
| RSV-P04 / FRT-P01, RSV-P05 / RSV-P06~P08 | 같은 오류에 문구가 둘 | O001, O010 하나로 통일 |
| ROM-03, ROM-02, ROM-01, NA-P01, AI-02 | 시드와 다른 예시(101 SUP, 1003 STE, 76/80, 김지현) | 시드에 맞춘 예시 |

요구사항(01)·유스케이스(02)

- FR-A5-03(StayLink 재전송 5회, 총 6번)과 FR-A7-03(PMS 5회 실패면 실패)의 횟수 세는 법이 다르다. 이 문서는 글자대로 두었다
- FR-B6-02·D-25 "수동 배정은 UNASSIGNED만" ↔ ROM-02 화면은 ASSIGNED도 다시 지정. 화면대로 허용(OP-59)
- FR-B1-05 사용 끄기 조건에 "앞으로 고장 있음"이 없다. 같은 호실이 재고에서 두 번 빠지므로 막았다(OP-57)
- FR-B1-04 고장 해제 뒤 늘 DIRTY ↔ 시작 전 고장은 효력이 없었으므로 이미 시작한 고장만 DIRTY(OP-54)
- FR-B8-03 "전기 오류 목록"과 FR-B8-04 "실패하면 전체 되돌림": 요금 행 없음은 실패, 이미 전기된 박은 건너뛰고 기록(OP-66)
- UC-04 사전 조건 "CONFIRMED 또는 IN_HOUSE": 투숙 중 기간 변경은 연장·조기 퇴실(OP-10~13)이라 SA-18은 CONFIRMED만

ERD(03)와 마이그레이션

- 모의 OTA V2 마이그레이션(6장): `ota.booking`에 생성·수정·취소 시각, `cancel_reason`, status CHECK. `ota.outbound_message`에 status CHECK(PENDING, HELD, SENT, RETRY_WAIT, FAILED), `created_at`. `ota.product`에 `force_activated_at`. 새 테이블 `ota.outbound_log`, `ota.inbound_log`. 12/22 V2에 booking·outbound_message 추가 컬럼과 `outbound_log`만 넣음. `force_activated_at`, `inbound_log`는 쓰는 기능(OT-18, OT-16)과 함께
- `ai_proposal.target_type` 값: RESERVATION, HOUSEKEEPING_TASK, ROOM. 요청한 사람은 `payload.requestedBy`(컬럼을 둘지 정할 것)
- `ai_proposal.apply_result`를 "처리 결과"로 넓혀 거절 사유도 쓴다
- "오늘을 포함하는 유효 배정"으로는 오늘 출발(퇴실 지연) 방이 빈 방으로 보인다. 오늘 출발이면 `end_date` = 영업일인 배정도 본다(4.8)
- 점검 시각·점검자, 객실 비움 확인, 일 마감 첫 실패 기록은 저장 칸이 없어 1차에서 뺐다
- `inventory`, `rate_plan`에는 `version`이 없다. 판매 중지·최소 숙박·요금·요금제 수정은 나중 저장이 이긴다
- `ota.product`의 `description`, `last_seq`는 CONTENT_UPSERT(2차) 때 더한다

백엔드 공통(09)

- "API 키 + 본문 서명" → 서명만(`X-Sent-At` + HMAC-SHA256, 3.6). 09는 고쳤다
- `GlobalExceptionHandler`가 422 상세 `data`를 싣게 고친다(0.2)

### 8.3 이 문서가 정한 것

문서에 정해진 것이 없거나 문서끼리 어긋나 이 문서가 정했다(12/14).

| 정한 것 | 이유 | 정한 곳 |
| --- | --- | --- |
| 투숙 중 OTA 변경의 연장은 계약 ②를 거치지 않고 판매 내부 서비스로 한다 | ② `extendStay`는 OTA 예약을 거부하는데 D-54는 투숙 중 OTA 변경을 연장으로 반영하라고 함 | CH-13 |
| 건별 승인에서 승인할 값 문제(호실이 그사이 참, 고친 값이 조건에 안 맞음)는 PROPOSED로 남긴다. 여러 건 승인은 APPLY_FAILED로 남긴다 | 건별 승인 화면은 "다른 호실을 고르십시오"로 다시 고르게 하고, 여러 건 승인은 결과만 보여 줌 | AP-06, AP-07 |
| 고장 처리 제안은 대상 버전을 두지 않는다(`target_version` null). 만료는 2시간과 영업일로만 하고, 다른 고장·유효 배정은 승인 때 다시 검사한다 | 호실 행은 청소 상태가 바뀔 때마다 버전이 올라 제안이 쓸데없이 만료됨 | 5.1, AP-06 |
| 비서 제안 카드에 게스트 이름을 붙인다. LLM에는 보내지 않는다 | 승인함과 같은 모양으로 보여야 승인할 수 있음. FR-A9-02는 LLM에 보내는 값의 규칙 | AP-10 |
| 청소 담당자 선택지는 OP-58 `staff`(직원별 작업 수·층 포함), 승인함의 담당자 고르기는 CM-06 | 청소 배정 화면은 직원별 부담을 같이 보여야 함 | OP-58, AP-05 |
| StayLink 상품은 ARI 항목을 처음 받을 때 활성이 된다 | FR-A5-06에 활성 신호가 없음. PMS는 판매 시작한 매핑만 ARI를 보냄 | CH-22 |
| 대상(예약·청소 작업)을 읽지 못한 제안은 만료하지 않는다. 승인하면 적용기가 대상 없음으로 APPLY_FAILED를 남긴다 | 예약은 지우지 않으므로 계약 stub일 때뿐. 만료시키면 승인함이 늘 빔 | 5.1 (#37) |
| 계약 ⑩ `apply`는 적용 결과 한 줄을 돌려준다. 적용기가 없는 종류의 승인은 I007로 APPLY_FAILED | 결과 문구는 적용기만 앎(업그레이드 여부 등). 이번에는 ROOM_ASSIGN 적용기만 있음 | 5.1, AP-06 (#37) |
| 승인함 맥락 한 줄의 묶음은 PROPOSED 제안이 남은 가장 최근 묶음이다 | 지금 처리할 묶음을 보여야 함 | AP-03 (#37) |
| 예약 생성·변경·취소 요청에 화면이 본 금액을 싣고, 서버 계산과 다르면 409 S019 | 화면을 연 뒤 요금이 바뀌었는데 모르고 확정하는 것을 막음 | SA-16, SA-18, SA-20 |
| 환불 예정액은 StayLink 서버 날짜로 계산한다. 시연은 무료 취소 기한이 넉넉한 예약으로 한다 | StayLink는 PMS 영업일을 모름. 시드 영업일과 실제 날짜가 다르면 두 금액이 다를 수 있음 | OT-07 |
| 한 칸으로 받은 실제 투숙객 이름은 한글이 있으면 `name_ko`, 없으면 `name_en`(대문자·공백 하나)에 넣는다 | guest 이름이 두 칸인데 OP-08은 한 칸으로 받음 | OP-08 (#29) |
| 호실 변경 추천은 도착이 이른 예약부터 고르고 한 호실을 두 행에 추천하지 않는다. 도착 미정인데 완료 예상이 있으면 추천하지 않는다 | 같은 호실이 여러 행에 뜨면 둘째부터 배정이 실패함. 미정이면 늦을지 알 수 없음 | OP-02 (#30) |
| 계약 ④ 도착 전 기간 변경은 기존 배정을 해제하고 같은 호실로 새 배정을 만든다. 취소·노쇼·기간 변경 때 대기 중 객실 배정 제안을 만료한다 | 배정 시작일은 바꾸지 않는 값이고 이력도 남음. 대상 예약이 바뀌어 제안이 맞지 않음 | 계약 ④ (#30) |

### 8.4 구현 때 정할 것

- 일 마감 RUNNING 기록과 마감 트랜잭션 잠금 사이 틈. 체크인 등이 C006을 판단하는 방법과 함께 정한다(4.13)
- `spring_ai_chat_memory`는 문장만 저장해 비서의 표·제안 카드는 같은 화면 세션에서만 다시 보인다
- 계약의 문자열 값(`method`, `penaltyCode`, `status`, `source`)을 enum으로 바꿀지(08)
- SENT 전송 행을 7일 뒤 지우므로 CH-01 `lastSentAt`은 7일 넘게 보낸 것이 없으면 null
