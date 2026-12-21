package com.ssafy.hotelpms.sales.reservation.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class ReservationJdbcRepository {

    private final NamedParameterJdbcTemplate namedJdbcTemplate;

    public List<ReservationRow> search(SearchCondition condition) {
        StringBuilder sql = new StringBuilder("""
                SELECT r.id, r.reservation_no, r.guest_id, r.booked_guest_name, r.check_in_date, r.check_out_date,
                       r.room_type_id, t.code AS room_type_code, r.adults, r.children, r.status, r.source,
                       r.ota_reservation_no, r.total_amount, r.cancelled_at
                FROM reservation r
                JOIN room_type t ON t.id = r.room_type_id
                WHERE TRUE
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (condition.date() != null) {
            sql.append(" AND r.check_in_date <= :date AND r.check_out_date > :date");
            params.addValue("date", condition.date());
        } else if (condition.from() != null) {
            sql.append(" AND r.check_in_date BETWEEN :from AND :to");
            params.addValue("from", condition.from()).addValue("to", condition.to());
        }
        if (!condition.statuses().isEmpty()) {
            sql.append(" AND r.status IN (:statuses)");
            params.addValue("statuses", condition.statuses());
        }
        if (condition.source() != null) {
            sql.append(" AND r.source = :source");
            params.addValue("source", condition.source());
        }
        if (condition.roomTypeCode() != null) {
            sql.append(" AND t.code = :typeCode");
            params.addValue("typeCode", condition.roomTypeCode());
        }
        if (condition.guestId() != null) {
            sql.append(" AND r.guest_id = :guestId");
            params.addValue("guestId", condition.guestId());
        }
        if (condition.reservationNo() != null) {
            sql.append(" AND r.reservation_no = :reservationNo");
            params.addValue("reservationNo", condition.reservationNo());
        }
        if (condition.keyword() != null) {
            sql.append(" AND (r.reservation_no ILIKE :pattern OR r.ota_reservation_no ILIKE :pattern"
                    + " OR r.booked_guest_name ILIKE :pattern");
            params.addValue("pattern", "%" + escapeLike(condition.keyword()) + "%");
            if (!condition.guestIds().isEmpty()) {
                sql.append(" OR r.guest_id IN (:guestIds)");
                params.addValue("guestIds", condition.guestIds());
            }
            sql.append(")");
        }
        sql.append(" ORDER BY r.check_in_date, r.reservation_no");
        return namedJdbcTemplate.query(sql.toString(), params, (rs, rowNum) -> row(rs));
    }

    public List<SourceSales> findSourceSales(LocalDate from, LocalDate to) {
        return namedJdbcTemplate.query("""
                SELECT source, COUNT(*) AS reservation_count, COALESCE(SUM(total_amount), 0) AS revenue
                FROM reservation
                WHERE check_in_date BETWEEN :from AND :to
                  AND status IN ('CONFIRMED', 'IN_HOUSE', 'CHECKED_OUT')
                GROUP BY source
                """, new MapSqlParameterSource("from", from).addValue("to", to),
                (rs, rowNum) -> new SourceSales(rs.getString("source"), rs.getInt("reservation_count"),
                        rs.getLong("revenue")));
    }

    public List<OpenOverbookingRow> findOpenOverbookings() {
        return namedJdbcTemplate.query("""
                SELECT o.id, o.stay_date, t.code AS room_type_code, o.over_count, o.status
                FROM overbooking_case o
                JOIN room_type t ON t.id = o.room_type_id
                WHERE o.status = 'OPEN'
                ORDER BY o.stay_date, t.rank
                """, (rs, rowNum) -> new OpenOverbookingRow(rs.getLong("id"),
                        rs.getObject("stay_date", LocalDate.class), rs.getString("room_type_code"),
                        rs.getInt("over_count"), rs.getString("status")));
    }

    public Map<Long, List<Long>> findOpenOverbookingCaseIds(Collection<Long> reservationIds) {
        Map<Long, List<Long>> result = new LinkedHashMap<>();
        if (reservationIds.isEmpty()) {
            return result;
        }
        namedJdbcTemplate.query("""
                SELECT r.id AS reservation_id, oc.id AS case_id
                FROM reservation r
                JOIN overbooking_case oc ON oc.room_type_id = r.room_type_id AND oc.status = 'OPEN'
                     AND oc.stay_date >= r.check_in_date AND oc.stay_date < r.check_out_date
                WHERE r.id IN (:ids)
                ORDER BY r.id, oc.id
                """, new MapSqlParameterSource("ids", reservationIds), rs -> {
            result.computeIfAbsent(rs.getLong("reservation_id"), key -> new ArrayList<>()).add(rs.getLong("case_id"));
        });
        return result;
    }

    public int countCheckedOut(long guestId) {
        return namedJdbcTemplate.queryForObject(
                "SELECT count(*) FROM reservation WHERE guest_id = :guestId AND status = 'CHECKED_OUT'",
                new MapSqlParameterSource("guestId", guestId), Integer.class);
    }

    public List<HistoryRow> findHistory(long reservationId) {
        return namedJdbcTemplate.query("""
                SELECT a.id, a.created_at, a.target_type, a.actor_type, u.name AS actor_name, a.action,
                       a.before::text AS before_json, a.after::text AS after_json, a.reason
                FROM audit_log a
                LEFT JOIN app_user u ON u.id = a.actor_id
                WHERE (a.target_type = 'RESERVATION' AND a.target_id = :id)
                   OR (a.target_type = 'ROOM_ASSIGNMENT'
                       AND (a.before ->> 'reservationId' = :idText OR a.after ->> 'reservationId' = :idText))
                ORDER BY a.created_at DESC, a.id DESC
                """, new MapSqlParameterSource("id", reservationId).addValue("idText", String.valueOf(reservationId)),
                (rs, rowNum) -> new HistoryRow(rs.getLong("id"), rs.getObject("created_at", OffsetDateTime.class),
                        rs.getString("target_type"), rs.getString("actor_type"), rs.getString("actor_name"),
                        rs.getString("action"),
                        rs.getString("before_json"), rs.getString("after_json"), rs.getString("reason")));
    }

    private static ReservationRow row(ResultSet rs) throws SQLException {
        return new ReservationRow(rs.getLong("id"), rs.getString("reservation_no"), rs.getLong("guest_id"),
                rs.getString("booked_guest_name"), rs.getObject("check_in_date", LocalDate.class),
                rs.getObject("check_out_date", LocalDate.class), rs.getLong("room_type_id"),
                rs.getString("room_type_code"), rs.getInt("adults"), rs.getInt("children"), rs.getString("status"),
                rs.getString("source"), rs.getString("ota_reservation_no"), rs.getLong("total_amount"),
                rs.getObject("cancelled_at", OffsetDateTime.class));
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    public record SearchCondition(
            String keyword,
            List<Long> guestIds,
            LocalDate from,
            LocalDate to,
            LocalDate date,
            List<String> statuses,
            String source,
            String roomTypeCode,
            Long guestId,
            String reservationNo) {

        public SearchCondition(String keyword, List<Long> guestIds, LocalDate from, LocalDate to, LocalDate date,
                List<String> statuses, String source, String roomTypeCode) {
            this(keyword, guestIds, from, to, date, statuses, source, roomTypeCode, null, null);
        }
    }

    public record SourceSales(String source, int reservationCount, long revenue) {
    }

    public record OpenOverbookingRow(long id, LocalDate stayDate, String roomTypeCode, int overCount, String status) {
    }

    public record ReservationRow(
            long id,
            String reservationNo,
            long guestId,
            String bookedGuestName,
            LocalDate checkInDate,
            LocalDate checkOutDate,
            long roomTypeId,
            String roomTypeCode,
            int adults,
            int children,
            String status,
            String source,
            String otaReservationNo,
            long totalAmount,
            OffsetDateTime cancelledAt) {
    }

    public record HistoryRow(
            long id,
            OffsetDateTime createdAt,
            String targetType,
            String actorType,
            String actorName,
            String action,
            String beforeJson,
            String afterJson,
            String reason) {
    }
}
