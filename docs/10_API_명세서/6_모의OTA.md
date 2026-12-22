[목차](README.md)

# 6. 모의 OTA API (OT)

담당: 정기주. 모듈 `mock-ota`(포트 8081, DB 스키마 `ota`), 패키지 `com.ssafy.mockota` 아래 `search`, `booking`, `notif`, `console`. 화면은 `ota-frontend`.

## 6.0 StayLink 공통

- 기본 주소 `/api`. PMS가 보내는 CONTENT_UPSERT·ARI_UPDATE를 받는 `/api/channel/**`는 3장에 있다
- 응답은 PMS와 같은 `{ code, message, data }`(0.2). 상태 코드는 0.3을 따른다
- 로그인이 없다. 게스트 화면과 데모 콘솔 모두 시연자가 쓰고, 모든 API의 권한 칸은 "로그인 없음"이다(F-18)
- 오류 코드: 업무 오류는 `StayLinkErrorCode`의 L001~. 입력 오류·대상 없음·서버 오류·버전 충돌은 PMS와 같은 C001~C004를 쓰되, `message`는 StayLink 화면 말투(해요체)로 보낸다(04 "모의 OTA 화면")
- 값 형식은 0.5를 따른다. 날짜를 "12.14 (월)"로, 금액을 "312,000원"으로 바꾸는 것은 화면이 한다(FR-A5-01)
- "오늘"은 StayLink 서버의 서울 날짜·시각이다. StayLink는 PMS 영업일을 모른다
- 경로 키: 예약은 숫자 id 대신 StayLink 예약번호(`SL-88213455`), 상품은 상품 코드(`HSD-DLX-NR`)를 쓴다. 둘 다 바뀌지 않는 유일 값이고 손님 화면 주소에 그대로 나온다(0.1의 예외)
- 게스트 화면 응답에는 전화번호·이메일을 싣지 않는다. 데모 콘솔의 메시지 내용 보기(OT-12)만 PMS로 보낸 본문을 그대로 보인다
- PMS 감사 로그(BR-14) 대상이 아니다. 예약·변경·취소 기록은 PMS가 RESERVATION_NOTIF를 받을 때 남긴다
- 수수료율(`ota.commission-rate`, 0.15), 임시 이메일 도메인(`ota.guest.temp-email-domain`, `guest.staylink.test`), 호텔 코드·이름(`ota.hotel.code` HSD, `ota.hotel.name` 호텔 싸피), PMS 주소(`ota.pms-base-url`)와 서명 키(`ota.pms.signing-key`)는 application.yml 설정값이다
- 데모 콘솔 설정(OT-09, OT-10)은 서버 메모리에 둔다. 다시 시작하면 기본값으로 돌아간다

예약 상태(`ota.booking.status`)

| 코드 | 이름 | 뜻 |
| --- | --- | --- |
| CONFIRMED | 확정 | 예약·변경 직후. 변경·취소할 수 있음 |
| CANCELLED | 취소됨 | 끝 상태 |

## 6.1 숙소 검색

### OT-01 숙소 검색
`GET /api/search` · 2차

- 화면: OTA-01 · 권한: 로그인 없음 · 담당: 정기주
- 근거: FR-A5-01, FR-A5-02, FR-A5-06, D-34, D-35, UC-06 1~2

요청 쿼리

| 이름 | 타입 | 필수 | 설명 |
| --- | --- | --- | --- |
| checkIn | date | 예 | 오늘~오늘 + 365일 |
| checkOut | date | 예 | checkIn보다 뒤, checkIn + 30박 이내, 오늘 + 365일 이내 |
| adults | int | 예 | 1~4 |
| children | int | 아니오 | 기본 0. adults + children ≤ 4 |

응답 data

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| hotelCode | string | 설정값 HSD |
| hotelName | string | 설정값 "호텔 싸피" |
| checkIn, checkOut | date | 요청 값 |
| nights | int | 박 수 |
| adults, children | int | 요청 값 |
| rooms | array | 객실 타입별 묶음. 타입 코드의 시드 순서(STD, SUP, DLX, STE) |
| rooms[].roomTypeCode | string | 상품 코드 가운데 마디(`HSD-DLX-NR` → DLX) |
| rooms[].roomName | string | `product.name`의 " · " 앞부분("디럭스") |
| rooms[].bookable | boolean | 묶음 안에 예약할 수 있는 상품이 하나라도 있음. false면 객실 이름까지 회색 |
| rooms[].products | array | 요금제별 행. FLEX, NR 순 |
| products[].productCode | string | `ota.product.code` |
| products[].name | string | `ota.product.name`("디럭스 · 환불 불가") |
| products[].ratePlanName | string | `product.name`의 " · " 뒷부분 |
| products[].maxOccupancy | int | `ota.product.max_occupancy` |
| products[].cancelPolicy | string | FREE_CANCEL, NON_REFUNDABLE |
| products[].freeCancelDays | int | 무료 취소 일수. 환불 불가면 null |
| products[].freeCancelUntil | datetime | (checkIn − freeCancelDays)일 23:59 서울 시각. 환불 불가면 null. 화면 "12.11 (금) 23:59까지" |
| products[].remaining | int | 숙박 기간 각 날짜 `ari.available` 중 가장 작은 값(0 미만은 0). 1 이하면 "이 가격 1실 남음" |
| products[].nightlyRates | array | `{ stayDate, rate }`. 각 날짜의 `ari.rate`(수수료 포함, 손님이 내는 금액) |
| products[].totalAmount | long | nightlyRates 합계 |
| products[].minStay | int | 도착일(checkIn) 행의 `ari.min_stay`(D-34) |
| products[].minStayMet | boolean | nights ≥ minStay |
| products[].closedDates | array | `{ date, reason }`. reason: SOLD_OUT(available ≤ 0), STOP_SELL(`ari.stop_sell`), NO_RATE(그 날짜 ari 행 없음) |
| products[].bookable | boolean | closedDates가 비고 minStayMet. "선택" 버튼 활성 조건 |

```json
{ "code": "SUCCESS", "message": "success",
  "data": {
    "hotelCode": "HSD", "hotelName": "호텔 싸피",
    "checkIn": "2026-12-14", "checkOut": "2026-12-16", "nights": 2, "adults": 2, "children": 0,
    "rooms": [
      { "roomTypeCode": "STD", "roomName": "스탠다드", "bookable": true,
        "products": [
          { "productCode": "HSD-STD-FLEX", "name": "스탠다드 · 무료 취소", "ratePlanName": "무료 취소",
            "maxOccupancy": 2, "cancelPolicy": "FREE_CANCEL", "freeCancelDays": 3,
            "freeCancelUntil": "2026-12-11T23:59:00+09:00", "remaining": 6,
            "nightlyRates": [{ "stayDate": "2026-12-14", "rate": 119000 }, { "stayDate": "2026-12-15", "rate": 119000 }],
            "totalAmount": 238000, "minStay": 1, "minStayMet": true, "closedDates": [], "bookable": true },
          { "productCode": "HSD-STD-NR", "name": "스탠다드 · 환불 불가", "ratePlanName": "환불 불가",
            "maxOccupancy": 2, "cancelPolicy": "NON_REFUNDABLE", "freeCancelDays": null,
            "freeCancelUntil": null, "remaining": 0,
            "nightlyRates": [{ "stayDate": "2026-12-14", "rate": 107000 }, { "stayDate": "2026-12-15", "rate": 107000 }],
            "totalAmount": 214000, "minStay": 1, "minStayMet": true,
            "closedDates": [{ "date": "2026-12-15", "reason": "SOLD_OUT" }], "bookable": false } ] },
      { "roomTypeCode": "DLX", "roomName": "디럭스", "bookable": true,
        "products": [
          { "productCode": "HSD-DLX-FLEX", "name": "디럭스 · 무료 취소", "ratePlanName": "무료 취소",
            "maxOccupancy": 3, "cancelPolicy": "FREE_CANCEL", "freeCancelDays": 3,
            "freeCancelUntil": "2026-12-11T23:59:00+09:00", "remaining": 3,
            "nightlyRates": [{ "stayDate": "2026-12-14", "rate": 173000 }, { "stayDate": "2026-12-15", "rate": 173000 }],
            "totalAmount": 346000, "minStay": 1, "minStayMet": true, "closedDates": [], "bookable": true },
          { "productCode": "HSD-DLX-NR", "name": "디럭스 · 환불 불가", "ratePlanName": "환불 불가",
            "maxOccupancy": 3, "cancelPolicy": "NON_REFUNDABLE", "freeCancelDays": null,
            "freeCancelUntil": null, "remaining": 1,
            "nightlyRates": [{ "stayDate": "2026-12-14", "rate": 156000 }, { "stayDate": "2026-12-15", "rate": 156000 }],
            "totalAmount": 312000, "minStay": 1, "minStayMet": true, "closedDates": [], "bookable": true } ] } ] } }
```

오류

| 상태 | 코드 | 이름 | 메시지 | 언제 |
| --- | --- | --- | --- | --- |
| 400 | C002 | INVALID_INPUT | 입력값을 확인해 주세요. | 날짜·인원 범위 밖(필드 목록) |

규칙

- 활성(`product.active = true`) 상품만 싣는다(FR-A5-02, FR-A5-06). 인원(adults + children)이 maxOccupancy보다 많은 상품은 뺀다. 상품이 모두 빠진 타입은 rooms에 넣지 않는다
- 읽기만 한다. 잠그지 않는다. 남은 수는 StayLink가 받은 ARI(PMS의 OTA 남은 수, BR-03)에 StayLink 예약 차감을 더한 값이다
- 데모 콘솔의 "재고 검사 끄기"는 검색 결과를 바꾸지 않는다(남은 수 0이면 그대로 예약 마감 표시)
- 화면 표시: closedDates의 첫 날짜로 "12.15 (화) 예약 마감", minStayMet = false면 "{minStay}박 이상 예약할 수 있어요"

## 6.2 예약

### OT-02 예약하기
`POST /api/bookings` · 구현됨

- 화면: OTA-01 (16) 결제하기 · 권한: 로그인 없음 · 담당: 정기주
- 근거: FR-A5-01, FR-A5-03, FR-A5-07, FR-A5-08, BR-04, D-30, D-35, UC-06 3~5

요청 본문

| 이름 | 타입 | 필수 | 설명 |
| --- | --- | --- | --- |
| productCode | string | 예 | OT-01의 productCode |
| checkIn | date | 예 | OT-01과 같은 범위 |
| checkOut | date | 예 | OT-01과 같은 범위 |
| adults | int | 예 | 1~4. 벗어나면 "성인은 1명에서 4명까지 입력할 수 있어요." |
| children | int | 아니오 | 0~3, 기본 0. 벗어나면 "아동은 0명에서 3명까지 입력할 수 있어요." |
| guestName | string | 예 | 100자 이내. 비면 "이름을 입력해 주세요." |
| phone | string | 예 | 휴대폰 번호. 숫자·하이픈·공백만, 숫자만 남겨 `01[016789]` + 7~8자리. 비면 "휴대폰 번호를 입력해 주세요.", 형식 오류면 "휴대폰 번호를 확인해 주세요." |
| email | string | emailHidden이 false면 예 | 100자 이내 이메일 형식. 비면 "이메일을 입력해 주세요", 형식 오류면 "이메일을 확인해 주세요". emailHidden이 true면 무시 |
| emailHidden | boolean | 아니오 | 기본 false. "이메일 비공개" |
| nationality | string | 아니오 | ISO 3166-1 두 글자(`KR`). 형식 오류면 "국적은 KR처럼 영문 두 글자로 입력해 주세요." |
| eta | time | 아니오 | 도착 예정 시각 `HH:mm` |
| specialRequest | string | 아니오 | 200자 이내 |

응답 data: OT-03과 같다(`revision` 1)

```json
{ "code": "SUCCESS", "message": "success",
  "data": {
    "otaReservationNo": "SL-88213455", "revision": 1, "status": "CONFIRMED",
    "productCode": "HSD-DLX-NR", "productName": "디럭스 · 환불 불가",
    "cancelPolicy": "NON_REFUNDABLE", "freeCancelDays": null, "freeCancelUntil": null,
    "checkIn": "2026-12-14", "checkOut": "2026-12-16", "nights": 2, "adults": 2, "children": 0,
    "guestName": "이서연", "emailHidden": true, "nationality": "KR", "eta": "16:00",
    "specialRequest": "높은 층이면 좋겠어요",
    "nightlyAmounts": [{ "stayDate": "2026-12-14", "amount": 156000 }, { "stayDate": "2026-12-15", "amount": 156000 }],
    "totalAmount": 312000, "commissionAmount": 46800,
    "createdAt": "2026-12-14T10:21:04+09:00", "updatedAt": "2026-12-14T10:21:04+09:00",
    "cancelledAt": null, "cancelReason": null } }
```

오류

| 상태 | 코드 | 이름 | 메시지 | 언제 |
| --- | --- | --- | --- | --- |
| 400 | C002 | INVALID_INPUT | 입력값을 확인해 주세요. | 필수 값 빔, 형식 오류(필드 목록. 필드 메시지는 요청 표) |
| 404 | C003 | NOT_FOUND | 객실을 찾을 수 없어요. | 없는 상품 코드 |
| 422 | L004 | PRODUCT_NOT_ON_SALE | 지금은 예약할 수 없는 객실이에요. | 비활성 상품 |
| 422 | L005 | TOO_MANY_GUESTS | 이 객실은 최대 3명까지 묵을 수 있어요. | 인원 > maxOccupancy |
| 422 | L003 | MIN_STAY_NOT_MET | 2박 이상 예약할 수 있어요 | 박 수 < 도착일 min_stay. 상세 `{ "minStay": 2 }` |
| 422 | L001 | SOLD_OUT | 방금 마감됐어요. 다른 객실을 골라 주세요. | 잠근 뒤 본 남은 수가 0이거나 판매 중지·요금 없음인 날이 있음. 상세 `{ "dates": ["2026-12-15"] }`. 화면은 OT-01을 다시 부름 |

규칙

- 한 트랜잭션: ① 그 상품의 숙박 기간 `ota.ari` 행을 날짜 순으로 `FOR UPDATE` ② 모든 날짜에 행이 있고 `stop_sell = false`, `available ≥ 1`인지 확인(콘솔 `inventoryCheckDisabled`면 available 확인만 건너뜀, FR-A5-07) ③ 각 날짜 `available − 1`(0 아래로는 내리지 않음) ④ `ota.booking` 저장(revision 1, CONFIRMED) ⑤ `ota.booking_night`에 그 시점 `ari.rate`를 박별 금액으로 저장 ⑥ `total_amount` = 박별 합계, `commission_amount` = round(총액 × 0.15, 원 단위 반올림)(FR-A5-08) ⑦ `ota.outbound_message`에 RESERVATION_NOTIF(신규) 한 행(6.3)
- 줄이는 것은 그 상품의 남은 수뿐이다. 타입 전체 재고는 PMS의 다음 ARI_UPDATE가 맞춘다(FR-A5-07)
- 예약번호: `SL-` + 8자리 숫자 무작위. UNIQUE 충돌이면 다시 만든다
- 이메일 비공개면 `email` = `sl-{8자리 숫자}@guest.staylink.test`(예약번호에서 만듦), `email_hidden` = true. PMS는 이 도메인이면 "OTA 임시 이메일"로 보고 매칭 근거로 쓰지 않는다(D-30, D-41)
- 전화번호는 입력한 그대로 저장해 보낸다. 정규화(`+8210…`)는 PMS가 한다(D-30)
- PMS로 보내는 것은 커밋 뒤 전송 작업자가 한다(6.3). PMS 응답은 게스트 화면에 영향이 없다(UC-06 5e). 응답이 오면 화면은 OTA-02로 간다
- 요청 키(Idempotency-Key)는 받지 않는다. 결제하기 버튼의 loading으로 두 번 누름을 막는다

### OT-03 예약 조회
`GET /api/bookings/{otaReservationNo}` · 구현됨

- 화면: OTA-02, OTA-P01 열 때, OTA-P02 열 때 · 권한: 로그인 없음 · 담당: 정기주
- 근거: FR-A5-01, UC-06 4

응답 data

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| otaReservationNo | string | `booking.ota_reservation_no` |
| revision | int | 예약 버전. 변경·취소 요청에 그대로 보낸다 |
| status | string | CONFIRMED, CANCELLED |
| productCode | string | |
| productName | string | `product.name`. 화면 "디럭스 · 환불 불가" |
| cancelPolicy | string | FREE_CANCEL, NON_REFUNDABLE(`product.cancel_policy`) |
| freeCancelDays | int | |
| freeCancelUntil | datetime | OT-01과 같은 계산 |
| checkIn, checkOut | date | |
| nights | int | checkOut − checkIn |
| adults, children | int | |
| guestName | string | |
| emailHidden | boolean | |
| nationality | string | |
| eta | time | |
| specialRequest | string | |
| nightlyAmounts | array | `{ stayDate, amount }`(`booking_night`) |
| totalAmount | long | 손님이 낸 금액(수수료 포함). 화면 "결제 312,000원" |
| commissionAmount | long | 수수료 |
| createdAt, updatedAt | datetime | |
| cancelledAt | datetime | 취소 때만 |
| cancelReason | string | GUEST_REQUEST, HOTEL_FAULT. 취소 때만 |

예시: OT-02 응답과 같은 모양

오류: 404 C003 "예약을 찾을 수 없어요." 없는 예약번호

### OT-04 예약 내역
`GET /api/bookings` · 2차

- 화면: OTA-03 · 권한: 로그인 없음 · 담당: 정기주
- 근거: FR-A5-05, D-19, F-16, F-18

요청 쿼리: `page`, `size`(0.6)

응답 data: 페이지(0.6). `content` 행은 생성 시각 최신 순. 로그인이 없으므로 모든 예약을 보인다

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| otaReservationNo | string | |
| revision | int | |
| status | string | CONFIRMED → "확정", CANCELLED → "취소됨" |
| productCode | string | |
| productName | string | 화면 "디럭스 · 환불 불가" |
| checkIn, checkOut | date | 화면 "12.14 – 12.16" |
| nights | int | |
| totalAmount | long | |
| createdAt | datetime | |

```json
{ "code": "SUCCESS", "message": "success",
  "data": {
    "content": [
      { "otaReservationNo": "SL-88213455", "revision": 1, "status": "CONFIRMED",
        "productCode": "HSD-DLX-NR", "productName": "디럭스 · 환불 불가",
        "checkIn": "2026-12-14", "checkOut": "2026-12-16", "nights": 2, "totalAmount": 312000,
        "createdAt": "2026-12-14T10:21:04+09:00" },
      { "otaReservationNo": "SL-88213301", "revision": 2, "status": "CANCELLED",
        "productCode": "HSD-STD-FLEX", "productName": "스탠다드 · 무료 취소",
        "checkIn": "2026-12-04", "checkOut": "2026-12-05", "nights": 1, "totalAmount": 119000,
        "createdAt": "2026-12-01T19:40:12+09:00" } ],
    "page": 0, "size": 50, "totalElements": 2, "totalPages": 1 } }
```

규칙: "변경"·"취소" 버튼은 status가 CONFIRMED이고 checkOut이 오늘보다 뒤일 때만 보인다

### OT-05 변경 금액 계산
`GET /api/bookings/{otaReservationNo}/change-quote` · 2차

- 화면: OTA-P01 (1) 일정·인원 변경 · 권한: 로그인 없음 · 담당: 정기주
- 근거: FR-A5-08, D-34, D-35

요청 쿼리

| 이름 | 타입 | 필수 | 설명 |
| --- | --- | --- | --- |
| checkIn | date | 예 | 오늘~오늘 + 365일 |
| checkOut | date | 예 | checkIn보다 뒤, 30박 이내 |
| adults | int | 예 | 1~4 |
| children | int | 아니오 | 기본 0 |

응답 data

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| checkIn, checkOut | date | 요청 값 |
| nights | int | |
| nightlyAmounts | array | `{ stayDate, amount }`. 새 기간 모든 날짜를 지금 `ari.rate`로 |
| totalAmount | long | 변경 후 금액. 화면 "468,000원" |
| difference | long | totalAmount − 지금 예약 총액. 화면 "(+156,000원)" |
| commissionAmount | long | round(totalAmount × 0.15) |
| minStay | int | 새 도착일의 min_stay |
| minStayMet | boolean | |
| closedDates | array | `{ date, reason }`. 새로 늘어나는 날짜만 본다(이미 이 예약이 잡은 날짜는 빼고). reason은 OT-01과 같음 |
| changeable | boolean | closedDates가 비고 minStayMet이고 바뀐 값이 있음 |

```json
{ "code": "SUCCESS", "message": "success",
  "data": { "checkIn": "2026-12-14", "checkOut": "2026-12-17", "nights": 3,
            "nightlyAmounts": [{ "stayDate": "2026-12-14", "amount": 156000 },
                               { "stayDate": "2026-12-15", "amount": 156000 },
                               { "stayDate": "2026-12-16", "amount": 156000 }],
            "totalAmount": 468000, "difference": 156000, "commissionAmount": 70200,
            "minStay": 1, "minStayMet": true, "closedDates": [], "changeable": true } }
```

오류

| 상태 | 코드 | 이름 | 메시지 | 언제 |
| --- | --- | --- | --- | --- |
| 400 | C002 | INVALID_INPUT | 입력값을 확인해 주세요. | 날짜·인원 범위 밖 |
| 404 | C003 | NOT_FOUND | 예약을 찾을 수 없어요. | |
| 422 | L005 | TOO_MANY_GUESTS | 이 객실은 최대 3명까지 묵을 수 있어요. | |

규칙: 읽기만 한다. 화면 표시: closedDates가 있으면 "그 날짜는 예약이 마감됐어요", minStayMet = false면 "{minStay}박 이상 예약할 수 있어요"

### OT-06 예약 변경
`PUT /api/bookings/{otaReservationNo}` · 2차

- 화면: OTA-P01 (3) 변경하기 (OTA-03, OTA-04에서 엶) · 권한: 로그인 없음 · 담당: 정기주
- 근거: FR-A5-05, FR-A5-08, D-19, D-35, UC-08 1, 1a

요청 본문

| 이름 | 타입 | 필수 | 설명 |
| --- | --- | --- | --- |
| checkIn | date | 예 | OT-05와 같은 범위 |
| checkOut | date | 예 | |
| adults | int | 예 | |
| children | int | 아니오 | 기본 0 |
| revision | int | 예 | OT-03에서 받은 값 |

상품(타입·요금제)과 게스트 정보는 바꾸지 않는다.

응답 data: OT-03과 같음(revision + 1)

```json
{ "code": "SUCCESS", "message": "success",
  "data": { "otaReservationNo": "SL-88213455", "revision": 2, "status": "CONFIRMED",
            "productCode": "HSD-DLX-NR", "productName": "디럭스 · 환불 불가",
            "cancelPolicy": "NON_REFUNDABLE", "freeCancelDays": null, "freeCancelUntil": null,
            "checkIn": "2026-12-14", "checkOut": "2026-12-17", "nights": 3, "adults": 2, "children": 0,
            "guestName": "이서연", "emailHidden": true, "nationality": "KR", "eta": "16:00",
            "specialRequest": "높은 층이면 좋겠어요",
            "nightlyAmounts": [{ "stayDate": "2026-12-14", "amount": 156000 },
                               { "stayDate": "2026-12-15", "amount": 156000 },
                               { "stayDate": "2026-12-16", "amount": 156000 }],
            "totalAmount": 468000, "commissionAmount": 70200,
            "createdAt": "2026-12-14T10:21:04+09:00", "updatedAt": "2026-12-14T10:35:40+09:00",
            "cancelledAt": null, "cancelReason": null } }
```

오류

| 상태 | 코드 | 이름 | 메시지 | 언제 |
| --- | --- | --- | --- | --- |
| 400 | C002 | INVALID_INPUT | 입력값을 확인해 주세요. | |
| 404 | C003 | NOT_FOUND | 예약을 찾을 수 없어요. | |
| 409 | C004 | STALE_VERSION | 그사이 예약이 바뀌었어요. 다시 불러와 주세요. | revision이 다름 |
| 409 | L006 | BOOKING_CANCELLED | 이미 취소된 예약이에요. | status = CANCELLED |
| 422 | L011 | STAY_ENDED | 이미 끝난 숙박은 바꿀 수 없어요. | 지금 checkOut ≤ 오늘 |
| 422 | L010 | NOTHING_CHANGED | 바뀐 내용이 없어요. | 날짜·인원이 모두 같음 |
| 422 | L005 | TOO_MANY_GUESTS | 이 객실은 최대 3명까지 묵을 수 있어요. | |
| 422 | L003 | MIN_STAY_NOT_MET | 2박 이상 예약할 수 있어요 | 새 도착일 기준. 상세 `{ "minStay": 2 }` |
| 422 | L002 | DATES_CLOSED | 그 날짜는 예약이 마감됐어요 | 늘어나는 날짜 중 남은 수 0·판매 중지·요금 없음. 상세 `{ "dates": ["2026-12-16"] }` |

규칙

- 한 트랜잭션: ① booking 행 `FOR UPDATE`, revision 비교 ② 옛 기간과 새 기간의 ari 행을 날짜 순으로 잠금 ③ 빠지는 날짜는 available + 1, 늘어나는 날짜는 확인(OT-02 ②와 같음, 콘솔 설정 따름) 후 − 1 ④ booking_night를 지우고 새 기간 모든 날짜를 지금 `ari.rate`로 다시 채움(FR-A5-08) ⑤ 총액·수수료 다시 계산 ⑥ revision + 1, updated_at ⑦ RESERVATION_NOTIF(변경) 한 행(6.3)
- 이미 지난 checkIn(투숙 중)도 바꿀 수 있다. PMS가 받아서 보류("확인 필요")로 둔다(FR-A6-05, D-54)
- 손님 화면과 데모 콘솔이 같은 API를 쓴다. 콘솔에서 바꾸는 것은 호텔이 OTA에 요청한 처리를 대신하는 것이다(D-19)
- 성공하면 화면은 토스트 "예약을 바꿨어요" 뒤 OT-04를 다시 부른다

### OT-07 취소 환불액 계산
`GET /api/bookings/{otaReservationNo}/cancel-quote` · 2차

- 화면: OTA-P02 열 때, (3) 취소 사유 바꿀 때 · 권한: 로그인 없음 · 담당: 정기주
- 근거: BR-17 ②③④, FR-A5-05, D-49

요청 쿼리

| 이름 | 타입 | 필수 | 설명 |
| --- | --- | --- | --- |
| reason | string | 아니오 | GUEST_REQUEST(기본), HOTEL_FAULT |

응답 data

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| reason | string | 요청 값 |
| totalAmount | long | 예약 총액 |
| refundAmount | long | 환불 예정. 아래 계산 |
| penaltyAmount | long | totalAmount − refundAmount |
| refundRule | string | FULL_HOTEL_FAULT, FULL_FREE_CANCEL, FIRST_NIGHT_DEDUCTED, NON_REFUNDABLE. 화면 문구 "(환불 불가 요금)" 등 |
| freeCancelUntil | datetime | 무료 취소 요금제만 |

환불 계산(지금 = StayLink 서버 시각)

| 조건 | refundAmount | refundRule |
| --- | --- | --- |
| reason = HOTEL_FAULT | totalAmount | FULL_HOTEL_FAULT |
| 무료 취소, 지금 ≤ freeCancelUntil | totalAmount | FULL_FREE_CANCEL |
| 무료 취소, 기한 지남 | totalAmount − 첫 박 금액(`booking_night` 첫 날짜) | FIRST_NIGHT_DEDUCTED |
| 환불 불가 | 0 | NON_REFUNDABLE |

```json
{ "code": "SUCCESS", "message": "success",
  "data": { "reason": "GUEST_REQUEST", "totalAmount": 468000, "refundAmount": 0,
            "penaltyAmount": 468000, "refundRule": "NON_REFUNDABLE", "freeCancelUntil": null } }
```

오류: 404 C003 "예약을 찾을 수 없어요.", 409 L006 "이미 취소된 예약이에요."

규칙: 읽기만 한다. 금액은 손님 안내용이다. PMS는 통보를 받아 자기 규칙(BR-17)으로 위약금·환불을 기록한다

### OT-08 예약 취소
`POST /api/bookings/{otaReservationNo}/cancel` · 구현됨

- 화면: OTA-P02 (2) 예약 취소 (OTA-03, OTA-04에서 엶) · 권한: 로그인 없음 · 담당: 정기주
- 근거: FR-A5-05, BR-17, D-19, D-49, UC-08 1, 1a

요청 본문

| 이름 | 타입 | 필수 | 설명 |
| --- | --- | --- | --- |
| reason | string | 아니오 | GUEST_REQUEST(기본), HOTEL_FAULT. 손님 화면(OTA-03에서 열 때)은 보내지 않고, 데모 콘솔에서 열 때만 고른다 |
| revision | int | 예 | OT-03에서 받은 값 |

응답 data: OT-03과 같음(status CANCELLED, revision + 1, cancelledAt, cancelReason)

```json
{ "code": "SUCCESS", "message": "success",
  "data": { "otaReservationNo": "SL-88213455", "revision": 3, "status": "CANCELLED",
            "productCode": "HSD-DLX-NR", "productName": "디럭스 · 환불 불가",
            "cancelPolicy": "NON_REFUNDABLE", "freeCancelDays": null, "freeCancelUntil": null,
            "checkIn": "2026-12-14", "checkOut": "2026-12-17", "nights": 3, "adults": 2, "children": 0,
            "guestName": "이서연", "emailHidden": true, "nationality": "KR", "eta": "16:00",
            "specialRequest": "높은 층이면 좋겠어요",
            "nightlyAmounts": [{ "stayDate": "2026-12-14", "amount": 156000 },
                               { "stayDate": "2026-12-15", "amount": 156000 },
                               { "stayDate": "2026-12-16", "amount": 156000 }],
            "totalAmount": 468000, "commissionAmount": 70200,
            "createdAt": "2026-12-14T10:21:04+09:00", "updatedAt": "2026-12-14T11:02:13+09:00",
            "cancelledAt": "2026-12-14T11:02:13+09:00", "cancelReason": "HOTEL_FAULT" } }
```

오류

| 상태 | 코드 | 이름 | 메시지 | 언제 |
| --- | --- | --- | --- | --- |
| 400 | C002 | INVALID_INPUT | 입력값을 확인해 주세요. | reason 값이 목록 밖 |
| 404 | C003 | NOT_FOUND | 예약을 찾을 수 없어요. | |
| 409 | C004 | STALE_VERSION | 그사이 예약이 바뀌었어요. 다시 불러와 주세요. | |
| 409 | L006 | BOOKING_CANCELLED | 이미 취소된 예약이에요. | |
| 422 | L011 | STAY_ENDED | 이미 끝난 숙박은 바꿀 수 없어요. | 지금 checkOut ≤ 오늘 |

규칙

- 한 트랜잭션: booking `FOR UPDATE`, revision 비교 → status CANCELLED, cancelled_at, cancel_reason, revision + 1 → 그 예약의 ari 행(오늘 이후 날짜)을 날짜 순으로 잠그고 available + 1 → RESERVATION_NOTIF(취소, 취소 사유 포함) 한 행(6.3)
- 호텔 사정(HOTEL_FAULT)이면 PMS가 위약금 없이 전액 환불하고 CANCEL_HOTEL_FAULT로 남긴다(D-49). 오버부킹 해소 기록은 PMS가 AUTO로 남긴다(D-44)
- 로그인이 없으므로 HOTEL_FAULT를 누가 보냈는지 가리지 않는다. 손님 화면은 사유 라디오를 보이지 않는다
- 성공하면 화면은 토스트 "예약을 취소했어요" 뒤 OT-04를 다시 부른다

## 6.3 예약 통보 보내기와 기록

API가 아니라 OT-02, OT-06, OT-08, OT-15가 남긴 통보를 PMS로 보내는 규칙이다. 보내는 본문 RESERVATION_NOTIF의 형식, 머리말, 서명, PMS의 응답 본문은 3장을 따른다.

전송 메시지 `ota.outbound_message`

| 컬럼 | 값 |
| --- | --- |
| message_id | 행을 만들 때 UUID 하나. 자동 재시도와 콘솔 다시 보내기 모두 이 값을 그대로 쓴다(FR-A5-03, NFR-02) |
| booking_id | 예약 |
| event_type | NEW, MODIFY, CANCEL |
| payload | 그 트랜잭션에서 만든 RESERVATION_NOTIF 본문(3장). 그 시점 revision, 전화번호, 이메일, 박별 금액, 수수료, 취소 사유. 만든 뒤 바꾸지 않는다 |
| status | 아래 표 |
| attempts | 자동 전송 횟수. 콘솔 다시 보내기는 세지 않는다 |
| next_attempt_at | 다음 자동 전송 시각 |

전송 상태(`outbound_message.status`)

| 코드 | 이름 | 뜻 |
| --- | --- | --- |
| PENDING | 대기 | 만들어져 첫 전송을 기다림 |
| HELD | 잡아 둠 | 콘솔 "다음 신규 통보 잡아 두기"로 보내지 않고 둠. OT-14로만 보냄 |
| SENT | 보냄 | 2xx(200 처리·중복, 202 보류)를 받음. 다시 보내지 않음(FR-A5-03) |
| RETRY_WAIT | 재시도 대기 | 2xx가 아닌 응답, 연결 실패, 시간 초과(10초) |
| FAILED | 실패 | 첫 전송 뒤 재전송 5회까지 모두 실패. 콘솔 다시 보내기로만 보냄 |

- 전송 작업자: 1초마다 `status IN (PENDING, RETRY_WAIT) AND next_attempt_at ≤ 지금`인 행을 만든 순서로 `FOR UPDATE SKIP LOCKED`로 잡는다. HTTP 호출은 트랜잭션 밖에서 하고, 결과를 새 트랜잭션에서 기록한다
- 재전송 간격: 5초, 15초, 30초, 1분, 2분. 6번째 시도도 실패하면 FAILED
- 400·401·409·422도 2xx가 아니므로 재전송한다(UC-06 5e). 422(매핑 없음)는 PMS 관리자가 매핑을 고친 뒤의 재전송으로 처리될 수 있다(FR-A6-02)
- 같은 예약의 통보끼리 순서를 맞추지 않는다. 늦게 간 신규·이전 버전은 PMS가 보류·중복으로 처리한다(FR-A6-05)
- 서명 키(`ota.pms.signing-key`)가 비어 있으면 작업자는 보내지 않고 대기에 둔다. 콘솔(OT-09)에 "서명 키 없음"이 보인다

전송 기록 `ota.outbound_log`(새 테이블, 8장 메모)

| 컬럼 | 설명 |
| --- | --- |
| id | |
| message_id | outbound_message |
| trigger | AUTO(작업자), RESEND(OT-13), RELEASE(OT-14), CONCURRENT(OT-15), HOLD(잡아 둠 표시, HTTP 없음) |
| attempt_no | AUTO면 그때의 attempts, 나머지는 null |
| created_at | 보낸 시각 |
| http_status | PMS 응답 상태. 연결 실패·시간 초과·HOLD는 null |
| response_body | PMS 응답 본문(jsonb) |
| error | 연결 실패·시간 초과 사유 |

- HTTP를 한 번 보낼 때마다 한 행을 쓴다. 데모 콘솔의 "PMS로 보낸 메시지" 목록이 이 테이블이다(OT-11)

## 6.4 데모 콘솔

화면 OTA-04 하나와 거기서 여는 OTA-P01, OTA-P02. 시연 장면과 API는 아래와 같다(OTA-04 화면 규칙).

| 장면 | 조작 |
| --- | --- |
| 중복 통보(NFR-02) | 로그 행 선택 → OT-13 다시 보내기 → 로그에 "200 · 중복, 같은 결과" |
| 오버부킹 | OT-10 재고 검사 끄기 → OT-15 동시 예약 → PMS CHN-04 |
| 미매핑 실패 | OT-18 강제 활성(HSD-STE-NR) → OTA-01에서 OT-02 → 로그 "422 · 매핑 없음", PMS CHN-02 |
| 전송 재시도 | OT-10 "다음 2건 실패" → PMS SAL-01에서 요금 변경 → PMS CHN-03에 RETRY_WAIT |
| 순서 뒤바뀜(보류) | OT-10 다음 신규 통보 잡아 두기 → OT-02 예약 → 그 예약 OT-06 변경(PMS 202 보류) → 잡아 둔 행 OT-14 보내기 → PMS가 신규 뒤 보류 변경을 처리 |
| 호텔 사정 취소 | 로그 행 ⋯ 취소 → OTA-P02에서 사유 "호텔 사정" → OT-07, OT-08 |

1차 구현 (12/22, WBS 4.6)

- 화면은 `ota-frontend` 대신 mock-ota 정적 페이지 한 장(`http://localhost:8081/`, `static/index.html`). 예약 보내기, 같은 메시지 다시 보내기, 동시 N건, 보낸 메시지 로그, 메시지 내용 보기, 로그 행에서 손님 요청·호텔 사정 취소
- 구현: OT-02, OT-03, OT-08, OT-09(조회만), OT-11, OT-12, OT-13, OT-15, OT-17, OT-19. 2차: OT-01, OT-04~07, OT-10, OT-14, OT-16, OT-18
- 예약(OT-02)은 도착일 최소 숙박(L003), 날짜마다 ari 행 있음, 판매 중지 아님, 남은 수 1 이상(L001)을 확인한다. 박별 금액은 그날 `ari.rate`(12/22, WBS 4.5에서 고침. `ota.fallback-rates`는 없앰)
- 동시 예약(OT-15)은 남은 수만큼만 만들고 나머지는 soldOut으로 센다
- 콘솔에 "상품별 남은 방" 표를 더했다(OT-19). 3초마다 새로 고친다
- ARI_UPDATE 받기 오류 코드: 400 L012 INVALID_MESSAGE, 401 L013 INVALID_SIGNATURE, 422 L014 UNKNOWN_PRODUCT(3장 CH-22)
- 서명 키 설정값 `ota.pms.signing-key`, 환경변수 `CHANNEL_SIGNING_SECRET`, 기본값은 PMS와 같은 `local-channel-secret`
- 전송 작업자(6.3)는 `ota.sender.enabled`로 끈다(테스트용). 연결 실패의 error는 예외 이름만 남긴다
- PMS 수신에 보류가 없어(3장 CH-21 1차) 422 문구를 코드로 나눈다: H002 "422 · 매핑 없음", H019 "422 · 원 예약 없음", H011 "422 · 확인 필요(투숙 중)"
- 같은 메시지에 앞서 2xx를 받은 적이 있으면 200 응답을 "200 · 중복, 같은 결과"로 보인다(PMS는 처음 응답을 그대로 돌려줌)

### OT-09 콘솔 설정 조회
`GET /api/console/settings` · 구현됨

- 화면: OTA-04 (2) (3) (4) (17), 순서 뒤바뀜 장면 · 권한: 로그인 없음 · 담당: 정기주
- 근거: FR-A5-04, FR-A5-05, FR-A5-07, D-01, D-35

응답 data

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| hotelCode | string | 설정값 |
| pmsNotifUrl | string | `ota.pms-base-url` + 3장 RESERVATION_NOTIF 수신 경로. 화면 "PMS 수신 주소" |
| signingKeyConfigured | boolean | `ota.pms.signing-key`가 비어 있지 않음. false면 빨강 "서명 키 없음" |
| commissionRate | decimal | 0.15 |
| bookingMode | string | NOTIFY_AFTER_CONFIRM 하나(D-01). "사전 재고 확인"은 화면에서 비활성 |
| pmsResponseMode | string | NORMAL(그대로), DELAY_8S(8초 지연), FAIL_NEXT_2(다음 2건 실패). StayLink가 PMS의 CONTENT_UPSERT·ARI_UPDATE를 받을 때 쓴다 |
| failRemaining | int | FAIL_NEXT_2일 때 남은 실패 건수. 0이 되면 pmsResponseMode가 NORMAL로 돌아감 |
| inventoryCheckDisabled | boolean | 재고 검사 끄기. 기본 false |
| holdNextNew | boolean | 다음 신규 통보 잡아 두기. 기본 false |

```json
{ "code": "SUCCESS", "message": "success",
  "data": { "hotelCode": "HSD", "pmsNotifUrl": "http://localhost:8080/api/ota/reservation-notifs",
            "signingKeyConfigured": true, "commissionRate": 0.15,
            "bookingMode": "NOTIFY_AFTER_CONFIRM", "pmsResponseMode": "NORMAL", "failRemaining": 0,
            "inventoryCheckDisabled": false, "holdNextNew": false } }
```

### OT-10 콘솔 설정 바꾸기
`PATCH /api/console/settings` · 2차

- 화면: OTA-04 (3) 예약 방식, (4) PMS 응답, (17) 재고 검사 끄기, 순서 뒤바뀜 장면 · 권한: 로그인 없음 · 담당: 정기주
- 근거: FR-A5-05, FR-A5-07, D-35

요청 본문: 바꿀 필드만 보낸다

| 이름 | 타입 | 필수 | 설명 |
| --- | --- | --- | --- |
| bookingMode | string | 아니오 | NOTIFY_AFTER_CONFIRM만 받음 |
| pmsResponseMode | string | 아니오 | NORMAL, DELAY_8S, FAIL_NEXT_2. FAIL_NEXT_2면 failRemaining = 2로 다시 셈 |
| inventoryCheckDisabled | boolean | 아니오 | |
| holdNextNew | boolean | 아니오 | |

응답 data: OT-09와 같음

오류: 400 C002 "입력값을 확인해 주세요." 목록 밖 값. bookingMode가 다른 값이면 필드 `bookingMode`, "사전 재고 확인 방식은 지원하지 않아요"

규칙

- 다음 요청부터 적용한다. 서버 메모리에 두므로 다시 시작하면 기본값
- pmsResponseMode는 3장의 `/api/channel/**` 수신 처리가 읽는다. DELAY_8S면 처리 뒤 8초 기다려 응답한다. FAIL_NEXT_2면 아무것도 반영하지 않고 500 L009로 응답하고 failRemaining − 1. PMS 전송 메시지가 RETRY_WAIT로 바뀌는 것은 PMS CHN-03에서 본다
- holdNextNew가 true면 다음 신규(NEW) 통보 한 건을 HELD로 만들고 false로 돌아간다

### OT-11 보낸 메시지 로그
`GET /api/console/messages` · 구현됨

- 화면: OTA-04 (10) (11) (12), OTA-02 (2)에서 올 때 그 예약 행 강조 · 권한: 로그인 없음 · 담당: 정기주
- 근거: FR-A5-03, FR-A5-05, D-35, F-15

요청 쿼리

| 이름 | 타입 | 필수 | 설명 |
| --- | --- | --- | --- |
| date | date | 아니오 | 기본 오늘. 그날 created_at 행만 |
| otaReservationNo | string | 아니오 | 그 예약 행만 |
| page, size | int | 아니오 | 0.6. 화면은 처음 size=6, "더 보기"마다 size를 20 늘려 page 0을 다시 부름 |

응답 data: 페이지(0.6). `content`는 `ota.outbound_log` 행, 최신 순. totalElements가 "오늘 38건"

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| id | long | outbound_log.id |
| createdAt | datetime | 시각 |
| eventType | string | NEW, MODIFY, CANCEL → 신규 / 변경 / 취소 |
| otaReservationNo | string | |
| revision | int | 그 통보의 예약 버전(payload) |
| bookingStatus | string | 지금 예약 상태. CONFIRMED일 때만 ⋯ 메뉴의 "예약 변경"·"취소"를 보임 |
| messageId | string | UUID |
| trigger | string | AUTO, RESEND, RELEASE, CONCURRENT, HOLD |
| attemptNo | int | AUTO만. 화면 "시도 1", "시도 3", RESEND면 "재전송" |
| messageStatus | string | 지금 outbound_message.status. HELD면 ⋯ 메뉴에 "보내기" |
| httpStatus | int | null이면 연결 실패·시간 초과·잡아 둠 |
| pmsResult | string | PMS 응답 본문의 처리 결과 값(3장). 예: PROCESSED, DUPLICATE, ON_HOLD |
| resultLabel | string | 아래 표로 만든 화면 문구 |
| failed | boolean | 2xx가 아님. true면 빨강(11) |

resultLabel

| 조건 | 문구 |
| --- | --- |
| 200, 처리 | 200 · 반영(v{revision}) |
| 200, 중복 | 200 · 중복, 같은 결과 |
| 202 | 202 · 보류(원 예약 아직 없음) 또는 202 · 보류(확인 필요). PMS 응답의 보류 이유(3장)로 고름 |
| 400 / 401 / 409 / 422 / 503 | 400 · 형식 오류 / 401 · 서명 오류 / 409 · 같은 ID 다른 내용 / 422 · 매핑 없음 / 503 · 일시 오류 |
| 그 밖의 5xx | {상태} · 서버 오류 |
| 연결 실패·시간 초과 | 연결 실패 |
| HOLD | 보내지 않고 잡아 둠 |

```json
{ "code": "SUCCESS", "message": "success",
  "data": {
    "content": [
      { "id": 1043, "createdAt": "2026-12-14T10:22:30+09:00", "eventType": "NEW",
        "otaReservationNo": "SL-88213455", "revision": 1, "bookingStatus": "CONFIRMED",
        "messageId": "5f0c2a9e-3b7d-4c41-9a2e-1d6f8b7c0e11", "trigger": "RESEND", "attemptNo": null,
        "messageStatus": "SENT", "httpStatus": 200, "pmsResult": "DUPLICATE",
        "resultLabel": "200 · 중복, 같은 결과", "failed": false },
      { "id": 1042, "createdAt": "2026-12-14T10:21:05+09:00", "eventType": "NEW",
        "otaReservationNo": "SL-88213455", "revision": 1, "bookingStatus": "CONFIRMED",
        "messageId": "5f0c2a9e-3b7d-4c41-9a2e-1d6f8b7c0e11", "trigger": "AUTO", "attemptNo": 1,
        "messageStatus": "SENT", "httpStatus": 200, "pmsResult": "PROCESSED",
        "resultLabel": "200 · 반영(v1)", "failed": false } ],
    "page": 0, "size": 6, "totalElements": 38, "totalPages": 7 } }
```

규칙: 읽기만 한다. 행을 누르면 화면이 messageId를 (5) 메시지 ID 칸에 채운다

### OT-12 메시지 내용 보기
`GET /api/console/messages/{messageId}` · 구현됨

- 화면: OTA-04 (10) ⋯ "내용 보기(JSON)" · 권한: 로그인 없음 · 담당: 정기주
- 근거: FR-A5-05

응답 data

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| messageId | string | |
| otaReservationNo | string | |
| eventType | string | |
| status | string | outbound_message.status |
| attempts | int | |
| nextAttemptAt | datetime | |
| createdAt | datetime | |
| payload | object | 보낸 RESERVATION_NOTIF 본문 그대로(3장). 전화번호·이메일을 가리지 않는다(시연 도구) |
| sends | array | 이 메시지의 outbound_log 행 전부, 오래된 순. `{ id, createdAt, trigger, attemptNo, httpStatus, resultLabel, responseBody, error }` |

```json
{ "code": "SUCCESS", "message": "success",
  "data": { "messageId": "5f0c2a9e-3b7d-4c41-9a2e-1d6f8b7c0e11", "otaReservationNo": "SL-88213455",
            "eventType": "NEW", "status": "SENT", "attempts": 1, "nextAttemptAt": null,
            "createdAt": "2026-12-14T10:21:04+09:00",
            "payload": { "...": "3장 RESERVATION_NOTIF 본문" },
            "sends": [
              { "id": 1042, "createdAt": "2026-12-14T10:21:05+09:00", "trigger": "AUTO", "attemptNo": 1,
                "httpStatus": 200, "resultLabel": "200 · 반영(v1)",
                "responseBody": { "code": "SUCCESS", "message": "success", "data": { "...": "3장 응답" } }, "error": null },
              { "id": 1043, "createdAt": "2026-12-14T10:22:30+09:00", "trigger": "RESEND", "attemptNo": null,
                "httpStatus": 200, "resultLabel": "200 · 중복, 같은 결과",
                "responseBody": { "code": "SUCCESS", "message": "success", "data": { "...": "3장 응답" } }, "error": null } ] } }
```

오류: 404 C003 "메시지를 찾을 수 없어요."

### OT-13 같은 메시지 다시 보내기
`POST /api/console/messages/{messageId}/resend` · 구현됨

- 화면: OTA-04 (5) 메시지 ID, (6) 다시 보내기 · 권한: 로그인 없음 · 담당: 정기주
- 근거: FR-A5-05, NFR-02, BR-08, FR-A6-02

요청 본문: 없음. 경로의 messageId는 (5) 칸 값

응답 data: 이번 전송의 로그 행(OT-11 행과 같은 모양, trigger RESEND)

```json
{ "code": "SUCCESS", "message": "success",
  "data": { "id": 1043, "createdAt": "2026-12-14T10:22:30+09:00", "eventType": "NEW",
            "otaReservationNo": "SL-88213455", "revision": 1, "bookingStatus": "CONFIRMED",
            "messageId": "5f0c2a9e-3b7d-4c41-9a2e-1d6f8b7c0e11", "trigger": "RESEND", "attemptNo": null,
            "messageStatus": "SENT", "httpStatus": 200, "pmsResult": "DUPLICATE",
            "resultLabel": "200 · 중복, 같은 결과", "failed": false } }
```

오류

| 상태 | 코드 | 이름 | 메시지 | 언제 |
| --- | --- | --- | --- | --- |
| 400 | C002 | INVALID_INPUT | 입력값을 확인해 주세요. | messageId가 UUID 형식이 아님 |
| 404 | C003 | NOT_FOUND | 메시지를 찾을 수 없어요. | |
| 422 | L008 | SIGNING_KEY_MISSING | PMS 서명 키가 없어 보낼 수 없어요. | 서명 키 설정 없음 |

규칙

- 저장된 payload와 같은 messageId를 그대로 바로 보낸다(요청 안에서 동기 호출, 시간 초과 10초). PMS는 중복으로 보고 같은 결과를 돌려준다(FR-A6-02)
- PMS 응답이 2xx가 아니거나 연결이 안 돼도 이 API는 200이고, 결과는 응답 행의 httpStatus·resultLabel로 보인다
- 2xx를 받으면 outbound_message를 SENT로 바꾸고 next_attempt_at을 비운다. 그 밖에는 상태를 바꾸지 않는다. attempts는 세지 않는다
- HELD 메시지도 보낼 수 있다. 이때는 OT-14와 같이 SENT 처리한다

### OT-14 잡아 둔 메시지 보내기
`POST /api/console/messages/{messageId}/release` · 2차

- 화면: OTA-04 (10) 잡아 둔 행 ⋯ "보내기"(순서 뒤바뀜 장면, 제안) · 권한: 로그인 없음 · 담당: 정기주
- 근거: FR-A6-05, UC-08 3a

요청 본문: 없음

응답 data: 이번 전송의 로그 행(OT-11 행과 같은 모양, trigger RELEASE)

```json
{ "code": "SUCCESS", "message": "success",
  "data": { "id": 1051, "createdAt": "2026-12-14T10:40:12+09:00", "eventType": "NEW",
            "otaReservationNo": "SL-88214020", "revision": 1, "bookingStatus": "CONFIRMED",
            "messageId": "a3d9e8b1-62f4-4b0c-8f57-0c2e9d41b7aa", "trigger": "RELEASE", "attemptNo": null,
            "messageStatus": "SENT", "httpStatus": 200, "pmsResult": "PROCESSED",
            "resultLabel": "200 · 반영(v1)", "failed": false } }
```

오류: 404 C003 "메시지를 찾을 수 없어요.", 409 L007 "잡아 둔 메시지가 아니에요."(status ≠ HELD), 422 L008

규칙: 바로 보낸다. 2xx면 SENT, 아니면 RETRY_WAIT(attempts 1, 다음 시각은 6.3 간격)로 바꿔 작업자에게 넘긴다

### OT-15 동시 예약
`POST /api/console/concurrent-bookings` · 구현됨

- 화면: OTA-04 (7) 건수, (8) 상품·날짜, (9) "N건 동시 예약" · 권한: 로그인 없음 · 담당: 정기주
- 근거: FR-A5-05, FR-A5-07, BR-09, FR-A8-04, UC-07 6a

요청 본문

| 이름 | 타입 | 필수 | 설명 |
| --- | --- | --- | --- |
| productCode | string | 예 | OT-17 목록의 활성 상품 |
| stayDate | date | 예 | 1박. checkIn = stayDate, checkOut = stayDate + 1. 비면 "숙박일을 골라 주세요." |
| count | int | 예 | 2~10. 화면 기본 3 |

응답 data

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| requested | int | count |
| created | int | 예약이 만들어진 수 |
| soldOut | int | 남은 수 확인에서 막힌 수(재고 검사를 켠 경우) |
| results | array | 건마다 `{ otaReservationNo, messageId, httpStatus, resultLabel }`. 막힌 건은 otaReservationNo가 null이고 resultLabel "예약 마감" |

```json
{ "code": "SUCCESS", "message": "success",
  "data": { "requested": 3, "created": 3, "soldOut": 0,
            "results": [
              { "otaReservationNo": "SL-88214101", "messageId": "0b6f1c27-9e3a-4d55-b2c8-7a1e5f903c41", "httpStatus": 200, "resultLabel": "200 · 반영(v1)" },
              { "otaReservationNo": "SL-88214102", "messageId": "6e2a9d10-4f7b-4a8e-9c13-58d0b2e7f6a9", "httpStatus": 200, "resultLabel": "200 · 반영(v1)" },
              { "otaReservationNo": "SL-88214103", "messageId": "c41e07b5-2d8a-4f3c-a6e9-91b7d5c20e38", "httpStatus": 200, "resultLabel": "200 · 반영(v1)" } ] } }
```

오류

| 상태 | 코드 | 이름 | 메시지 | 언제 |
| --- | --- | --- | --- | --- |
| 400 | C002 | INVALID_INPUT | 입력값을 확인해 주세요. | count 범위 밖, 날짜 범위 밖 |
| 404 | C003 | NOT_FOUND | 객실을 찾을 수 없어요. | |
| 422 | L004 | PRODUCT_NOT_ON_SALE | 지금은 예약할 수 없는 객실이에요. | 비활성 상품 |
| 422 | L008 | SIGNING_KEY_MISSING | PMS 서명 키가 없어 보낼 수 없어요. | |

규칙

- ① count개의 예약을 OT-02와 같은 처리로 하나씩(각각 트랜잭션) 만든다. 손님은 "동시 예약 {n}", 전화번호 `010-9000-00{nn}`, 이메일 비공개, 성인 2명. 재고 검사를 켜 두면 남은 수만큼만 만들어진다
- ② 만든 신규 통보를 작업자에게 맡기지 않고 스레드 count개로 한꺼번에 보낸다(trigger CONCURRENT). 모든 응답을 기다려 돌려준다. 응답이 2xx가 아닌 건은 RETRY_WAIT로 작업자에게 넘긴다
- 남은 수보다 많이 보내 PMS에 오버부킹 건을 만들려면 먼저 OT-10 재고 검사 끄기를 켠다(OTA-04 (9))
- min_stay·판매 중지 검사는 OT-02와 같이 한다

### OT-16 받은 재고·요금 로그
`GET /api/console/ari-log` · 2차

- 화면: OTA-04 (13) (14) · 권한: 로그인 없음 · 담당: 정기주
- 근거: FR-A7-02, NFR-03, FR-A5-02

요청 쿼리: `page`, `size`(0.6)

응답 data: 페이지(0.6)에 `lastSeq`를 더한다. `content`는 `ota.inbound_log`(새 테이블, 8장 메모) 행, 최신 순

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| lastSeq | long | `max(ota.ari.last_seq)`. 화면 "마지막 순번 1491" |
| content[].id | long | |
| content[].receivedAt | datetime | 시각 |
| content[].messageType | string | ARI_UPDATE, CONTENT_UPSERT |
| content[].seq | long | 메시지의 전송 순번(3장). CONTENT_UPSERT면 null |
| content[].productCode | string | 상품 |
| content[].dateFrom, dateTo | date | 그 메시지에서 이 상품이 다룬 날짜 범위. CONTENT_UPSERT면 null |
| content[].result | string | APPLIED(반영), APPLIED_STOP_SELL(반영, 판매 중지), PARTIAL(일부 버림), DROPPED_OLD(버림), UNKNOWN_PRODUCT(모르는 상품이라 버림), SIMULATED_FAILURE(콘솔 설정으로 500) |
| content[].droppedCount | int | 버린 날짜 수 |
| content[].blockingSeq | long | 버린 이유가 된 저장된 last_seq. 화면 "버림(1489보다 오래됨)" |

```json
{ "code": "SUCCESS", "message": "success",
  "data": { "lastSeq": 1491,
            "content": [
              { "id": 3307, "receivedAt": "2026-12-14T10:21:06+09:00", "messageType": "ARI_UPDATE", "seq": 1491,
                "productCode": "HSD-DLX-NR", "dateFrom": "2026-12-14", "dateTo": "2026-12-15",
                "result": "APPLIED", "droppedCount": 0, "blockingSeq": null },
              { "id": 3306, "receivedAt": "2026-12-14T10:21:06+09:00", "messageType": "ARI_UPDATE", "seq": 1488,
                "productCode": "HSD-STD-FLEX", "dateFrom": "2026-12-12", "dateTo": "2026-12-12",
                "result": "DROPPED_OLD", "droppedCount": 1, "blockingSeq": 1489 } ],
            "page": 0, "size": 50, "totalElements": 2, "totalPages": 1 } }
```

규칙

- 행은 3장의 수신 처리가 받은 메시지의 상품마다 한 행 쓴다(seq가 last_seq보다 큰 날짜만 반영, FR-A7-02). 이 API는 읽기만 한다
- NFR-03(5초) 확인: PMS CHN-03의 보낸 시각과 receivedAt을 비교한다

### OT-17 상품 목록
`GET /api/console/products` · 구현됨

- 화면: OTA-04 (15) (16), (8) 상품 선택지 · 권한: 로그인 없음 · 담당: 정기주
- 근거: FR-A5-06, FR-A10-02, D-50

응답 data: 배열, 상품 코드 순. 배열 길이가 화면 "PMS에서 받은 8개"

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| productCode | string | |
| name | string | |
| maxOccupancy | int | |
| cancelPolicy | string | |
| freeCancelDays | int | |
| active | boolean | |
| forceActivatedAt | datetime | 강제 활성 시각. 화면 "강제 활성 12.04 09:58" |
| status | string | FORCED(forceActivatedAt 있음), ON_SALE(active), INACTIVE. 화면 "판매 중 / 비활성 / 강제 활성 …" |
| ariFrom, ariTo | date | 받은 ari 행의 첫·끝 날짜. 없으면 null |

```json
{ "code": "SUCCESS", "message": "success",
  "data": [
    { "productCode": "HSD-DLX-FLEX", "name": "디럭스 · 무료 취소", "maxOccupancy": 3,
      "cancelPolicy": "FREE_CANCEL", "freeCancelDays": 3, "active": true, "forceActivatedAt": null,
      "status": "ON_SALE", "ariFrom": "2026-12-04", "ariTo": "2027-03-03" },
    { "productCode": "HSD-STE-NR", "name": "스위트 · 환불 불가", "maxOccupancy": 4,
      "cancelPolicy": "NON_REFUNDABLE", "freeCancelDays": null, "active": true,
      "forceActivatedAt": "2026-12-04T09:58:00+09:00", "status": "FORCED",
      "ariFrom": "2026-12-04", "ariTo": "2027-03-03" } ] }
```

규칙: 판매 중·비활성은 3장의 CONTENT_UPSERT·ARI_UPDATE 처리가 정한다. 이 화면은 바꾸지 않는다(강제 활성만 OT-18)

### OT-18 강제 활성
`POST /api/console/products/{productCode}/force-activate` · 2차

- 화면: OTA-04 (16) 미매핑 상품 행 메뉴 "강제 활성"(제안) · 권한: 로그인 없음 · 담당: 정기주
- 근거: FR-A6-03, FR-C4-04, D-50

요청 본문: 없음

응답 data: OT-17의 행 하나(status FORCED)

```json
{ "code": "SUCCESS", "message": "success",
  "data": { "productCode": "HSD-STE-NR", "name": "스위트 · 환불 불가", "maxOccupancy": 4,
            "cancelPolicy": "NON_REFUNDABLE", "freeCancelDays": null, "active": true,
            "forceActivatedAt": "2026-12-14T09:58:00+09:00", "status": "FORCED",
            "ariFrom": "2026-12-14", "ariTo": "2027-03-13" } }
```

오류: 404 C003 "객실을 찾을 수 없어요."

규칙

- `active = true`, `force_activated_at = 지금`. PMS 매핑 없이 StayLink에서만 판다. 이 상품의 예약은 PMS가 422(매핑 없음)로 받는다(FR-A6-03)
- 미매핑 상품은 PMS가 ARI를 보내지 않으므로(D-50), 오늘부터 90일 중 ari 행이 없는 날짜를 만든다: available 2, rate = 같은 타입 FLEX 상품 그날 요금 × 0.9 천 원 반올림(FR-C4-01, D-34), stop_sell false, min_stay 1, last_seq 0. FLEX 행이 없는 날짜는 만들지 않는다
- 이미 강제 활성이면 바꾸지 않고 지금 값을 돌려준다
- 매핑이 비활성(INACTIVE)인 상품은 PMS가 받아 저장하므로 422 시연에는 미매핑 상품(HSD-STE-NR)만 쓴다(OTA-04 (16))

### OT-19 상품별 남은 방
`GET /api/console/ari` · 구현됨

- 화면: OTA-04 "상품별 남은 방" 표(1차에서 더함) · 권한: 로그인 없음 · 담당: 정기주
- 근거: FR-A5-02, FR-A5-05, FR-A7-02

요청 쿼리: `stayDate`(date, 없으면 오늘)

응답 data: 배열, 상품 코드 순

| 이름 | 타입 | 설명 |
| --- | --- | --- |
| productCode | string | |
| name | string | |
| active | boolean | |
| available | int | 그 날짜의 남은 수. 받은 적이 없으면 null(아래 셋도 같음) |
| rate | long | 1박 요금 |
| stopSell | boolean | 판매 중지 |
| minStay | int | 최소 숙박 |

```json
{ "code": "SUCCESS", "message": "success",
  "data": [
    { "productCode": "HSD-DLX-FLEX", "name": "디럭스 · 무료 취소", "active": true,
      "available": 3, "rate": 200000, "stopSell": false, "minStay": 1 } ] }
```

화면 상태 글자: active가 false면 "비활성", available이 null이면 "받은 재고 없음", stopSell이면 "판매 중지", available이 0이면 "마감", 나머지 "판매 중"
