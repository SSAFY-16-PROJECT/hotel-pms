package com.ssafy.hotelpms.ai.proposal.roomassign;

import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.contract.reservation.ArrivalQueryContract.Arrival;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.contract.reservation.ReservationSummary;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;

// 테스트 데이터 구분: 호실 70~79층, 예약번호 R-RAS-…, 게스트 번호 +8210250…
// 자동 배정은 사용 중인 모든 호실을 후보로 보므로, 다른 테스트가 남긴 호실은 테스트 동안 사용을 끄고 끝나면 되돌림
class RoomAutoAssignTestData {

    static final long STD = 1;
    static final long SUP = 2;
    static final long DLX = 3;
    static final LocalDate BUSINESS_DATE = LocalDate.parse("2026-12-04");

    private static final AtomicInteger SEQUENCE = new AtomicInteger();
    private static final String TEST_ROOMS = "(SELECT id FROM room WHERE floor BETWEEN 70 AND 79)";
    private static final String TEST_RESERVATIONS = "(SELECT id FROM reservation WHERE reservation_no LIKE 'R-RAS-%')";

    private final JdbcTemplate jdbcTemplate;
    private List<Long> hiddenRooms = List.of();

    RoomAutoAssignTestData(JdbcTemplate jdbcTemplate) {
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
                VALUES ('AUTO_ASSIGN_TEST', '자동 배정 테스트', 'Auto Assign Test', 'FREE_CANCEL', 1, true)
                ON CONFLICT (code) DO NOTHING
                """);
        jdbcTemplate.update("UPDATE room_assignment SET ai_proposal_id = NULL WHERE ai_proposal_id IS NOT NULL");
        jdbcTemplate.update("UPDATE housekeeping_task SET ai_proposal_id = NULL WHERE ai_proposal_id IS NOT NULL");
        jdbcTemplate.update("DELETE FROM ai_proposal");
        jdbcTemplate.update("DELETE FROM housekeeping_task WHERE room_id IN " + TEST_ROOMS);
        jdbcTemplate.update("DELETE FROM room_assignment WHERE room_id IN " + TEST_ROOMS
                + " OR reservation_id IN " + TEST_RESERVATIONS);
        jdbcTemplate.update("DELETE FROM room_out_of_order WHERE room_id IN " + TEST_ROOMS);
        jdbcTemplate.update("DELETE FROM stay WHERE reservation_id IN " + TEST_RESERVATIONS);
        jdbcTemplate.update("DELETE FROM reservation WHERE reservation_no LIKE 'R-RAS-%'");
        jdbcTemplate.update("DELETE FROM room WHERE floor BETWEEN 70 AND 79");
        jdbcTemplate.update("DELETE FROM guest WHERE phone LIKE '+8210250%'");
        hiddenRooms = jdbcTemplate.queryForList(
                "SELECT id FROM room WHERE active AND floor NOT BETWEEN 70 AND 79", Long.class);
        if (!hiddenRooms.isEmpty()) {
            jdbcTemplate.update("UPDATE room SET active = false WHERE active AND floor NOT BETWEEN 70 AND 79");
        }
    }

    void restoreOtherRooms() {
        hiddenRooms.forEach(id -> jdbcTemplate.update("UPDATE room SET active = true WHERE id = ?", id));
    }

    long room(String roomNo, long roomTypeId, String hkStatus, String features) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO room (room_no, floor, room_type_id, hk_status, features, active)
                VALUES (?, ?, ?, ?, ?::text[], true) RETURNING id
                """, Long.class, roomNo, Integer.parseInt(roomNo.substring(0, 2)), roomTypeId, hkStatus, features);
    }

    long guest(String nameKo, String preferenceMemo) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO guest (name_ko, phone, preference_memo, created_at) VALUES (?, ?, ?, now()) RETURNING id
                """, Long.class, nameKo, "+8210250%05d".formatted(SEQUENCE.incrementAndGet()), preferenceMemo);
    }

    // FK용 행. 화면 값·버전은 계약 ⑦·⑭ 응답으로 줌
    long reservation(long guestId, long roomTypeId, LocalDate checkIn, LocalDate checkOut) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO reservation (reservation_no, guest_id, booked_guest_name, booked_room_type_id, room_type_id,
                    rate_plan_id, check_in_date, check_out_date, adults, children, source, cancel_policy,
                    free_cancel_days, total_amount, status, created_at)
                SELECT ?, ?, '자동', ?, ?, id, ?, ?, 2, 0, 'FRONT', 'FREE_CANCEL', 1, 300000, 'CONFIRMED', now()
                FROM rate_plan WHERE code = 'AUTO_ASSIGN_TEST'
                RETURNING id
                """, Long.class, "R-RAS-%05d".formatted(SEQUENCE.incrementAndGet()), guestId, roomTypeId,
                roomTypeId, checkIn, checkOut);
    }

    long assignment(long reservationId, long roomId, LocalDate start, LocalDate end) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO room_assignment (reservation_id, room_id, start_date, end_date, assigned_at)
                VALUES (?, ?, ?, ?, now()) RETURNING id
                """, Long.class, reservationId, roomId, start, end);
    }

    void checkedIn(long reservationId, long userId) {
        jdbcTemplate.update("""
                INSERT INTO stay (reservation_id, id_checked_at, id_checked_by, checked_in_at, early_check_in,
                                  early_departure)
                VALUES (?, now(), ?, now(), false, false)
                """, reservationId, userId);
    }

    void outOfOrder(long roomId, LocalDate start, LocalDate end) {
        jdbcTemplate.update("""
                INSERT INTO room_out_of_order (room_id, start_date, end_date, reason, created_at)
                VALUES (?, ?, ?, '테스트 고장', now())
                """, roomId, start, end);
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

    // 계약 ⑦·⑭가 돌려줄 같은 예약
    record Booking(long reservationId, long guestId, long roomTypeId, LocalDate checkIn, LocalDate checkOut,
            String status, String specialRequest, LocalTime eta, int version) {

        Arrival arrival() {
            return new Arrival(reservationId, guestId, roomTypeId, roomTypeId, checkIn, checkOut, 2, 0,
                    specialRequest, eta, version);
        }

        ReservationView view() {
            return new ReservationView(reservationId, "R-RAS-" + reservationId, status, "FRONT", null, guestId,
                    "자동", roomTypeId, roomTypeId, "FLEX", checkIn, checkOut, 2, 0, specialRequest, eta,
                    "FREE_CANCEL", 300000, version);
        }

        ReservationSummary summary(long newRoomTypeId, int newVersion) {
            return new ReservationSummary(reservationId, "R-RAS-" + reservationId, status, guestId, roomTypeId,
                    newRoomTypeId, checkIn, checkOut, newVersion);
        }
    }
}
