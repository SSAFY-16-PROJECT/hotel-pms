package com.ssafy.hotelpms.operations.folio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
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
class FolioCommandApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    DataSource dataSource;

    @MockitoSpyBean
    SalesContractService salesContract;

    FolioTestData data;
    MockHttpSession admin;
    long adminId;
    long reservationId;
    long folioId;

    @BeforeEach
    void setUp() {
        data = new FolioTestData(jdbcTemplate);
        data.prepareBase();
        admin = data.login("folio-command-admin");
        adminId = data.user("folio-command-admin");
        reservationId = data.insertReservation("IN_HOUSE");
        folioId = data.insertFolio(reservationId, "OPEN");
        data.insertItem(folioId, "PAYMENT", "PREPAID", -630000, "CARD", null, "2026-11-20", null, null, adminId);
        reservationStatus("IN_HOUSE");
    }

    @Test
    @DisplayName("항목 추가: 부대 매출은 양수, 영업일·작성자 저장, 감사 로그 없음")
    void addItem_incidental_savesItem() throws Exception {
        String body = """
                { "itemType": "INCIDENTAL", "code": "MINIBAR", "amount": 18000, "description": " 생수 2, 견과 1 " }
                """;

        long itemId = itemId(addItem(body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.itemType").value("INCIDENTAL"))
                .andExpect(jsonPath("$.data.code").value("MINIBAR"))
                .andExpect(jsonPath("$.data.amount").value(18000))
                .andExpect(jsonPath("$.data.method").value(nullValue()))
                .andExpect(jsonPath("$.data.businessDate").value("2026-12-04"))
                .andExpect(jsonPath("$.data.description").value("생수 2, 견과 1"))
                .andExpect(jsonPath("$.data.createdByName").value("folio-command-admin"))
                .andExpect(jsonPath("$.data.adjustable").value(true))
                .andExpect(jsonPath("$.data.balance").value(-612000)));

        assertThat(jdbcTemplate.queryForObject("SELECT created_by FROM folio_item WHERE id = ?", Long.class, itemId))
                .isEqualTo(adminId);
        assertThat(auditCount(itemId)).isZero();
    }

    @Test
    @DisplayName("보상·할인: 음수 조정, 원 항목 없음, 감사 로그 CREATE와 사유")
    void addItem_compensation_savesNegativeAdjustment() throws Exception {
        String body = """
                { "itemType": "ADJUSTMENT", "code": "MINIBAR", "amount": 20000, "description": "객실 불편 보상" }
                """;

        long itemId = itemId(addItem(body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.itemType").value("ADJUSTMENT"))
                .andExpect(jsonPath("$.data.code").value("ADJUSTMENT"))
                .andExpect(jsonPath("$.data.amount").value(-20000))
                .andExpect(jsonPath("$.data.refItemId").value(nullValue()))
                .andExpect(jsonPath("$.data.balance").value(-650000)));

        Map<String, Object> audit = jdbcTemplate.queryForMap("""
                SELECT actor_id, action, reason, after::text AS after FROM audit_log
                WHERE target_type = 'FOLIO_ITEM' AND target_id = ?
                """, itemId);
        assertThat(audit.get("actor_id")).isEqualTo(adminId);
        assertThat(audit.get("action")).isEqualTo("CREATE");
        assertThat(audit.get("reason")).isEqualTo("객실 불편 보상");
        assertThat((String) audit.get("after")).contains("\"amount\": -20000");
    }

    @Test
    @DisplayName("입력 오류: 보상 사유 없음, 부대 매출 코드 없음·틀림, 허용 안 된 종류, 0원, 1억 원 초과, 200자 초과")
    void addItem_invalidInput_returns400() throws Exception {
        expectFieldError(addItem("""
                { "itemType": "ADJUSTMENT", "amount": 20000, "description": "  " }
                """), "description");
        expectFieldError(addItem("""
                { "itemType": "INCIDENTAL", "amount": 18000 }
                """), "code");
        expectFieldError(addItem("""
                { "itemType": "INCIDENTAL", "code": "PAYMENT", "amount": 18000 }
                """), "code");
        expectFieldError(addItem("""
                { "itemType": "PAYMENT", "amount": 18000 }
                """), "itemType");
        expectFieldError(addItem("""
                { "itemType": "INCIDENTAL", "code": "MINIBAR", "amount": 0 }
                """), "amount")
                .andExpect(jsonPath("$.data[0].message").value("0원보다 큰 금액을 입력하십시오"));
        expectFieldError(addItem("""
                { "itemType": "INCIDENTAL", "code": "MINIBAR", "amount": 100000001 }
                """), "amount")
                .andExpect(jsonPath("$.data[0].message").value("1억 원 이하로 입력하십시오"));
        expectFieldError(addItem("""
                { "itemType": "INCIDENTAL", "code": "MINIBAR", "amount": 1000, "description": "%s" }
                """.formatted("가".repeat(201))), "description");

        assertThat(itemCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("닫힌 폴리오는 422 O010")
    void addItem_closedFolio_returns422() throws Exception {
        jdbcTemplate.update("UPDATE folio SET status = 'CLOSED', closed_at = now() WHERE id = ?", folioId);

        addItem(minibarBody())
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O010"));
    }

    @Test
    @DisplayName("투숙 중이 아닌 예약은 422 O011")
    void addItem_notInHouse_returns422() throws Exception {
        reservationStatus("CONFIRMED");

        addItem(minibarBody())
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O011"));
        assertThat(itemCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("없는 폴리오는 404")
    void addItem_noFolio_returns404() throws Exception {
        mockMvc.perform(post("/api/folios/{id}/items", Long.MAX_VALUE).session(admin)
                        .contentType(MediaType.APPLICATION_JSON).content(minibarBody()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));
    }

    @Test
    @DisplayName("일 마감 실행 기록이 잠겨 있으면 409 C006, 잠겨 있지 않으면 기록")
    void addItem_nightAuditRunning_returns409() throws Exception {
        jdbcTemplate.update("""
                INSERT INTO night_audit_run (business_date, trigger_type, status, run_by, started_at, attempt_count)
                VALUES (DATE '2026-12-04', 'MANUAL', 'RUNNING', ?, now(), 1)
                ON CONFLICT (business_date) DO NOTHING
                """, adminId);
        try (Connection auditConnection = dataSource.getConnection()) {
            auditConnection.setAutoCommit(false);
            try (Statement statement = auditConnection.createStatement()) {
                statement.execute("SELECT id FROM night_audit_run WHERE business_date = DATE '2026-12-04' "
                        + "FOR UPDATE NOWAIT");
            }

            addItem(minibarBody())
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("C006"));
            recordPayment("""
                    { "method": "CARD", "amount": 12000 }
                    """)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("C006"));
            assertThat(itemCount()).isEqualTo(1);

            auditConnection.rollback();
        }

        addItem(minibarBody()).andExpect(status().isOk());
        jdbcTemplate.update("DELETE FROM night_audit_run WHERE business_date = DATE '2026-12-04'");
    }

    @Test
    @DisplayName("결제 입력: 음수 PAYMENT, 수단 저장, 받을 금액보다 많아도 저장")
    void recordPayment_savesNegativePayment() throws Exception {
        recordPayment("""
                { "method": "CASH", "amount": 700000, "description": "체크아웃 정산" }
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.itemType").value("PAYMENT"))
                .andExpect(jsonPath("$.data.code").value("PAYMENT"))
                .andExpect(jsonPath("$.data.amount").value(-700000))
                .andExpect(jsonPath("$.data.method").value("CASH"))
                .andExpect(jsonPath("$.data.adjustable").value(true))
                .andExpect(jsonPath("$.data.refundedAmount").value(0))
                .andExpect(jsonPath("$.data.refundable").value(700000))
                .andExpect(jsonPath("$.data.balance").value(-1330000));
    }

    @Test
    @DisplayName("결제 입력 오류: 수단 없음 400, 투숙 중 아님 O011")
    void recordPayment_invalid_rejects() throws Exception {
        expectFieldError(recordPayment("""
                { "amount": 12000 }
                """), "method");

        reservationStatus("CHECKED_OUT");
        recordPayment("""
                { "method": "CARD", "amount": 12000 }
                """)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O011"));
    }

    private ResultActions addItem(String body) throws Exception {
        return mockMvc.perform(post("/api/folios/{id}/items", folioId).session(admin)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions recordPayment(String body) throws Exception {
        return mockMvc.perform(post("/api/folios/{id}/payments", folioId).session(admin)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String minibarBody() {
        return """
                { "itemType": "INCIDENTAL", "code": "MINIBAR", "amount": 18000 }
                """;
    }

    private static ResultActions expectFieldError(ResultActions actions, String field) throws Exception {
        return actions.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"))
                .andExpect(jsonPath("$.data[0].field").value(field));
    }

    private void reservationStatus(String status) {
        doReturn(List.of(FolioTestData.view(reservationId, status, "2026-12-02", "2026-12-05")))
                .when(salesContract).findReservations(any());
    }

    private static long itemId(ResultActions actions) throws Exception {
        String json = actions.andReturn().getResponse().getContentAsString();
        return Long.parseLong(json.replaceAll(".*\"itemId\":(\\d+).*", "$1"));
    }

    private int itemCount() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM folio_item WHERE folio_id = ?", Integer.class,
                folioId);
    }

    private int auditCount(long itemId) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM audit_log WHERE target_type = 'FOLIO_ITEM' AND target_id = ?",
                Integer.class, itemId);
    }
}
