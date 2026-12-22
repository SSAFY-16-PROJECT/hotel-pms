package com.ssafy.hotelpms.channel.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.channel.inbound.service.OtaSignatureVerifier;
import com.ssafy.hotelpms.sales.roomtype.RoomTypeTestData;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ReservationNotifApiTest {

    private static final String URL = "/api/ota/reservation-notifs";
    private static final LocalDate FROM = LocalDate.parse("2027-08-01");
    private static final LocalDate TO = LocalDate.parse("2027-08-10");
    private static final String PRODUCT = "TST-STD-FLEX";
    private static final long NIGHT_AMOUNT = 130_000;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    JsonMapper jsonMapper;

    @Autowired
    OtaSignatureVerifier signatureVerifier;

    RoomTypeTestData base;
    long stdId;
    long flexId;

    @BeforeEach
    void setUp() {
        base = new RoomTypeTestData(jdbcTemplate);
        base.resetBase();
        base.ensureRatePlans();
        stdId = base.roomTypeId("STD");
        flexId = base.ratePlanId("RT_FLEX");
        jdbcTemplate.update("UPDATE rate_plan SET on_sale = true, cancel_policy = 'FREE_CANCEL', free_cancel_days = 3"
                + " WHERE id = ?", flexId);
        jdbcTemplate.update("""
                INSERT INTO app_user (login_id, password_hash, name, role, active)
                VALUES ('system', NULL, '시스템', 'SYSTEM', true) ON CONFLICT (login_id) DO NOTHING
                """);
        jdbcTemplate.update("""
                INSERT INTO channel_mapping (ota_product_code, room_type_id, rate_plan_id, status, activated_at)
                VALUES (?, ?, ?, 'ACTIVE', now()) ON CONFLICT DO NOTHING
                """, PRODUCT, stdId, flexId);
        jdbcTemplate.update("""
                INSERT INTO channel_mapping (ota_product_code, status) VALUES ('TST-STE-NR', 'UNMAPPED')
                ON CONFLICT DO NOTHING
                """);
        jdbcTemplate.update("DELETE FROM inventory WHERE room_type_id = ? AND stay_date BETWEEN ? AND ?",
                stdId, FROM, TO);
        jdbcTemplate.update("DELETE FROM overbooking_case WHERE room_type_id = ? AND stay_date BETWEEN ? AND ?",
                stdId, FROM, TO);
        for (LocalDate date = FROM; !date.isAfter(TO); date = date.plusDays(1)) {
            jdbcTemplate.update("""
                    INSERT INTO inventory (room_type_id, stay_date, room_count, out_of_order_count, sold_count,
                                           stop_sell, min_stay)
                    VALUES (?, ?, 10, 0, 5, false, 1)
                    """, stdId, date);
        }
    }

    @Test
    @DisplayName("신규 통보: 예약, 박별 금액, 재고, OTA 선결제, 수신 행, 감사 로그를 남긴다")
    void newNotif_createsReservation() throws Exception {
        String otaNo = otaNo();
        Map<String, Object> body = notif("NEW", otaNo, 1, PRODUCT, "2027-08-02", "2027-08-04");

        JsonNode data = data(send(body).andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"))
                .andExpect(jsonPath("$.data.result").value("PROCESSED")));

        String reservationNo = data.path("reservationNo").asString();
        assertThat(reservationNo).startsWith("R");
        Map<String, Object> row = jdbcTemplate.queryForMap("""
                SELECT id, source, status, ota_revision, total_amount, commission_amount, booked_guest_name,
                       room_type_id, rate_plan_id, cancel_policy
                FROM reservation WHERE reservation_no = ?
                """, reservationNo);
        assertThat(row.get("source")).isEqualTo("MOCK_OTA");
        assertThat(row.get("status")).isEqualTo("CONFIRMED");
        assertThat(row.get("ota_revision")).isEqualTo(1);
        assertThat(row.get("total_amount")).isEqualTo(NIGHT_AMOUNT * 2);
        assertThat(row.get("commission_amount")).isEqualTo(39_000L);
        assertThat(row.get("booked_guest_name")).isEqualTo("SATO KEN");
        assertThat(row.get("room_type_id")).isEqualTo(stdId);
        assertThat(row.get("rate_plan_id")).isEqualTo(flexId);
        assertThat(row.get("cancel_policy")).isEqualTo("FREE_CANCEL");
        long id = ((Number) row.get("id")).longValue();

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM reservation_night WHERE reservation_id = ?",
                Integer.class, id)).isEqualTo(2);
        assertThat(sold("2027-08-02")).isEqualTo(6);
        assertThat(sold("2027-08-04")).isEqualTo(5);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT sum(i.amount) FROM folio_item i JOIN folio f ON f.id = i.folio_id
                WHERE f.reservation_id = ? AND i.item_type = 'PAYMENT' AND i.method = 'OTA_PREPAID'
                """, Long.class, id)).isEqualTo(-NIGHT_AMOUNT * 2);
        assertThat(inboundStatuses(body)).containsExactly("PROCESSED");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT actor_type FROM audit_log
                WHERE target_type = 'RESERVATION' AND target_id = ? AND action = 'CREATE'
                """, String.class, id)).isEqualTo("OTA");
    }

    @Test
    @DisplayName("같은 메시지를 다시 보내면 처음 응답을 그대로 돌려주고 예약은 하나만 생긴다")
    void sameMessage_returnsFirstResponse() throws Exception {
        String otaNo = otaNo();
        Map<String, Object> body = notif("NEW", otaNo, 1, PRODUCT, "2027-08-03", "2027-08-04");

        String first = data(send(body).andExpect(status().isOk())).path("reservationNo").asString();
        String second = data(send(body).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.result").value("PROCESSED"))).path("reservationNo").asString();

        assertThat(second).isEqualTo(first);
        assertThat(reservationCount(otaNo)).isEqualTo(1);
        assertThat(sold("2027-08-03")).isEqualTo(6);
        assertThat(inboundStatuses(body)).containsExactlyInAnyOrder("PROCESSED", "DUPLICATE");
    }

    @Test
    @DisplayName("같은 메시지 ID에 다른 내용이면 409 C007, 수신 행을 더 만들지 않는다")
    void sameMessageIdOtherContent_conflict() throws Exception {
        Map<String, Object> body = notif("NEW", otaNo(), 1, PRODUCT, "2027-08-05", "2027-08-06");
        send(body).andExpect(status().isOk());

        reservation(body).put("adults", 2);
        send(body).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("C007"));

        assertThat(inboundStatuses(body)).containsExactly("PROCESSED");
    }

    @Test
    @DisplayName("서명이 틀리거나 보낸 시각이 5분 넘게 다르면 401 H001, 아무것도 저장하지 않는다")
    void badSignature_unauthorized() throws Exception {
        Map<String, Object> body = notif("NEW", otaNo(), 1, PRODUCT, "2027-08-02", "2027-08-03");
        byte[] bytes = jsonMapper.writeValueAsBytes(body);
        String sentAt = OffsetDateTime.now().toString();

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(bytes)
                        .header("X-Sent-At", sentAt)
                        .header("X-Signature", signatureVerifier.sign(sentAt, "{}".getBytes(StandardCharsets.UTF_8))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("H001"));
        String oldSentAt = OffsetDateTime.now().minusMinutes(6).toString();
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(bytes)
                        .header("X-Sent-At", oldSentAt)
                        .header("X-Signature", signatureVerifier.sign(oldSentAt, bytes)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(bytes))
                .andExpect(status().isUnauthorized());

        assertThat(inboundStatuses(body)).isEmpty();
    }

    @Test
    @DisplayName("박별 합계가 총액과 다르거나 변경 통보면 400 C002, 수신 행을 만들지 않는다")
    void invalidBody_badRequest() throws Exception {
        Map<String, Object> body = notif("NEW", otaNo(), 1, PRODUCT, "2027-08-02", "2027-08-03");
        reservation(body).put("totalAmount", NIGHT_AMOUNT + 1);
        send(body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"))
                .andExpect(jsonPath("$.data[0].field").value("reservation.totalAmount"));

        Map<String, Object> modify = notif("MODIFY", otaNo(), 2, PRODUCT, "2027-08-02", "2027-08-03");
        send(modify).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("eventType"));

        assertThat(inboundStatuses(body)).isEmpty();
        assertThat(inboundStatuses(modify)).isEmpty();
    }

    @Test
    @DisplayName("미매핑 상품은 422 H002로 실패 기록, 모르는 상품 코드는 미매핑 행을 만든다")
    void unmappedProduct_failed() throws Exception {
        Map<String, Object> unmapped = notif("NEW", otaNo(), 1, "TST-STE-NR", "2027-08-02", "2027-08-03");
        send(unmapped).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("H002"))
                .andExpect(jsonPath("$.message").value(
                        "StayLink 상품 TST-STE-NR이 PMS 상품과 연결되어 있지 않습니다. OTA에서는 이미 확정된 예약입니다."));
        assertThat(inboundStatuses(unmapped)).containsExactly("FAILED");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT response_body ->> 'code' FROM inbound_message WHERE message_id = ?::uuid",
                String.class, unmapped.get("messageId"))).isEqualTo("H002");

        String unknownCode = "TST-NEW-" + ThreadLocalRandom.current().nextInt(100_000);
        Map<String, Object> unknown = notif("NEW", otaNo(), 1, unknownCode, "2027-08-02", "2027-08-03");
        send(unknown).andExpect(status().isUnprocessableContent());
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM channel_mapping WHERE ota_product_code = ?",
                String.class, unknownCode)).isEqualTo("UNMAPPED");
        assertThat(sold("2027-08-02")).isEqualTo(5);
    }

    @Test
    @DisplayName("손님 요청 취소: 무료 취소 기한 안이라 전액 환불, 재고를 돌려놓고 OTA 버전을 올린다")
    void cancelGuestRequest_refundsAll() throws Exception {
        String otaNo = otaNo();
        Map<String, Object> created = notif("NEW", otaNo, 1, PRODUCT, "2027-08-06", "2027-08-08");
        send(created).andExpect(status().isOk());
        assertThat(sold("2027-08-06")).isEqualTo(6);

        Map<String, Object> cancel = notif("CANCEL", otaNo, 2, PRODUCT, "2027-08-06", "2027-08-08");
        reservation(cancel).put("cancelReason", "GUEST_REQUEST");
        send(cancel).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.result").value("PROCESSED"))
                .andExpect(jsonPath("$.data.note").doesNotExist());

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT id, status, ota_revision FROM reservation WHERE ota_reservation_no = ?", otaNo);
        assertThat(row.get("status")).isEqualTo("CANCELLED");
        assertThat(row.get("ota_revision")).isEqualTo(2);
        assertThat(sold("2027-08-06")).isEqualTo(5);
        assertThat(folioBalance(((Number) row.get("id")).longValue())).isZero();
        assertThat(lastAuditAction(((Number) row.get("id")).longValue())).isEqualTo("STATUS_CHANGE");
    }

    @Test
    @DisplayName("호텔 사정 취소는 CANCEL_HOTEL_FAULT로 남기고, 이미 취소된 예약에 온 취소는 참고 표시만 한다")
    void cancelHotelFault_thenAlreadyCancelled() throws Exception {
        String otaNo = otaNo();
        send(notif("NEW", otaNo, 1, PRODUCT, "2027-08-07", "2027-08-08")).andExpect(status().isOk());
        Map<String, Object> cancel = notif("CANCEL", otaNo, 2, PRODUCT, "2027-08-07", "2027-08-08");
        reservation(cancel).put("cancelReason", "HOTEL_FAULT");
        send(cancel).andExpect(status().isOk());
        long id = jdbcTemplate.queryForObject("SELECT id FROM reservation WHERE ota_reservation_no = ?",
                Long.class, otaNo);
        assertThat(lastAuditAction(id)).isEqualTo("CANCEL_HOTEL_FAULT");

        Map<String, Object> again = notif("CANCEL", otaNo, 3, PRODUCT, "2027-08-07", "2027-08-08");
        reservation(again).put("cancelReason", "GUEST_REQUEST");
        send(again).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.result").value("PROCESSED"))
                .andExpect(jsonPath("$.data.note").value("이미 취소된 예약"));
        assertThat(sold("2027-08-07")).isEqualTo(5);
    }

    @Test
    @DisplayName("저장된 버전 이하의 통보는 DUPLICATE, 이전 버전으로 두고 반영하지 않는다")
    void oldRevision_duplicate() throws Exception {
        String otaNo = otaNo();
        send(notif("NEW", otaNo, 1, PRODUCT, "2027-08-08", "2027-08-09")).andExpect(status().isOk());

        Map<String, Object> late = notif("CANCEL", otaNo, 1, PRODUCT, "2027-08-08", "2027-08-09");
        reservation(late).put("cancelReason", "GUEST_REQUEST");
        send(late).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.result").value("DUPLICATE"))
                .andExpect(jsonPath("$.data.reservationNo").doesNotExist())
                .andExpect(jsonPath("$.data.note").value("이전 버전"));

        assertThat(jdbcTemplate.queryForObject("SELECT status FROM reservation WHERE ota_reservation_no = ?",
                String.class, otaNo)).isEqualTo("CONFIRMED");
        assertThat(inboundStatuses(late)).containsExactly("DUPLICATE");
    }

    @Test
    @DisplayName("원 예약이 없는 취소는 422 H019로 실패 기록")
    void cancelWithoutOriginal_failed() throws Exception {
        Map<String, Object> cancel = notif("CANCEL", otaNo(), 2, PRODUCT, "2027-08-02", "2027-08-03");
        reservation(cancel).put("cancelReason", "GUEST_REQUEST");

        send(cancel).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("H019"));

        assertThat(inboundStatuses(cancel)).containsExactly("FAILED");
    }

    @Test
    @DisplayName("남은 객실이 없어도 OTA 신규 예약은 받는다")
    void noInventory_stillAccepted() throws Exception {
        jdbcTemplate.update("UPDATE inventory SET sold_count = room_count WHERE room_type_id = ? AND stay_date = ?",
                stdId, LocalDate.parse("2027-08-09"));

        send(notif("NEW", otaNo(), 1, PRODUCT, "2027-08-09", "2027-08-10")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.result").value("PROCESSED"));

        assertThat(sold("2027-08-09")).isEqualTo(11);
    }

    @Test
    @DisplayName("OTA 예약으로 객실 수를 넘으면 오버부킹 건이 생기고, 취소하면 닫힌다")
    void overbooked_opensCase_cancelResolves() throws Exception {
        jdbcTemplate.update("UPDATE inventory SET sold_count = room_count WHERE room_type_id = ? AND stay_date = ?",
                stdId, LocalDate.parse("2027-08-04"));
        String otaNo = otaNo();

        send(notif("NEW", otaNo, 1, PRODUCT, "2027-08-03", "2027-08-05")).andExpect(status().isOk());
        assertThat(overbookings()).containsExactly("2027-08-04 1 OPEN");

        Map<String, Object> cancel = notif("CANCEL", otaNo, 2, PRODUCT, "2027-08-03", "2027-08-05");
        reservation(cancel).put("cancelReason", "HOTEL_FAULT");
        send(cancel).andExpect(status().isOk());
        assertThat(overbookings()).containsExactly("2027-08-04 1 RESOLVED");
    }

    private ResultActions send(Map<String, Object> body) throws Exception {
        byte[] bytes = jsonMapper.writeValueAsBytes(body);
        String sentAt = OffsetDateTime.now().toString();
        return mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(bytes)
                .header("X-Sent-At", sentAt)
                .header("X-Signature", signatureVerifier.sign(sentAt, bytes)));
    }

    private JsonNode data(ResultActions result) throws Exception {
        String content = result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return jsonMapper.readTree(content).path("data");
    }

    private Map<String, Object> notif(String eventType, String otaNo, int revision, String productCode,
            String checkIn, String checkOut) {
        List<Map<String, Object>> nights = new ArrayList<>();
        LocalDate from = LocalDate.parse(checkIn);
        LocalDate to = LocalDate.parse(checkOut);
        for (LocalDate date = from; date.isBefore(to); date = date.plusDays(1)) {
            nights.add(Map.of("stayDate", date.toString(), "amount", NIGHT_AMOUNT));
        }
        long total = NIGHT_AMOUNT * nights.size();
        Map<String, Object> guest = new LinkedHashMap<>();
        guest.put("name", "Sato Ken");
        guest.put("phone", "+81 90-%04d-%04d".formatted(ThreadLocalRandom.current().nextInt(10_000),
                ThreadLocalRandom.current().nextInt(10_000)));
        guest.put("email", "sato@example.com");
        guest.put("nationality", "JP");
        Map<String, Object> reservation = new LinkedHashMap<>();
        reservation.put("otaReservationNo", otaNo);
        reservation.put("revision", revision);
        reservation.put("productCode", productCode);
        reservation.put("checkInDate", checkIn);
        reservation.put("checkOutDate", checkOut);
        reservation.put("adults", 1);
        reservation.put("children", 0);
        reservation.put("eta", "21:00");
        reservation.put("specialRequest", "엘리베이터에서 먼 방");
        reservation.put("totalAmount", total);
        reservation.put("commissionAmount", Math.round(total * 0.15));
        reservation.put("nights", nights);
        reservation.put("guest", guest);
        reservation.put("cancelReason", null);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("messageId", UUID.randomUUID().toString());
        body.put("messageType", "RESERVATION_NOTIF");
        body.put("hotelCode", "HSD");
        body.put("eventType", eventType);
        body.put("reservation", reservation);
        return body;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> reservation(Map<String, Object> body) {
        return (Map<String, Object>) body.get("reservation");
    }

    private static String otaNo() {
        return "SL-T" + ThreadLocalRandom.current().nextInt(100_000_000);
    }

    private List<String> inboundStatuses(Map<String, Object> body) {
        return jdbcTemplate.queryForList("SELECT status FROM inbound_message WHERE message_id = ?::uuid",
                String.class, body.get("messageId"));
    }

    private int reservationCount(String otaNo) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM reservation WHERE ota_reservation_no = ?",
                Integer.class, otaNo);
    }

    private int sold(String date) {
        return jdbcTemplate.queryForObject(
                "SELECT sold_count FROM inventory WHERE room_type_id = ? AND stay_date = ?::date",
                Integer.class, stdId, date);
    }

    private List<String> overbookings() {
        return jdbcTemplate.queryForList("""
                SELECT stay_date || ' ' || over_count || ' ' || status FROM overbooking_case
                WHERE room_type_id = ? AND stay_date BETWEEN ? AND ? ORDER BY stay_date, id
                """, String.class, stdId, FROM, TO);
    }

    private long folioBalance(long reservationId) {
        return jdbcTemplate.queryForObject("""
                SELECT coalesce(sum(i.amount), 0)
                FROM folio_item i JOIN folio f ON f.id = i.folio_id WHERE f.reservation_id = ?
                """, Long.class, reservationId);
    }

    private String lastAuditAction(long reservationId) {
        return jdbcTemplate.queryForObject("""
                SELECT action FROM audit_log WHERE target_type = 'RESERVATION' AND target_id = ?
                ORDER BY id DESC LIMIT 1
                """, String.class, reservationId);
    }
}
