package com.ssafy.hotelpms.operations.folio;

import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;

// 테스트 데이터 구분: 게스트 번호 +8210280…, 예약번호 R-FOL-…
// folio_item 삭제 불가(트리거): 정리 없이 새 번호로 누적
class FolioTestData {

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private final JdbcTemplate jdbcTemplate;

    FolioTestData(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    void prepareBase() {
        jdbcTemplate.update("""
                INSERT INTO hotel_setting (id, hotel_code, name, current_business_date,
                                           check_in_time, check_out_time, night_audit_time, version)
                VALUES (1, 'HSD', '호텔 싸피', DATE '2026-12-04', '15:00', '11:00', '02:00', 0)
                ON CONFLICT (id) DO UPDATE SET current_business_date = DATE '2026-12-04'
                """);
        jdbcTemplate.update("""
                INSERT INTO room_type (id, code, rank, name_ko, name_en, base_occupancy, max_occupancy, on_sale)
                VALUES (1, 'STD', 1, '스탠다드', 'Standard', 2, 3, true)
                ON CONFLICT DO NOTHING
                """);
        jdbcTemplate.update("""
                INSERT INTO rate_plan (code, name_ko, name_en, cancel_policy, free_cancel_days, on_sale)
                VALUES ('FOLIO_TEST', '폴리오 테스트', 'Folio Test', 'FREE_CANCEL', 1, true)
                ON CONFLICT (code) DO NOTHING
                """);
    }

    long user(String loginId) {
        jdbcTemplate.update("""
                INSERT INTO app_user (login_id, password_hash, name, role, active)
                VALUES (?, 'unused', ?, 'ADMIN', true) ON CONFLICT (login_id) DO NOTHING
                """, loginId, loginId);
        return jdbcTemplate.queryForObject("SELECT id FROM app_user WHERE login_id = ?", Long.class, loginId);
    }

    long insertReservation(String status) {
        int sequence = SEQUENCE.incrementAndGet();
        long guestId = jdbcTemplate.queryForObject("""
                INSERT INTO guest (name_ko, phone, created_at) VALUES ('폴리오', ?, now()) RETURNING id
                """, Long.class, "+8210280%05d".formatted(sequence));
        return jdbcTemplate.queryForObject("""
                INSERT INTO reservation (reservation_no, guest_id, booked_guest_name, booked_room_type_id, room_type_id,
                    rate_plan_id, check_in_date, check_out_date, adults, children, source, cancel_policy,
                    free_cancel_days, total_amount, status, created_at)
                SELECT ?, ?, '폴리오', 1, 1, id, DATE '2026-12-04', DATE '2026-12-06', 2, 0, 'FRONT', 'FREE_CANCEL',
                       1, 420000, ?, now()
                FROM rate_plan WHERE code = 'FOLIO_TEST'
                RETURNING id
                """, Long.class, "R-FOL-%05d".formatted(sequence), guestId, status);
    }

    long systemUser() {
        jdbcTemplate.update("""
                INSERT INTO app_user (login_id, password_hash, name, role, active)
                VALUES ('folio-system', NULL, '시스템', 'SYSTEM', true) ON CONFLICT (login_id) DO NOTHING
                """);
        return jdbcTemplate.queryForObject("SELECT id FROM app_user WHERE login_id = 'folio-system'", Long.class);
    }

    MockHttpSession login(String loginId) {
        long id = user(loginId);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY, new LoginUser(id, loginId, loginId, Role.ADMIN));
        return session;
    }

    long insertFolio(long reservationId, String status) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO folio (reservation_id, status, opened_at) VALUES (?, ?, now()) RETURNING id
                """, Long.class, reservationId, status);
    }

    long insertItem(long folioId, String itemType, String code, long amount, String method, String stayDate,
            String businessDate, Long refItemId, String description, long createdBy) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO folio_item (folio_id, item_type, code, amount, method, stay_date, business_date,
                                        ref_item_id, description, created_by, created_at)
                VALUES (?, ?, ?, ?, ?, ?::date, ?::date, ?, ?, ?, now()) RETURNING id
                """, Long.class, folioId, itemType, code, amount, method, stayDate, businessDate, refItemId,
                description, createdBy);
    }

    static ReservationView view(long reservationId, String status, String checkIn, String checkOut) {
        return new ReservationView(reservationId, "R-FOL", status, "FRONT", null, 1, "폴리오", 1, 1, "FLEX",
                LocalDate.parse(checkIn), LocalDate.parse(checkOut), 2, 0, null, null, "FREE_CANCEL", 630000, 0);
    }
}
