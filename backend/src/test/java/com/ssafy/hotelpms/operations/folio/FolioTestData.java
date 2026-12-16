package com.ssafy.hotelpms.operations.folio;

import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.jdbc.core.JdbcTemplate;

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
}
