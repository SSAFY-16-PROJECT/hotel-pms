package com.ssafy.hotelpms.operations.nightaudit;

import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;

class NightAuditTestData {

    static final String DATABASE = "test.database=night-audit";
    static final LocalDate TODAY = LocalDate.parse("2026-12-04");
    static final long NIGHT_AMOUNT = 100_000;
    static final long STD = 1;
    static final long DLX = 3;

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private final JdbcTemplate jdbcTemplate;

    NightAuditTestData(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    void reset() {
        jdbcTemplate.update("""
                INSERT INTO hotel_setting (id, hotel_code, name, current_business_date,
                                           check_in_time, check_out_time, night_audit_time, version)
                VALUES (1, 'HSD', '호텔 싸피', DATE '2026-12-04', '15:00', '11:00', '02:00', 0)
                ON CONFLICT (id) DO UPDATE SET current_business_date = DATE '2026-12-04'
                """);
        jdbcTemplate.update("""
                INSERT INTO room_type (id, code, rank, name_ko, name_en, base_occupancy, max_occupancy, on_sale)
                VALUES (1, 'STD', 1, '스탠다드', 'Standard', 2, 3, true),
                       (3, 'DLX', 3, '디럭스', 'Deluxe', 2, 4, true)
                ON CONFLICT DO NOTHING
                """);
        jdbcTemplate.update("""
                INSERT INTO rate_plan (code, name_ko, name_en, cancel_policy, free_cancel_days, on_sale)
                VALUES ('NA_TEST', '마감 테스트', 'Night Audit Test', 'FREE_CANCEL', 1, true)
                ON CONFLICT (code) DO NOTHING
                """);
        for (String table : List.of("night_audit_run", "ai_proposal", "housekeeping_task", "room_assignment",
                "stay", "room_out_of_order", "room", "daily_rate", "inventory", "outbox_message", "overbooking_case")) {
            jdbcTemplate.update("DELETE FROM " + table);
        }
        jdbcTemplate.update("UPDATE reservation SET status = 'CANCELLED', cancelled_at = now()");
    }

    void businessDate(LocalDate businessDate) {
        jdbcTemplate.update("UPDATE hotel_setting SET current_business_date = ?", businessDate);
    }

    long room(String roomNo, long roomTypeId) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO room (room_no, floor, room_type_id, hk_status, features, active)
                VALUES (?, ?, ?, 'CLEAN', '{}', true) RETURNING id
                """, Long.class, roomNo, Integer.parseInt(roomNo) / 100, roomTypeId);
    }

    long arrival(String guestName, String checkOut) {
        return reservation(guestName, "CONFIRMED", TODAY.toString(), checkOut);
    }

    long inHouse(String guestName, long roomId, String checkIn, String checkOut) {
        long reservationId = reservation(guestName, "IN_HOUSE", checkIn, checkOut);
        assign(reservationId, roomId, checkIn, checkOut);
        jdbcTemplate.update("""
                INSERT INTO stay (reservation_id, id_checked_at, checked_in_at, early_check_in, early_departure)
                VALUES (?, now(), now(), false, false)
                """, reservationId);
        return reservationId;
    }

    long reservation(String guestName, String status, String checkIn, String checkOut) {
        int sequence = SEQUENCE.incrementAndGet();
        long guestId = jdbcTemplate.queryForObject("""
                INSERT INTO guest (name_ko, phone, created_at) VALUES (?, ?, now()) RETURNING id
                """, Long.class, guestName, "+8210330%05d".formatted(sequence));
        long nights = LocalDate.parse(checkIn).datesUntil(LocalDate.parse(checkOut)).count();
        long reservationId = jdbcTemplate.queryForObject("""
                INSERT INTO reservation (reservation_no, guest_id, booked_guest_name, booked_room_type_id, room_type_id,
                    rate_plan_id, check_in_date, check_out_date, adults, children, source, cancel_policy,
                    free_cancel_days, total_amount, status, eta, created_at)
                SELECT ?, ?, ?, 1, 1, id, ?::date, ?::date, 2, 0, 'FRONT', 'FREE_CANCEL', 1, ?, ?, '20:00', now()
                FROM rate_plan WHERE code = 'NA_TEST'
                RETURNING id
                """, Long.class, "R-NA-%05d".formatted(sequence), guestId, guestName, checkIn, checkOut,
                nights * NIGHT_AMOUNT, status);
        jdbcTemplate.update("""
                INSERT INTO reservation_night (reservation_id, stay_date, room_amount)
                SELECT ?, day::date, ? FROM generate_series(?::date, ?::date - 1, interval '1 day') day
                """, reservationId, NIGHT_AMOUNT, checkIn, checkOut);
        jdbcTemplate.update("INSERT INTO folio (reservation_id, status, opened_at) VALUES (?, 'OPEN', now())",
                reservationId);
        return reservationId;
    }

    void assign(long reservationId, long roomId, String start, String end) {
        jdbcTemplate.update("""
                INSERT INTO room_assignment (reservation_id, room_id, start_date, end_date, assigned_at)
                VALUES (?, ?, ?::date, ?::date, now())
                """, reservationId, roomId, start, end);
    }

    void outOfOrder(long roomId, String start, String last) {
        jdbcTemplate.update("""
                INSERT INTO room_out_of_order (room_id, start_date, end_date, reason, created_at)
                VALUES (?, ?::date, ?::date, '테스트 고장', now())
                """, roomId, start, last);
    }

    long housekeepingTask(long roomId, String taskType, String status) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO housekeeping_task (room_id, task_type, business_date, status, assignee_id, created_at)
                VALUES (?, ?, DATE '2026-12-04', ?, ?, now()) RETURNING id
                """, Long.class, roomId, taskType, status,
                status.equals("UNASSIGNED") ? null : user("na-hk", Role.HOUSEKEEPING));
    }

    void proposal(String targetBusinessDate, String status) {
        jdbcTemplate.update("""
                INSERT INTO ai_proposal (kind, source_feature, batch_id, target_type, target_id, target_business_date,
                                         payload, status, created_at)
                VALUES ('ROOM_ASSIGN', 'AI-1', gen_random_uuid(), 'RESERVATION', ?, ?::date, '{}', ?, now())
                """, 9_000_000 + SEQUENCE.incrementAndGet(), targetBusinessDate, status);
    }

    void run(String businessDate, String status, int attemptCount, String lastError) {
        jdbcTemplate.update("""
                INSERT INTO night_audit_run (business_date, trigger_type, status, run_by, started_at, attempt_count,
                                             last_error)
                VALUES (?::date, 'MANUAL', ?, ?, now(), ?, ?)
                """, businessDate, status, user("na-admin", Role.ADMIN), attemptCount, lastError);
    }

    long folioItem(long reservationId, String itemType, String code, long amount, String method, String stayDate) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO folio_item (folio_id, item_type, code, amount, method, stay_date, business_date,
                                        created_by, created_at)
                SELECT id, ?, ?, ?, ?, ?::date, DATE '2026-12-04', ?, now() FROM folio WHERE reservation_id = ?
                RETURNING id
                """, Long.class, itemType, code, amount, method, stayDate, user("na-admin", Role.ADMIN),
                reservationId);
    }

    void syncInventory(String from, String to) {
        jdbcTemplate.update("""
                INSERT INTO inventory (room_type_id, stay_date, room_count, out_of_order_count, sold_count,
                                       stop_sell, min_stay)
                SELECT t.id, day::date,
                       (SELECT count(*) FROM room WHERE room_type_id = t.id),
                       (SELECT count(*) FROM room_out_of_order o JOIN room r ON r.id = o.room_id
                        WHERE r.room_type_id = t.id AND o.released_at IS NULL
                          AND o.start_date <= day::date AND o.end_date >= day::date),
                       (SELECT count(*) FROM reservation v
                        WHERE v.room_type_id = t.id AND v.status IN ('CONFIRMED', 'IN_HOUSE')
                          AND v.check_in_date <= day::date AND v.check_out_date > day::date),
                       false, 1
                FROM room_type t, generate_series(?::date, ?::date, interval '1 day') day
                """, from, to);
    }

    MockHttpSession login(String loginId, Role role) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY, new LoginUser(user(loginId, role), loginId, loginId, role));
        return session;
    }

    long user(String loginId, Role role) {
        jdbcTemplate.update("""
                INSERT INTO app_user (login_id, password_hash, name, role, active)
                VALUES (?, 'unused', ?, ?, true) ON CONFLICT (login_id) DO NOTHING
                """, loginId, loginId, role.name());
        return jdbcTemplate.queryForObject("SELECT id FROM app_user WHERE login_id = ?", Long.class, loginId);
    }
}
