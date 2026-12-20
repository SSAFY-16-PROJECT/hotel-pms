package com.ssafy.hotelpms.operations.housekeeping;

import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;

// 테스트 데이터 구분: 호실 50~59층, 예약번호 R-HK-…, 게스트 번호 +8210250…
public class HousekeepingTestData {

    public static final LocalDate DEC_04 = LocalDate.parse("2026-12-04");
    public static final long STD = 1;
    public static final long DLX = 3;

    private static final AtomicInteger SEQUENCE = new AtomicInteger();
    private static final String TEST_ROOMS = "(SELECT id FROM room WHERE floor BETWEEN 50 AND 59)";
    private static final String TEST_RESERVATIONS = "(SELECT id FROM reservation WHERE reservation_no LIKE 'R-HK-%')";

    private final JdbcTemplate jdbcTemplate;

    public HousekeepingTestData(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    // 다른 테스트가 남긴 호실은 사용 안 함으로 돌려 집계에서 뺌
    public void resetBase() {
        jdbcTemplate.update("""
                INSERT INTO hotel_setting (id, hotel_code, name, current_business_date,
                                           check_in_time, check_out_time, night_audit_time, version)
                VALUES (1, 'HSD', '호텔 싸피', DATE '2026-12-04', '15:00', '11:00', '02:00', 0)
                ON CONFLICT (id) DO UPDATE SET current_business_date = DATE '2026-12-04',
                    check_in_time = '15:00', check_out_time = '11:00'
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
                VALUES ('HK_TEST', '청소 테스트', 'Housekeeping Test', 'FREE_CANCEL', 1, true)
                ON CONFLICT (code) DO NOTHING
                """);
        jdbcTemplate.update("DELETE FROM housekeeping_task WHERE room_id IN " + TEST_ROOMS);
        jdbcTemplate.update("DELETE FROM room_assignment WHERE room_id IN " + TEST_ROOMS
                + " OR reservation_id IN " + TEST_RESERVATIONS);
        jdbcTemplate.update("DELETE FROM stay WHERE reservation_id IN " + TEST_RESERVATIONS);
        jdbcTemplate.update("DELETE FROM room_out_of_order WHERE room_id IN " + TEST_ROOMS);
        jdbcTemplate.update("DELETE FROM room WHERE floor BETWEEN 50 AND 59");
        jdbcTemplate.update("UPDATE room SET active = false");
    }

    // 층은 호실 번호 앞 두 자리
    public long room(String roomNo, long roomTypeId, String hkStatus) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO room (room_no, floor, room_type_id, hk_status, features, active)
                VALUES (?, ?, ?, ?, '{}', true) RETURNING id
                """, Long.class, roomNo, Integer.parseInt(roomNo.substring(0, 2)), roomTypeId, hkStatus);
    }

    public void deactivate(long roomId) {
        jdbcTemplate.update("UPDATE room SET active = false WHERE id = ?", roomId);
    }

    public void memo(long roomId, String memo) {
        jdbcTemplate.update("UPDATE room SET memo = ? WHERE id = ?", memo, roomId);
    }

    public long outOfOrder(long roomId, String start, String end, String reason) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO room_out_of_order (room_id, start_date, end_date, reason, created_at)
                VALUES (?, ?::date, ?::date, ?, now()) RETURNING id
                """, Long.class, roomId, start, end, reason);
    }

    public long guest(String nameKo) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO guest (name_ko, phone, created_at) VALUES (?, ?, now()) RETURNING id
                """, Long.class, nameKo, "+8210250%05d".formatted(SEQUENCE.incrementAndGet()));
    }

    // FK용 행. 화면 값은 계약 응답(view)으로 줌
    public long reservation(long guestId, String status, String checkIn, String checkOut) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO reservation (reservation_no, guest_id, booked_guest_name, booked_room_type_id, room_type_id,
                    rate_plan_id, check_in_date, check_out_date, adults, children, source, cancel_policy,
                    free_cancel_days, total_amount, status, created_at)
                SELECT ?, ?, '청소', 1, 1, id, ?::date, ?::date, 2, 0, 'FRONT', 'FREE_CANCEL', 1, 300000, ?, now()
                FROM rate_plan WHERE code = 'HK_TEST'
                RETURNING id
                """, Long.class, "R-HK-%05d".formatted(SEQUENCE.incrementAndGet()), guestId, checkIn, checkOut,
                status);
    }

    public void assignment(long reservationId, long roomId, String start, String end) {
        jdbcTemplate.update("""
                INSERT INTO room_assignment (reservation_id, room_id, start_date, end_date, assigned_at)
                VALUES (?, ?, ?::date, ?::date, now())
                """, reservationId, roomId, start, end);
    }

    public void stay(long reservationId) {
        jdbcTemplate.update("""
                INSERT INTO stay (reservation_id, id_checked_at, checked_in_at, early_check_in, early_departure)
                VALUES (?, now(), now(), false, false)
                """, reservationId);
    }

    public long task(long roomId, String type, String businessDate, String status, Long assigneeId) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO housekeeping_task (room_id, task_type, business_date, status, assignee_id, started_at,
                                               created_at, version)
                VALUES (?, ?, ?::date, ?, ?, CASE WHEN ? = 'IN_PROGRESS' THEN now() END, now(), 0) RETURNING id
                """, Long.class, roomId, type, businessDate, status, assigneeId, status);
    }

    public MockHttpSession login(String loginId, Role role) {
        return login(loginId, loginId, role);
    }

    public MockHttpSession login(String loginId, String name, Role role) {
        long id = user(loginId, name, role);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY, new LoginUser(id, loginId, name, role));
        return session;
    }

    public long user(String loginId, String name, Role role) {
        jdbcTemplate.update("""
                INSERT INTO app_user (login_id, password_hash, name, role, active)
                VALUES (?, 'unused', ?, ?, true)
                ON CONFLICT (login_id) DO UPDATE SET name = EXCLUDED.name, active = true
                """, loginId, name, role.name());
        return jdbcTemplate.queryForObject("SELECT id FROM app_user WHERE login_id = ?", Long.class, loginId);
    }

    public static ReservationView view(long reservationId, long guestId, String status, String checkIn,
            String checkOut, LocalTime eta) {
        return new ReservationView(reservationId, "R-HK-" + reservationId, status, "FRONT", null, guestId,
                "청소", STD, STD, "FLEX", LocalDate.parse(checkIn), LocalDate.parse(checkOut), 2, 0, null, eta,
                "FREE_CANCEL", 300000, 0);
    }
}
