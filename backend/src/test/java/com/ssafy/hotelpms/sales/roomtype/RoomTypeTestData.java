package com.ssafy.hotelpms.sales.roomtype;

import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;

public class RoomTypeTestData {

    public static final String BUSINESS_DATE = "2026-12-04";
    public static final String TEST_TYPES = "(SELECT id FROM room_type WHERE rank >= 90)";

    private final JdbcTemplate jdbcTemplate;

    public RoomTypeTestData(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void resetBase() {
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
        jdbcTemplate.queryForObject(
                "SELECT setval(pg_get_serial_sequence('room_type', 'id'), (SELECT max(id) FROM room_type))",
                Long.class);
        deleteTestTypes();
    }

    public void deleteTestTypes() {
        jdbcTemplate.update("DELETE FROM daily_rate WHERE room_type_id IN " + TEST_TYPES);
        jdbcTemplate.update("DELETE FROM inventory WHERE room_type_id IN " + TEST_TYPES);
        jdbcTemplate.update("DELETE FROM overbooking_case WHERE room_type_id IN " + TEST_TYPES);
        jdbcTemplate.update("DELETE FROM room_type WHERE rank >= 90");
    }

    public void ensureRatePlans() {
        jdbcTemplate.update("""
                INSERT INTO rate_plan (code, name_ko, name_en, cancel_policy, free_cancel_days, on_sale)
                VALUES ('RT_FLEX', '무료 취소', 'Flexible', 'FREE_CANCEL', 3, true),
                       ('RT_NR', '환불 불가', 'Non-refundable', 'NON_REFUNDABLE', NULL, false)
                ON CONFLICT (code) DO NOTHING
                """);
    }

    public List<Long> ratePlanIds() {
        return jdbcTemplate.queryForList("SELECT id FROM rate_plan ORDER BY id", Long.class);
    }

    public long ratePlanId(String code) {
        return jdbcTemplate.queryForObject("SELECT id FROM rate_plan WHERE code = ?", Long.class, code);
    }

    public long roomTypeId(String code) {
        return jdbcTemplate.queryForObject("SELECT id FROM room_type WHERE code = ?", Long.class, code);
    }

    public long insertRoomType(String code, int rank, String overbookRate, boolean onSale) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO room_type (code, rank, name_ko, name_en, base_occupancy, max_occupancy,
                                       overbook_rate, on_sale)
                VALUES (?, ?, ?, ?, 2, 3, ?::numeric, ?) RETURNING id
                """, Long.class, code, rank, code + " 한글", code + " English", overbookRate, onSale);
    }

    public void setRoomCount(long roomTypeId, String stayDate, int roomCount) {
        jdbcTemplate.update("""
                INSERT INTO inventory (room_type_id, stay_date, room_count, out_of_order_count, sold_count,
                                       stop_sell, min_stay)
                VALUES (?, ?::date, ?, 0, 0, false, 1)
                ON CONFLICT (room_type_id, stay_date) DO UPDATE SET room_count = EXCLUDED.room_count
                """, roomTypeId, stayDate, roomCount);
    }

    public MockHttpSession login(String loginId, Role role) {
        jdbcTemplate.update("""
                INSERT INTO app_user (login_id, password_hash, name, role, active)
                VALUES (?, 'unused', ?, ?, true) ON CONFLICT (login_id) DO NOTHING
                """, loginId, loginId, role.name());
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY, new LoginUser(userId(loginId), loginId, loginId, role));
        return session;
    }

    public long userId(String loginId) {
        return jdbcTemplate.queryForObject("SELECT id FROM app_user WHERE login_id = ?", Long.class, loginId);
    }
}
