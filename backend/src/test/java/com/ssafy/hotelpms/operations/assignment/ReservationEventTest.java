package com.ssafy.hotelpms.operations.assignment;

import static com.ssafy.hotelpms.operations.assignment.AssignmentTestData.STD;
import static com.ssafy.hotelpms.operations.assignment.AssignmentTestData.SUP;
import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.contract.reservation.ReservationEventContract;
import com.ssafy.hotelpms.contract.reservation.ReservationEventContract.EventType;
import com.ssafy.hotelpms.contract.reservation.ReservationEventContract.ReservationEvent;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ReservationEventTest {

    private static final LocalDate DEC_04 = LocalDate.parse("2026-12-04");

    @Autowired
    ReservationEventContract reservationEventContract;

    @Autowired
    JdbcTemplate jdbcTemplate;

    AssignmentTestData data;
    long adminId;
    long guestId;
    long reservationId;
    long roomId;
    long assignmentId;

    @BeforeEach
    void setUp() {
        data = new AssignmentTestData(jdbcTemplate);
        data.resetBase();
        adminId = data.user("event-admin", Role.ADMIN);
        guestId = data.guest("김민지");
        reservationId = data.reservation(guestId, "CONFIRMED", STD, "2026-12-10", "2026-12-12");
        roomId = data.room("8101", STD, "CLEAN");
        assignmentId = data.assignment(reservationId, roomId, "2026-12-10", "2026-12-12");
    }

    @Test
    @DisplayName("확정: 프론트 목록은 조회 때 계산하므로 배정을 건드리지 않음")
    void confirmed_keepsAssignment() {
        handle(EventType.CONFIRMED, STD, "2026-12-10", "2026-12-12", adminId);

        assertThat(validAssignments()).containsExactly(List.of(roomId, "2026-12-10", "2026-12-12"));
    }

    @Test
    @DisplayName("취소: 배정 해제(released_at), 감사 로그 RELEASE, 대기 중 배정 제안 만료")
    void cancelled_releasesAssignmentAndExpiresProposal() {
        long proposalId = data.roomAssignProposal(reservationId, guestId, roomId, null);

        handle(EventType.CANCELLED, STD, "2026-12-10", "2026-12-12", adminId);

        assertThat(validAssignments()).isEmpty();
        assertThat(jdbcTemplate.queryForObject("SELECT released_at IS NOT NULL FROM room_assignment WHERE id = ?",
                Boolean.class, assignmentId)).isTrue();
        assertThat(data.proposalStatus(proposalId)).isEqualTo("EXPIRED");
        Map<String, Object> audit = lastAudit(assignmentId);
        assertThat(audit).containsEntry("action", "RELEASE").containsEntry("actor_type", "USER")
                .containsEntry("actor_id", adminId).containsEntry("reason", "예약 취소");
    }

    @Test
    @DisplayName("노쇼: 배정 해제, SYSTEM 계정이면 감사 로그 actor_type SYSTEM")
    void noShow_bySystem_releasesWithSystemActor() {
        long systemId = systemUser();

        handle(EventType.NO_SHOW, STD, "2026-12-10", "2026-12-12", systemId);

        assertThat(validAssignments()).isEmpty();
        assertThat(lastAudit(assignmentId)).containsEntry("actor_type", "SYSTEM")
                .containsEntry("actor_id", systemId).containsEntry("reason", "노쇼");
    }

    @Test
    @DisplayName("기간 변경: 같은 호실이 비어 있으면 기존 배정 해제 후 같은 호실로 새 기간 배정")
    void datesChanged_roomFree_followsNewDates() {
        long proposalId = data.roomAssignProposal(reservationId, guestId, roomId, null);

        handle(EventType.DATES_CHANGED, STD, "2026-12-11", "2026-12-14", adminId);

        assertThat(validAssignments()).containsExactly(List.of(roomId, "2026-12-11", "2026-12-14"));
        long movedId = jdbcTemplate.queryForObject(
                "SELECT id FROM room_assignment WHERE reservation_id = ? AND released_at IS NULL", Long.class,
                reservationId);
        assertThat(jdbcTemplate.queryForObject("SELECT assigned_by FROM room_assignment WHERE id = ?", Long.class,
                movedId)).isEqualTo(adminId);
        assertThat(lastAudit(assignmentId)).containsEntry("action", "RELEASE")
                .containsEntry("reason", "예약 기간 변경");
        assertThat(lastAudit(movedId)).containsEntry("action", "CREATE").containsEntry("reason", "예약 기간 변경");
        assertThat(data.proposalStatus(proposalId)).isEqualTo("EXPIRED");
    }

    @Test
    @DisplayName("기간 변경: 새 기간에 그 호실을 다른 예약이 쓰면 해제(미배정으로 도착 목록에)")
    void datesChanged_roomTaken_releases() {
        long otherReservationId = data.reservation(data.guest("이서준"), "CONFIRMED", STD, "2026-12-12",
                "2026-12-13");
        data.assignment(otherReservationId, roomId, "2026-12-12", "2026-12-13");

        handle(EventType.DATES_CHANGED, STD, "2026-12-10", "2026-12-13", adminId);

        assertThat(validAssignments()).isEmpty();
    }

    @Test
    @DisplayName("기간 변경: 다른 예약 배정이 새 체크아웃일에 시작하면 겹치지 않음(배정은 끝 날짜 제외)")
    void datesChanged_otherStartsOnNewCheckOut_follows() {
        long otherReservationId = data.reservation(data.guest("이서준"), "CONFIRMED", STD, "2026-12-13",
                "2026-12-15");
        data.assignment(otherReservationId, roomId, "2026-12-13", "2026-12-15");

        handle(EventType.DATES_CHANGED, STD, "2026-12-10", "2026-12-13", adminId);

        assertThat(validAssignments()).containsExactly(List.of(roomId, "2026-12-10", "2026-12-13"));
    }

    @Test
    @DisplayName("기간 변경: 새 마지막 밤에 고장이면 해제, 새 체크아웃일에 시작하는 고장은 따라감(고장은 [시작, 끝])")
    void datesChanged_outOfOrder_boundary() {
        data.outOfOrder(roomId, "2026-12-13", "2026-12-14");

        handle(EventType.DATES_CHANGED, STD, "2026-12-10", "2026-12-13", adminId);
        assertThat(validAssignments()).containsExactly(List.of(roomId, "2026-12-10", "2026-12-13"));

        handle(EventType.DATES_CHANGED, STD, "2026-12-10", "2026-12-14", adminId);
        assertThat(validAssignments()).isEmpty();
    }

    @Test
    @DisplayName("기간 변경: 예약 타입이 배정 호실 타입과 달라지면 해제(D-31)")
    void datesChanged_typeChanged_releases() {
        handle(EventType.DATES_CHANGED, SUP, "2026-12-10", "2026-12-12", adminId);

        assertThat(validAssignments()).isEmpty();
    }

    @Test
    @DisplayName("기간 변경: 호실 사용이 꺼졌으면 해제")
    void datesChanged_roomInactive_releases() {
        jdbcTemplate.update("UPDATE room SET active = false WHERE id = ?", roomId);

        handle(EventType.DATES_CHANGED, STD, "2026-12-11", "2026-12-13", adminId);

        assertThat(validAssignments()).isEmpty();
    }

    @Test
    @DisplayName("기간 변경: 기간·타입이 그대로면 배정과 감사 로그를 건드리지 않음")
    void datesChanged_sameDates_noChange() {
        handle(EventType.DATES_CHANGED, STD, "2026-12-10", "2026-12-12", adminId);

        assertThat(validAssignments()).containsExactly(List.of(roomId, "2026-12-10", "2026-12-12"));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM audit_log WHERE target_type = 'ROOM_ASSIGNMENT' AND target_id = ?
                """, Integer.class, assignmentId)).isZero();
    }

    @Test
    @DisplayName("기간 변경·취소: 배정이 없는 예약이면 아무것도 하지 않음")
    void unassigned_noop() {
        long unassignedId = data.reservation(guestId, "CONFIRMED", STD, "2026-12-10", "2026-12-12");

        reservationEventContract.handle(new ReservationEvent(EventType.DATES_CHANGED, unassignedId, STD,
                LocalDate.parse("2026-12-11"), LocalDate.parse("2026-12-13"), DEC_04, adminId));
        reservationEventContract.handle(new ReservationEvent(EventType.CANCELLED, unassignedId, STD,
                LocalDate.parse("2026-12-11"), LocalDate.parse("2026-12-13"), DEC_04, adminId));

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM room_assignment WHERE reservation_id = ?",
                Integer.class, unassignedId)).isZero();
    }

    private void handle(EventType type, long roomTypeId, String checkIn, String checkOut, long actorId) {
        reservationEventContract.handle(new ReservationEvent(type, reservationId, roomTypeId,
                LocalDate.parse(checkIn), LocalDate.parse(checkOut), DEC_04, actorId));
    }

    private List<List<Object>> validAssignments() {
        return jdbcTemplate.query("""
                SELECT room_id, start_date, end_date FROM room_assignment
                WHERE reservation_id = ? AND released_at IS NULL ORDER BY start_date
                """, (rs, rowNum) -> List.of(rs.getLong("room_id"), rs.getString("start_date"),
                rs.getString("end_date")), reservationId);
    }

    private Map<String, Object> lastAudit(long assignmentId) {
        return jdbcTemplate.queryForMap("""
                SELECT actor_type, actor_id, action, reason FROM audit_log
                WHERE target_type = 'ROOM_ASSIGNMENT' AND target_id = ? ORDER BY id DESC LIMIT 1
                """, assignmentId);
    }

    private long systemUser() {
        jdbcTemplate.update("""
                INSERT INTO app_user (login_id, password_hash, name, role, active)
                VALUES ('event-system', NULL, 'SYSTEM', 'SYSTEM', true) ON CONFLICT (login_id) DO NOTHING
                """);
        return jdbcTemplate.queryForObject("SELECT id FROM app_user WHERE login_id = 'event-system'", Long.class);
    }
}
