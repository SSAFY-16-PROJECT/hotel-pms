package com.ssafy.hotelpms.channel.overbooking.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class OverbookingCaseJdbcRepository {

    private final JdbcTemplate jdbcTemplate;
    private final NamedParameterJdbcTemplate namedJdbcTemplate;

    public Map<LocalDate, Long> findOpenCaseIds(long roomTypeId, LocalDate from, LocalDate to) {
        Map<LocalDate, Long> caseIds = new HashMap<>();
        jdbcTemplate.query("""
                SELECT stay_date, max(id) AS id
                FROM overbooking_case
                WHERE room_type_id = ? AND status = 'OPEN' AND stay_date BETWEEN ? AND ?
                GROUP BY stay_date
                """, rs -> {
                    caseIds.put(rs.getObject("stay_date", LocalDate.class), rs.getLong("id"));
                }, roomTypeId, from, to);
        return caseIds;
    }

    public void recheck(long roomTypeId, Collection<LocalDate> dates) {
        if (dates.isEmpty()) {
            return;
        }
        recheck("i.room_type_id = :roomTypeId AND i.stay_date IN (:dates)",
                new MapSqlParameterSource("roomTypeId", roomTypeId).addValue("dates", dates));
    }

    public void recheckBetween(long roomTypeId, LocalDate from, LocalDate to) {
        recheck("i.room_type_id = :roomTypeId AND i.stay_date BETWEEN :from AND :to",
                new MapSqlParameterSource("roomTypeId", roomTypeId)
                        .addValue("from", from)
                        .addValue("to", to));
    }

    public void recheckFrom(long roomTypeId, LocalDate from) {
        recheck("i.room_type_id = :roomTypeId AND i.stay_date >= :from",
                new MapSqlParameterSource("roomTypeId", roomTypeId).addValue("from", from));
    }

    private void recheck(String condition, MapSqlParameterSource params) {
        namedJdbcTemplate.update("""
                INSERT INTO overbooking_case (room_type_id, stay_date, over_count, over_limit, status, created_at)
                SELECT i.room_type_id, i.stay_date, i.sold_count - (i.room_count - i.out_of_order_count),
                       i.sold_count > i.room_count - i.out_of_order_count + floor(i.room_count * t.overbook_rate),
                       'OPEN', now()
                FROM inventory i
                JOIN room_type t ON t.id = i.room_type_id
                WHERE %s AND i.sold_count > i.room_count - i.out_of_order_count
                ORDER BY i.room_type_id, i.stay_date
                ON CONFLICT (room_type_id, stay_date) WHERE status = 'OPEN'
                DO UPDATE SET over_count = EXCLUDED.over_count, over_limit = EXCLUDED.over_limit
                """.formatted(condition), params);
        namedJdbcTemplate.update("""
                UPDATE overbooking_case o SET status = 'RESOLVED', resolved_at = now()
                FROM inventory i
                WHERE %s AND i.sold_count <= i.room_count - i.out_of_order_count
                  AND o.room_type_id = i.room_type_id AND o.stay_date = i.stay_date AND o.status = 'OPEN'
                """.formatted(condition), params);
    }
}
