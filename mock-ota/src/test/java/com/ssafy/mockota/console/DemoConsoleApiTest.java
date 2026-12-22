package com.ssafy.mockota.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.mockota.TestcontainersConfiguration;
import com.ssafy.mockota.notif.OutboundSender;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DemoConsoleApiTest {

    private static final String SECRET = "test-channel-secret";
    private static final FakePms PMS = new FakePms();
    private static final LocalDate CHECK_IN = LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(30);

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("ota.pms-base-url", PMS::baseUrl);
        registry.add("ota.pms.signing-key", () -> SECRET);
        registry.add("ota.sender.enabled", () -> "false");
    }

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JsonMapper jsonMapper;

    @Autowired
    OutboundSender sender;

    @BeforeEach
    void setUp() {
        PMS.reset();
        jdbc.update("DELETE FROM outbound_log");
        jdbc.update("DELETE FROM outbound_message");
        jdbc.update("DELETE FROM booking_night");
        jdbc.update("DELETE FROM booking");
        jdbc.update("DELETE FROM ari");
        jdbc.update("DELETE FROM product");
        jdbc.update("""
                INSERT INTO product (code, name, max_occupancy, cancel_policy, free_cancel_days, active) VALUES
                ('HSD-STD-FLEX', '호텔 싸피 스탠다드 · 무료 취소', 3, 'FREE_CANCEL', 3, true),
                ('HSD-DLX-NR', '호텔 싸피 디럭스 · 환불 불가', 4, 'NON_REFUNDABLE', NULL, true),
                ('HSD-STE-NR', '호텔 싸피 스위트 · 환불 불가', 4, 'NON_REFUNDABLE', NULL, false)
                """);
        for (int i = 0; i < 3; i++) {
            putAri("HSD-STD-FLEX", CHECK_IN.plusDays(i), 5, 120000, false, 1);
            putAri("HSD-DLX-NR", CHECK_IN.plusDays(i), 5, 180000, false, 1);
        }
    }

    @Test
    @DisplayName("예약하면 신규 통보가 대기로 쌓이고, 작업자가 서명해서 보내면 보냄으로 바뀐다")
    void bookingIsSentWithSignature() throws Exception {
        JsonNode booking = book(bookingBody("HSD-STD-FLEX", 2)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString().transform(this::data);

        String no = booking.get("otaReservationNo").asString();
        assertThat(no).matches("SL-\\d{8}");
        assertThat(booking.get("revision").asInt()).isEqualTo(1);
        assertThat(booking.get("totalAmount").asLong()).isEqualTo(240000);
        assertThat(booking.get("commissionAmount").asLong()).isEqualTo(36000);
        assertThat(booking.get("freeCancelUntil").asString()).startsWith(CHECK_IN.minusDays(3) + "T23:59");
        assertThat(messageStatus(no)).isEqualTo("PENDING");

        assertThat(sender.pollOnce()).isEqualTo(1);

        List<FakePms.Received> received = PMS.received();
        assertThat(received).hasSize(1);
        FakePms.Received request = received.get(0);
        assertThat(request.signature()).isEqualTo(sign(request.sentAt(), request.body()));

        JsonNode payload = jsonMapper.readTree(request.body());
        assertThat(payload.get("messageType").asString()).isEqualTo("RESERVATION_NOTIF");
        assertThat(payload.get("hotelCode").asString()).isEqualTo("HSD");
        assertThat(payload.get("eventType").asString()).isEqualTo("NEW");
        JsonNode reservation = payload.get("reservation");
        assertThat(reservation.get("otaReservationNo").asString()).isEqualTo(no);
        assertThat(reservation.get("checkInDate").asString()).isEqualTo(CHECK_IN.toString());
        assertThat(reservation.get("eta").asString()).isEqualTo("16:00");
        assertThat(reservation.get("specialRequest").asString()).isEqualTo("높은 층이면 좋겠어요");
        assertThat(reservation.get("nights")).hasSize(2);
        assertThat(reservation.get("guest").get("email").asString()).matches("sl-\\d{8}@guest\\.staylink\\.test");
        assertThat(reservation.get("cancelReason").isNull()).isTrue();

        assertThat(messageStatus(no)).isEqualTo("SENT");
        mockMvc.perform(get("/api/console/messages"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].trigger").value("AUTO"))
                .andExpect(jsonPath("$.data.content[0].attemptNo").value(1))
                .andExpect(jsonPath("$.data.content[0].pmsResult").value("PROCESSED"))
                .andExpect(jsonPath("$.data.content[0].resultLabel").value("200 · 반영(v1)"))
                .andExpect(jsonPath("$.data.content[0].failed").value(false));
    }

    @Test
    @DisplayName("날짜마다 받은 요금을 쓰고 그 상품의 남은 수만 1 줄인다")
    void ratesFromAri() throws Exception {
        putAri("HSD-STD-FLEX", CHECK_IN, 3, 99000, false, 1);
        JsonNode flex = data(book(bookingBody("HSD-STD-FLEX", 2)).andReturn().getResponse().getContentAsString());
        assertThat(flex.get("nightlyAmounts").get(0).get("amount").asLong()).isEqualTo(99000);
        assertThat(flex.get("nightlyAmounts").get(1).get("amount").asLong()).isEqualTo(120000);
        assertThat(flex.get("commissionAmount").asLong()).isEqualTo(32850);
        assertThat(available("HSD-STD-FLEX", CHECK_IN)).isEqualTo(2);
        assertThat(available("HSD-STD-FLEX", CHECK_IN.plusDays(1))).isEqualTo(4);
        assertThat(available("HSD-STD-FLEX", CHECK_IN.plusDays(2))).isEqualTo(5);
        assertThat(available("HSD-DLX-NR", CHECK_IN)).isEqualTo(5);
    }

    @Test
    @DisplayName("남은 방 0, 판매 중지, 받은 재고 없는 날이 끼면 마감으로 막고 아무것도 줄이지 않는다")
    void closedDatesAreRejected() throws Exception {
        LocalDate second = CHECK_IN.plusDays(1);
        putAri("HSD-STD-FLEX", second, 0, 120000, false, 1);
        book(bookingBody("HSD-STD-FLEX", 2)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("L001"))
                .andExpect(jsonPath("$.data.dates.length()").value(1))
                .andExpect(jsonPath("$.data.dates[0]").value(second.toString()));

        putAri("HSD-STD-FLEX", second, 5, 120000, true, 1);
        book(bookingBody("HSD-STD-FLEX", 2)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("L001"));

        jdbc.update("DELETE FROM ari WHERE product_code = 'HSD-STD-FLEX' AND stay_date = ?", second);
        book(bookingBody("HSD-STD-FLEX", 2)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("L001"));

        assertThat(available("HSD-STD-FLEX", CHECK_IN)).isEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM booking", Integer.class)).isZero();
    }

    @Test
    @DisplayName("최소 숙박은 도착일 값으로만 본다")
    void minStayOfArrivalDate() throws Exception {
        putAri("HSD-STD-FLEX", CHECK_IN, 5, 120000, false, 2);
        book(bookingBody("HSD-STD-FLEX", 1)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("L003"))
                .andExpect(jsonPath("$.message").value("2박 이상 예약할 수 있어요"))
                .andExpect(jsonPath("$.data.minStay").value(2));

        putAri("HSD-STD-FLEX", CHECK_IN, 5, 120000, false, 1);
        putAri("HSD-STD-FLEX", CHECK_IN.plusDays(1), 5, 120000, false, 3);
        book(bookingBody("HSD-STD-FLEX", 2)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("입력 오류, 없는 상품, 비활성 상품, 인원 초과를 막는다")
    void rejectsInvalidBookings() throws Exception {
        Map<String, Object> body = bookingBody("HSD-STD-FLEX", 1);
        body.put("phone", "02-123-4567");
        body.put("emailHidden", false);
        body.put("email", "");
        book(body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"))
                .andExpect(jsonPath("$.data[?(@.field == 'phone')].message").value("휴대폰 번호를 확인해 주세요."))
                .andExpect(jsonPath("$.data[?(@.field == 'email')].message").value("이메일을 입력해 주세요"));

        book(bookingBody("HSD-XXX-NR", 1)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));
        book(bookingBody("HSD-STE-NR", 1)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("L004"));

        Map<String, Object> crowd = bookingBody("HSD-STD-FLEX", 1);
        crowd.put("adults", 3);
        crowd.put("children", 1);
        book(crowd).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("L005"))
                .andExpect(jsonPath("$.message").value("이 객실은 최대 3명까지 묵을 수 있어요."));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM booking", Integer.class)).isZero();
    }

    @Test
    @DisplayName("같은 메시지 다시 보내기는 같은 ID, 같은 본문을 보내고 중복으로 표시한다")
    void resendSendsSameMessage() throws Exception {
        String no = data(book(bookingBody("HSD-STD-FLEX", 1)).andReturn().getResponse().getContentAsString())
                .get("otaReservationNo").asString();
        sender.pollOnce();
        UUID messageId = messageId(no);

        mockMvc.perform(post("/api/console/messages/{id}/resend", messageId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.trigger").value("RESEND"))
                .andExpect(jsonPath("$.data.attemptNo").isEmpty())
                .andExpect(jsonPath("$.data.resultLabel").value("200 · 중복, 같은 결과"));

        List<FakePms.Received> received = PMS.received();
        assertThat(received).hasSize(2);
        assertThat(received.get(1).body()).isEqualTo(received.get(0).body());
        assertThat(jdbc.queryForObject("SELECT attempts FROM outbound_message WHERE message_id = ?",
                Integer.class, messageId)).isEqualTo(1);

        mockMvc.perform(get("/api/console/messages/{id}", messageId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.payload.messageId").value(messageId.toString()))
                .andExpect(jsonPath("$.data.sends.length()").value(2))
                .andExpect(jsonPath("$.data.sends[0].responseBody.data.result").value("PROCESSED"));

        mockMvc.perform(post("/api/console/messages/{id}/resend", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("메시지를 찾을 수 없어요."));
        mockMvc.perform(post("/api/console/messages/{id}/resend", "not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"));
    }

    @Test
    @DisplayName("PMS가 실패로 답하면 5초 뒤 재시도로 두고, 6번 모두 실패하면 실패로 끝낸다")
    void failedSendIsRetriedThenFailed() throws Exception {
        String no = data(book(bookingBody("HSD-STD-FLEX", 1)).andReturn().getResponse().getContentAsString())
                .get("otaReservationNo").asString();
        String unmapped = """
                {"code":"H002","message":"StayLink 상품이 PMS 상품과 연결되어 있지 않습니다.","data":null}
                """;
        for (int i = 0; i < 6; i++) {
            PMS.reply(422, unmapped);
        }

        sender.pollOnce();
        assertThat(messageStatus(no)).isEqualTo("RETRY_WAIT");
        assertThat(jdbc.queryForObject("""
                SELECT extract(epoch FROM next_attempt_at - now())::int FROM outbound_message
                """, Integer.class)).isBetween(3, 5);
        mockMvc.perform(get("/api/console/messages"))
                .andExpect(jsonPath("$.data.content[0].resultLabel").value("422 · 매핑 없음"))
                .andExpect(jsonPath("$.data.content[0].failed").value(true));

        for (int attempt = 2; attempt <= 6; attempt++) {
            jdbc.update("UPDATE outbound_message SET next_attempt_at = now()");
            assertThat(sender.pollOnce()).isEqualTo(1);
        }
        assertThat(messageStatus(no)).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("SELECT attempts FROM outbound_message", Integer.class)).isEqualTo(6);
        jdbc.update("UPDATE outbound_message SET next_attempt_at = now()");
        assertThat(sender.pollOnce()).isZero();
        assertThat(PMS.received()).hasSize(6);
    }

    @Test
    @DisplayName("호텔 사정 취소는 버전을 올리고 취소 사유를 실어 보낸다. 옛 버전, 두 번째 취소는 막는다")
    void cancelSendsCancelNotif() throws Exception {
        String no = data(book(bookingBody("HSD-STD-FLEX", 1)).andReturn().getResponse().getContentAsString())
                .get("otaReservationNo").asString();
        sender.pollOnce();

        mockMvc.perform(post("/api/bookings/{no}/cancel", no)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"revision\":1,\"reason\":\"HOTEL_FAULT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"))
                .andExpect(jsonPath("$.data.revision").value(2))
                .andExpect(jsonPath("$.data.cancelReason").value("HOTEL_FAULT"))
                .andExpect(jsonPath("$.data.cancelledAt").isNotEmpty());
        assertThat(available("HSD-STD-FLEX", CHECK_IN)).isEqualTo(5);

        sender.pollOnce();
        JsonNode payload = jsonMapper.readTree(PMS.received().get(1).body());
        assertThat(payload.get("eventType").asString()).isEqualTo("CANCEL");
        assertThat(payload.get("reservation").get("revision").asInt()).isEqualTo(2);
        assertThat(payload.get("reservation").get("cancelReason").asString()).isEqualTo("HOTEL_FAULT");
        assertThat(payload.get("reservation").get("totalAmount").asLong()).isEqualTo(120000);

        mockMvc.perform(post("/api/bookings/{no}/cancel", no)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"revision\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("C004"));
        mockMvc.perform(post("/api/bookings/{no}/cancel", no)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"revision\":2}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("L006"));
        mockMvc.perform(post("/api/bookings/{no}/cancel", no)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"revision\":2,\"reason\":\"OTHER\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("동시 예약은 N건을 만들어 한꺼번에 보내고, 실패한 건은 재시도로 넘긴다")
    void concurrentBookings() throws Exception {
        PMS.reply(200, FakePms.processed().body());
        PMS.reply(200, FakePms.processed().body());
        PMS.reply(503, "{\"code\":\"H004\",\"message\":\"일시 오류\",\"data\":null}");

        mockMvc.perform(post("/api/console/concurrent-bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productCode\":\"HSD-DLX-NR\",\"stayDate\":\"" + CHECK_IN + "\",\"count\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requested").value(3))
                .andExpect(jsonPath("$.data.created").value(3))
                .andExpect(jsonPath("$.data.results.length()").value(3));

        assertThat(PMS.received()).hasSize(3);
        assertThat(jdbc.queryForList("SELECT guest_name FROM booking ORDER BY guest_name", String.class))
                .containsExactly("동시 예약 1", "동시 예약 2", "동시 예약 3");
        assertThat(jdbc.queryForList("SELECT DISTINCT trigger FROM outbound_log", String.class))
                .containsExactly("CONCURRENT");
        assertThat(jdbc.queryForList("SELECT status FROM outbound_message ORDER BY status", String.class))
                .containsExactly("RETRY_WAIT", "SENT", "SENT");
        assertThat(sender.pollOnce()).isZero();

        mockMvc.perform(post("/api/console/concurrent-bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productCode\":\"HSD-DLX-NR\",\"stayDate\":\"" + CHECK_IN + "\",\"count\":11}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("동시 예약이 남은 방보다 많으면 남은 만큼만 되고 나머지는 마감이다")
    void concurrentBookingsStopAtSoldOut() throws Exception {
        putAri("HSD-DLX-NR", CHECK_IN, 2, 180000, false, 1);
        String body = "{\"productCode\":\"HSD-DLX-NR\",\"stayDate\":\"" + CHECK_IN + "\",\"count\":10}";

        mockMvc.perform(post("/api/console/concurrent-bookings")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requested").value(10))
                .andExpect(jsonPath("$.data.created").value(2))
                .andExpect(jsonPath("$.data.soldOut").value(8))
                .andExpect(jsonPath("$.data.results.length()").value(10))
                .andExpect(jsonPath("$.data.results[9].otaReservationNo").isEmpty())
                .andExpect(jsonPath("$.data.results[9].resultLabel").value("예약 마감"));
        assertThat(PMS.received()).hasSize(2);
        assertThat(available("HSD-DLX-NR", CHECK_IN)).isZero();

        mockMvc.perform(post("/api/console/concurrent-bookings")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.created").value(0))
                .andExpect(jsonPath("$.data.soldOut").value(10));
        assertThat(PMS.received()).hasSize(2);
    }

    @Test
    @DisplayName("콘솔 설정과 상품 목록")
    void settingsAndProducts() throws Exception {
        mockMvc.perform(get("/api/console/settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hotelCode").value("HSD"))
                .andExpect(jsonPath("$.data.pmsNotifUrl").value(PMS.baseUrl() + "/api/ota/reservation-notifs"))
                .andExpect(jsonPath("$.data.signingKeyConfigured").value(true));
        mockMvc.perform(get("/api/console/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[?(@.productCode == 'HSD-STE-NR')].status").value("INACTIVE"));
    }

    private void putAri(String productCode, LocalDate stayDate, int available, long rate, boolean stopSell,
                        int minStay) {
        jdbc.update("""
                INSERT INTO ari (product_code, stay_date, available, rate, stop_sell, min_stay, last_seq)
                VALUES (?, ?, ?, ?, ?, ?, 1)
                ON CONFLICT (product_code, stay_date) DO UPDATE
                SET available = EXCLUDED.available, rate = EXCLUDED.rate, stop_sell = EXCLUDED.stop_sell,
                    min_stay = EXCLUDED.min_stay
                """, productCode, stayDate, available, rate, stopSell, minStay);
    }

    private int available(String productCode, LocalDate stayDate) {
        return jdbc.queryForObject("SELECT available FROM ari WHERE product_code = ? AND stay_date = ?",
                Integer.class, productCode, stayDate);
    }

    private ResultActions book(Map<String, Object> body) throws Exception {
        return mockMvc.perform(post("/api/bookings")
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(body)));
    }

    private static Map<String, Object> bookingBody(String productCode, int nights) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("productCode", productCode);
        body.put("checkIn", CHECK_IN.toString());
        body.put("checkOut", CHECK_IN.plusDays(nights).toString());
        body.put("adults", 2);
        body.put("children", 0);
        body.put("guestName", "이서연");
        body.put("phone", "010-2345-6789");
        body.put("emailHidden", true);
        body.put("nationality", "KR");
        body.put("eta", "16:00");
        body.put("specialRequest", "높은 층이면 좋겠어요");
        return body;
    }

    private JsonNode data(String response) {
        return jsonMapper.readTree(response).get("data");
    }

    private String messageStatus(String no) {
        return jdbc.queryForObject("""
                SELECT m.status FROM outbound_message m JOIN booking b ON b.id = m.booking_id
                WHERE b.ota_reservation_no = ? ORDER BY m.created_at DESC LIMIT 1
                """, String.class, no);
    }

    private UUID messageId(String no) {
        return jdbc.queryForObject("""
                SELECT m.message_id FROM outbound_message m JOIN booking b ON b.id = m.booking_id
                WHERE b.ota_reservation_no = ?
                """, UUID.class, no);
    }

    private static String sign(String sentAt, String body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        mac.update((sentAt + ".").getBytes(StandardCharsets.UTF_8));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
    }
}
