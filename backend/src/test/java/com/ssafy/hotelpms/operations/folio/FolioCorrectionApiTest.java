package com.ssafy.hotelpms.operations.folio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class FolioCorrectionApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    SalesContractService salesContract;

    FolioTestData data;
    MockHttpSession admin;
    long adminId;
    long reservationId;
    long folioId;
    long prepaidId;
    long roomChargeId;
    long paymentId;
    long minibarId;

    // 잔액 −242,000: 선결제 −630,000, 객실료 2박 +420,000, 직접 결제 −50,000, 미니바 +18,000
    @BeforeEach
    void setUp() {
        data = new FolioTestData(jdbcTemplate);
        data.prepareBase();
        admin = data.login("folio-correction-admin");
        adminId = data.user("folio-correction-admin");
        reservationId = data.insertReservation("IN_HOUSE");
        folioId = data.insertFolio(reservationId, "OPEN");
        prepaidId = item("PAYMENT", "PREPAID", -630000, "CARD", null, null);
        roomChargeId = item("ROOM_CHARGE", "ROOM", 210000, null, "2026-12-02", null);
        item("ROOM_CHARGE", "ROOM", 210000, null, "2026-12-03", null);
        paymentId = item("PAYMENT", "PAYMENT", -50000, "CASH", null, null);
        minibarId = item("INCIDENTAL", "MINIBAR", 18000, null, null, null);
        reservationStatus("IN_HOUSE");
    }

    @Test
    @DisplayName("환불: 양수 REFUND, 원 결제 연결, 감사 로그 CREATE, 퇴실한 예약도 가능")
    void refund_savesRefundLinkedToPayment() throws Exception {
        reservationStatus("CHECKED_OUT");

        long itemId = itemId(refund(prepaidId, "CARD", 20000, " 객실 불편 보상 후 초과분 반환 ")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.itemType").value("REFUND"))
                .andExpect(jsonPath("$.data.code").value("REFUND"))
                .andExpect(jsonPath("$.data.amount").value(20000))
                .andExpect(jsonPath("$.data.method").value("CARD"))
                .andExpect(jsonPath("$.data.refItemId").value(prepaidId))
                .andExpect(jsonPath("$.data.description").value("객실 불편 보상 후 초과분 반환"))
                .andExpect(jsonPath("$.data.adjustable").value(false))
                .andExpect(jsonPath("$.data.balance").value(-222000)));

        Map<String, Object> audit = audit("FOLIO_ITEM", itemId);
        assertThat(audit.get("action")).isEqualTo("CREATE");
        assertThat(audit.get("reason")).isEqualTo("객실 불편 보상 후 초과분 반환");
        assertThat((String) audit.get("after")).contains("\"refItemId\": " + prepaidId);
    }

    @Test
    @DisplayName("환불 한도: min(−잔액, 결제 − 환불한 금액) 초과는 422 O012와 maxAmount")
    void refund_overLimit_returns422() throws Exception {
        refund(paymentId, "CASH", 50001, "초과 결제 반환")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O012"))
                .andExpect(jsonPath("$.message").value("환불할 수 있는 금액은 최대 50,000원입니다."))
                .andExpect(jsonPath("$.data.maxAmount").value(50000));
        refund(prepaidId, "CARD", 242001, "초과 결제 반환")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.data.maxAmount").value(242000));

        item("REFUND", "REFUND", 30000, "CASH", null, paymentId);
        refund(paymentId, "CASH", 20001, "초과 결제 반환")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.data.maxAmount").value(20000));
        refund(paymentId, "CASH", 20000, "초과 결제 반환").andExpect(status().isOk());
        assertThat(balance()).isEqualTo(-192000);
    }

    @Test
    @DisplayName("환불 대상 아님: 결제가 아닌 항목, 전액 조정된 결제, 다른 폴리오 결제는 422 O013")
    void refund_notPayment_returns422() throws Exception {
        refund(minibarId, "CARD", 1000, "반환").andExpect(jsonPath("$.code").value("O013"));

        item("ADJUSTMENT", "ADJUSTMENT", 50000, null, null, paymentId);
        refund(paymentId, "CASH", 1000, "반환").andExpect(jsonPath("$.code").value("O013"));

        long otherFolioId = data.insertFolio(data.insertReservation("IN_HOUSE"), "OPEN");
        long otherPayment = data.insertItem(otherFolioId, "PAYMENT", "PAYMENT", -10000, "CASH", null, "2026-12-04",
                null, null, adminId);
        refund(otherPayment, "CASH", 1000, "반환")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O013"));
    }

    @Test
    @DisplayName("환불 입력 오류 400, 닫힌 폴리오 422 O010")
    void refund_invalid_rejects() throws Exception {
        expectFieldError(send("refunds", """
                { "refItemId": %d, "method": "CARD", "amount": 1000, "reason": " " }
                """.formatted(prepaidId)), "reason");
        expectFieldError(send("refunds", """
                { "refItemId": %d, "method": "CARD", "amount": 0, "reason": "반환" }
                """.formatted(prepaidId)), "amount");

        jdbcTemplate.update("UPDATE folio SET status = 'CLOSED', closed_at = now() WHERE id = ?", folioId);
        refund(prepaidId, "CARD", 1000, "반환")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O010"));
    }

    @Test
    @DisplayName("조정: 반대 부호 전액, 원 항목 연결, 감사 로그 CREATE(FOLIO_ITEM)")
    void adjust_reversesItem() throws Exception {
        long itemId = itemId(adjust(minibarId, "미니바 중복 입력 정정")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.itemType").value("ADJUSTMENT"))
                .andExpect(jsonPath("$.data.code").value("ADJUSTMENT"))
                .andExpect(jsonPath("$.data.amount").value(-18000))
                .andExpect(jsonPath("$.data.refItemId").value(minibarId))
                .andExpect(jsonPath("$.data.adjustable").value(false))
                .andExpect(jsonPath("$.data.balance").value(-260000)));

        Map<String, Object> audit = audit("FOLIO_ITEM", itemId);
        assertThat(audit.get("action")).isEqualTo("CREATE");
        assertThat(audit.get("reason")).isEqualTo("미니바 중복 입력 정정");
    }

    @Test
    @DisplayName("결제·보상 조정: 결제는 양수, 보상·할인은 양수로 되돌림")
    void adjust_paymentAndCompensation() throws Exception {
        adjust(paymentId, "결제 중복 입력")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.amount").value(50000));

        long compensationId = item("ADJUSTMENT", "ADJUSTMENT", -20000, null, null, null);
        adjust(compensationId, "보상 철회")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.amount").value(20000))
                .andExpect(jsonPath("$.data.balance").value(-192000));
    }

    @Test
    @DisplayName("위약금 조정: 감사 로그 WAIVE_PENALTY(RESERVATION)")
    void adjust_fee_recordsWaivePenalty() throws Exception {
        long feeId = item("FEE", "CANCEL_FEE", 100000, null, null, null);

        long itemId = itemId(adjust(feeId, "단골 고객 위약금 면제")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.amount").value(-100000)));

        Map<String, Object> audit = audit("RESERVATION", reservationId);
        assertThat(audit.get("action")).isEqualTo("WAIVE_PENALTY");
        assertThat(audit.get("reason")).isEqualTo("단골 고객 위약금 면제");
        assertThat((String) audit.get("after")).contains("\"itemId\": " + itemId);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM audit_log WHERE target_type = 'FOLIO_ITEM' AND target_id = ?",
                Integer.class, itemId)).isZero();
    }

    @Test
    @DisplayName("조정 대상 아님: 객실료, 선결제, 환불, 환불한 결제, 되돌리기 조정, 다른 폴리오 항목은 422 O014, 없는 항목 404")
    void adjust_notAdjustable_returns422() throws Exception {
        long refundId = item("REFUND", "REFUND", 10000, "CARD", null, prepaidId);
        long refundedPaymentId = item("PAYMENT", "PAYMENT", -30000, "CARD", null, null);
        item("REFUND", "REFUND", 30000, "CARD", null, refundedPaymentId);
        long reversalId = item("ADJUSTMENT", "ADJUSTMENT", -18000, null, null, minibarId);
        long otherFolioId = data.insertFolio(data.insertReservation("IN_HOUSE"), "OPEN");
        long otherItem = data.insertItem(otherFolioId, "INCIDENTAL", "MINIBAR", 5000, null, null, "2026-12-04",
                null, null, adminId);

        for (long itemId : List.of(roomChargeId, prepaidId, refundId, refundedPaymentId, reversalId,
                otherItem)) {
            adjust(itemId, "정정")
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("O014"));
        }
        adjust(Long.MAX_VALUE, "정정")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));
        expectFieldError(send("adjustments", """
                { "refItemId": %d, "reason": "" }
                """.formatted(minibarId)), "reason");
    }

    @Test
    @DisplayName("이미 조정된 항목은 409 O015")
    void adjust_twice_returns409() throws Exception {
        adjust(minibarId, "정정").andExpect(status().isOk());

        adjust(minibarId, "정정")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("O015"));
    }

    @Test
    @DisplayName("같은 항목 동시 조정: 하나만 성공, 나머지 409 O015")
    void adjust_concurrent_onlyOneSucceeds() throws Exception {
        int threads = 5;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                results.add(executor.submit(() -> {
                    start.await();
                    return adjust(minibarId, "동시 정정").andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> result : results) {
                statuses.add(result.get());
            }
            assertThat(statuses).containsOnly(200, 409);
            assertThat(statuses).filteredOn(code -> code == 200).hasSize(1);
        } finally {
            executor.shutdownNow();
        }

        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM folio_item WHERE item_type = 'ADJUSTMENT' AND ref_item_id = ?",
                Integer.class, minibarId)).isEqualTo(1);
    }

    private ResultActions refund(long refItemId, String method, long amount, String reason) throws Exception {
        return send("refunds", """
                { "refItemId": %d, "method": "%s", "amount": %d, "reason": "%s" }
                """.formatted(refItemId, method, amount, reason));
    }

    private ResultActions adjust(long refItemId, String reason) throws Exception {
        return send("adjustments", """
                { "refItemId": %d, "reason": "%s" }
                """.formatted(refItemId, reason));
    }

    private ResultActions send(String path, String body) throws Exception {
        return mockMvc.perform(post("/api/folios/{id}/" + path, folioId).session(admin)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static void expectFieldError(ResultActions actions, String field) throws Exception {
        actions.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"))
                .andExpect(jsonPath("$.data[0].field").value(field));
    }

    private long item(String itemType, String code, long amount, String method, String stayDate, Long refItemId) {
        return data.insertItem(folioId, itemType, code, amount, method, stayDate, "2026-12-03", refItemId, null,
                adminId);
    }

    private void reservationStatus(String status) {
        doReturn(List.of(FolioTestData.view(reservationId, status, "2026-12-02", "2026-12-05")))
                .when(salesContract).findReservations(any());
    }

    private long balance() {
        return jdbcTemplate.queryForObject("SELECT sum(amount) FROM folio_item WHERE folio_id = ?", Long.class,
                folioId);
    }

    private Map<String, Object> audit(String targetType, long targetId) {
        return jdbcTemplate.queryForMap("""
                SELECT action, reason, after::text AS after FROM audit_log
                WHERE target_type = ? AND target_id = ? ORDER BY id DESC LIMIT 1
                """, targetType, targetId);
    }

    private static long itemId(ResultActions actions) throws Exception {
        String json = actions.andReturn().getResponse().getContentAsString();
        return Long.parseLong(json.replaceAll(".*\"itemId\":(\\d+).*", "$1"));
    }
}
