package com.ssafy.hotelpms.operations.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.exception.ErrorCode;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.RoomCountCommand;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RoomCommandApiTest {

    private static final LocalDate BUSINESS_DATE = LocalDate.parse(RoomTestData.BUSINESS_DATE);

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    SalesContractService salesContract;

    RoomTestData data;
    MockHttpSession admin;
    long adminId;

    @BeforeEach
    void setUp() {
        data = new RoomTestData(jdbcTemplate);
        admin = data.login("room-cmd-admin", Role.ADMIN);
        adminId = data.userId("room-cmd-admin");
        data.resetBase();
    }

    @Test
    @DisplayName("등록: DIRTY로 저장, 타입 +1, 감사 로그 CREATE")
    void createRoom_active_savesDirtyAndAddsRoomCount() throws Exception {
        create("""
                {"roomNo":" 9301 ","floor":93,"roomTypeId":4,"features":["HIGH_FLOOR","CORNER","CORNER"],
                 "memo":"  ","active":true}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roomNo").value("9301"))
                .andExpect(jsonPath("$.data.roomTypeCode").value("STE"))
                .andExpect(jsonPath("$.data.features.length()").value(2))
                .andExpect(jsonPath("$.data.memo").doesNotExist())
                .andExpect(jsonPath("$.data.hkStatus").value("DIRTY"))
                .andExpect(jsonPath("$.data.outOfOrder").doesNotExist())
                .andExpect(jsonPath("$.data.hasFutureAssignment").value(false))
                .andExpect(jsonPath("$.data.version").value(0));

        verify(salesContract).changeRoomCount(new RoomCountCommand(4, 1, BUSINESS_DATE, adminId));
        Map<String, Object> audit = lastAudit();
        assertThat(audit.get("action")).isEqualTo("CREATE");
        assertThat(audit.get("after_room_no")).isEqualTo("9301");
    }

    @Test
    @DisplayName("등록: 사용 안 함이면 재고 계약을 부르지 않음")
    void createRoom_inactive_doesNotChangeRoomCount() throws Exception {
        create(body("9301", 93, 1, "[]", false)).andExpect(status().isOk());

        verify(salesContract, never()).changeRoomCount(any());
    }

    @Test
    @DisplayName("등록: 번호 중복, 없는 타입, 없는 특징, 반대 특징은 400")
    void createRoom_invalidInput_returnsFieldError() throws Exception {
        data.insertRoom("9301", 93, 1, "CLEAN", "{}", null, true);

        expectFieldError(create(body("9301", 93, 1, "[]", true)), "roomNo", "이미 있는 호실 번호입니다");
        expectFieldError(create(body("9302", 93, 99, "[]", true)), "roomTypeId", "객실 타입을 고르십시오");
        expectFieldError(create(body("9302", 93, 1, "[\"SEA_VIEW\"]", true)), "features", "없는 객실 태그입니다");
        expectFieldError(create(body("9302", 93, 1, "[\"HIGH_FLOOR\",\"LOW_FLOOR\"]", true)),
                "features", "함께 고를 수 없는 특징입니다");
        expectFieldError(create(body("9302", 0, 1, "[]", true)), "floor", "층은 1 이상이어야 합니다");
        verify(salesContract, never()).changeRoomCount(any());
    }

    @Test
    @DisplayName("수정: 번호·층·특징·메모 변경은 버전 +1, 바뀐 칸만 감사 로그")
    void updateRoom_basicFields_recordsChangedFieldsOnly() throws Exception {
        long roomId = data.insertRoom("9301", 93, 1, "INSPECTED", "{CORNER}", "[12-02 10:15 청소] 소음", true);

        update(roomId, body("9309", 93, 1, "[\"CORNER\",\"BATHTUB\"]", true, null, 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roomNo").value("9309"))
                .andExpect(jsonPath("$.data.memo").doesNotExist())
                .andExpect(jsonPath("$.data.hkStatus").value("INSPECTED"))
                .andExpect(jsonPath("$.data.version").value(1));

        verify(salesContract, never()).changeRoomCount(any());
        Map<String, Object> audit = lastAudit();
        assertThat(audit.get("action")).isEqualTo("UPDATE");
        assertThat(audit.get("before_keys")).isEqualTo("features,memo,roomNo");
        assertThat(audit.get("after_room_no")).isEqualTo("9309");
    }

    @Test
    @DisplayName("수정: 버전이 다르면 409, 없는 호실은 404")
    void updateRoom_staleOrMissing_returnsConflictOrNotFound() throws Exception {
        long roomId = data.insertRoom("9301", 93, 1, "CLEAN", "{}", null, true);

        update(roomId, body("9301", 93, 1, "[]", true, null, 3))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("C004"));
        update(0, body("9301", 93, 1, "[]", true, null, 0))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));
    }

    @Test
    @DisplayName("수정: 사용 중 호실 타입 변경은 타입 id 순으로 −1, +1")
    void updateRoom_changeTypeOfActiveRoom_movesRoomCount() throws Exception {
        long roomId = data.insertRoom("9301", 93, 3, "CLEAN", "{}", null, true);

        update(roomId, body("9301", 93, 2, "[]", true, null, 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roomTypeCode").value("SUP"));

        InOrder order = inOrder(salesContract);
        order.verify(salesContract).changeRoomCount(new RoomCountCommand(2, 1, BUSINESS_DATE, adminId));
        order.verify(salesContract).changeRoomCount(new RoomCountCommand(3, -1, BUSINESS_DATE, adminId));
    }

    @Test
    @DisplayName("수정: 앞으로 배정이 있으면 타입 변경 O057, 고장이 있으면 O058")
    void updateRoom_changeTypeWithAssignmentOrOutOfOrder_isRejected() throws Exception {
        long assigned = data.insertRoom("9301", 93, 1, "CLEAN", "{}", null, true);
        data.insertAssignment(assigned, "2026-12-05", "2026-12-07", null);
        long broken = data.insertRoom("9302", 93, 1, "CLEAN", "{}", null, true);
        data.insertOutOfOrder(broken, "2026-12-10", "2026-12-11", "보일러", false);
        long inactiveBroken = data.insertRoom("9303", 93, 1, "CLEAN", "{}", null, false);
        data.insertOutOfOrder(inactiveBroken, "2026-12-10", "2026-12-11", "보일러", false);

        expectRule(update(assigned, body("9301", 93, 2, "[]", true, null, 0)), "O057");
        expectRule(update(broken, body("9302", 93, 2, "[]", true, null, 0)), "O058");
        expectRule(update(inactiveBroken, body("9303", 93, 2, "[]", false, null, 0)), "O058");
        verify(salesContract, never()).changeRoomCount(any());
    }

    @Test
    @DisplayName("수정: 투숙 중이거나 고장이 잡힌 호실은 사용 끄기 O059")
    void updateRoom_deactivateWithInHouseOrOutOfOrder_isRejected() throws Exception {
        long inHouse = data.insertRoom("9301", 93, 1, "CLEAN", "{}", null, true);
        data.insertAssignment(inHouse, "2026-12-02", "2026-12-04", "IN_HOUSE");
        long broken = data.insertRoom("9302", 93, 1, "CLEAN", "{}", null, true);
        data.insertOutOfOrder(broken, "2026-12-03", "2026-12-04", "누수", false);

        expectRule(update(inHouse, body("9301", 93, 1, "[]", false, null, 0)), "O059");
        expectRule(update(broken, body("9302", 93, 2, "[]", false, null, 0)), "O059");
    }

    @Test
    @DisplayName("수정: 사용 끄기는 원래 타입 −1, 사용 켜기는 새 타입 +1")
    void updateRoom_toggleActive_changesRoomCount() throws Exception {
        long active = data.insertRoom("9301", 93, 1, "CLEAN", "{}", null, true);
        data.insertAssignment(active, "2026-12-01", "2026-12-04", "CHECKED_OUT");
        long inactive = data.insertRoom("9302", 93, 1, "CLEAN", "{}", null, false);

        update(active, body("9301", 93, 1, "[]", false, null, 0)).andExpect(status().isOk());
        update(inactive, body("9302", 93, 3, "[]", true, null, 0)).andExpect(status().isOk());

        verify(salesContract).changeRoomCount(new RoomCountCommand(1, -1, BUSINESS_DATE, adminId));
        verify(salesContract).changeRoomCount(new RoomCountCommand(3, 1, BUSINESS_DATE, adminId));
    }

    @Test
    @DisplayName("수정: 재고 계약이 S004로 거부하면 422와 상세 data, 호실은 그대로")
    void updateRoom_soldOut_rollsBack() throws Exception {
        long roomId = data.insertRoom("9301", 93, 3, "CLEAN", "{}", null, true);
        doThrow(new CustomException(SalesErrorCodeForTest.SOLD_OUT, "12/24 DLX가 모두 팔려 바꿀 수 없습니다",
                new SoldOut("DLX", List.of(LocalDate.parse("2026-12-24"), LocalDate.parse("2026-12-25")))))
                .when(salesContract).changeRoomCount(argThat(command -> command.delta() < 0));

        update(roomId, body("9301", 93, 1, "[]", true, null, 0))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("S004"))
                .andExpect(jsonPath("$.data.roomTypeCode").value("DLX"))
                .andExpect(jsonPath("$.data.dates[1]").value("2026-12-25"));

        Map<String, Object> room = jdbcTemplate.queryForMap(
                "SELECT room_type_id, version FROM room WHERE id = ?", roomId);
        assertThat(room.get("room_type_id")).isEqualTo(3L);
        assertThat(room.get("version")).isEqualTo(0);
    }

    @Test
    @DisplayName("하우스키핑 계정은 등록·수정 403")
    void housekeeping_cannotCreateOrUpdate() throws Exception {
        MockHttpSession housekeeper = data.login("room-cmd-hk", Role.HOUSEKEEPING);
        long roomId = data.insertRoom("9301", 93, 1, "CLEAN", "{}", null, true);

        mockMvc.perform(post("/api/rooms").session(housekeeper)
                        .contentType(MediaType.APPLICATION_JSON).content(body("9302", 93, 1, "[]", true)))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/rooms/{id}", roomId).session(housekeeper)
                        .contentType(MediaType.APPLICATION_JSON).content(body("9301", 93, 1, "[]", true, null, 0)))
                .andExpect(status().isForbidden());
    }

    private ResultActions create(String json) throws Exception {
        return mockMvc.perform(post("/api/rooms").session(admin)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions update(long roomId, String json) throws Exception {
        return mockMvc.perform(put("/api/rooms/{id}", roomId).session(admin)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private void expectFieldError(ResultActions result, String field, String message) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"))
                .andExpect(jsonPath("$.data[0].field").value(field))
                .andExpect(jsonPath("$.data[0].message").value(message));
    }

    private void expectRule(ResultActions result, String code) throws Exception {
        result.andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(code));
    }

    private Map<String, Object> lastAudit() {
        return jdbcTemplate.queryForMap("""
                SELECT action, after ->> 'roomNo' AS after_room_no,
                       (SELECT string_agg(k, ',' ORDER BY k) FROM jsonb_object_keys(before) k) AS before_keys
                FROM audit_log WHERE target_type = 'ROOM' AND actor_id = ?
                ORDER BY id DESC LIMIT 1
                """, adminId);
    }

    private static String body(String roomNo, int floor, long roomTypeId, String features, boolean active) {
        return """
                {"roomNo":"%s","floor":%d,"roomTypeId":%d,"features":%s,"active":%b}
                """.formatted(roomNo, floor, roomTypeId, features, active);
    }

    private static String body(String roomNo, int floor, long roomTypeId, String features, boolean active,
            String memo, int version) {
        return """
                {"roomNo":"%s","floor":%d,"roomTypeId":%d,"features":%s,"active":%b,"memo":%s,"version":%d}
                """.formatted(roomNo, floor, roomTypeId, features, active,
                memo == null ? "null" : "\"" + memo + "\"", version);
    }

    record SoldOut(String roomTypeCode, List<LocalDate> dates) {
    }

    @Getter
    @RequiredArgsConstructor
    enum SalesErrorCodeForTest implements ErrorCode {
        SOLD_OUT(HttpStatus.UNPROCESSABLE_CONTENT, "S004", "객실이 모두 팔렸습니다.");

        private final HttpStatus status;
        private final String code;
        private final String message;
    }
}
