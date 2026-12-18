package com.ssafy.hotelpms.sales.inventory;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.sales.roomtype.RoomTypeTestData;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class InventoryCalendarApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    RoomTypeTestData data;
    MockHttpSession admin;
    long typeId;
    long flexId;
    long nrId;

    @BeforeEach
    void setUp() {
        data = new RoomTypeTestData(jdbcTemplate);
        admin = data.login("inventory-admin", Role.ADMIN);
        deleteChannelRows();
        data.resetBase();
        data.ensureRatePlans();
        flexId = data.ratePlanId("RT_FLEX");
        nrId = data.ratePlanId("RT_NR");
        typeId = data.insertRoomType("T90", 90, "0.050", true);
        insertInventory("2026-12-04", 40, 1, 40, false, 1);
        insertInventory("2026-12-05", 40, 0, 31, false, 2);
        insertInventory("2026-12-06", 40, 0, 0, true, 1);
        insertRate(flexId, "2026-12-04", 119_000);
        insertRate(nrId, "2026-12-04", 107_000);
        insertRate(flexId, "2026-12-05", 139_000);
    }

    @AfterEach
    void tearDown() {
        deleteChannelRows();
        data.deleteTestTypes();
    }

    @Test
    @DisplayName("달력: 타입 요약, 요금제, 재고 있는 날만 날짜 순, 계산 값, 요금 없으면 null, 오버부킹 건, 최근 전송")
    void findCalendar_returnsGrid() throws Exception {
        jdbcTemplate.update("""
                INSERT INTO overbooking_case (room_type_id, stay_date, over_count, over_limit, status, created_at)
                VALUES (?, DATE '2026-12-04', 1, false, 'OPEN', now()),
                       (?, DATE '2026-12-05', 1, false, 'RESOLVED', now())
                """, typeId, typeId);
        long caseId = jdbcTemplate.queryForObject(
                "SELECT id FROM overbooking_case WHERE room_type_id = ? AND status = 'OPEN'", Long.class, typeId);
        jdbcTemplate.update("""
                INSERT INTO outbox_message (message_type, merge_key, status, attempts, created_at, sent_at)
                VALUES ('ARI_UPDATE', ?, 'SENT', 1, now(), TIMESTAMPTZ '2026-12-04 12:31:00+09'),
                       ('ARI_UPDATE', ?, 'RETRY_WAIT', 2, now(), NULL),
                       ('ARI_UPDATE', ?, 'SENT', 1, now(), TIMESTAMPTZ '2026-12-04 10:00:00+09')
                """, "ARI:" + typeId + ":2026-12-04", "ARI:" + typeId + ":2026-12-05", "ARI:" + typeId + ":2026-12-06");
        data.setRoomCount(typeId, RoomTypeTestData.BUSINESS_DATE, 40);

        calendar("T90", "2026-12-04", "2026-12-07")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.businessDate").value("2026-12-04"))
                .andExpect(jsonPath("$.data.roomType.id").value(typeId))
                .andExpect(jsonPath("$.data.roomType.code").value("T90"))
                .andExpect(jsonPath("$.data.roomType.roomCount").value(40))
                .andExpect(jsonPath("$.data.roomType.overbookRate").value(0.05))
                .andExpect(jsonPath("$.data.roomType.overbookAllowance").value(2))
                .andExpect(jsonPath("$.data.ratePlans[?(@.id == %d)].code".formatted(flexId)).value(Matchers.contains("RT_FLEX")))
                .andExpect(jsonPath("$.data.lastAriSentAt").value("2026-12-04T12:31:00+09:00"))
                .andExpect(jsonPath("$.data.days.length()").value(3))
                .andExpect(jsonPath("$.data.days[*].date").value(Matchers.contains("2026-12-04", "2026-12-05", "2026-12-06")))
                .andExpect(jsonPath("$.data.days[0].outOfOrderCount").value(1))
                .andExpect(jsonPath("$.data.days[0].actualRooms").value(39))
                .andExpect(jsonPath("$.data.days[0].soldCount").value(40))
                .andExpect(jsonPath("$.data.days[0].frontAvailable").value(-1))
                .andExpect(jsonPath("$.data.days[0].otaAvailable").value(1))
                .andExpect(jsonPath("$.data.days[0].overbookingCaseId").value(caseId))
                .andExpect(jsonPath("$.data.days[0].ari.status").value("SENT"))
                .andExpect(jsonPath("$.data.days[0].rates[?(@.ratePlanId == %d)].amount".formatted(nrId)).value(Matchers.contains(107_000)))
                .andExpect(jsonPath("$.data.days[1].frontAvailable").value(9))
                .andExpect(jsonPath("$.data.days[1].otaAvailable").value(11))
                .andExpect(jsonPath("$.data.days[1].minStay").value(2))
                .andExpect(jsonPath("$.data.days[1].overbookingCaseId").doesNotExist())
                .andExpect(jsonPath("$.data.days[1].ari.status").value("RETRY_WAIT"))
                .andExpect(jsonPath("$.data.days[1].ari.attempts").value(2))
                .andExpect(jsonPath("$.data.days[1].rates[?(@.ratePlanId == %d)].amount".formatted(nrId)).value(Matchers.contains((Object) null)))
                .andExpect(jsonPath("$.data.days[2].stopSell").value(true))
                .andExpect(jsonPath("$.data.days[2].otaAvailable").value(0))
                .andExpect(jsonPath("$.data.days[2].ari.status").value("SENT"));
    }

    @Test
    @DisplayName("달력: 전송 기록이 없으면 ari와 최근 전송 시각이 null")
    void findCalendar_noOutbox_nulls() throws Exception {
        calendar("T90", "2026-12-04", "2026-12-04")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.lastAriSentAt").doesNotExist())
                .andExpect(jsonPath("$.data.days[0].ari").doesNotExist());
    }

    @Test
    @DisplayName("달력: 끝이 시작보다 빠르면 400, 31일 넘으면 422 S008, 없는 타입 404, 쿼리 빠지면 400")
    void findCalendar_invalidQuery() throws Exception {
        calendar("T90", "2026-12-05", "2026-12-04")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"))
                .andExpect(jsonPath("$.data[0].field").value("to"));
        calendar("T90", "2026-12-04", "2027-01-03")
                .andExpect(status().isOk());
        calendar("T90", "2026-12-04", "2027-01-04")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("S008"));
        calendar("NOPE", "2026-12-04", "2026-12-05")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));
        mockMvc.perform(get("/api/inventory").param("type", "T90").param("from", "2026-12-04").session(admin))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"));
    }

    @Test
    @DisplayName("달력: 하우스키핑은 403")
    void findCalendar_housekeeping_forbidden() throws Exception {
        mockMvc.perform(get("/api/inventory").param("type", "T90").param("from", "2026-12-04")
                        .param("to", "2026-12-05").session(data.login("inventory-hk", Role.HOUSEKEEPING)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A002"));
    }

    private ResultActions calendar(String type, String from, String to) throws Exception {
        return mockMvc.perform(get("/api/inventory").session(admin)
                .param("type", type).param("from", from).param("to", to));
    }

    private void insertInventory(String date, int roomCount, int outOfOrder, int sold, boolean stopSell, int minStay) {
        jdbcTemplate.update("""
                INSERT INTO inventory (room_type_id, stay_date, room_count, out_of_order_count, sold_count,
                                       stop_sell, min_stay)
                VALUES (?, ?::date, ?, ?, ?, ?, ?)
                """, typeId, date, roomCount, outOfOrder, sold, stopSell, minStay);
    }

    private void insertRate(long ratePlanId, String date, long amount) {
        jdbcTemplate.update("INSERT INTO daily_rate (room_type_id, rate_plan_id, stay_date, amount) VALUES (?, ?, ?::date, ?)",
                typeId, ratePlanId, date, amount);
    }

    private void deleteChannelRows() {
        jdbcTemplate.update("DELETE FROM overbooking_case WHERE room_type_id IN " + RoomTypeTestData.TEST_TYPES);
        jdbcTemplate.update("""
                DELETE FROM outbox_message
                WHERE merge_key LIKE 'ARI:%' AND split_part(merge_key, ':', 2)::bigint IN
                """ + RoomTypeTestData.TEST_TYPES);
    }
}
