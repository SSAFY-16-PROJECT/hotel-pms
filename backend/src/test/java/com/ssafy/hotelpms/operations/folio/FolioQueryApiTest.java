package com.ssafy.hotelpms.operations.folio;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.contract.reservation.NightRateContract.NightRate;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class FolioQueryApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    SalesContractService salesContract;

    FolioTestData data;
    MockHttpSession admin;
    long adminId;
    long systemId;
    long reservationId;

    @BeforeEach
    void setUp() {
        data = new FolioTestData(jdbcTemplate);
        data.prepareBase();
        admin = data.login("folio-query-admin");
        adminId = data.user("folio-query-admin");
        systemId = data.systemUser();
        reservationId = data.insertReservation("IN_HOUSE");
    }

    @Test
    @DisplayName("조회: 잔액, 미전기 박, 받을 금액, 요약, 항목별 조정·환불 표시")
    void findFolio_returnsLedger() throws Exception {
        long folioId = data.insertFolio(reservationId, "OPEN");
        long prepaid = data.insertItem(folioId, "PAYMENT", "PREPAID", -630000, "CARD", null,
                "2026-11-20", null, "예약 선결제", adminId);
        data.insertItem(folioId, "ROOM_CHARGE", "ROOM", 210000, null, "2026-12-02", "2026-12-02", null, null,
                systemId);
        data.insertItem(folioId, "ROOM_CHARGE", "ROOM", 210000, null, "2026-12-03", "2026-12-03", null, null,
                systemId);
        long minibar = data.insertItem(folioId, "INCIDENTAL", "MINIBAR", 18000, null, null, "2026-12-03", null,
                "생수 2, 견과 1", adminId);
        long wrong = data.insertItem(folioId, "INCIDENTAL", "MINIBAR", 12000, null, null, "2026-12-03", null,
                "중복 입력", adminId);
        long reversal = data.insertItem(folioId, "ADJUSTMENT", "ADJUSTMENT", -12000, null, null, "2026-12-04",
                wrong, "위 미니바 중복 입력 정정", adminId);
        jdbcTemplate.update("UPDATE folio SET preauth_amount = 200000 WHERE id = ?", folioId);
        doReturn(List.of(FolioTestData.view(reservationId, "IN_HOUSE", "2026-12-02", "2026-12-05")))
                .when(salesContract).findReservations(List.of(reservationId));
        doReturn(List.of(night("2026-12-02"), night("2026-12-03"), night("2026-12-04")))
                .when(salesContract).findNightRates(reservationId);

        mockMvc.perform(get("/api/reservations/{id}/folio", reservationId).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.folioId").value(folioId))
                .andExpect(jsonPath("$.data.reservationStatus").value("IN_HOUSE"))
                .andExpect(jsonPath("$.data.status").value("OPEN"))
                .andExpect(jsonPath("$.data.balance").value(-192000))
                .andExpect(jsonPath("$.data.unpostedNights.length()").value(1))
                .andExpect(jsonPath("$.data.unpostedNights[0].stayDate").value("2026-12-04"))
                .andExpect(jsonPath("$.data.unpostedAmount").value(210000))
                .andExpect(jsonPath("$.data.projectedBalance").value(18000))
                .andExpect(jsonPath("$.data.amountDue").value(18000))
                .andExpect(jsonPath("$.data.remainingPrepaid").value(0))
                .andExpect(jsonPath("$.data.maxRefund").value(192000))
                .andExpect(jsonPath("$.data.preauthAmount").value(200000))
                .andExpect(jsonPath("$.data.preauthUsed").value(18000))
                .andExpect(jsonPath("$.data.summary.roomCharges").value(420000))
                .andExpect(jsonPath("$.data.summary.roomChargeNights").value(2))
                .andExpect(jsonPath("$.data.summary.incidentals").value(18000))
                .andExpect(jsonPath("$.data.summary.payments").value(-630000))
                .andExpect(jsonPath("$.data.summary.otherAdjustments").value(0))
                .andExpect(jsonPath("$.data.items.length()").value(6))
                .andExpect(jsonPath("$.data.items[0].itemId").value(prepaid))
                .andExpect(jsonPath("$.data.items[0].createdByName").value("folio-query-admin"))
                .andExpect(jsonPath("$.data.items[0].adjustable").value(false))
                .andExpect(jsonPath("$.data.items[0].refundedAmount").value(0))
                .andExpect(jsonPath("$.data.items[0].refundable").value(630000))
                .andExpect(jsonPath("$.data.items[1].createdByName").value("SYSTEM"))
                .andExpect(jsonPath("$.data.items[1].stayDate").value("2026-12-02"))
                .andExpect(jsonPath("$.data.items[1].refundable").value(nullValue()))
                .andExpect(jsonPath("$.data.items[3].itemId").value(minibar))
                .andExpect(jsonPath("$.data.items[3].adjustable").value(true))
                .andExpect(jsonPath("$.data.items[4].itemId").value(wrong))
                .andExpect(jsonPath("$.data.items[4].adjusted").value(true))
                .andExpect(jsonPath("$.data.items[4].adjustable").value(false))
                .andExpect(jsonPath("$.data.items[5].itemId").value(reversal))
                .andExpect(jsonPath("$.data.items[5].refItemId").value(wrong))
                .andExpect(jsonPath("$.data.items[5].adjustable").value(false))
                .andExpect(jsonPath("$.data.nightAuditRunning").value(false));
    }

    @Test
    @DisplayName("체크아웃일 이후 박과 전기된 박은 미전기에서 빠진다")
    void findFolio_excludesPostedAndAfterCheckOut() throws Exception {
        long folioId = data.insertFolio(reservationId, "OPEN");
        data.insertItem(folioId, "ROOM_CHARGE", "ROOM", 210000, null, "2026-12-02", "2026-12-02", null, null,
                systemId);
        doReturn(List.of(FolioTestData.view(reservationId, "IN_HOUSE", "2026-12-02", "2026-12-03")))
                .when(salesContract).findReservations(List.of(reservationId));
        doReturn(List.of(night("2026-12-02"), night("2026-12-03")))
                .when(salesContract).findNightRates(reservationId);

        mockMvc.perform(get("/api/reservations/{id}/folio", reservationId).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.unpostedNights.length()").value(0))
                .andExpect(jsonPath("$.data.amountDue").value(210000))
                .andExpect(jsonPath("$.data.preauthAmount").value(nullValue()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CANCELLED", "NO_SHOW"})
    @DisplayName("취소, 노쇼 예약은 미전기 박과 받을 금액이 없다")
    void findFolio_notStayed_hasNoAmountDue(String reservationStatus) throws Exception {
        data.insertFolio(reservationId, "CLOSED");
        doReturn(List.of(FolioTestData.view(reservationId, reservationStatus, "2026-12-04", "2026-12-05")))
                .when(salesContract).findReservations(List.of(reservationId));
        doReturn(List.of(night("2026-12-04"))).when(salesContract).findNightRates(reservationId);

        mockMvc.perform(get("/api/reservations/{id}/folio", reservationId).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.balance").value(0))
                .andExpect(jsonPath("$.data.unpostedNights.length()").value(0))
                .andExpect(jsonPath("$.data.amountDue").value(0));
    }

    @Test
    @DisplayName("폴리오가 없으면 404")
    void findFolio_noFolio_returns404() throws Exception {
        mockMvc.perform(get("/api/reservations/{id}/folio", reservationId).session(admin))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));
    }

    @Test
    @DisplayName("예약을 찾지 못하면 404")
    void findFolio_noReservation_returns404() throws Exception {
        data.insertFolio(reservationId, "OPEN");
        doReturn(List.of()).when(salesContract).findReservations(List.of(reservationId));

        mockMvc.perform(get("/api/reservations/{id}/folio", reservationId).session(admin))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));
    }

    private static NightRate night(String stayDate) {
        return new NightRate(LocalDate.parse(stayDate), 210000);
    }
}
