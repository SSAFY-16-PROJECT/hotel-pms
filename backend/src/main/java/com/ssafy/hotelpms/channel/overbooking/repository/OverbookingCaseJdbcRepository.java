package com.ssafy.hotelpms.channel.overbooking.repository;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class OverbookingCaseJdbcRepository {

    private final JdbcTemplate jdbcTemplate;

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
}
