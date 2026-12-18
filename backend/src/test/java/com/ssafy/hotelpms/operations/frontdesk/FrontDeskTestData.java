package com.ssafy.hotelpms.operations.frontdesk;

import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.contract.reservation.ReservationSummary;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;

// 테스트 데이터 구분: 호실 70~79층, 예약번호 R-FRT-…, 게스트 번호 +8210270…
// folio_item 삭제 불가: 예약·게스트·폴리오는 지우지 않고 새 번호로 누적
class FrontDeskTestData {

    static final long STD = 1;
    static final long DLX = 3;

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private final JdbcTemplate jdbcTemplate;

    FrontDeskTestData(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    void resetBase() {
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
                VALUES ('FRONT_TEST', '프론트 테스트', 'Front Test', 'FREE_CANCEL', 1, true)
                ON CONFLICT (code) DO NOTHING
                """);
        String testRooms = "(SELECT id FROM room WHERE floor BETWEEN 70 AND 79)";
        String testReservations = "(SELECT id FROM reservation WHERE reservation_no LIKE 'R-FRT-%')";
        jdbcTemplate.update("DELETE FROM housekeeping_task WHERE room_id IN " + testRooms);
        jdbcTemplate.update("DELETE FROM room_assignment WHERE room_id IN " + testRooms
                + " OR reservation_id IN " + testReservations);
        jdbcTemplate.update("DELETE FROM stay WHERE reservation_id IN " + testReservations);
        jdbcTemplate.update("DELETE FROM room_out_of_order WHERE room_id IN " + testRooms);
        jdbcTemplate.update("DELETE FROM room WHERE floor BETWEEN 70 AND 79");
    }

    long room(String roomNo, long roomTypeId, String hkStatus) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO room (room_no, floor, room_type_id, hk_status, features, active)
                VALUES (?, ?, ?, ?, '{}', true) RETURNING id
                """, Long.class, roomNo, Integer.parseInt(roomNo.substring(0, 2)), roomTypeId, hkStatus);
    }

    long guest(String nameKo, String nameEn) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO guest (name_ko, name_en, phone, created_at) VALUES (?, ?, ?, now()) RETURNING id
                """, Long.class, nameKo, nameEn, phoneOf(SEQUENCE.incrementAndGet()));
    }

    // 아직 아무 게스트도 쓰지 않는 번호(화면 입력 형식)
    String newPhone() {
        return "010-2799-%04d".formatted(SEQUENCE.incrementAndGet());
    }

    String phone(long guestId) {
        return jdbcTemplate.queryForObject("SELECT phone FROM guest WHERE id = ?", String.class, guestId);
    }

    // FK용 행. 화면 값은 계약 ⑭ 응답(view)으로 줌
    long reservation(long guestId, String status, String checkIn, String checkOut) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO reservation (reservation_no, guest_id, booked_guest_name, booked_room_type_id, room_type_id,
                    rate_plan_id, check_in_date, check_out_date, adults, children, source, cancel_policy,
                    free_cancel_days, total_amount, status, created_at)
                SELECT ?, ?, '프론트', 1, 1, id, ?::date, ?::date, 2, 0, 'FRONT', 'FREE_CANCEL', 1, 300000, ?, now()
                FROM rate_plan WHERE code = 'FRONT_TEST'
                RETURNING id
                """, Long.class, "R-FRT-%05d".formatted(SEQUENCE.incrementAndGet()), guestId, checkIn, checkOut,
                status);
    }

    long assignment(long reservationId, long roomId, String start, String end, Long assignedBy,
            String assignedAt, boolean released) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO room_assignment (reservation_id, room_id, start_date, end_date, released_at,
                                             assigned_by, assigned_at)
                VALUES (?, ?, ?::date, ?::date, CASE WHEN ? THEN ?::timestamptz END, ?, ?::timestamptz) RETURNING id
                """, Long.class, reservationId, roomId, start, end, released, assignedAt, assignedBy, assignedAt);
    }

    long assignment(long reservationId, long roomId, String start, String end) {
        return assignment(reservationId, roomId, start, end, null, "2026-12-01T10:00:00+09:00", false);
    }

    void stay(long reservationId, Long idCheckedBy, String checkedInAt, String checkedOutAt) {
        jdbcTemplate.update("""
                INSERT INTO stay (reservation_id, id_checked_at, id_checked_by, checked_in_at, checked_out_at,
                                  early_check_in, early_departure)
                VALUES (?, ?::timestamptz, ?, ?::timestamptz, ?::timestamptz, false, false)
                """, reservationId, checkedInAt, idCheckedBy, checkedInAt, checkedOutAt);
    }

    long task(long roomId, String type, String businessDate, String status, Long assigneeId, String doneAt) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO housekeeping_task (room_id, task_type, business_date, status, assignee_id, done_at,
                                               created_at, version)
                VALUES (?, ?, ?::date, ?, ?, ?::timestamptz, now(), 0) RETURNING id
                """, Long.class, roomId, type, businessDate, status, assigneeId, doneAt);
    }

    long folio(long reservationId, Long preauthAmount) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO folio (reservation_id, status, preauth_amount, opened_at)
                VALUES (?, 'OPEN', ?, now()) RETURNING id
                """, Long.class, reservationId, preauthAmount);
    }

    long item(long folioId, String itemType, String code, long amount, String method, String stayDate,
            String businessDate, long createdBy) {
        return item(folioId, itemType, code, amount, method, stayDate, businessDate, null, null, createdBy);
    }

    long item(long folioId, String itemType, String code, long amount, String method, String stayDate,
            String businessDate, Long refItemId, String description, long createdBy) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO folio_item (folio_id, item_type, code, amount, method, stay_date, business_date,
                                        ref_item_id, description, created_by, created_at)
                VALUES (?, ?, ?, ?, ?, ?::date, ?::date, ?, ?, ?, now()) RETURNING id
                """, Long.class, folioId, itemType, code, amount, method, stayDate, businessDate, refItemId,
                description, createdBy);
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

    static ReservationView view(long reservationId, long guestId, String bookedGuestName, String status,
            long bookedTypeId, long typeId, String checkIn, String checkOut, int version) {
        return new ReservationView(reservationId, "R-FRT-" + reservationId, status, "FRONT", null, guestId,
                bookedGuestName, bookedTypeId, typeId, "FLEX", LocalDate.parse(checkIn), LocalDate.parse(checkOut),
                2, 0, "고층 희망", LocalTime.of(16, 0), "FREE_CANCEL", 630000, version);
    }

    static ReservationSummary summary(ReservationView view, String status, Long guestId, int version) {
        return new ReservationSummary(view.reservationId(), view.reservationNo(), status,
                guestId == null ? view.guestId() : guestId, view.bookedRoomTypeId(), view.roomTypeId(),
                view.checkInDate(), view.checkOutDate(), version);
    }

    private static String phoneOf(int sequence) {
        return "+8210270%05d".formatted(sequence);
    }
}
