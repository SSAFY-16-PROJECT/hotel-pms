<div align="center">

<img src="docs/images/banner.png" alt="호텔 싸피 PMS" width="100%">

# 호텔 싸피 PMS

**예약부터 청소까지, 중소형 호텔의 하루를 한 화면에서 운영하는 클라우드 PMS**

![Java](https://img.shields.io/badge/Java_21-007396?style=flat-square&logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot_4.2-6DB33F?style=flat-square&logo=springboot&logoColor=white)
![Spring AI](https://img.shields.io/badge/Spring_AI_2.1-6DB33F?style=flat-square&logo=spring&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL_17-4169E1?style=flat-square&logo=postgresql&logoColor=white)
![Vue](https://img.shields.io/badge/Vue_3.5-4FC08D?style=flat-square&logo=vuedotjs&logoColor=white)

SSAFY 16기 · 2026.12.08 ~ 2026.12.24 · 2인 팀

</div>

## 목차

[프로젝트 소개](#프로젝트-소개) · [주요 화면](#주요-화면) · [기술 스택](#기술-스택) · [시스템 구조](#시스템-구조) · [기술적으로 고민한 점](#기술적으로-고민한-점) · [팀원과 역할](#팀원과-역할) · [실행 방법](#실행-방법) · [설계 문서](#설계-문서)

## 프로젝트 소개

PMS(Property Management System)는 호텔의 예약, 객실, 정산을 관리하는 시스템입니다.

객실이 30~100실인 독립 호텔에서는 적은 인원이 전화 예약과 OTA(온라인 여행사) 예약을 함께 받고, 방을 배정하고, 청소를 나누고, 하루 매출을 마감합니다. 저희는 이 과정에서 생기는 세 가지 문제를 풀고자 했습니다.

| 문제 | 해결 방법 |
| --- | --- |
| 여러 곳에서 예약을 받다 보면 같은 방이 두 번 팔린다 | 재고를 날짜별로 잠그고 차감해, 프론트 예약이 실제 객실 수를 넘지 않게 했습니다 |
| OTA와 재고가 어긋나거나 같은 예약이 두 번 들어온다 | 재고와 요금이 바뀌면 자동으로 전송하고, 중복된 예약 통보는 한 번만 반영합니다 |
| 객실 배정과 청소 배정에 매일 손이 많이 간다 | 시스템이 배정안을 제안하고, 관리자는 확인한 뒤 승인합니다 |

실제 호텔 대신 가상 호텔 "호텔 싸피"(80실, 객실 타입 4개)와 직접 만든 모의 OTA "StayLink"로 시연합니다.

## 주요 화면

> 화면 속 예약과 손님은 모두 시연용으로 만든 가상 데이터입니다.

### 프론트

오늘 도착, 출발, 투숙 중인 손님을 한곳에서 보고 배정, 체크인, 체크아웃까지 처리합니다.

<img src="docs/images/front.png" alt="프론트 오늘 도착 화면" width="100%">

### 제안과 승인

자동 배정은 손님의 요청을 읽고 어울리는 방을 이유와 함께 제안합니다. 비서에게는 평소 말하듯 물어보거나 부탁할 수 있습니다. 어느 쪽이든 관리자가 승인함에서 승인해야 실제로 반영됩니다.

| 승인함: 객실 배정 제안 | 비서: 고장 처리 부탁 |
| :---: | :---: |
| <img src="docs/images/proposals.png" alt="승인함 화면"> | <img src="docs/images/assistant.png" alt="비서 화면"> |

### 객실과 청소

층별 객실 상태를 한눈에 보고, 청소를 직원별로 나눕니다. 객실팀 직원은 휴대폰에서 맡은 방을 순서대로 처리합니다.

| 객실 상태 | 청소 배정 |
| :---: | :---: |
| <img src="docs/images/rooms.png" alt="객실 상태 화면"> | <img src="docs/images/hk-assign.png" alt="청소 배정 화면"> |

<div align="center">
<img src="docs/images/hk-mobile.png" alt="객실팀 모바일 화면" width="260">
<br>
<sub>객실팀 모바일 화면</sub>
</div>

### 판매와 채널

날짜별 요금과 재고를 관리하고, 바뀐 내용은 모의 OTA로 전송합니다. 데모 콘솔에서는 OTA 예약을 만들어 PMS로 보내 볼 수 있습니다.

| 요금·재고 달력 | StayLink 데모 콘솔 |
| :---: | :---: |
| <img src="docs/images/inventory.png" alt="요금과 재고 달력 화면"> | <img src="docs/images/ota-console.png" alt="모의 OTA 데모 콘솔"> |

### 마감과 통계

하루를 마감하면 노쇼 처리, 객실료 등록, 다음 날 청소 생성이 이어서 진행됩니다. 통계에서는 점유율과 예약 경로를 확인합니다.

| 일 마감 | 통계 |
| :---: | :---: |
| <img src="docs/images/night.png" alt="일 마감 화면"> | <img src="docs/images/stats.png" alt="통계 화면"> |

## 기술 스택

| 구분 | 기술 |
| --- | --- |
| 백엔드 | Java 21, Spring Boot 4.2, Spring Data JPA, Spring AI 2.1 |
| 데이터베이스 | PostgreSQL 17, Flyway |
| 프론트엔드 | Vue 3.5, PrimeVue 4, Pinia, Vite |
| AI | OpenAI GPT 모델 (SSAFY GMS로 호출) |
| 테스트 | JUnit, Testcontainers |
| 개발 환경 | Maven 멀티 모듈, Docker Compose, GitHub Issues·Pull Request |

## 시스템 구조

```mermaid
flowchart LR
    admin([관리자]) --> web[PMS 화면<br/>Vue 3]
    hk([객실팀]) --> web
    web -->|REST API| pms[PMS 서버<br/>Spring Boot]
    pms -->|재고·요금 전송| ota[모의 OTA 서버<br/>StayLink]
    ota -->|예약·취소 통보| pms
    console([데모 콘솔]) --> ota
    pms -->|요청 해석, 도구 선택| llm[LLM<br/>SSAFY GMS]
    pms --> db[(PostgreSQL)]
    ota --> db
```

PMS와 모의 OTA는 서로 다른 서버입니다. 데이터베이스 서버는 함께 쓰지만 스키마를 나누었고, 데이터는 HTTP API로만 주고받습니다.

```text
hotel-pms
├─ backend        PMS 서버
│  ├─ sales        객실 타입, 요금, 재고, 예약
│  ├─ channel      OTA 예약 수신, 재고·요금 전송, 오버부킹 감지
│  ├─ operations   프론트, 배정, 폴리오, 객실, 청소, 일 마감
│  ├─ ai           LLM 호출, 제안과 승인, 비서
│  ├─ contract     영역끼리 주고받는 인터페이스
│  └─ common       인증, 응답, 예외, 감사 로그
├─ mock-ota       모의 OTA 서버와 데모 콘솔
├─ frontend       PMS 화면
├─ ota-frontend   모의 OTA 손님 화면 (기본 틀만 구성)
└─ docs           설계 문서
```

## 기술적으로 고민한 점

### 1. 마지막 한 방에 예약이 몰려도 한 건만

예약할 때 해당 날짜의 재고 행을 잠근 뒤 남은 수를 확인하고 차감합니다. 호실 배정에는 PostgreSQL의 제외 제약(`EXCLUDE`)을 걸어, 같은 방에 기간이 겹치는 배정은 DB에서도 막습니다.

남은 방이 하나일 때 예약 요청 10건을 동시에 보내면 1건만 성공하는지 자동 테스트로 확인합니다.

### 2. OTA와 어긋나지 않는 재고

- **보내기**: 재고와 요금이 바뀌면 같은 트랜잭션에서 보낼 내용을 기록하고, 별도 작업이 전송합니다(아웃박스 패턴). 실패하면 간격을 늘려 가며 다시 보냅니다.
- **받기**: 메시지 ID와 예약 버전을 확인해 같은 통보가 여러 번 와도 한 번만 반영합니다. 메시지는 HMAC 서명으로 검증합니다.
- **초과 예약**: OTA에서 이미 팔린 예약은 거절하지 않고 받은 뒤, 객실 수를 넘으면 오버부킹으로 기록해 프론트에 알립니다.

### 3. AI는 제안하고, 결정은 사람이

방을 고르는 일은 규칙 코드가 맡고, LLM은 손님의 요청을 해석하고 이유를 문장으로 쓰는 데만 사용합니다. LLM이 응답하지 않아도 규칙만으로 배정안이 나옵니다. 제안을 승인하면 그 시점의 객실 상태를 다시 검사한 뒤 반영합니다.

비서는 정해진 도구로만 데이터를 조회합니다. 작은 모델로 바꾸고 도구 설명을 다듬어, 질문 하나에 드는 비용을 101.6크레딧에서 4.5크레딧으로 줄였습니다. 절감한 비용의 대부분은 모델을 바꾼 효과입니다. 측정 방법과 한계는 [비서 토큰 절감 보고서](docs/13_비서_토큰_절감.md)에 정리했습니다.

### 4. 둘이 동시에 개발하기 위한 계약

판매와 운영 영역을 나누고, 상대 영역의 데이터는 미리 합의한 인터페이스로만 읽고 바꾸도록 했습니다. 구현이 끝나기 전에는 임시 구현(stub)을 두어 서로 기다리지 않고 개발했습니다.

## 팀원과 역할

| <img src="https://github.com/kiju-dev.png?size=120" width="120" alt="정기주"> | <img src="https://github.com/jklee3409.png?size=120" width="120" alt="이종규"> |
| :---: | :---: |
| **정기주** | **이종규** |
| [@kiju-dev](https://github.com/kiju-dev) | [@jklee3409](https://github.com/jklee3409) |
| **판매 · 예약 · 채널** | **운영 · AI** |

| 영역 | 정기주 | 이종규 |
| --- | --- | --- |
| 핵심 기능 | 객실 타입과 요금제, 요금·재고 달력, 가용성 조회, 예약 생성·변경·취소 | 프론트, 객실 배정, 체크인·체크아웃, 객실 변경, 게스트, 폴리오 |
| 연동과 자동화 | OTA 예약 수신, 재고·요금 전송, 오버부킹 감지, 모의 OTA와 데모 콘솔 | LLM 연결, 제안과 승인함, 객실·청소 자동 배정, 비서 |
| 운영 관리 | 호텔 설정, 감사 로그 검색 | 객실 상태, 청소 배정, 객실팀 모바일 화면, 일 마감, 통계 |
| 공통 | 프로젝트 골격, DB 스키마와 시드, 백엔드·프론트엔드 공통 | AI 에이전트 설계, 관리자 화면 디자인 개선 |

## 실행 방법

Java 21, Node.js, Docker가 필요합니다. 서버와 화면은 각각 다른 터미널에서 실행합니다.

```bash
# 1. 데이터베이스
docker compose up -d

# 2. PMS 서버 (http://localhost:8080)
./mvnw -pl backend spring-boot:run

# 3. 모의 OTA 서버와 데모 콘솔 (http://localhost:8081)
./mvnw -pl mock-ota spring-boot:run

# 4. PMS 화면 (http://localhost:5173)
cd frontend
npm install
npm run dev
```

비서를 쓰려면 PMS 서버를 켜기 전에 환경변수 `GMS_API_KEY`를 설정합니다. 다른 OpenAI 호환 주소를 쓰려면 `GMS_BASE_URL`도 바꿉니다. 키가 없어도 나머지 기능은 동작하며, 자동 배정은 규칙만으로 제안합니다.

<details>
<summary><b>시연 계정과 초기 데이터</b></summary>
<br>

| 아이디 | 역할 | 비밀번호 |
| --- | --- | --- |
| `admin1`, `admin2` | 관리자 | `hotel1234!` |
| `hk1` ~ `hk5` | 객실팀 | `hotel1234!` |

처음 실행하면 호텔 설정, 객실 타입 4개, 요금제 2개, 호실 80개, 요금과 재고, OTA 상품 연결 정보가 자동으로 들어갑니다. 예약은 들어 있지 않으므로 화면이나 데모 콘솔에서 만들어 주세요.

처음 상태로 되돌리려면 아래 명령을 실행한 뒤 서버를 다시 켭니다. 저장된 데이터가 모두 지워집니다.

```bash
docker compose down -v && docker compose up -d
```

</details>

<details>
<summary><b>테스트</b></summary>
<br>

```bash
./mvnw test   # Docker가 켜져 있어야 합니다
```

</details>

## 설계 문서

| 문서 | 내용 |
| --- | --- |
| [요구사항 명세서](docs/01_요구사항_명세서.md) | 기능, 업무 규칙, 결정 기록 |
| [유스케이스 명세서](docs/02_유스케이스_명세서.md) | 업무 흐름과 예외 처리 |
| [ERD](docs/03_ERD.md) | 테이블, 제약, 동시성 ([전체 그림](docs/03_ERD_전체도.png)) |
| [API 명세서](docs/10_API_명세서/README.md) | PMS와 모의 OTA API |
| [AI 에이전트 설계서](docs/11_AI_에이전트_설계서.md) | AI 원칙, 구성, 비서 도구 |

전체 목록은 [docs](docs/README.md)에서 볼 수 있습니다.
