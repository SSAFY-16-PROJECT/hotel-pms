[목차](README.md)

# 5. AI API (AP)

담당: 이종규. 패키지 `ai` (`ai/proposal` 제안·승인함, `ai/assistant` 비서, `ai/llm` LLM 호출·상한·호출 기록).

## 5.1 공통 규칙

제안 종류와 대상

| kind | 이름(화면) | 만드는 곳 | target_type | target_id | target_version | target_business_date | expires_at |
| --- | --- | --- | --- | --- | --- | --- | --- |
| ROOM_ASSIGN | 객실 배정 | AI-1(AP-01), 비서 | RESERVATION | 예약 id | reservation.version | 도착일(= 영업일) | 없음 |
| HK_ASSIGN | 청소 배정 | AI-2(AP-02), 비서 | HOUSEKEEPING_TASK | 청소 작업 id | housekeeping_task.version | 그 영업일 | 없음 |
| OUT_OF_ORDER | 고장 처리 | 비서(AI-3) | ROOM | 호실 id | 없음(null) | 영업일 | 생성 + 2시간 |
| ROOM_MOVE | 객실 변경 | 비서(AI-3) | RESERVATION | 예약 id | reservation.version | 영업일 | 생성 + 2시간 |

- 근거: FR-AI0-01, FR-AI0-05, ERD ai_proposal. `source_feature`는 만든 기능(AI-1, AI-2, AI-3). 비서가 배정 도구를 부르면 AI-1·AI-2로 적는다
- 같은 대상(kind, target_type, target_id)에 PROPOSED는 하나다(부분 UNIQUE `ai_proposal_one_open`). 다시 만들면 같은 트랜잭션에서 옛 제안을 EXPIRED로 바꾼 뒤 넣는다
- 같은 실행에서 나온 제안은 `batch_id` 하나로 묶는다. 비서는 질문 하나가 실행 하나다. 고장 처리 제안과 그 때문에 생긴 객실 변경 제안은 같은 묶음이다(F-17)

제안 상태와 만료

- 상태: PROPOSED → APPLIED / APPLY_FAILED, PROPOSED → REJECTED / EXPIRED. APPROVED는 승인 트랜잭션 안에서만 있고 커밋된 행에 남지 않는다(D-37)
- 만료 검사(그 자리에서 EXPIRED로 바꿈): 목록(AP-04), 건수(AP-03), 상세(AP-05), 승인(AP-06, AP-07) 때 PROPOSED 행마다 아래 중 하나면 만료한다(FR-AI0-05, D-36)
  - `target_version`이 있고 대상의 지금 version과 다름
  - `expires_at` < 지금
  - `target_business_date` < 현재 영업일(일 마감이 이미 지나간 경우의 안전장치)
  - 대상(예약·청소 작업)을 읽지 못하면 version을 비교하지 않고 만료하지 않는다. 예약은 지우지 않으므로 계약 ⑭가 stub일 때뿐이고, 그 제안을 승인하면 적용기가 대상 없음으로 APPLY_FAILED를 남긴다(#37)
- 일 마감은 마감하는 영업일이 `target_business_date`인 PROPOSED를 EXPIRED로 바꾼다(FR-B8-03 ⑤). 운영의 일 마감이 `ai` 패키지의 만료 메서드를 같은 트랜잭션에서 부른다
- 만료는 감사 로그에 남기지 않는다(데이터 변경이 아님)

payload

`ai_proposal.payload`(jsonb)는 종류마다 아래 칸을 둔다. 모든 종류에 `requestedBy`(실행을 요청한 계정 id)를 넣는다. 게스트 이름은 넣지 않고 `guestId`만 넣는다. 자유 텍스트(특별 요청, 객실 메모)는 연락처를 가린 값만 넣는다(BR-12).

| kind | payload 칸 |
| --- | --- |
| ROOM_ASSIGN | reservationId, reservationNo, guestId, roomTypeCode, checkInDate, checkOutDate, eta, specialRequest(가린 값), preferences(선호 태그 목록), preferenceParsed(boolean), rooms(후보 1~3위: rank, roomId, roomNo, roomTypeCode, matched(맞는 태그), score, upgrade) |
| HK_ASSIGN | taskId, roomId, roomNo, floor, taskType(CHECKOUT, STAYOVER), priority(ARRIVAL_SOON, EARLY_CHECK_IN, CHECKOUT, STAYOVER), assigneeId, seq, memoSummary |
| OUT_OF_ORDER | roomId, roomNo, roomTypeCode, startDate, endDate, outReason, affectedReservations(reservationId, reservationNo, status, roomMoveProposalId), inventoryImpact(date, roomTypeCode, delta), overbookingDates |
| ROOM_MOVE | reservationId, reservationNo, guestId, reservationStatus(IN_HOUSE, CONFIRMED), fromRoomId, fromRoomNo, moveDate, checkOutDate, cause(REQUEST, OUT_OF_ORDER), outOfOrderProposalId, rooms(ROOM_ASSIGN과 같은 후보 목록) |

- 고쳐서 승인한 값은 `approved_payload`에 `{ "roomId": 905 }` 또는 `{ "assigneeId": 4 }`만 둔다(D-43). 고장 처리는 고치지 않는다
- `priority`는 저장하지 않는 청소 우선순위(FR-B6-05)를 제안 만들 때 계산해 적어 둔 값이다

승인과 적용 (계약 ⑨⑩)

- 건마다 트랜잭션 하나: ① 만료 검사 ② `UPDATE ai_proposal SET status='APPROVED', reviewed_by, reviewed_at WHERE id=:id AND status='PROPOSED'` (0행이면 I001) ③ 다시 검사 ④ 종류별 적용기(`ProposalApplier`, 계약 ⑩)로 적용 ⑤ APPLIED와 `apply_result` 저장 후 커밋
- 실패: 롤백한 뒤 별도 트랜잭션으로 APPLY_FAILED, `reviewed_by`, `reviewed_at`, `apply_result`(사유)를 쓴다(D-37). 예외는 AP-06의 "승인할 값" 문제(I003, I004, I006): 롤백하고 PROPOSED로 둔다
- 적용기에는 `ApprovedProposal(proposalId, kind, payloadJson, businessDate, approvedBy)`를 넘긴다. `payloadJson`은 payload에 approved_payload를 덮은 값이다. 적용기는 적용 결과 한 줄을 돌려주고, 그것이 `apply_result`다(#37에서 계약 ⑩을 `String apply`로 바꿈)
- 적용기가 없는 종류를 승인하면 I007 "적용하지 못했습니다. 아직 적용할 수 없는 종류입니다."로 APPLY_FAILED가 된다. 적용기는 ROOM_ASSIGN(#37), OUT_OF_ORDER·ROOM_MOVE(#39), HK_ASSIGN(#40)이 있다
- 적용 중 계약이 C004(버전 다름)를 내거나, 그 밖의 이유로 실패한 뒤 대상 version이 바뀌어 있으면 APPLY_FAILED가 아니라 EXPIRED로 바꾸고 I002를 돌려준다(#37)

| kind | 다시 검사 | 적용(계약 ⑨) |
| --- | --- | --- |
| ROOM_ASSIGN | 예약 CONFIRMED·미배정, 호실이 기간 내 비었음, 고장 아님, 사용 중, 타입 같음 또는 상위(rank, 최대 인원) | 운영 배정 기능(FRT-P01 `PUT /api/reservations/{id}/assignment`과 같은 서비스). 상위 타입이면 그 안에서 계약 ② `upgrade`. `room_assignment.ai_proposal_id` 기록 |
| HK_ASSIGN | 작업이 UNASSIGNED, 호실이 사용 중·DIRTY·오늘 고장 아님, 담당자가 사용 중인 HOUSEKEEPING 계정 | 운영 청소 배정 기능(`HousekeepingAssignmentService`). 담당자의 시작 안 한 작업 사이에 급한 순서로 끼워 넣고 `seq`를 다시 매긴다. `housekeeping_task.ai_proposal_id`, `seq` 기록 |
| OUT_OF_ORDER | 시작일 ≥ 영업일, 호실 사용 중, 기간에 다른 고장 없음, 기간에 유효 배정 없음 | 운영 고장 등록 기능(ROM-P01 `POST /api/rooms/{id}/out-of-order`과 같은 서비스) → 계약 ③ `reduceForOutOfOrder` → 재고·요금 메시지 적재 |
| ROOM_MOVE | IN_HOUSE: 새 호실이 남은 기간 비었음, 고장 아님, CLEAN·INSPECTED, 같은 타입 또는 상위. CONFIRMED: ROOM_ASSIGN과 같음 | IN_HOUSE: 운영 객실 변경 기능(RSV-P04 `POST /api/reservations/{id}/room-change`과 같은 서비스, FR-B4-07). CONFIRMED: 운영 배정 기능으로 재배정. 상위 타입이면 계약 ② |

- 고장 처리 다시 검사 실패는 I007로 사유를 남긴다: 배정이 남음 "배정된 예약이 있어 고장 처리할 수 없습니다. 묶인 객실 변경 제안을 먼저 승인하십시오.", 기간 겹침 "그 기간에 이미 고장이 잡혀 있습니다.", 사용 안 함 "사용하지 않는 호실입니다." 묶음은 객실 변경을 먼저 승인한다(#39)
- 객실 변경의 호실 문제는 객실 배정과 같이 I003·I004로 돌려주고 PROPOSED로 둔다. 투숙 중이면 새 호실 청소가 끝나지 않은 것도 I004다(#31)

- 적용으로 바뀐 데이터의 감사 로그는 각 주인 기능이 남기고, 실행자 = 승인한 관리자(USER), 사유 = `제안 #{id}`(BR-14, D-38)
- 제안 자체의 감사 로그: 만들 때 CREATE(AI_PROPOSAL)(실행자 AI, 사유 없음), 승인 때 APPROVE(AI_PROPOSAL)(실행자 승인한 사람, 사유 `제안 #{id}`, after에 approved_payload), 거절 때 REJECT(AI_PROPOSAL)(사유에 거절 사유와 메모)

LLM 호출

| 설정(application.yml) | 기본 | 설명 |
| --- | --- | --- |
| `pms.ai.daily-call-limit` | 300 (환경변수 `AI_DAILY_CALL_LIMIT`) | 하루 호출 상한. 서울 날짜 기준, 실제로 나간 호출(성공·실패)만 셈, 캐시 응답은 세지 않음(FR-AP-08) |
| `pms.ai.max-tokens-per-request` | 4000 | 요청당 토큰 |
| `pms.ai.max-tool-calls-per-question` | 5 | 비서 질문당 도구 호출 |
| `pms.ai.cache-ttl` | 5m | 같은 입력 캐시(서버 메모리). 키는 연락처를 가린 입력 |
| `pms.ai.light-timeout` | 12s | 해석·이유 문장 호출 한 번의 시간 제한(새로 둠, #36) |
| `pms.ai.models.light` / `assistant` | gpt-6.1-sol / gpt-6-luna (환경변수 `AI_MODEL_LIGHT`·`AI_MODEL_ASSISTANT`로 덮어씀) | 해석·이유 문장용과 비서용. GMS가 주는 모델 중에서 고르고 재시작만으로 바꾼다(D-05, #36, #39, #97) |
| `pms.ai.models.assistant-fallback` | gpt-6.1-sol (환경변수 `AI_MODEL_ASSISTANT_FALLBACK`) | 비서 모델이 오류·10초 초과·빈 답·형식 오류를 내면 다시 부르는 모델. 그 질문의 남은 호출도 맡는다(#97) |
| `pms.ai.reasoning-effort` | low (환경변수 `AI_REASONING_EFFORT`) | 추론형 모델(gpt-5 이후·o 계열)에만 보내는 추론 강도. 추론형 모델에는 temperature를 보내지 않는다(0을 거부함, #36). gpt-6.1-sol은 none을 받지 않아 low부터 쓴다(#39). 해석·이유 문장과 비서의 예비 모델에 쓴다(#97) |
| `pms.ai.assistant-reasoning-effort` | none (환경변수 `AI_ASSISTANT_REASONING_EFFORT`) | 비서 모델의 추론 강도. 비서 모델을 gpt-6.1-sol로 바꾸면 low로 함께 바꾼다(#97) |
| `pms.ai.assistant-timeout` | 30s | 비서 응답 시간 상한(새로 둠) |
| `pms.ai.proposal-ttl` | 2h | 비서 제안(고장 처리, 객실 변경)의 `expires_at`(새로 둠) |

- 상한은 화면에서 보이거나 고치지 않는다. 상한을 넘으면 LLM을 부르지 않는다: 제안 만들기는 규칙 결과만으로, 비서는 I013(FR-AP-06, D-37)
- 호출은 OpenAI Responses API(`/v1/responses`)로 한다(`spring.ai.openai.chat.api: responses`, 모델 설정은 `spring.ai.openai.responses.model`). Chat Completions에서는 추론 모델이 도구와 추론 강도를 함께 받지 않아 비서 도구를 쓸 수 없기 때문이다(#39)
- 호출 주소는 `GMS_BASE_URL`(기본 `https://gms.ssafy.io/gmsapi/api.openai.com/v1`, 끝의 `/v1`까지), 키는 `GMS_API_KEY`. 키가 없으면 LLM을 부르지 않고 규칙 결과로 진행하며 기록도 남기지 않는다(#36)
- 다시 보내기는 LLM 모듈이 1회만 한다. Spring AI(OpenAI SDK)의 자동 재시도는 끈다(`spring.ai.openai.max-retries: 0`). 상한과 호출 기록에 잡히지 않는 호출이 생기지 않게 하려는 것이다(#36)
- 요청당 토큰은 입력 글자 수(한 글자를 토큰 하나로 넉넉히 봄)와 출력 상한을 더해 보내기 전에 확인한다. 넘으면 보내지 않으므로 부르는 쪽이 입력을 나눠 보낸다(#36). 비서는 지시문·앞 대화·질문·답 형식 스키마와 출력 상한으로 어림하고, 도구 정의는 어림에 넣지 않고 로그에만 남긴다. 실제 promptTokens(도구 정의 포함)는 2,112~3,216이었다(12/22 점검, #39)
- LLM에 보내기 전에 자유 텍스트의 전화번호·이메일 모양을 `[연락처]`로 바꾼다. 이름·연락처·이메일 칸은 보내지 않고 게스트는 내부 ID로 보낸다(BR-12)
- 모든 호출은 `ai_call_log`에 남긴다(기능, 입력 요약, 출력, 도구 호출, 시간, 토큰, 성공, 캐시 여부, batch_id, 요청한 계정). 조회 API는 두지 않는다(화면 없음)
- 화면 문구에는 AI·LLM·모델을 쓰지 않는다. 오류 메시지도 같다(UI 규칙 3)

## 5.2 제안 만들기

### AP-01 객실 배정 제안 만들기
`POST /api/ai/room-assignments` · 구현됨

- 화면: FRT-01 "오늘 도착 자동 배정 N" · 권한: 관리자 · 담당: 이종규
- 근거: FR-AI1-01~07, FR-AI0-05, UC-21, D-14, D-27, D-29, BR-12, BR-13

요청 본문 없음. 대상 날짜는 현재 영업일이다(0.5).

응답 data

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| batchId | uuid | 이번 실행 묶음 |
| targetBusinessDate | date | 도착일(영업일) |
| createdCount | int | 만든 제안 수. 토스트 "N건 제안이 승인함에 있습니다" |
| upgradeCount | int | 그중 업그레이드 제안 수 |
| expiredCount | int | 다시 실행해 만료한 옛 제안 수 |
| unassignable | array | 후보가 없어 제안하지 못한 예약: reservationId, reservationNo, reason(NO_ROOM) (UC-21 4e) |
| preferenceParsed | boolean | 선호 해석 성공 여부. false면 각 제안 이유 앞에 "선호 해석 실패, 조건만 반영" |

```json
{ "code": "SUCCESS", "message": "success",
  "data": { "batchId": "5b0c1f9e-2a51-4d7e-9a43-7c2f0f1e8a10", "targetBusinessDate": "2026-12-04",
            "createdCount": 4, "upgradeCount": 1, "expiredCount": 0,
            "unassignable": [], "preferenceParsed": true } }
```

오류

| 상태 | 코드 | 이름 | 메시지 | 언제 |
| --- | --- | --- | --- | --- |
| 422 | I008 | NO_UNASSIGNED_ARRIVALS | 미배정 도착 예약이 없습니다. | 오늘 도착(CONFIRMED, 체크인일 = 영업일) 중 유효 배정이 없는 예약이 0건 |

규칙

- 대상: 계약 ⑦ `findArrivals(영업일)` 중 운영의 유효 배정이 없는 예약. 관리자가 배정한 예약은 건드리지 않는다(D-27)
- 순서: ① 특별 요청을 가려 LLM으로 선호 태그(8종, D-07) 해석. 형식이 틀리면 1회 다시, 그래도 실패·상한 초과면 선호 없음 ② 코드가 후보 호실을 고름(같은 타입, 기간 겹침 없음, 고장 아님, 사용 중). 없으면 상위 타입(rank 큼, 최대 인원 ≥ 성인 + 아동, 기간 중 프론트 남은 수 ≥ 1. 수동 배정 후보(OP-06 `RoomCandidateService`, 계약 ③ `findCounts`)를 그대로 씀, #38) ③ 코드가 점수(선호 일치, 도착 일시까지 청소 가능, 재방문, 층 몰림 방지)를 매기고 겹치지 않게 배분 ④ LLM으로 예약마다 이유 한 줄. 실패하면 코드가 태그로 만든 이유("9층, 엘리베이터 원거리")를 쓴다(FR-AP-06). ①④는 LLM 모듈(`ai/llm`)로 부른다(#36). ①은 요청 글이 있는 예약만 예약 id와 가린 글로 보내고, 보낸 예약을 빠짐없이 한 번씩 돌려준 응답만 받는다. ④는 코드가 정한 사실(원한·맞춘 특징, 배정 호실, 청소 상태, 재방문)과 정형 문장 초안을 보낸다. 받은 문장에 배정 호실 번호가 없거나, 업그레이드인데 그 말이 없거나, 80자를 넘거나, 화면 금지어(AI·LLM·모델)가 있으면 그 예약만 정형 문장을 쓴다. "선호 해석 실패, 조건만 반영"은 LLM이 아니라 코드가 붙인다
- 도착 일시 = 체크인일 + eta, eta가 06:00 전이면 다음 날 새벽(D-29)
- 이 영업일의 PROPOSED ROOM_ASSIGN을 모두 EXPIRED로 바꾼 뒤 새로 넣는다(한 트랜잭션). 화면은 실행 전에 AP-03의 ROOM_ASSIGN 건수로 "기존 제안 N건은 만료되고 새로 만듭니다"를 묻는다
- 동기 응답. LLM 호출마다 시간 제한을 두고 넘으면 실패로 보아 규칙 결과로 진행해 전체 30초 안에 끝낸다. 호출 한 번은 `light-timeout`(12초)과 남은 시간 중 짧은 쪽이고, ①④를 합쳐 실행 시작부터 25초까지만 부른다. 남은 시간이 3초보다 짧으면 부르지도 다시 보내지도 않는다(#36)
- 감사 로그: CREATE(AI_PROPOSAL), 제안마다, 실행자 AI

### AP-02 청소 배정 제안 만들기
`POST /api/ai/hk-assignments` · 구현됨

- 화면: ROM-01 "청소 배정 제안", ROM-02 "청소 배정 제안" · 권한: 관리자 · 담당: 이종규
- 근거: FR-AI2-01~04, FR-B6-02, FR-B6-05, UC-23, D-25, D-29

요청 본문 없음. 대상은 현재 영업일의 청소 작업이다(0.5).

응답 data

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| batchId | uuid | |
| targetBusinessDate | date | 영업일 |
| createdCount | int | 만든 제안 수(작업마다 하나) |
| assigneeCount | int | 작업을 나눠 받은 직원 수 |
| expiredCount | int | 다시 실행해 만료한 옛 제안 수 |
| memoSummarized | boolean | 객실 메모 요약 성공 여부. false면 규칙 결과만(UC-23 4e) |

```json
{ "code": "SUCCESS", "message": "success",
  "data": { "batchId": "9d3e2c41-7f0a-4b6e-8c15-2e4a6b7d9f01", "targetBusinessDate": "2026-12-04",
            "createdCount": 3, "assigneeCount": 3, "expiredCount": 0, "memoSummarized": true } }
```

오류

| 상태 | 코드 | 이름 | 메시지 | 언제 |
| --- | --- | --- | --- | --- |
| 422 | I009 | NO_UNASSIGNED_HK_TASKS | 오늘 미배정 청소 작업이 없습니다. | 아래 대상 작업이 0건 |
| 422 | I010 | NO_ACTIVE_HOUSEKEEPER | 사용 중인 하우스키핑 계정이 없습니다. | active인 HOUSEKEEPING 계정이 0명 |

규칙

- 대상: 영업일의 UNASSIGNED 작업(D-25) 중 호실이 사용 중이고 DIRTY이며 오늘 고장이 아닌 것. 우선순위는 곧 도착 > 얼리 체크인 요청 > 일반 체크아웃 > 연박 정비(FR-AI2-01, D-29)
- 코드가 직원별 작업량을 맞추고(퇴실 정비와 연박 정비 가중치 다름) 같은 층끼리 묶는다. `seq`는 그 직원의 시작 안 한 작업과 함께 급한 순서로 매긴다. 급한 방은 덜 급한 기존 작업보다 앞에 들어가고, 급한 정도가 같으면 기존 작업이 먼저다(#40)
- LLM은 메모가 있는 객실의 메모 요약과 이유 문장만 쓴다. 메모가 없거나 실패·상한 초과면 코드가 만든 이유("15:00 도착 예정, 9층 3실 묶음")를 쓴다. 메모가 있는 객실이 없으면 LLM을 부르지 않고 `memoSummarized`는 true다
- 이 영업일의 PROPOSED HK_ASSIGN을 모두 EXPIRED로 바꾼 뒤 새로 넣는다(한 트랜잭션)
- 화면은 성공하면 토스트 "청소 배정 제안이 승인함에 있습니다" + [승인함 열기](AI-01 화면 청소 배정 탭)
- 감사 로그: CREATE(AI_PROPOSAL), 제안마다, 실행자 AI

## 5.3 승인함

### AP-03 승인 대기 건수
`GET /api/proposals/summary` · 구현됨

- 화면: COM-01 사이드바 "승인함" 배지(30초 주기, 화면 전환·제안 생성 때), AI-01 "승인 대기 N건"·종류 탭 숫자·맥락 한 줄, FRT-01 "기존 제안 N건" 확인 · 권한: 관리자 · 담당: 이종규
- 근거: FR-AI0-05, D-36, D-42, D-43

요청 없음.

응답 data

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| proposedCount | int | 만료 검사 뒤 PROPOSED 수. 배지와 "승인 대기 N건" |
| kinds | array | 네 종류 모두, ROOM_ASSIGN, HK_ASSIGN, OUT_OF_ORDER, ROOM_MOVE 순 |
| kinds[].kind | string | |
| kinds[].proposedCount | int | 탭 숫자 |
| kinds[].latestBatch | object | 그 종류의 가장 최근 묶음. 없으면 null. 맥락 한 줄용 |
| latestBatch.batchId | uuid | |
| latestBatch.targetBusinessDate | date | 기준 날짜("12.04 도착") |
| latestBatch.proposedCount | int | 그 묶음의 PROPOSED 수("미배정 4건") |
| latestBatch.createdAt | datetime | 기준 시각. 10분 넘게 지났으면 화면이 앰버 안내 |
| latestBatch.requestedByName | string | 요청한 사람(payload.requestedBy의 이름) |

```json
{ "code": "SUCCESS", "message": "success",
  "data": { "proposedCount": 6,
            "kinds": [
              { "kind": "ROOM_ASSIGN", "proposedCount": 4,
                "latestBatch": { "batchId": "5b0c1f9e-2a51-4d7e-9a43-7c2f0f1e8a10", "targetBusinessDate": "2026-12-04",
                                 "proposedCount": 4, "createdAt": "2026-12-04T12:31:00+09:00", "requestedByName": "김지훈" } },
              { "kind": "HK_ASSIGN", "proposedCount": 0, "latestBatch": null },
              { "kind": "OUT_OF_ORDER", "proposedCount": 1,
                "latestBatch": { "batchId": "e1a7c3d2-0b4f-4a9e-b6c8-3d5f7a9b1c22", "targetBusinessDate": "2026-12-04",
                                 "proposedCount": 2, "createdAt": "2026-12-04T13:02:00+09:00", "requestedByName": "김지훈" } },
              { "kind": "ROOM_MOVE", "proposedCount": 1,
                "latestBatch": { "batchId": "e1a7c3d2-0b4f-4a9e-b6c8-3d5f7a9b1c22", "targetBusinessDate": "2026-12-04",
                                 "proposedCount": 2, "createdAt": "2026-12-04T13:02:00+09:00", "requestedByName": "김지훈" } } ] } }
```

규칙

- 세기 전에 PROPOSED 행의 만료 검사를 한다(5.1). 그래서 GET이지만 EXPIRED로 바꾸는 쓰기가 있다(FR-AI0-05가 정한 동작)
- `latestBatch`는 그 종류의 PROPOSED 제안 가운데 가장 최근에 만든 것의 묶음이다. 그 묶음의 `proposedCount`는 종류와 상관없이 센다(고장 처리와 객실 변경이 같은 묶음). 기준 날짜·시각·요청한 사람도 그 제안의 값이다(#37)
- 감사 로그 없음

### AP-04 제안 목록
`GET /api/proposals` · 구현됨

- 화면: AI-01 종류 탭·처리 완료 탭 · 권한: 관리자 · 담당: 이종규
- 근거: FR-AI0-01~03, FR-AI0-05, D-43, UC-22 1

요청 쿼리

| 이름 | 타입 | 필수 | 설명 |
| --- | --- | --- | --- |
| kind | string | 아니오 | ROOM_ASSIGN, HK_ASSIGN, OUT_OF_ORDER, ROOM_MOVE. 없으면 모든 종류(처리 완료 탭) |
| status | string | 아니오 | 쉼표로 여러 개. 기본 `PROPOSED`. 종류 탭은 `PROPOSED,APPLY_FAILED`, 처리 완료 탭은 `APPLIED,REJECTED,EXPIRED,APPLY_FAILED` |
| date | date | 아니오 | 대상 영업일(target_business_date). 종류 탭은 현재 영업일을 보내 지난 실패 행을 숨긴다 |
| batchId | uuid | 아니오 | 한 묶음만(비서 "승인함에서 열기", 고장 처리 묶음) |
| page, size | int | 아니오 | 0.6 |

응답 data: 페이지(0.6). 정렬: PROPOSED·APPLY_FAILED는 ROOM_ASSIGN이면 도착 일시 순, HK_ASSIGN이면 담당자·seq 순, 나머지는 생성 순. 처리 완료(`status`에 PROPOSED가 없을 때)는 처리 시각(`reviewedAt`, 없으면 `createdAt`) 최신 순.

`content` 행(공통)

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| id | long | 제안 번호 |
| kind | string | |
| sourceFeature | string | AI-1, AI-2, AI-3. 고장 처리 탭 "요청한 사람(비서)" 표시에 씀 |
| batchId | uuid | 고장 처리 탭은 같은 묶음을 모아 보임 |
| status | string | PROPOSED, APPLIED, APPLY_FAILED, REJECTED, EXPIRED |
| selectable | boolean | status = PROPOSED. 체크 칸 표시 |
| targetType, targetId | string, long | 처리 완료 행 클릭 이동(RESERVATION → RSV-03, HOUSEKEEPING_TASK → ROM-02, ROOM → ROM-01) |
| targetBusinessDate | date | |
| reason | string | 이유 한 줄 |
| detail | object | 종류별 표시 값(아래) |
| modified | boolean | approved_payload가 있음. "수정함" 표시 |
| applyResult | string | 적용 결과·실패 사유·거절 사유. "적용 실패" 배지 옆 사유 |
| requestedByName | string | 요청한 사람 |
| reviewedByName | string | 처리자. EXPIRED면 null |
| reviewedAt | datetime | 처리 시각 |
| createdAt | datetime | |
| expiresAt | datetime | AI-3 제안만 |

`detail` 종류별

| kind | 칸 | 화면 열 |
| --- | --- | --- |
| ROOM_ASSIGN | reservationId, reservationNo, guestId, guestName, roomTypeCode, checkInDate, checkOutDate, eta, arrivalAt(도착 일시, D-29), specialRequest(가린 값), roomId, roomNo(1위), alternatives(roomId, roomNo, 최대 2), check(PASS 통과, CLEANING_NEEDED 청소 대기, UPGRADE 업그레이드), upgradeTypeCode, preferenceParsed, approvedRoomNo | 예약 · 요청 · 제안 호실(대안) · 확인 · 이유 |
| HK_ASSIGN | taskId, roomId, roomNo, floor, taskType, priority, assigneeId, assigneeName, seq, memoSummary, approvedAssigneeName | 호실 · 작업 종류 · 제안 담당자 · 순서 · 이유 |
| OUT_OF_ORDER | roomId, roomNo, roomTypeCode, startDate, endDate, resumeDate(endDate + 1, 판매 재개일), outReason, affectedCount, affectedReservations(reservationId, reservationNo, guestName, status, roomMoveProposalId) | 호실 · 기간 · 영향 예약 수 · 요청한 사람 · 이유 |
| ROOM_MOVE | reservationId, reservationNo, guestId, guestName, reservationStatus, fromRoomId, fromRoomNo, roomId, roomNo, alternatives, moveDate, checkOutDate, remainingNights(checkOutDate − moveDate), cause, approvedRoomNo | 예약 · 지금 호실 → 제안 호실 · 남은 기간 · 이유 |

- `guestName`은 운영 게스트에서 `guestId`로 읽는다. `assigneeName`은 계정 이름. `reservationNo`·기간·타입은 payload 값(PROPOSED 동안은 버전 검사로 지금 값과 같다)

```json
{ "code": "SUCCESS", "message": "success",
  "data": { "content": [
      { "id": 42, "kind": "ROOM_ASSIGN", "sourceFeature": "AI-1",
        "batchId": "5b0c1f9e-2a51-4d7e-9a43-7c2f0f1e8a10", "status": "PROPOSED", "selectable": true,
        "targetType": "RESERVATION", "targetId": 131, "targetBusinessDate": "2026-12-04",
        "reason": "고층·조용함 요청 → 엘리베이터에서 먼 9층 903호",
        "detail": { "reservationId": 131, "reservationNo": "R261128-0031", "guestId": 57, "guestName": "박지훈",
                    "roomTypeCode": "DLX", "checkInDate": "2026-12-04", "checkOutDate": "2026-12-06",
                    "eta": "15:00", "arrivalAt": "2026-12-04T15:00:00+09:00",
                    "specialRequest": "조용한 고층 방 부탁드립니다. 늦으면 [연락처]로 연락 주세요.",
                    "roomId": 63, "roomNo": "903", "alternatives": [{ "roomId": 65, "roomNo": "905" }],
                    "check": "CLEANING_NEEDED", "upgradeTypeCode": null, "preferenceParsed": true,
                    "approvedRoomNo": null },
        "modified": false, "applyResult": null, "requestedByName": "김지훈",
        "reviewedByName": null, "reviewedAt": null,
        "createdAt": "2026-12-04T12:31:00+09:00", "expiresAt": null } ],
    "page": 0, "size": 50, "totalElements": 4, "totalPages": 1 } }
```

오류

| 상태 | 코드 | 이름 | 메시지 | 언제 |
| --- | --- | --- | --- | --- |
| 400 | C002 | INVALID_INPUT | 입력값이 올바르지 않습니다. | 없는 kind·status 값 |

규칙

- 읽기 전에 조건에 맞는 PROPOSED 행의 만료 검사를 한다(5.1). 만료된 행은 EXPIRED로 바뀌어 `status`에 EXPIRED가 없으면 결과에서 빠진다
- 고장 처리 탭은 같은 `batchId`의 OUT_OF_ORDER와 ROOM_MOVE를 화면이 모아 보인다. 묶음 승인은 없다(D-37)

### AP-05 제안 상세
`GET /api/proposals/{id}` · 구현됨

- 화면: AI-01 상세 패널(11)~(13), 행 선택·후보 다시 불러오기, AI-02 제안 카드 상태 갱신 · 권한: 관리자 · 담당: 이종규
- 근거: FR-AI0-03, FR-AI1-06, D-43, UC-22 2a

요청: 경로 `id`(제안 번호).

응답 data: AP-04 행의 모든 칸 + 아래

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| payload | object | 원래 제안 내용(5.1 payload) |
| approvedPayload | object | 고친 값. 없으면 null |
| editable | string | 고칠 수 있는 칸: ROOM_ASSIGN·ROOM_MOVE `roomId`, HK_ASSIGN `assigneeId`, OUT_OF_ORDER null(D-43) |
| checks | object | 배정 조건. ROOM_ASSIGN·ROOM_MOVE만, 나머지 null |
| checks.passed | array | 통과한 조건: TYPE, DATES, OUT_OF_ORDER, CLEAN(객실 변경) |
| checks.cleaning | object | 1위 호실 청소가 남음: roomNo, hkStatus, assigneeName, seq("903 청소 필요(박미숙 2번째)"). 없으면 null |
| checks.overlaps | array | 같은 호실을 후보로 둔 다른 PROPOSED 제안: roomNo, proposalId, guestName("204 최유나 후보") |
| candidates | array | 후보 1~3위. ROOM_ASSIGN·ROOM_MOVE만 |
| candidates[].rank | int | |
| candidates[].roomId, roomNo, roomTypeCode | | |
| candidates[].matched | array | 맞는 조건(선호 태그) |
| candidates[].readiness | string | READY(즉시, CLEAN·INSPECTED), AFTER_CLEANING(청소 후). 지금 호실 상태로 계산 |
| candidates[].available | boolean | 지금도 기간 내 비었고 고장 아님. false면 화면이 흐리게 |
| batch | array | 같은 묶음의 다른 제안(id, kind, status, title). 고장 처리와 객실 변경을 잇는다 |

```json
{ "code": "SUCCESS", "message": "success",
  "data": { "id": 42, "kind": "ROOM_ASSIGN", "sourceFeature": "AI-1",
            "batchId": "5b0c1f9e-2a51-4d7e-9a43-7c2f0f1e8a10", "status": "PROPOSED", "selectable": true,
            "targetType": "RESERVATION", "targetId": 131, "targetBusinessDate": "2026-12-04",
            "reason": "고층·조용함 요청 → 엘리베이터에서 먼 9층 903호",
            "detail": { "reservationId": 131, "reservationNo": "R261128-0031", "guestName": "박지훈",
                        "roomTypeCode": "DLX", "roomId": 63, "roomNo": "903", "check": "CLEANING_NEEDED" },
            "modified": false, "applyResult": null, "requestedByName": "김지훈",
            "createdAt": "2026-12-04T12:31:00+09:00", "expiresAt": null,
            "payload": { "requestedBy": 1, "reservationId": 131, "reservationNo": "R261128-0031", "guestId": 57,
                         "roomTypeCode": "DLX", "preferences": ["HIGH_FLOOR", "FAR_ELEVATOR"], "preferenceParsed": true },
            "approvedPayload": null, "editable": "roomId",
            "checks": { "passed": ["TYPE", "DATES", "OUT_OF_ORDER"],
                        "cleaning": { "roomNo": "903", "hkStatus": "DIRTY", "assigneeName": "박미숙", "seq": 2 },
                        "overlaps": [{ "roomNo": "905", "proposalId": 44, "guestName": "최유나" }] },
            "candidates": [
              { "rank": 1, "roomId": 63, "roomNo": "903", "roomTypeCode": "DLX",
                "matched": ["HIGH_FLOOR", "FAR_ELEVATOR"], "readiness": "AFTER_CLEANING", "available": true },
              { "rank": 2, "roomId": 65, "roomNo": "905", "roomTypeCode": "DLX",
                "matched": ["HIGH_FLOOR"], "readiness": "READY", "available": true } ],
            "batch": [] } }
```

오류

| 상태 | 코드 | 이름 | 메시지 | 언제 |
| --- | --- | --- | --- | --- |
| 404 | C003 | NOT_FOUND | 대상을 찾을 수 없습니다. | 없는 제안 |

규칙

- PROPOSED면 읽기 전에 만료 검사를 한다
- 후보 밖 다른 빈 호실은 이 API가 주지 않는다. 화면은 운영의 배정 가능 호실 조회(FRT-P01과 같은 API)로 고르게 한다. 청소 담당자 선택지는 CM-06(HOUSEKEEPING, 사용 중)

### AP-06 제안 승인
`POST /api/proposals/{id}/approve` · 구현됨

- 화면: AI-01 (15) "이 제안 승인", (13) 승인할 값 · 권한: 관리자 · 담당: 이종규
- 근거: FR-AI0-03, FR-AI0-04, BR-11, BR-14, D-37, D-38, D-43, UC-22

요청 본문

| 이름 | 타입 | 필수 | 설명 |
| --- | --- | --- | --- |
| roomId | long | 아니오 | ROOM_ASSIGN·ROOM_MOVE에서 1위와 다른 호실로 승인할 때 |
| assigneeId | long | 아니오 | HK_ASSIGN에서 제안 담당자와 다른 사람으로 승인할 때 |

본문이 비거나 값이 원래 제안과 같으면 고치지 않은 승인이다.

응답 data

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| id | long | |
| status | string | APPLIED |
| modified | boolean | |
| applyResult | string | 적용 결과 한 줄. 토스트 문구("805호를 배정했습니다") |
| nextProposalId | long | 같은 종류의 다음 PROPOSED(화면 순서). 없으면 null. 화면이 자동 선택 |

```json
{ "code": "SUCCESS", "message": "success",
  "data": { "id": 42, "status": "APPLIED", "modified": true,
            "applyResult": "805호를 배정했습니다", "nextProposalId": 43 } }
```

오류

| 상태 | 코드 | 이름 | 메시지 | 언제 |
| --- | --- | --- | --- | --- |
| 404 | C003 | NOT_FOUND | 대상을 찾을 수 없습니다. | 없는 제안 |
| 409 | I001 | PROPOSAL_ALREADY_PROCESSED | 이미 처리된 제안입니다. | 조건부 UPDATE 0행(그사이 다른 사람이 처리) |
| 409 | I002 | PROPOSAL_EXPIRED | 대상이 바뀌어 제안이 만료되었습니다. 다시 불러오십시오. | 만료 검사에 걸림. 제안은 EXPIRED가 됨 |
| 422 | I003 | ROOM_TAKEN | 805호가 그사이 배정되었습니다. 다른 호실을 고르십시오. | 승인할 호실이 기간 내 다른 예약에 배정됨. 롤백, PROPOSED 유지. 화면은 AP-05로 후보를 다시 불러옴 |
| 422 | I004 | ROOM_NOT_ELIGIBLE | 805호에는 배정할 수 없습니다. 다른 호실을 고르십시오. | 고른 호실이 고장·사용 안 함·하위 타입·인원 초과, 객실 변경인데 CLEAN·INSPECTED 아님. 롤백, PROPOSED 유지 |
| 422 | I005 | NOT_EDITABLE | 이 제안은 그 값을 고쳐 승인할 수 없습니다. | 고장 처리에 값을 보냄, 종류에 안 맞는 칸(청소 배정에 roomId 등) |
| 422 | I006 | ASSIGNEE_NOT_AVAILABLE | 사용 중인 하우스키핑 계정이 아닙니다. 다른 담당자를 고르십시오. | assigneeId가 없거나 HOUSEKEEPING이 아니거나 사용 안 함. 롤백, PROPOSED 유지 |
| 422 | I007 | APPLY_FAILED | 적용하지 못했습니다. (사유) | 다시 검사 실패(예: "배정된 예약이 있어 고장 처리할 수 없습니다. 묶인 객실 변경 제안을 먼저 승인하십시오."). APPLY_FAILED 기록 |
| 409·422 | S001~S008 | (0.4) | (0.4) | 적용 중 계약 거부(예: 업그레이드인데 상위 타입 재고 없음 S003). APPLY_FAILED 기록, 받은 코드 그대로 |

규칙

- 한 트랜잭션: 만료 검사 → 조건부 UPDATE(PROPOSED일 때만 APPROVED) → 다시 검사 → 적용기(계약 ⑩)로 적용(계약 ⑨, 5.1 표) → APPLIED. APPROVED는 커밋되지 않는다(D-37)
- 실패하면 롤백한다. I003·I004·I006(승인할 값 문제)은 PROPOSED로 두어 다른 값을 고르게 한다. I007과 S 코드는 별도 트랜잭션으로 APPLY_FAILED와 사유(`apply_result`), 처리자·시각을 쓴다
- 고친 값은 `approved_payload`에 둔다(D-43). 청소 배정의 `seq`는 승인할 때 담당자의 시작 안 한 작업 사이에 급한 순서로 다시 정한다. 담당자를 바꿔 승인해도 같다(#40)
- 보낸 값이 원래 제안(1위 호실, 제안 담당자)과 같으면 `approved_payload`를 두지 않는다
- `nextProposalId`: 같은 종류·같은 대상 영업일의 PROPOSED를 AP-04 화면 순서로 놓고 승인한 제안 다음 행. 순서는 승인 전 값으로 정해 담당을 바꿔 승인해도 달라지지 않는다. 마지막이었으면 앞쪽 첫 행(#37, #142)
- I003·I004 메시지의 호실 번호는 승인할 호실이다. 호실이 없으면 "그 호실"로 쓴다
- 감사 로그: APPROVE(AI_PROPOSAL), 실행자 = 승인한 관리자, 사유 `제안 #42`. 적용된 데이터(배정, 청소 작업, 고장, 예약 타입)의 감사 로그도 각 주인 기능이 같은 실행자·사유로 남긴다(D-38)
- 일 마감 중에도 막지 않는다(0.7의 막는 범위 밖). 잠금 순서(예약 → 재고 → 폴리오)를 지킨다

### AP-07 여러 건 승인
`POST /api/proposals/approve` · 구현됨

- 화면: AI-01 (5) "선택 N건 승인" · 권한: 관리자 · 담당: 이종규
- 근거: FR-AI0-03, FR-AI0-04, D-37, UC-22 5

요청 본문

| 이름 | 타입 | 필수 | 설명 |
| --- | --- | --- | --- |
| ids | long[] | 예 | 1~100건. 화면 순서대로 처리 |

고친 값은 받지 않는다. 고쳐서 승인하려면 AP-06을 쓴다.

응답 data

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| appliedCount | int | 토스트 "4건 적용, 1건 실패" |
| failedCount | int | APPLY_FAILED, EXPIRED, 이미 처리됨을 합한 수 |
| results | array | 요청 순서대로 |
| results[].id | long | |
| results[].status | string | 처리 뒤 상태: APPLIED, APPLY_FAILED, EXPIRED. 이미 처리된 건은 그 상태 |
| results[].code | string | 성공이면 `SUCCESS`, 아니면 I001, I002, I003, I004, I006, I007, S001~S008 |
| results[].message | string | 행에 보일 사유 |

```json
{ "code": "SUCCESS", "message": "success",
  "data": { "appliedCount": 4, "failedCount": 1,
            "results": [
              { "id": 42, "status": "APPLIED", "code": "SUCCESS", "message": "903호를 배정했습니다" },
              { "id": 43, "status": "APPLIED", "code": "SUCCESS", "message": "607호를 배정했습니다" },
              { "id": 44, "status": "APPLY_FAILED", "code": "I003", "message": "905호가 그사이 배정되었습니다." },
              { "id": 45, "status": "APPLIED", "code": "SUCCESS", "message": "204호를 배정했습니다" },
              { "id": 46, "status": "APPLIED", "code": "SUCCESS", "message": "1006호를 배정했습니다(STE 무상 업그레이드)" } ] } }
```

오류

| 상태 | 코드 | 이름 | 메시지 | 언제 |
| --- | --- | --- | --- | --- |
| 400 | C002 | INVALID_INPUT | 입력값이 올바르지 않습니다. | ids가 비었거나 100건 넘음(필드 `ids`, "한 번에 100건까지 승인할 수 있습니다") |

규칙

- 건마다 AP-06과 같은 트랜잭션을 따로 돌린다. 한 건이 실패해도 나머지는 계속한다. 묶음 승인은 없다(D-37)
- AP-06과 달리 호실이 그사이 찬 경우(I003)와 승인할 값 문제(I004, I006)도 APPLY_FAILED로 남긴다(AI-01 화면 규칙). 없는 id는 `results`에 code C003으로 넣는다
- 모두 실패해도 200이다. 화면이 appliedCount = 0이면 "적용하지 못했습니다. 각 행의 사유를 확인하십시오."(warn)
- 감사 로그: 건마다 AP-06과 같다

### AP-08 거절
`POST /api/proposals/reject` · 구현됨

- 화면: AI-P01 "거절"(AI-01 (4) 선택 거절, (14) 거절) · 권한: 관리자 · 담당: 이종규
- 근거: FR-AI0-02, FR-AI0-03, UC-22 2b, BR-14

요청 본문

| 이름 | 타입 | 필수 | 설명 |
| --- | --- | --- | --- |
| ids | long[] | 예 | 1~100건 |
| reason | string | 예 | GUEST_REQUEST_MISMATCH(게스트 요청과 다름), ROOM_STATUS(호실 상태 문제), MANUAL_ASSIGN(다른 호실로 직접 배정), OTHER(기타) |
| memo | string | reason = OTHER면 예 | 500자 이내 |

응답 data

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| rejectedCount | int | 토스트 "2건을 거절했습니다" |
| skipped | array | 거절하지 못한 건: id, status(이미 바뀐 상태), code(I001, I002, C003) |

```json
{ "code": "SUCCESS", "message": "success",
  "data": { "rejectedCount": 2, "skipped": [] } }
```

오류

| 상태 | 코드 | 이름 | 메시지 | 언제 |
| --- | --- | --- | --- | --- |
| 400 | C002 | INVALID_INPUT | 입력값이 올바르지 않습니다. | ids 비었거나 100건 넘음, reason 없음(필드 `reason`, "사유를 고르십시오"), OTHER인데 memo 없음(필드 `memo`, "기타 사유를 입력하십시오") |

규칙

- 건마다 만료 검사 → `UPDATE … SET status='REJECTED', reviewed_by, reviewed_at, apply_result = '거절: 게스트 요청과 다름 · 메모' WHERE id=:id AND status='PROPOSED'`. 0행이면 skipped에 넣고 계속한다
- 데이터는 바뀌지 않는다. 다시 실행하면 남은 자원으로 새로 계산한다(FR-AI0-03)
- 감사 로그: REJECT(AI_PROPOSAL), 건마다, 실행자 = 거절한 관리자, 사유 = 사유 이름과 메모(ERD audit_log.reason)

## 5.4 비서

### AP-09 비서 기록
`GET /api/assistant/messages` · 구현됨

- 화면: AI-02 열 때 (1) 기준 영업일, (2)(3) 이전 기록 · 권한: 관리자 · 담당: 이종규
- 근거: FR-AI3-01, FR-AI3-07, ERD spring_ai_chat_memory

요청 없음.

응답 data

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| businessDate | date | 기준 영업일("영업일 12.04 (금) 기준") |
| messages | array | 이 계정의 현재 영업일 대화. 오래된 순 |
| messages[].type | string | USER, ASSISTANT |
| messages[].content | string | USER는 가린 질문 원문, ASSISTANT는 요약 한 문장 |
| messages[].createdAt | datetime | |
| userName | string | 질문 기록에 보일 사용자 이름 |

```json
{ "code": "SUCCESS", "message": "success",
  "data": { "businessDate": "2026-12-04", "userName": "김지훈",
            "messages": [
              { "type": "USER", "content": "이번 주 OTA 예약 몇 건이고 매출은?", "createdAt": "2026-12-04T10:12:00+09:00" },
              { "type": "ASSISTANT", "content": "이번 주(11.30~12.06) StayLink 예약은 23건, 매출은 5,842,000원입니다.",
                "createdAt": "2026-12-04T10:12:06+09:00" } ] } }
```

규칙

- 대화 id는 `계정 id + 영업일`이다. 다른 영업일의 이 계정 대화는 읽을 때 지운다. 세션이 끝나면(로그아웃 CM-02, 세션 만료) 이 계정 대화를 모두 지운다(FR-AI3-07)
- 대화 기록에는 표와 제안 카드를 두지 않는다. 다시 열면 문장만 보인다. 제안은 승인함에서 본다
- SYSTEM·TOOL 메시지는 돌려주지 않는다

### AP-10 비서에게 보내기
`POST /api/assistant/messages` · 구현됨

- 화면: AI-02 (12) 보내기, (11) 입력창 · 권한: 관리자 · 담당: 이종규
- 근거: FR-AI3-01~07, FR-AP-03, FR-AP-06~08, FR-A9-01~03, BR-11, BR-12, UC-24, UC-25, D-37

요청 본문

| 이름 | 타입 | 필수 | 설명 |
| --- | --- | --- | --- |
| content | string | 예 | 1~2,000자. 서버가 앞뒤 공백을 지우고 전화번호·이메일 모양을 `[연락처]`로 바꾼 뒤 쓴다 |

응답 data

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| question | object | 질문 기록(2): content(가린 값), userName, createdAt |
| answer | object | 답 |
| answer.type | string | ANSWER(조회 결과), PROPOSAL(제안 등록), CLARIFY(되묻기), UNSUPPORTED(할 수 없음) |
| answer.summary | string | 한두 문장 결론(3), (7). PROPOSAL은 서버의 정형 문장, 나머지는 모델이 쓴 문장 |
| answer.count | int | 결과 건수(표를 만든 도구의 건수, PROPOSAL은 만든 제안 수). 없으면 null |
| answer.table | object | 결과 표(4). 없으면 null |
| table.columns | array | key, label, linkType(RESERVATION → RSV-03, ROOM → ROM-01, null) |
| table.rows | array | 최대 20행. 링크 칸은 reservationNo, roomNo 값 |
| table.totalCount | int | 전체 행 수 |
| table.moreCount | int | totalCount − 20. 0보다 크면 "외 N건" |
| answer.conditions | array | 쓴 조건(5): label, value. 회색 표시 |
| answer.links | array | 화면 링크(5)(7): label, path, query. 예: "예약 목록에서 보기" → `/reservations` + 같은 필터 |
| answer.proposals | array | 만든 제안(8)(9)(10). AP-04 행과 같은 모양. "승인함에서 열기"는 kind·batchId·id로 AI-01 화면 이동 |
| answer.createdAt | datetime | |

```json
{ "code": "SUCCESS", "message": "success",
  "data": {
    "question": { "content": "1005호 에어컨 고장이야, 내일까지 판매 막아줘", "userName": "김지훈",
                  "createdAt": "2026-12-04T13:01:40+09:00" },
    "answer": {
      "type": "PROPOSAL",
      "summary": "1005호 고장 처리를 제안으로 등록했습니다. 투숙객 객실 변경 제안 1건을 함께 등록했습니다.",
      "count": 2, "table": null,
      "conditions": [],
      "links": [{ "label": "승인함에서 보기", "path": "/proposals",
                  "query": { "kind": "OUT_OF_ORDER", "status": "PROPOSED" } }],
      "proposals": [
        { "id": 51, "kind": "OUT_OF_ORDER", "sourceFeature": "AI-3",
          "batchId": "e1a7c3d2-0b4f-4a9e-b6c8-3d5f7a9b1c22", "status": "PROPOSED", "selectable": true,
          "targetType": "ROOM", "targetId": 77, "targetBusinessDate": "2026-12-04",
          "reason": "에어컨 고장, 이틀 판매 중지 요청",
          "detail": { "roomId": 77, "roomNo": "1005", "roomTypeCode": "STE",
                      "startDate": "2026-12-04", "endDate": "2026-12-05", "resumeDate": "2026-12-06",
                      "outReason": "에어컨 고장", "affectedCount": 1,
                      "affectedReservations": [{ "reservationId": 118, "reservationNo": "R261202-0011",
                                                 "guestName": "SATO KEN", "status": "IN_HOUSE",
                                                 "roomMoveProposalId": 52 }],
                      "inventoryImpact": [{ "date": "2026-12-04", "roomTypeCode": "STE", "delta": -1 },
                                          { "date": "2026-12-05", "roomTypeCode": "STE", "delta": -1 }] },
          "modified": false, "applyResult": null, "requestedByName": "김지훈",
          "reviewedByName": null, "reviewedAt": null,
          "createdAt": "2026-12-04T13:02:00+09:00", "expiresAt": "2026-12-04T15:02:00+09:00" },
        { "id": 52, "kind": "ROOM_MOVE", "sourceFeature": "AI-3",
          "batchId": "e1a7c3d2-0b4f-4a9e-b6c8-3d5f7a9b1c22", "status": "PROPOSED", "selectable": true,
          "targetType": "RESERVATION", "targetId": 118, "targetBusinessDate": "2026-12-04",
          "reason": "1005호 고장으로 같은 타입 준비된 호실로 이동",
          "detail": { "reservationId": 118, "reservationNo": "R261202-0011", "guestName": "SATO KEN",
                      "reservationStatus": "IN_HOUSE", "fromRoomId": 77, "fromRoomNo": "1005",
                      "roomId": 78, "roomNo": "1006", "alternatives": [{ "roomId": 80, "roomNo": "1008" }],
                      "moveDate": "2026-12-04", "checkOutDate": "2026-12-06", "remainingNights": 2,
                      "cause": "OUT_OF_ORDER" },
          "modified": false, "applyResult": null, "requestedByName": "김지훈",
          "reviewedByName": null, "reviewedAt": null,
          "createdAt": "2026-12-04T13:02:00+09:00", "expiresAt": "2026-12-04T15:02:00+09:00" } ],
      "createdAt": "2026-12-04T13:02:00+09:00" } } }
```

조회 답(ANSWER)의 `answer` 예

```json
{ "type": "ANSWER", "summary": "이번 주(11.30~12.06) StayLink 예약은 23건, 매출은 5,842,000원입니다.", "count": 2,
  "table": { "columns": [{ "key": "source", "label": "출처", "linkType": null },
                         { "key": "reservationCount", "label": "예약 수", "linkType": null },
                         { "key": "revenue", "label": "매출(원)", "linkType": null }],
             "rows": [{ "source": "FRONT", "reservationCount": 31, "revenue": 7215000 },
                      { "source": "MOCK_OTA", "reservationCount": 23, "revenue": 5842000 }],
             "totalCount": 2, "moreCount": 0 },
  "conditions": [{ "label": "기간", "value": "2026-11-30 ~ 2026-12-06" }],
  "links": [{ "label": "예약 목록에서 보기", "path": "/reservations",
              "query": { "from": "2026-11-30", "to": "2026-12-06", "source": "MOCK_OTA" } }],
  "proposals": [], "createdAt": "2026-12-04T10:12:06+09:00" }
```

오류

| 상태 | 코드 | 이름 | 메시지 | 언제 |
| --- | --- | --- | --- | --- |
| 400 | C002 | INVALID_INPUT | 입력값이 올바르지 않습니다. | content 빔(필드 `content`, "질문을 입력하십시오"), 2,000자 넘음("2,000자 이내로 입력하십시오") |
| 503 | I011 | ASSISTANT_FAILED | 지금은 답을 드리기 어렵습니다. 잠시 후 다시 물어 주십시오. | 30초 넘음(남은 시간 3초 미만이면 부르지 않음), LLM 오류(1회 다시), 형식 오류 2번, 빈 답, 키 없음, 요청당 토큰 넘음(UC-24 2e-1) |
| 422 | I012 | TOOL_CALL_LIMIT | 한 번에 찾을 내용이 많습니다. 날짜나 조건을 좁혀 다시 물어 주십시오. | 한 질문에 도구 호출 5회를 넘으려 함(FR-AI3-06) |
| 503 | I013 | DAILY_CALL_LIMIT | 오늘 비서 사용 한도를 모두 썼습니다. 필요한 내용은 각 화면에서 확인하십시오. | 하루 호출 상한을 넘음. LLM을 부르지 않음(UC-24 2e-2) |

규칙

- 처리: 입력 가리기 → 대화 기록(AP-09의 대화 id)과 도구 목록(5.5)으로 LLM 호출 → 도구 실행(최대 5회) → 답 구성. 스트리밍 아님
- 앞 대화는 최근 것부터 1,500자까지만 보낸다(요청당 토큰 상한). 지시문에는 영업일 기준 오늘·어제·내일, 이번 주(월~일)·주말·지난주·다음 주, 이번 달·다음 달 날짜를 풀어 넣어 모델이 날짜를 계산하지 않게 한다
- 모델의 마지막 답은 정해진 JSON이다: `type`(ANSWER, CLARIFY, UNSUPPORTED), `summary`, `tableFrom`(표로 보일 도구 이름, 없으면 빈 문자열), `screen`(바로 가기 화면, 없으면 NONE). 서버가 `tableFrom` 도구의 결과로 표·건수·조건·링크를 붙인다. 이름이 맞지 않으면 표가 있는 마지막 결과를 쓴다. CLARIFY·UNSUPPORTED에는 표를 붙이지 않는다
- 제안 도구가 제안을 만들면 모델을 다시 부르지 않고 멈춘다. 답은 PROPOSAL, 요약은 서버의 정형 문장("903호 고장 처리를 제안으로 등록했습니다. 투숙객 객실 변경 제안 1건을 함께 등록했습니다.", "803호 객실 변경을 제안으로 등록했습니다.", "객실 배정 제안 12건을 승인함에 등록했습니다.", "청소 배정 제안 14건을 승인함에 등록했습니다.")이다
- 조회 도구는 바로 실행한다. 숫자는 도구 결과를 그대로 쓰고 LLM이 계산하지 않는다. 표는 도구 결과에서 서버가 만든다(FR-AI3-03)
- 변경 요청은 제안 도구로 제안만 만든다. 데이터는 바뀌지 않는다(BR-11, FR-AI3-04). 고장 처리 제안을 만들 때 그 기간에 배정된 예약마다 객실 변경 제안(ROOM_MOVE, cause OUT_OF_ORDER)을 같은 묶음으로 만든다. 옮길 호실이 없으면 그 예약은 summary에 "옮길 호실이 없습니다"로 알리고 고장 처리 제안만 만든다
- 맞는 도구가 없음(UC-24 3e-1), 바로 실행할 수 없는 변경(취소, 날짜 변경 등): UNSUPPORTED. 요약은 모델이 무엇을 할 수 없는지 질문에 맞게 쓰고, 서버가 모델이 고른 화면 링크를 붙인다(예: "어제 점유율과 ADR 통계는 조회할 수 없습니다." + "요금·재고에서 보기")
- 인자가 모호함(호실 번호 없음 등): CLARIFY로 되묻는다(UC-25 2e). 없는 호실·예약번호: 도구가 "1105호를 찾을 수 없습니다" 같은 문장을 돌려주고 제안을 만들지 않는다. 모델이 그 내용대로 알리거나 되묻는다(UC-25 3e)
- 결과에 개인정보를 넣지 않는다. 게스트는 ID로만(FR-A9-02). 표에도 이름·연락처를 넣지 않는다. 제안 카드의 guestName은 LLM에 보내지 않고 서버가 응답에만 붙인다
- 권한 밖 데이터(감사 로그, 계정)는 도구가 없다
- 대화 기록에는 가린 질문과 요약 문장만 저장한다. 실패(I011, I012, I013)한 질문은 저장하지 않는다
- 캐시: 키는 기능(AI-3) + 영업일 + 같은 대화의 앞 기록 + 가린 입력. 제안 도구를 부른 답은 캐시하지 않는다. 질문할 때마다 앞 기록이 늘어나므로 앞 기록이 같을 때(그날 첫 질문 등)만 맞는다. 실시간 데이터를 묻는 기능이라 의도한 동작이다. 캐시로 답하면 `ai_call_log`에 `cached = true`로 남긴다
- 감사 로그: 제안을 만들면 CREATE(AI_PROPOSAL), 실행자 AI. 질문 자체는 `ai_call_log`에만

## 5.5 비서 도구

LLM은 SQL을 만들지 않고 아래 도구만 부른다(FR-AI3-02). 도구는 `ai/assistant`의 `@Tool` 메서드다(FR-AP-07). 판매 쪽 읽기는 계약 ⑧ `SalesQueryContract`(WBS 4.2, D-28)로만 한다. 운영 데이터는 같은 담당의 운영 서비스를 바로 부른다(계약 없음). 도구가 부르는 메서드의 담당·이슈와 ⑧ 메서드별 규칙은 [11 AI 에이전트 설계서](../11_AI_에이전트_설계서.md) 4장, 5장.

| 도구 | 종류 | 입력 | 돌려주는 것(개인정보 없음) | 쓰는 계약·조회 | 결과 화면 링크 |
| --- | --- | --- | --- | --- | --- |
| searchReservations 예약 검색 | 조회 | from, to(도착일), statuses, roomTypeCode, source, guestId, reservationNo, revisitOnly | totalCount, countsComplete, 상태·출처별 건수, revisitCount, 행(reservationNo, guestId, roomTypeCode, 기간, status, source, totalAmount, stayCount) 최대 20행 | ⑧ `searchReservations`. 기간 없이 guestId만 주면 ⑤ `findByGuest`. stayCount는 ⑭ `countStays` | RSV-01 `/reservations` 같은 필터 |
| searchGuests 게스트 검색 | 조회 | name | totalCount, guestId, stayCount(재방문 수). 이름은 돌려주지 않음 | 운영 게스트 조회(GST-01과 같은 서비스), ⑭ `countStays` | 없음 |
| findFrontList 오늘 도착·출발·투숙 목록 | 조회 | tab(ARRIVAL, DEPARTURE, IN_HOUSE), unassignedOnly | totalCount, matchedCount, 미리 센 건수(체크인·미배정·퇴실 여부), 행(reservationNo, guestId, roomTypeCode, roomNo, eta, status, visitCount, balance, amountDue, checkOutDate) | 운영 프론트 조회(FRT-01과 같은 서비스) | FRT-01 `/front?tab=` |
| findAvailability 기간별 가용성 | 조회 | from, to(숙박일, 최대 14일) | 타입별 최소 남은 수, 날짜가 빠진 타입, 행(date, roomTypeCode, totalRooms, soldRooms, availableRooms = 프론트 남은 수) | ⑧ `findAvailability` | SAL-01 `/inventory` |
| findChannelSales 채널별 예약 수·매출 | 조회 | from, to(도착일) | totalCount, totalRevenue, 출처별 reservationCount, revenue | ⑧ `findChannelSales` | RSV-01 `/reservations` 같은 기간 |
| findStopSells 판매 중지 현황 | 조회 | from, to(숙박일) | totalCount, 타입별 건수, 행(date, roomTypeCode) | ⑧ `findStopSells` | SAL-01 `/inventory` |
| findOpenOverbookings 오버부킹 목록 | 조회 | 없음 | totalCount, totalOverCount, 행(caseId, date, roomTypeCode, overCount) | ⑧ `findOpenOverbookings` | 없음 |
| findRoomStatus 호실 청소 상태 | 조회 | floor, roomTypeCode, hkStatus | totalCount, 청소 상태별 건수, 지금 고장 수, 투숙 수, 행(roomNo, floor, roomTypeCode, hkStatus, outOfOrder, occupied) | 운영 호실 조회(ROM-01과 같은 서비스) | ROM-01 `/rooms/status` |
| findHousekeepingProgress 청소 진행률 | 조회 | 없음(영업일) | 전체·남음·미배정·배정·진행 중·완료(건너뜀 포함) 수, 담당자별(직원 이름, 작업 수, 남은 수) | 운영 하우스키핑 조회(ROM-02와 같은 서비스) | ROM-02 `/housekeeping/tasks` |
| findDailyStats 점유율·ADR·RevPAR | 조회 | from, to | businessDate, roomsSold, availableRooms, occupancy, adr, revpar, roomRevenue, penaltyRevenue | 운영 일 마감 기록의 통계 컬럼(night_audit_run, NA-02와 같은 데이터). 아직 없음(#33 이후) | NA-01 |
| proposeRoomAssignments 객실 자동 배정 실행 | 제안 생성 | 없음(영업일) | createdCount, upgradeCount, unassignableCount | AP-01과 같은 서비스(⑦, ⑧) | AI-01 화면 객실 배정 탭 |
| proposeHousekeepingAssignments 청소 자동 배정 실행 | 제안 생성 | 없음(영업일) | createdCount, assigneeCount | AP-02와 같은 서비스 | AI-01 화면 청소 배정 탭 |
| proposeRoomMove 객실 변경 | 제안 생성 | reservationNo 또는 roomNo, toRoomNo(선택) | proposalId | 예약번호로 찾기 ⑧ `searchReservations(reservationNo)`, 운영 배정·호실 조회, 후보 `RoomCandidateService` | AI-01 화면 객실 변경 탭 |
| proposeOutOfOrder 호실 고장 처리 | 제안 생성 | roomNo, startDate, endDate, reason(200자 이내) | outOfOrderProposalId, 묶인 roomMoveProposalIds, 옮길 호실이 없는 예약번호 | 운영 고장 영향 조회(ROM-P01 `GET /api/rooms/{id}/out-of-order/impact`과 같은 서비스) | AI-01 화면 고장 처리 탭 |

- 기간은 최대 1년(가용성은 14일), ⑧ 결과는 최대 100건이고 전체 건수 `totalCount`를 함께 준다(FR-A9-03). 모델에는 행을 20행까지만 주고 건수는 미리 센 값을 준다. "몇 건"은 `totalCount`로 답한다. 100건을 넘으면 `countsComplete = false`다. ⑧이 S008 RANGE_TOO_LARGE로 거부하면 도구가 LLM에 "기간을 줄이십시오"를 돌려주고, LLM이 질문을 좁혀 달라고 답한다
- 도구 호출은 질문당 5회까지다. 6번째 호출 요청이 오면 멈추고 I012
- 이름으로 찾는 질문은 searchGuests가 서버에서 찾고 ID만 돌려준다. 직원이 친 이름 자체는 거르지 못한다(1차 알려진 한계, FR-AI3-07)
- 도구 입력이 잘못되면(날짜 형식, 허용하지 않는 값, 없는 호실 등) 도구가 고칠 방법을 적은 문장을 모델에 돌려주고, 모델이 그 내용대로 다시 묻거나 안내한다(#39)
