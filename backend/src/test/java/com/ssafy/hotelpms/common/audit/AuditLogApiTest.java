package com.ssafy.hotelpms.common.audit;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.sales.roomtype.RoomTypeTestData;
import java.util.UUID;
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
class AuditLogApiTest {

    private static final String ROOM_NO = "6901";
    private static final String RESERVATION_NO = "R-AUDIT-1";
    private static final String PHONE = "+821028000001";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    long actorId;
    MockHttpSession admin;
    long reservationId;
    long roomId;
    long guestId;

    @BeforeEach
    void setUp() {
        RoomTypeTestData base = new RoomTypeTestData(jdbcTemplate);
        base.resetBase();
        base.ensureRatePlans();
        clear();
        actorId = user("audit-" + UUID.randomUUID().toString().substring(0, 8), Role.ADMIN);
        admin = session(actorId, Role.ADMIN);
        roomId = insert("""
                INSERT INTO room (room_no, floor, room_type_id, hk_status, active)
                VALUES (?, 69, 1, 'CLEAN', true) RETURNING id
                """, ROOM_NO);
        guestId = insert("INSERT INTO guest (name_ko, phone, created_at) VALUES ('감사손님', ?, now()) RETURNING id",
                PHONE);
        reservationId = insert("""
                INSERT INTO reservation (reservation_no, guest_id, booked_guest_name, booked_room_type_id, room_type_id,
                    rate_plan_id, check_in_date, check_out_date, adults, children, source, cancel_policy,
                    free_cancel_days, total_amount, status, created_at)
                VALUES (?, ?, '감사손님', 1, 1, ?, DATE '2026-12-10', DATE '2026-12-11', 2, 0, 'FRONT',
                        'FREE_CANCEL', 3, 100000, 'CONFIRMED', now())
                RETURNING id
                """, RESERVATION_NO, guestId, base.ratePlanId("RT_FLEX"));
    }

    @AfterEach
    void clear() {
        String rooms = "(SELECT id FROM room WHERE room_no = '" + ROOM_NO + "')";
        String reservations = "(SELECT id FROM reservation WHERE reservation_no = '" + RESERVATION_NO + "')";
        jdbcTemplate.update("DELETE FROM ai_proposal WHERE target_type = 'RESERVATION' AND target_id IN " + reservations);
        jdbcTemplate.update("DELETE FROM housekeeping_task WHERE room_id IN " + rooms);
        jdbcTemplate.update("DELETE FROM room_out_of_order WHERE room_id IN " + rooms);
        jdbcTemplate.update("DELETE FROM room_assignment WHERE room_id IN " + rooms);
        jdbcTemplate.update("DELETE FROM reservation WHERE reservation_no = ?", RESERVATION_NO);
        jdbcTemplate.update("DELETE FROM guest WHERE phone = ?", PHONE);
        jdbcTemplate.update("DELETE FROM room WHERE room_no = ?", ROOM_NO);
    }

    @Test
    @DisplayName("기간은 한국 시간 하루 단위이고 양 끝 날짜를 포함하며 최신 순이다")
    void search_byPeriod() throws Exception {
        long before = log("UPDATE", "ROOM", roomId, "2026-11-30T23:59:59+09:00");
        long first = log("UPDATE", "ROOM", roomId, "2026-12-01T00:00:00+09:00");
        long last = log("UPDATE", "ROOM", roomId, "2026-12-02T23:59:59+09:00");
        long after = log("UPDATE", "ROOM", roomId, "2026-12-03T00:00:00+09:00");

        search("from=2026-12-01&to=2026-12-02")
                .andExpect(jsonPath("$.data.content[*].id").value(contains((int) last, (int) first)))
                .andExpect(jsonPath("$.data.totalElements").value(2));
        search("from=2026-11-30&to=2026-12-03")
                .andExpect(jsonPath("$.data.content[*].id")
                        .value(contains((int) after, (int) last, (int) first, (int) before)));
    }

    @Test
    @DisplayName("기간이 없으면 영업일 6일 전부터 오늘까지, 대상 id가 있으면 전체 기간이다")
    void search_defaultPeriod() throws Exception {
        long old = log("UPDATE", "ROOM", roomId, "2026-11-27T23:59:59+09:00");
        long inRange = log("UPDATE", "ROOM", roomId, "2026-11-28T00:00:00+09:00");
        long now = insert("""
                INSERT INTO audit_log (actor_type, actor_id, action, target_type, target_id, created_at)
                VALUES ('USER', ?, 'UPDATE', 'ROOM', ?, GREATEST(now(), TIMESTAMPTZ '2026-12-04T10:00:00+09:00'))
                RETURNING id
                """, actorId, roomId);

        search("").andExpect(jsonPath("$.data.content[*].id").value(contains((int) now, (int) inRange)));
        search("targetType=ROOM&targetId=" + roomId)
                .andExpect(jsonPath("$.data.content[*].id").value(contains((int) now, (int) inRange, (int) old)));
    }

    @Test
    @DisplayName("실행자 종류, 동작 여러 개, 대상으로 거른다")
    void search_byFilters() throws Exception {
        long create = log("CREATE", "RESERVATION", reservationId, "2026-12-02T10:00:00+09:00");
        long view = log("VIEW_PII", "GUEST", guestId, "2026-12-02T11:00:00+09:00");
        long update = log("UPDATE", "RESERVATION", reservationId, "2026-12-02T12:00:00+09:00");
        long ota = insert("""
                INSERT INTO audit_log (actor_type, action, target_type, target_id, created_at)
                VALUES ('OTA', 'UPDATE', 'RESERVATION', ?, TIMESTAMPTZ '2026-12-02T13:00:00+09:00') RETURNING id
                """, reservationId);

        search("action=CREATE,VIEW_PII")
                .andExpect(jsonPath("$.data.content[*].id").value(contains((int) view, (int) create)));
        search("targetType=RESERVATION")
                .andExpect(jsonPath("$.data.content[*].id").value(contains((int) update, (int) create)));
        perform("actorType=OTA&targetType=RESERVATION&targetId=" + reservationId)
                .andExpect(jsonPath("$.data.content[*].id").value(contains((int) ota)))
                .andExpect(jsonPath("$.data.content[0].actorId").value(nullValue()))
                .andExpect(jsonPath("$.data.content[0].actorName").value("StayLink"));
    }

    @Test
    @DisplayName("대상 이름은 예약번호, 호실, 객실 타입처럼 사람이 읽는 이름이다")
    void search_targetLabel() throws Exception {
        long assignmentId = insert("""
                INSERT INTO room_assignment (reservation_id, room_id, start_date, end_date, assigned_at)
                VALUES (?, ?, DATE '2026-12-10', DATE '2026-12-11', now()) RETURNING id
                """, reservationId, roomId);
        long outOfOrderId = insert("""
                INSERT INTO room_out_of_order (room_id, start_date, end_date, reason, created_at)
                VALUES (?, DATE '2026-12-20', DATE '2026-12-21', '누수', now()) RETURNING id
                """, roomId);
        long taskId = insert("""
                INSERT INTO housekeeping_task (room_id, task_type, business_date, status, created_at, version)
                VALUES (?, 'CHECKOUT', DATE '2026-12-04', 'UNASSIGNED', now(), 0) RETURNING id
                """, roomId);
        long proposalId = insert("""
                INSERT INTO ai_proposal (kind, source_feature, batch_id, target_type, target_id, payload, status,
                                         created_at)
                VALUES ('ROOM_ASSIGN', 'AI-1', gen_random_uuid(), 'RESERVATION', ?, '{}', 'PROPOSED', now())
                RETURNING id
                """, reservationId);

        assertLabel("RESERVATION", reservationId, "예약 " + RESERVATION_NO, RESERVATION_NO, null);
        assertLabel("ROOM_ASSIGNMENT", assignmentId, "예약 " + RESERVATION_NO + " 배정", RESERVATION_NO, ROOM_NO);
        assertLabel("ROOM", roomId, ROOM_NO + "호", null, ROOM_NO);
        assertLabel("ROOM_OUT_OF_ORDER", outOfOrderId, ROOM_NO + "호 고장", null, ROOM_NO);
        assertLabel("HOUSEKEEPING_TASK", taskId, ROOM_NO + "호 청소", null, ROOM_NO);
        assertLabel("AI_PROPOSAL", proposalId, "제안 #" + proposalId, RESERVATION_NO, null);
        assertLabel("GUEST", guestId, "게스트 감사손님", null, null);
        assertLabel("ROOM_TYPE", 1, "객실 타입 STD", null, null);
        assertLabel("INVENTORY", 1, "STD 재고", null, null);
        assertLabel("DAILY_RATE", 1, "STD 요금", null, null);
        assertLabel("HOTEL_SETTING", 1, "호텔 설정", null, null);
        assertLabel("ROOM", 99_999_999, "ROOM #99999999", null, null);
    }

    @Test
    @DisplayName("바꾸기 전후 값과 사유를 객체 그대로 싣고 없는 값은 null이다")
    void search_values() throws Exception {
        insert("""
                INSERT INTO audit_log (actor_type, actor_id, action, target_type, target_id, before, after, reason,
                                       created_at)
                VALUES ('USER', ?, 'STATUS_CHANGE', 'RESERVATION', ?, '{"status": "CONFIRMED"}',
                        '{"status": "CANCELLED", "penaltyAmount": 0}', '손님 일정 변경',
                        TIMESTAMPTZ '2026-12-02T10:00:00+09:00')
                RETURNING id
                """, actorId, reservationId);
        log("VIEW_PII", "GUEST", guestId, "2026-12-02T09:00:00+09:00");

        search("from=2026-12-02&to=2026-12-02")
                .andExpect(jsonPath("$.data.content[0].before.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.data.content[0].after.penaltyAmount").value(0))
                .andExpect(jsonPath("$.data.content[0].reason").value("손님 일정 변경"))
                .andExpect(jsonPath("$.data.content[0].actorName").value("감사 담당"))
                .andExpect(jsonPath("$.data.content[1].before").value(nullValue()))
                .andExpect(jsonPath("$.data.content[1].after").value(nullValue()));
    }

    @Test
    @DisplayName("페이지로 나누고 같은 시각이면 id가 큰 것부터다")
    void search_paging() throws Exception {
        long first = log("UPDATE", "ROOM", roomId, "2026-12-02T10:00:00+09:00");
        long second = log("UPDATE", "ROOM", roomId, "2026-12-02T10:00:00+09:00");
        long third = log("UPDATE", "ROOM", roomId, "2026-12-02T10:00:00+09:00");

        search("from=2026-12-02&to=2026-12-02&size=2")
                .andExpect(jsonPath("$.data.content[*].id").value(contains((int) third, (int) second)))
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.totalPages").value(2));
        search("from=2026-12-02&to=2026-12-02&size=2&page=1")
                .andExpect(jsonPath("$.data.content[*].id").value(contains((int) first)));
    }

    @Test
    @DisplayName("잘못된 값은 400이고 필드 이름을 알려준다")
    void search_invalid() throws Exception {
        assertInvalid("from=2026-12-03&to=2026-12-02", "to");
        assertInvalid("actorType=ROBOT", "actorType");
        assertInvalid("action=CREATE,DELETE", "action");
        assertInvalid("targetType=STAY", "targetType");
        assertInvalid("page=-1", "page");
        assertInvalid("size=201", "size");
    }

    @Test
    @DisplayName("관리자만 볼 수 있다")
    void search_adminOnly() throws Exception {
        MockHttpSession housekeeper = session(user("audit-hk", Role.HOUSEKEEPING), Role.HOUSEKEEPING);
        mockMvc.perform(get("/api/audit-logs").session(housekeeper))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A002"));
        mockMvc.perform(get("/api/audit-logs")).andExpect(status().isUnauthorized());
    }

    private void assertLabel(String targetType, long targetId, String label, String reservationNo, String roomNo)
            throws Exception {
        log("UPDATE", targetType, targetId, "2026-12-02T10:00:00+09:00");
        search("targetType=" + targetType + "&targetId=" + targetId)
                .andExpect(jsonPath("$.data.content[0].targetLabel").value(label))
                .andExpect(jsonPath("$.data.content[0].reservationNo").value(reservationNo))
                .andExpect(jsonPath("$.data.content[0].roomNo").value(roomNo));
    }

    private void assertInvalid(String query, String field) throws Exception {
        mockMvc.perform(get("/api/audit-logs?" + query).session(admin))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"))
                .andExpect(jsonPath("$.data[0].field").value(field));
    }

    private ResultActions search(String query) throws Exception {
        return perform("actorId=" + actorId + "&" + query);
    }

    private ResultActions perform(String query) throws Exception {
        return mockMvc.perform(get("/api/audit-logs?" + query).session(admin)).andExpect(status().isOk());
    }

    private long log(String action, String targetType, long targetId, String createdAt) {
        return insert("""
                INSERT INTO audit_log (actor_type, actor_id, action, target_type, target_id, created_at)
                VALUES ('USER', ?, ?, ?, ?, ?::timestamptz) RETURNING id
                """, actorId, action, targetType, targetId, createdAt);
    }

    private long insert(String sql, Object... args) {
        return jdbcTemplate.queryForObject(sql, Long.class, args);
    }

    private long user(String loginId, Role role) {
        jdbcTemplate.update("""
                INSERT INTO app_user (login_id, password_hash, name, role, active)
                VALUES (?, 'unused', '감사 담당', ?, true) ON CONFLICT (login_id) DO NOTHING
                """, loginId, role.name());
        return jdbcTemplate.queryForObject("SELECT id FROM app_user WHERE login_id = ?", Long.class, loginId);
    }

    private static MockHttpSession session(long id, Role role) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY, new LoginUser(id, "audit", "감사 담당", role));
        return session;
    }
}
