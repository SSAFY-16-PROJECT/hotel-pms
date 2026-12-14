package com.ssafy.hotelpms.operations.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import java.util.List;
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

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RoomApiTest {

    private static final String TEST_ROOMS = "('9101', '9102', '9103', '9201')";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    MockHttpSession admin;
    MockHttpSession housekeeper;

    @BeforeEach
    void setUp() {
        long adminId = ensureUser("room-admin", "호실 관리자", Role.ADMIN);
        long housekeeperId = ensureUser("room-hk", "호실 청소", Role.HOUSEKEEPING);
        admin = sessionOf(new LoginUser(adminId, "room-admin", "호실 관리자", Role.ADMIN));
        housekeeper = sessionOf(new LoginUser(housekeeperId, "room-hk", "호실 청소", Role.HOUSEKEEPING));

        jdbcTemplate.update("""
                INSERT INTO hotel_setting (id, hotel_code, name, current_business_date,
                                           check_in_time, check_out_time, night_audit_time, version)
                VALUES (1, 'HSD', '호텔 싸피', DATE '2026-12-04', '15:00', '11:00', '02:00', 0)
                ON CONFLICT (id) DO UPDATE SET current_business_date = DATE '2026-12-04'
                """);
        jdbcTemplate.update("""
                INSERT INTO room_type (id, code, rank, name_ko, name_en, base_occupancy, max_occupancy, on_sale)
                VALUES (1, 'STD', 1, '스탠다드', 'Standard', 2, 3, true),
                       (2, 'SUP', 2, '슈페리어', 'Superior', 2, 3, true),
                       (3, 'DLX', 3, '디럭스', 'Deluxe', 2, 4, true),
                       (4, 'STE', 4, '스위트', 'Suite', 2, 4, true)
                ON CONFLICT DO NOTHING
                """);
        jdbcTemplate.update("""
                INSERT INTO rate_plan (code, name_ko, name_en, cancel_policy, free_cancel_days, on_sale)
                VALUES ('ROOM_TEST', '호실 테스트', 'Room Test', 'FREE_CANCEL', 1, true)
                ON CONFLICT (code) DO NOTHING
                """);
        cleanUp();

        long room9101 = insertRoom("9101", 91, 1, "INSPECTED", "{HIGH_FLOOR,NEAR_ELEVATOR}", null, true);
        long room9102 = insertRoom("9102", 91, 2, "DIRTY", "{}", "[2026-12-02 10:15 이정은] 에어컨 소음", false);
        long room9103 = insertRoom("9103", 91, 1, "CLEAN", "{}", null, true);
        long room9201 = insertRoom("9201", 92, 3, "DIRTY", "{CORNER}", null, true);

        // 9101: 어제 끝난 고장, 12.06까지 배정
        insertOutOfOrder(room9101, "2026-12-01", "2026-12-03", "지난 고장", false);
        insertAssignment("R-ROOM-1", room9101, "2026-12-04", "2026-12-06", null);
        // 9102: 오늘 퇴실 예정, 아직 투숙 중
        insertAssignment("R-ROOM-2", room9102, "2026-12-02", "2026-12-04", "IN_HOUSE");
        // 9103: 오늘 퇴실 완료, 앞으로 고장 2건, 해제된 고장 1건
        insertAssignment("R-ROOM-3", room9103, "2026-12-02", "2026-12-04", "CHECKED_OUT");
        insertOutOfOrder(room9103, "2026-12-08", "2026-12-09", "나중 고장", false);
        insertOutOfOrder(room9103, "2026-12-05", "2026-12-05", "먼저 고장", false);
        insertOutOfOrder(room9103, "2026-12-04", "2026-12-04", "해제된 고장", true);
        // 9201: 진행 중인 고장
        insertOutOfOrder(room9201, "2026-12-02", "2026-12-05", "에어컨 교체", false);
    }

    @Test
    @DisplayName("층 내림차순, 호실 번호 오름차순 정렬")
    void listsRoomsByFloorDescThenRoomNo() throws Exception {
        String json = mockMvc.perform(get("/api/rooms").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"))
                .andReturn().getResponse().getContentAsString();

        List<String> testRoomNos = JsonPath.<List<String>>read(json, "$.data[*].roomNo").stream()
                .filter(List.of("9101", "9102", "9103", "9201")::contains)
                .toList();
        assertThat(testRoomNos).containsExactly("9201", "9101", "9102", "9103");
    }

    @Test
    @DisplayName("호실 정보와 타입 코드 반환")
    void roomFieldsComeFromRoomAndRoomTypeContract() throws Exception {
        mockMvc.perform(get("/api/rooms").session(admin))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9101')].floor").value(91))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9101')].roomTypeId").value(1))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9101')].roomTypeCode").value("STD"))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9101')].features[0]").value("HIGH_FLOOR"))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9101')].features[1]").value("NEAR_ELEVATOR"))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9101')].hkStatus").value("INSPECTED"))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9101')].version").value(0))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9102')].roomTypeCode").value("SUP"))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9102')].active").value(false))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9102')].memo").value("[2026-12-02 10:15 이정은] 에어컨 소음"))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9201')].roomTypeCode").value("DLX"));
    }

    @Test
    @DisplayName("오늘 이후 유효한 고장 중 가장 이른 건 반환")
    void outOfOrderIsEarliestValidOneFromToday() throws Exception {
        mockMvc.perform(get("/api/rooms").session(admin))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9201')].outOfOrder.startDate").value("2026-12-02"))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9201')].outOfOrder.endDate").value("2026-12-05"))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9201')].outOfOrder.reason").value("에어컨 교체"))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9201')].hasFutureOutOfOrder").value(true))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9103')].outOfOrder.reason").value("먼저 고장"))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9103')].hasFutureOutOfOrder").value(true))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9101' && @.outOfOrder == null)]").isNotEmpty())
                .andExpect(jsonPath("$.data[?(@.roomNo == '9101')].hasFutureOutOfOrder").value(false));
    }

    @Test
    @DisplayName("오늘 퇴실 예정 투숙객도 앞으로 배정에 포함")
    void futureAssignmentIncludesInHouseGuestLeavingToday() throws Exception {
        mockMvc.perform(get("/api/rooms").session(admin))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9101')].hasFutureAssignment").value(true))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9102')].hasFutureAssignment").value(true))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9103')].hasFutureAssignment").value(false))
                .andExpect(jsonPath("$.data[?(@.roomNo == '9201')].hasFutureAssignment").value(false));
    }

    @Test
    @DisplayName("하우스키핑 계정 403")
    void housekeepingCannotListRooms() throws Exception {
        mockMvc.perform(get("/api/rooms").session(housekeeper))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A002"));
    }

    private void cleanUp() {
        jdbcTemplate.update("DELETE FROM stay WHERE reservation_id IN "
                + "(SELECT id FROM reservation WHERE reservation_no LIKE 'R-ROOM-%')");
        jdbcTemplate.update("DELETE FROM room_assignment WHERE room_id IN "
                + "(SELECT id FROM room WHERE room_no IN " + TEST_ROOMS + ")");
        jdbcTemplate.update("DELETE FROM reservation WHERE reservation_no LIKE 'R-ROOM-%'");
        jdbcTemplate.update("DELETE FROM guest WHERE phone LIKE '+82109999000%'");
        jdbcTemplate.update("DELETE FROM room_out_of_order WHERE room_id IN "
                + "(SELECT id FROM room WHERE room_no IN " + TEST_ROOMS + ")");
        jdbcTemplate.update("DELETE FROM room WHERE room_no IN " + TEST_ROOMS);
    }

    private long insertRoom(String roomNo, int floor, long roomTypeId, String hkStatus, String features,
            String memo, boolean active) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO room (room_no, floor, room_type_id, hk_status, features, memo, active)
                VALUES (?, ?, ?, ?, ?::text[], ?, ?) RETURNING id
                """, Long.class, roomNo, floor, roomTypeId, hkStatus, features, memo, active);
    }

    private void insertOutOfOrder(long roomId, String start, String end, String reason, boolean released) {
        jdbcTemplate.update("""
                INSERT INTO room_out_of_order (room_id, start_date, end_date, reason, released_at, created_at)
                VALUES (?, ?::date, ?::date, ?, CASE WHEN ? THEN now() END, now())
                """, roomId, start, end, reason, released);
    }

    // stayStatus: null 체크인 전, IN_HOUSE 투숙 중, CHECKED_OUT 퇴실
    private void insertAssignment(String reservationNo, long roomId, String start, String end, String stayStatus) {
        long guestId = jdbcTemplate.queryForObject("""
                INSERT INTO guest (name_ko, phone, created_at) VALUES ('테스트', ?, now()) RETURNING id
                """, Long.class, "+82109999000" + reservationNo.charAt(reservationNo.length() - 1));
        String reservationStatus = stayStatus == null ? "CONFIRMED" : stayStatus;
        long reservationId = jdbcTemplate.queryForObject("""
                INSERT INTO reservation (reservation_no, guest_id, booked_guest_name, booked_room_type_id, room_type_id,
                    rate_plan_id, check_in_date, check_out_date, adults, children, source, cancel_policy,
                    free_cancel_days, total_amount, status, created_at)
                SELECT ?, ?, '테스트', 1, 1, id, ?::date, ?::date, 2, 0, 'FRONT', 'FREE_CANCEL', 1, 100000, ?, now()
                FROM rate_plan WHERE code = 'ROOM_TEST'
                RETURNING id
                """, Long.class, reservationNo, guestId, start, end, reservationStatus);
        jdbcTemplate.update("""
                INSERT INTO room_assignment (reservation_id, room_id, start_date, end_date, assigned_at)
                VALUES (?, ?, ?::date, ?::date, now())
                """, reservationId, roomId, start, end);
        if (stayStatus != null) {
            jdbcTemplate.update("""
                    INSERT INTO stay (reservation_id, id_checked_at, checked_in_at, checked_out_at,
                                      early_check_in, early_departure)
                    VALUES (?, now(), now(), CASE WHEN ? THEN now() + interval '1 minute' END, false, false)
                    """, reservationId, "CHECKED_OUT".equals(stayStatus));
        }
    }

    private long ensureUser(String loginId, String name, Role role) {
        jdbcTemplate.update("""
                INSERT INTO app_user (login_id, password_hash, name, role, active)
                VALUES (?, 'unused', ?, ?, true) ON CONFLICT (login_id) DO NOTHING
                """, loginId, name, role.name());
        return jdbcTemplate.queryForObject("SELECT id FROM app_user WHERE login_id = ?", Long.class, loginId);
    }

    private MockHttpSession sessionOf(LoginUser user) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY, user);
        return session;
    }
}
