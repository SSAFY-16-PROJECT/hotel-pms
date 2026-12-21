package com.ssafy.hotelpms.operations.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.OutOfOrderCommand;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.RoomCount;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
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
class RoomOutOfOrderApiTest {

    private static final LocalDate DEC_04 = LocalDate.parse("2026-12-04");
    private static final LocalDate DEC_05 = LocalDate.parse("2026-12-05");
    private static final LocalDate DEC_06 = LocalDate.parse("2026-12-06");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    SalesContractService salesContract;

    RoomTestData data;
    MockHttpSession admin;
    long adminId;
    long roomId;

    @BeforeEach
    void setUp() {
        data = new RoomTestData(jdbcTemplate);
        admin = data.login("ooo-admin", Role.ADMIN);
        adminId = data.userId("ooo-admin");
        data.resetBase();
        roomId = data.insertRoom("9401", 94, 3, "INSPECTED", "{}", null, true);
    }

    @Test
    @DisplayName("영향: 날짜별 재고 변화, 오버부킹 날짜, 겹치는 배정")
    void findImpact_withCountsAndAssignment_returnsImpact() throws Exception {
        long reservationId = data.insertAssignment(roomId, "2026-12-05", "2026-12-07", null);
        doReturn(List.of(new RoomCount(DEC_04, 12, 0, 10), new RoomCount(DEC_05, 12, 0, 12)))
                .when(salesContract).findCounts(3, DEC_04, DEC_05);
        doReturn(List.of(view(reservationId, "R261128-0031", "박지훈", "CONFIRMED", DEC_05, "2026-12-07")))
                .when(salesContract).findReservations(List.of(reservationId));

        impact("2026-12-04", "2026-12-05")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roomNo").value("9401"))
                .andExpect(jsonPath("$.data.roomTypeCode").value("DLX"))
                .andExpect(jsonPath("$.data.roomTypeName").value("디럭스"))
                .andExpect(jsonPath("$.data.days[0].actualRoomsAfter").value(11))
                .andExpect(jsonPath("$.data.days[0].overAfter").value(0))
                .andExpect(jsonPath("$.data.days[1].overAfter").value(1))
                .andExpect(jsonPath("$.data.overbookingDates[0]").value("2026-12-05"))
                .andExpect(jsonPath("$.data.overbookingDates.length()").value(1))
                .andExpect(jsonPath("$.data.assignedReservations[0].reservationNo").value("R261128-0031"))
                .andExpect(jsonPath("$.data.assignedReservations[0].guestName").value("박지훈"))
                .andExpect(jsonPath("$.data.assignedReservations[0].assignmentStartDate").value("2026-12-05"))
                .andExpect(jsonPath("$.data.assignedReservations[0].assignmentEndDate").value("2026-12-07"))
                .andExpect(jsonPath("$.data.canRegister").value(false));
    }

    @Test
    @DisplayName("영향: 고장 시작일에 끝나는 배정은 겹치지 않음")
    void findImpact_assignmentEndingOnStartDate_doesNotOverlap() throws Exception {
        data.insertAssignment(roomId, "2026-12-02", "2026-12-04", "IN_HOUSE");

        impact("2026-12-04", "2026-12-05")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.assignedReservations.length()").value(0))
                .andExpect(jsonPath("$.data.canRegister").value(true));
    }

    @Test
    @DisplayName("영향: 날짜 빔·영업일 전·끝이 시작보다 앞이면 400, 없는 호실 404")
    void findImpact_invalidPeriodOrMissingRoom_isRejected() throws Exception {
        expectFieldError(impact(null, "2026-12-05"), "startDate", "시작일을 입력하십시오");
        expectFieldError(impact("2026-12-03", "2026-12-05"), "startDate", "시작일은 영업일 이후여야 합니다");
        expectFieldError(impact("2026-12-05", "2026-12-04"), "endDate", "마지막 날은 시작일 이후여야 합니다");
        mockMvc.perform(get("/api/rooms/0/out-of-order/impact").session(admin)
                        .param("startDate", "2026-12-04").param("endDate", "2026-12-05"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("영향: 사용 안 함 호실 O062, 다른 고장과 겹치면 O061과 그 고장")
    void findImpact_inactiveOrOverlap_isRejected() throws Exception {
        long inactive = data.insertRoom("9402", 94, 3, "CLEAN", "{}", null, false);
        long existing = data.insertOutOfOrder(roomId, "2026-12-05", "2026-12-08", "보일러", false);
        data.insertOutOfOrder(roomId, "2026-12-04", "2026-12-04", "해제됨", true);

        mockMvc.perform(get("/api/rooms/{id}/out-of-order/impact", inactive).session(admin)
                        .param("startDate", "2026-12-04").param("endDate", "2026-12-05"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O062"));
        impact("2026-12-04", "2026-12-05")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O061"))
                .andExpect(jsonPath("$.data.id").value(existing))
                .andExpect(jsonPath("$.data.startDate").value("2026-12-05"))
                .andExpect(jsonPath("$.data.endDate").value("2026-12-08"));
    }

    @Test
    @DisplayName("등록: 저장, 재고 −1, 등록 뒤 재고로 오버부킹 날짜, 감사 로그 CREATE")
    void register_valid_savesAndReducesRoomCount() throws Exception {
        doReturn(List.of(new RoomCount(DEC_04, 12, 1, 11), new RoomCount(DEC_05, 12, 1, 12)))
                .when(salesContract).findCounts(3, DEC_04, DEC_05);

        register("2026-12-04", "2026-12-05", " 에어컨 고장 ")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roomId").value(roomId))
                .andExpect(jsonPath("$.data.roomNo").value("9401"))
                .andExpect(jsonPath("$.data.reason").value("에어컨 고장"))
                .andExpect(jsonPath("$.data.createdBy").value(adminId))
                .andExpect(jsonPath("$.data.createdAt").exists())
                .andExpect(jsonPath("$.data.overbookingDates.length()").value(1))
                .andExpect(jsonPath("$.data.overbookingDates[0]").value("2026-12-05"));

        verify(salesContract).reduceForOutOfOrder(new OutOfOrderCommand(3, DEC_04, DEC_05, adminId));
        Map<String, Object> audit = lastAudit();
        assertThat(audit.get("action")).isEqualTo("CREATE");
        assertThat(audit.get("after_reason")).isEqualTo("에어컨 고장");
    }

    @Test
    @DisplayName("등록: 겹치는 배정이 있으면 O060과 예약 목록, 저장하지 않음")
    void register_withAssignment_isRejected() throws Exception {
        data.insertAssignment(roomId, "2026-12-03", "2026-12-05", "IN_HOUSE");

        register("2026-12-04", "2026-12-04", "누수")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O060"))
                .andExpect(jsonPath("$.message").value("배정된 예약 1건을 먼저 다른 호실로 옮기십시오"))
                .andExpect(jsonPath("$.data.reservations.length()").value(1))
                .andExpect(jsonPath("$.data.reservations[0].assignmentStartDate").value("2026-12-03"));

        verify(salesContract, never()).reduceForOutOfOrder(any());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM room_out_of_order WHERE room_id = ?", Long.class, roomId)).isZero();
    }

    @Test
    @DisplayName("등록: 사유가 비면 400")
    void register_blankReason_isInvalid() throws Exception {
        expectFieldError(register("2026-12-04", "2026-12-04", " "), "reason", "사유를 입력하십시오");
    }

    @Test
    @DisplayName("해제: 이미 시작한 고장은 끝을 영업일 − 1로 줄이고 남은 기간 재고 +1, 호실 DIRTY")
    void release_started_endsEarlyAndMarksDirty() throws Exception {
        long oooId = data.insertOutOfOrder(roomId, "2026-12-02", "2026-12-06", "에어컨 교체", false);

        release(roomId, oooId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.startDate").value("2026-12-02"))
                .andExpect(jsonPath("$.data.endDate").value("2026-12-03"))
                .andExpect(jsonPath("$.data.releasedAt").doesNotExist())
                .andExpect(jsonPath("$.data.restoredFrom").value("2026-12-04"))
                .andExpect(jsonPath("$.data.restoredTo").value("2026-12-06"))
                .andExpect(jsonPath("$.data.hkStatus").value("DIRTY"));

        verify(salesContract).restoreForOutOfOrder(new OutOfOrderCommand(3, DEC_04, DEC_06, adminId));
        Map<String, Object> audit = lastAudit();
        assertThat(audit.get("action")).isEqualTo("RELEASE");
        assertThat(audit.get("before_end_date")).isEqualTo("2026-12-06");
        assertThat(audit.get("after_end_date")).isEqualTo("2026-12-03");
        assertThat(audit.get("after_hk_status")).isEqualTo("DIRTY");
    }

    @Test
    @DisplayName("해제: 시작 전 고장은 해제 시각을 남기고 전 기간 재고 +1, 청소 상태 그대로")
    void release_notStarted_releasesWholePeriod() throws Exception {
        long oooId = data.insertOutOfOrder(roomId, "2026-12-04", "2026-12-05", "점검", false);

        release(roomId, oooId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.endDate").value("2026-12-05"))
                .andExpect(jsonPath("$.data.releasedAt").exists())
                .andExpect(jsonPath("$.data.restoredFrom").value("2026-12-04"))
                .andExpect(jsonPath("$.data.restoredTo").value("2026-12-05"))
                .andExpect(jsonPath("$.data.hkStatus").value("INSPECTED"));

        verify(salesContract).restoreForOutOfOrder(new OutOfOrderCommand(3, DEC_04, DEC_05, adminId));
        assertThat(lastAudit().get("after_hk_status")).isNull();
    }

    @Test
    @DisplayName("해제: 해제됐거나 끝난 고장 O063, 다른 호실의 고장 404")
    void release_endedOrOtherRoom_isRejected() throws Exception {
        long released = data.insertOutOfOrder(roomId, "2026-12-10", "2026-12-11", "해제됨", true);
        long ended = data.insertOutOfOrder(roomId, "2026-12-01", "2026-12-03", "끝남", false);
        long otherRoom = data.insertRoom("9402", 94, 3, "CLEAN", "{}", null, true);
        long otherOoo = data.insertOutOfOrder(otherRoom, "2026-12-10", "2026-12-11", "다른 호실", false);

        release(roomId, released).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("O063"));
        release(roomId, ended).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("O063"));
        release(roomId, otherOoo).andExpect(status().isNotFound());
        verify(salesContract, never()).restoreForOutOfOrder(any());
    }

    @Test
    @DisplayName("하우스키핑 계정은 영향·등록·해제 403")
    void housekeeping_isForbidden() throws Exception {
        MockHttpSession housekeeper = data.login("ooo-hk", Role.HOUSEKEEPING);
        long oooId = data.insertOutOfOrder(roomId, "2026-12-10", "2026-12-11", "점검", false);

        mockMvc.perform(get("/api/rooms/{id}/out-of-order/impact", roomId).session(housekeeper)
                        .param("startDate", "2026-12-04").param("endDate", "2026-12-05"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/rooms/{id}/out-of-order", roomId).session(housekeeper)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startDate\":\"2026-12-04\",\"endDate\":\"2026-12-04\",\"reason\":\"x\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/rooms/{id}/out-of-order/{oooId}/release", roomId, oooId).session(housekeeper))
                .andExpect(status().isForbidden());
        verify(salesContract, never()).findCounts(anyLong(), any(), any());
    }

    private ResultActions impact(String startDate, String endDate) throws Exception {
        var request = get("/api/rooms/{id}/out-of-order/impact", roomId).session(admin);
        if (startDate != null) {
            request.param("startDate", startDate);
        }
        if (endDate != null) {
            request.param("endDate", endDate);
        }
        return mockMvc.perform(request);
    }

    private ResultActions register(String startDate, String endDate, String reason) throws Exception {
        return mockMvc.perform(post("/api/rooms/{id}/out-of-order", roomId).session(admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"startDate":"%s","endDate":"%s","reason":"%s"}
                        """.formatted(startDate, endDate, reason)));
    }

    private ResultActions release(long targetRoomId, long oooId) throws Exception {
        return mockMvc.perform(post("/api/rooms/{id}/out-of-order/{oooId}/release", targetRoomId, oooId)
                .session(admin));
    }

    private void expectFieldError(ResultActions result, String field, String message) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"))
                .andExpect(jsonPath("$.data[0].field").value(field))
                .andExpect(jsonPath("$.data[0].message").value(message));
    }

    private Map<String, Object> lastAudit() {
        return jdbcTemplate.queryForMap("""
                SELECT action, after ->> 'reason' AS after_reason,
                       before ->> 'endDate' AS before_end_date, after ->> 'endDate' AS after_end_date,
                       after ->> 'hkStatus' AS after_hk_status
                FROM audit_log WHERE target_type = 'ROOM_OUT_OF_ORDER' AND actor_id = ?
                ORDER BY id DESC LIMIT 1
                """, adminId);
    }

    private static ReservationView view(long reservationId, String reservationNo, String guestName, String status,
            LocalDate checkIn, String checkOut) {
        return new ReservationView(reservationId, reservationNo, status, "FRONT", null, 1, guestName, 3, 3,
                "STANDARD", checkIn, LocalDate.parse(checkOut), 2, 0, null, null, "FREE_CANCEL", 300000, 0);
    }
}
