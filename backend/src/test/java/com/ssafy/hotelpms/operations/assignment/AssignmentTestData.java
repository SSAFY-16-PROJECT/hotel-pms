package com.ssafy.hotelpms.operations.assignment;

import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.contract.reservation.ReservationSummary;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;

// 테스트 데이터 구분: 호실 80~89층, 예약번호 R-ASG-…, 게스트 번호 +8210290…
class AssignmentTestData {

    static final long STD = 1;
    static final long SUP = 2;
    static final long DLX = 3;
    static final long STE = 4;

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private final JdbcTemplate jdbcTemplate;

    AssignmentTestData(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    void resetBase() {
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
                VALUES ('ASSIGN_TEST', '배정 테스트', 'Assign Test', 'FREE_CANCEL', 1, true)
                ON CONFLICT (code) DO NOTHING
                """);
        String testRooms = "(SELECT id FROM room WHERE floor BETWEEN 80 AND 89)";
        String testReservations = "(SELECT id FROM reservation WHERE reservation_no LIKE 'R-ASG-%')";
        jdbcTemplate.update("DELETE FROM housekeeping_task WHERE room_id IN " + testRooms);
        jdbcTemplate.update("DELETE FROM room_assignment WHERE room_id IN " + testRooms
                + " OR reservation_id IN " + testReservations);
        jdbcTemplate.update("DELETE FROM ai_proposal WHERE target_type = 'RESERVATION' AND target_id IN "
                + testReservations);
        jdbcTemplate.update("DELETE FROM stay WHERE reservation_id IN " + testReservations);
        jdbcTemplate.update("DELETE FROM room_out_of_order WHERE room_id IN " + testRooms);
        jdbcTemplate.update("DELETE FROM reservation WHERE reservation_no LIKE 'R-ASG-%'");
        jdbcTemplate.update("DELETE FROM room WHERE floor BETWEEN 80 AND 89");
        jdbcTemplate.update("DELETE FROM guest WHERE phone LIKE '+8210290%'");
    }

    long room(String roomNo, long roomTypeId, String hkStatus) {
        return room(roomNo, roomTypeId, hkStatus, true);
    }

    long room(String roomNo, long roomTypeId, String hkStatus, boolean active) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO room (room_no, floor, room_type_id, hk_status, features, active)
                VALUES (?, ?, ?, ?, '{HIGH_FLOOR}', ?) RETURNING id
                """, Long.class, roomNo, Integer.parseInt(roomNo.substring(0, 2)), roomTypeId, hkStatus, active);
    }

    long guest(String nameKo) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO guest (name_ko, phone, created_at) VALUES (?, ?, now()) RETURNING id
                """, Long.class, nameKo, "+8210290%05d".formatted(SEQUENCE.incrementAndGet()));
    }

    // FK용 행. 화면 값은 계약 ⑭ 응답(view)으로 줌
    long reservation(long guestId, String status, long roomTypeId, String checkIn, String checkOut) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO reservation (reservation_no, guest_id, booked_guest_name, booked_room_type_id, room_type_id,
                    rate_plan_id, check_in_date, check_out_date, adults, children, source, cancel_policy,
                    free_cancel_days, total_amount, status, created_at)
                SELECT ?, ?, '배정', ?, ?, id, ?::date, ?::date, 2, 0, 'FRONT', 'FREE_CANCEL', 1, 300000, ?, now()
                FROM rate_plan WHERE code = 'ASSIGN_TEST'
                RETURNING id
                """, Long.class, "R-ASG-%05d".formatted(SEQUENCE.incrementAndGet()), guestId, roomTypeId,
                roomTypeId, checkIn, checkOut, status);
    }

    long assignment(long reservationId, long roomId, String start, String end) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO room_assignment (reservation_id, room_id, start_date, end_date, assigned_at)
                VALUES (?, ?, ?::date, ?::date, now()) RETURNING id
                """, Long.class, reservationId, roomId, start, end);
    }

    long outOfOrder(long roomId, String start, String end) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO room_out_of_order (room_id, start_date, end_date, reason, created_at)
                VALUES (?, ?::date, ?::date, '테스트 고장', now()) RETURNING id
                """, Long.class, roomId, start, end);
    }

    long task(long roomId, String status, Long assigneeId, Integer seq) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO housekeeping_task (room_id, task_type, business_date, status, assignee_id, seq,
                                               created_at, version)
                VALUES (?, 'CHECKOUT', DATE '2026-12-04', ?, ?, ?, now(), 0) RETURNING id
                """, Long.class, roomId, status, assigneeId, seq);
    }

    long roomAssignProposal(long reservationId, long guestId, long firstRoomId, Long approvedRoomId) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO ai_proposal (kind, source_feature, batch_id, target_type, target_id, payload,
                                         approved_payload, status, created_at)
                VALUES ('ROOM_ASSIGN', 'AI-1', gen_random_uuid(), 'RESERVATION', ?,
                        jsonb_build_object('guestId', ?::bigint,
                                           'rooms', jsonb_build_array(jsonb_build_object('rank', 1, 'roomId', ?::bigint))),
                        CASE WHEN ?::bigint IS NULL THEN NULL ELSE jsonb_build_object('roomId', ?::bigint) END,
                        'PROPOSED', now())
                RETURNING id
                """, Long.class, reservationId, guestId, firstRoomId, approvedRoomId, approvedRoomId);
    }

    String proposalStatus(long proposalId) {
        return jdbcTemplate.queryForObject("SELECT status FROM ai_proposal WHERE id = ?", String.class, proposalId);
    }

    MockHttpSession login(String loginId, Role role) {
        long id = user(loginId, role);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY, new LoginUser(id, loginId, loginId, role));
        return session;
    }

    long user(String loginId, Role role) {
        jdbcTemplate.update("""
                INSERT INTO app_user (login_id, password_hash, name, role, active)
                VALUES (?, 'unused', ?, ?, true) ON CONFLICT (login_id) DO NOTHING
                """, loginId, loginId, role.name());
        return jdbcTemplate.queryForObject("SELECT id FROM app_user WHERE login_id = ?", Long.class, loginId);
    }

    static ReservationView view(long reservationId, long guestId, String status, long bookedTypeId, long typeId,
            String checkIn, String checkOut, int adults, int children, int version) {
        return new ReservationView(reservationId, "R-ASG-" + reservationId, status, "FRONT", null, guestId, "배정",
                bookedTypeId, typeId, "FLEX", LocalDate.parse(checkIn), LocalDate.parse(checkOut), adults, children,
                "고층 희망", LocalTime.of(2, 0), "FREE_CANCEL", 300000, version);
    }

    static ReservationSummary summary(ReservationView view, long roomTypeId, int version) {
        return new ReservationSummary(view.reservationId(), view.reservationNo(), view.status(), view.guestId(),
                view.bookedRoomTypeId(), roomTypeId, view.checkInDate(), view.checkOutDate(), version);
    }
}
