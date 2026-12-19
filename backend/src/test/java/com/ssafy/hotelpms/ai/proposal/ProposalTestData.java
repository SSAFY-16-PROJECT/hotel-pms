package com.ssafy.hotelpms.ai.proposal;

import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;

// 테스트 데이터 구분: 호실 60~69층, 예약번호 R-PRP-…, 게스트 번호 +8210260…, 제안 payload.test = 'PRP'
class ProposalTestData {

    static final long STD = 1;
    static final long SUP = 2;
    static final long DLX = 3;
    static final long STE = 4;
    static final String BUSINESS_DATE = "2026-12-04";

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private final JdbcTemplate jdbcTemplate;

    ProposalTestData(JdbcTemplate jdbcTemplate) {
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
                VALUES ('PROPOSAL_TEST', '제안 테스트', 'Proposal Test', 'FREE_CANCEL', 1, true)
                ON CONFLICT (code) DO NOTHING
                """);
        String testRooms = "(SELECT id FROM room WHERE floor BETWEEN 60 AND 69)";
        String testReservations = "(SELECT id FROM reservation WHERE reservation_no LIKE 'R-PRP-%')";
        // 승인함은 모든 PROPOSED를 세므로 다른 테스트가 남긴 제안도 지움
        jdbcTemplate.update("UPDATE room_assignment SET ai_proposal_id = NULL WHERE ai_proposal_id IS NOT NULL");
        jdbcTemplate.update("UPDATE housekeeping_task SET ai_proposal_id = NULL WHERE ai_proposal_id IS NOT NULL");
        jdbcTemplate.update("DELETE FROM ai_proposal");
        jdbcTemplate.update("DELETE FROM housekeeping_task WHERE room_id IN " + testRooms);
        jdbcTemplate.update("DELETE FROM room_assignment WHERE room_id IN " + testRooms
                + " OR reservation_id IN " + testReservations);
        jdbcTemplate.update("DELETE FROM room_out_of_order WHERE room_id IN " + testRooms);
        jdbcTemplate.update("DELETE FROM reservation WHERE reservation_no LIKE 'R-PRP-%'");
        jdbcTemplate.update("DELETE FROM room WHERE floor BETWEEN 60 AND 69");
        jdbcTemplate.update("DELETE FROM guest WHERE phone LIKE '+8210260%'");
    }

    long room(String roomNo, long roomTypeId, String hkStatus) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO room (room_no, floor, room_type_id, hk_status, features, active)
                VALUES (?, ?, ?, ?, '{HIGH_FLOOR}', true) RETURNING id
                """, Long.class, roomNo, Integer.parseInt(roomNo.substring(0, 2)), roomTypeId, hkStatus);
    }

    long guest(String nameKo) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO guest (name_ko, phone, created_at) VALUES (?, ?, now()) RETURNING id
                """, Long.class, nameKo, "+8210260%05d".formatted(SEQUENCE.incrementAndGet()));
    }

    // FK용 행. 화면 값·버전은 계약 ⑭ 응답(view)으로 줌
    long reservation(long guestId, long roomTypeId, String checkIn, String checkOut) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO reservation (reservation_no, guest_id, booked_guest_name, booked_room_type_id, room_type_id,
                    rate_plan_id, check_in_date, check_out_date, adults, children, source, cancel_policy,
                    free_cancel_days, total_amount, status, created_at)
                SELECT ?, ?, '제안', ?, ?, id, ?::date, ?::date, 2, 0, 'FRONT', 'FREE_CANCEL', 1, 300000,
                       'CONFIRMED', now()
                FROM rate_plan WHERE code = 'PROPOSAL_TEST'
                RETURNING id
                """, Long.class, "R-PRP-%05d".formatted(SEQUENCE.incrementAndGet()), guestId, roomTypeId,
                roomTypeId, checkIn, checkOut);
    }

    long task(long roomId, String status, int version) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO housekeeping_task (room_id, task_type, business_date, status, created_at, version)
                VALUES (?, 'CHECKOUT', DATE '2026-12-04', ?, now(), ?) RETURNING id
                """, Long.class, roomId, status, version);
    }

    long assignedTask(long roomId, long assigneeId, int seq) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO housekeeping_task (room_id, task_type, business_date, status, assignee_id, seq,
                                               created_at, version)
                VALUES (?, 'CHECKOUT', DATE '2026-12-04', 'ASSIGNED', ?, ?, now(), 0) RETURNING id
                """, Long.class, roomId, assigneeId, seq);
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

    // 제안 행 하나. payload는 종류별 칸 + test 표시
    long proposal(Proposal p) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO ai_proposal (kind, source_feature, batch_id, target_type, target_id, target_version,
                                         target_business_date, payload, approved_payload, reason, status,
                                         expires_at, created_at)
                VALUES (?, ?, COALESCE(?::uuid, gen_random_uuid()), ?, ?, ?, ?::date,
                        ?::jsonb || '{"test": "PRP"}'::jsonb, ?::jsonb, ?, ?, ?::timestamptz,
                        COALESCE(?::timestamptz, now()))
                RETURNING id
                """, Long.class, p.kind, p.sourceFeature, p.batchId, p.targetType, p.targetId, p.targetVersion,
                p.targetBusinessDate, p.payload, p.approvedPayload, p.reason, p.status, p.expiresAt, p.createdAt);
    }

    String status(long proposalId) {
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

    static ReservationView view(long reservationId, long guestId, long roomTypeId, String checkIn, String checkOut,
            int version) {
        return new ReservationView(reservationId, "R-PRP-" + reservationId, "CONFIRMED", "FRONT", null, guestId,
                "제안", roomTypeId, roomTypeId, "FLEX", LocalDate.parse(checkIn), LocalDate.parse(checkOut), 2, 0,
                "고층 희망", LocalTime.of(15, 0), "FREE_CANCEL", 300000, version);
    }

    // 기본은 영업일 대상 PROPOSED 객실 배정 제안
    static final class Proposal {

        String kind = "ROOM_ASSIGN";
        String sourceFeature = "AI-1";
        String batchId;
        String targetType = "RESERVATION";
        Long targetId;
        Integer targetVersion;
        String targetBusinessDate = BUSINESS_DATE;
        String payload = "{}";
        String approvedPayload;
        String reason = "테스트 이유";
        String status = "PROPOSED";
        String expiresAt;
        String createdAt;

        static Proposal roomAssign(long reservationId, int version) {
            Proposal p = new Proposal();
            p.targetId = reservationId;
            p.targetVersion = version;
            return p;
        }

        static Proposal of(String kind, String targetType, Long targetId, Integer version) {
            Proposal p = new Proposal();
            p.kind = kind;
            p.targetType = targetType;
            p.targetId = targetId;
            p.targetVersion = version;
            return p;
        }

        Proposal businessDate(String date) {
            targetBusinessDate = date;
            return this;
        }

        Proposal expiresAt(String at) {
            expiresAt = at;
            return this;
        }

        Proposal status(String value) {
            status = value;
            return this;
        }

        Proposal payload(String json) {
            payload = json;
            return this;
        }

        Proposal approvedPayload(String json) {
            approvedPayload = json;
            return this;
        }

        Proposal batch(String uuid) {
            batchId = uuid;
            return this;
        }

        Proposal source(String feature) {
            sourceFeature = feature;
            return this;
        }

        Proposal createdAt(String at) {
            createdAt = at;
            return this;
        }
    }
}
