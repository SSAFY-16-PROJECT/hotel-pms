package com.ssafy.hotelpms.operations.guest;

import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import java.time.LocalDate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;

// 테스트 데이터 구분: 게스트 번호 +8210271…, 예약번호 R-GST-…, 호실 88층
class GuestTestData {

    private final JdbcTemplate jdbcTemplate;
    private int reservationSequence;

    GuestTestData(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    void reset() {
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
                VALUES ('GUEST_TEST', '게스트 테스트', 'Guest Test', 'FREE_CANCEL', 1, true)
                ON CONFLICT (code) DO NOTHING
                """);
        jdbcTemplate.update("DELETE FROM room_assignment WHERE reservation_id IN "
                + "(SELECT id FROM reservation WHERE reservation_no LIKE 'R-GST-%')");
        jdbcTemplate.update("DELETE FROM reservation WHERE reservation_no LIKE 'R-GST-%'");
        jdbcTemplate.update("DELETE FROM room WHERE floor = 88");
        jdbcTemplate.update("DELETE FROM guest WHERE phone LIKE '+8210271%'");
    }

    long insertGuest(String nameKo, String nameEn, String nationality, String email, String phone, String memo) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO guest (name_ko, name_en, nationality, email, phone, preference_memo, created_at)
                VALUES (?, ?, ?, ?, ?, ?, now()) RETURNING id
                """, Long.class, nameKo, nameEn, nationality, email, phone, memo);
    }

    long insertReservation(long guestId, String checkIn, String checkOut) {
        reservationSequence++;
        return jdbcTemplate.queryForObject("""
                INSERT INTO reservation (reservation_no, guest_id, booked_guest_name, booked_room_type_id, room_type_id,
                    rate_plan_id, check_in_date, check_out_date, adults, children, source, cancel_policy,
                    free_cancel_days, total_amount, status, created_at)
                SELECT ?, ?, '테스트', 1, 1, id, ?::date, ?::date, 2, 0, 'FRONT', 'FREE_CANCEL', 1, 100000,
                       'CONFIRMED', now()
                FROM rate_plan WHERE code = 'GUEST_TEST'
                RETURNING id
                """, Long.class, "R-GST-" + reservationSequence, guestId, checkIn, checkOut);
    }

    long insertRoom(String roomNo) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO room (room_no, floor, room_type_id, hk_status, features, active)
                VALUES (?, 88, 1, 'CLEAN', '{}', true) RETURNING id
                """, Long.class, roomNo);
    }

    void insertAssignment(long reservationId, long roomId, String start, String end, boolean released) {
        jdbcTemplate.update("""
                INSERT INTO room_assignment (reservation_id, room_id, start_date, end_date, released_at, assigned_at)
                VALUES (?, ?, ?::date, ?::date, CASE WHEN ? THEN now() END, now())
                """, reservationId, roomId, start, end, released);
    }

    static ReservationView view(long reservationId, String reservationNo, long guestId, long roomTypeId,
            String checkIn, String checkOut, String status, long totalAmount) {
        return new ReservationView(reservationId, reservationNo, status, "FRONT", null, guestId, "테스트",
                roomTypeId, roomTypeId, "FLEX", LocalDate.parse(checkIn), LocalDate.parse(checkOut), 2, 0,
                null, null, "FREE_CANCEL", totalAmount, 0);
    }

    MockHttpSession login(String loginId, Role role) {
        jdbcTemplate.update("""
                INSERT INTO app_user (login_id, password_hash, name, role, active)
                VALUES (?, 'unused', ?, ?, true) ON CONFLICT (login_id) DO NOTHING
                """, loginId, loginId, role.name());
        long id = jdbcTemplate.queryForObject("SELECT id FROM app_user WHERE login_id = ?", Long.class, loginId);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY, new LoginUser(id, loginId, loginId, role));
        return session;
    }
}
