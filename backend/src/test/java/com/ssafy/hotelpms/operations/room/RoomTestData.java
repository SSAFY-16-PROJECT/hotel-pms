package com.ssafy.hotelpms.operations.room;

import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;

// 테스트는 db/migration만 적용하므로 호실 테스트에 필요한 행을 직접 넣는다. 테스트 호실은 90층 이상
class RoomTestData {

    static final String BUSINESS_DATE = "2026-12-04";

    private final JdbcTemplate jdbcTemplate;
    private int guestSequence;

    RoomTestData(JdbcTemplate jdbcTemplate) {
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
                VALUES ('ROOM_TEST', '호실 테스트', 'Room Test', 'FREE_CANCEL', 1, true)
                ON CONFLICT (code) DO NOTHING
                """);
        String testRooms = "(SELECT id FROM room WHERE floor >= 90)";
        jdbcTemplate.update("DELETE FROM stay WHERE reservation_id IN "
                + "(SELECT id FROM reservation WHERE reservation_no LIKE 'R-ROOM-%')");
        jdbcTemplate.update("DELETE FROM room_assignment WHERE room_id IN " + testRooms);
        jdbcTemplate.update("DELETE FROM reservation WHERE reservation_no LIKE 'R-ROOM-%'");
        jdbcTemplate.update("DELETE FROM guest WHERE phone LIKE '+82109999%'");
        jdbcTemplate.update("DELETE FROM room_out_of_order WHERE room_id IN " + testRooms);
        jdbcTemplate.update("DELETE FROM room WHERE floor >= 90");
    }

    long insertRoom(String roomNo, int floor, long roomTypeId, String hkStatus, String features,
            String memo, boolean active) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO room (room_no, floor, room_type_id, hk_status, features, memo, active)
                VALUES (?, ?, ?, ?, ?::text[], ?, ?) RETURNING id
                """, Long.class, roomNo, floor, roomTypeId, hkStatus, features, memo, active);
    }

    long insertOutOfOrder(long roomId, String start, String end, String reason, boolean released) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO room_out_of_order (room_id, start_date, end_date, reason, released_at, created_at)
                VALUES (?, ?::date, ?::date, ?, CASE WHEN ? THEN now() END, now()) RETURNING id
                """, Long.class, roomId, start, end, reason, released);
    }

    // stayStatus: null 체크인 전, IN_HOUSE 투숙 중, CHECKED_OUT 퇴실
    long insertAssignment(long roomId, String start, String end, String stayStatus) {
        guestSequence++;
        long guestId = jdbcTemplate.queryForObject("""
                INSERT INTO guest (name_ko, phone, created_at) VALUES ('테스트', ?, now()) RETURNING id
                """, Long.class, "+82109999%04d".formatted(guestSequence));
        long reservationId = jdbcTemplate.queryForObject("""
                INSERT INTO reservation (reservation_no, guest_id, booked_guest_name, booked_room_type_id, room_type_id,
                    rate_plan_id, check_in_date, check_out_date, adults, children, source, cancel_policy,
                    free_cancel_days, total_amount, status, created_at)
                SELECT ?, ?, '테스트', 1, 1, id, ?::date, ?::date, 2, 0, 'FRONT', 'FREE_CANCEL', 1, 100000, ?, now()
                FROM rate_plan WHERE code = 'ROOM_TEST'
                RETURNING id
                """, Long.class, "R-ROOM-" + guestSequence, guestId, start, end,
                stayStatus == null ? "CONFIRMED" : stayStatus);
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
        return reservationId;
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

    long userId(String loginId) {
        return jdbcTemplate.queryForObject("SELECT id FROM app_user WHERE login_id = ?", Long.class, loginId);
    }
}
