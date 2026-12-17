package com.ssafy.hotelpms.sales.rate.repository;

import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class DailyRateJdbcRepository {

    private final JdbcTemplate jdbcTemplate;

    public int createRates(long roomTypeId, long ratePlanId, LocalDate from, LocalDate to, long amount) {
        return jdbcTemplate.update("""
                INSERT INTO daily_rate (room_type_id, rate_plan_id, stay_date, amount)
                SELECT ?, ?, d::date, ?
                FROM generate_series(?::date, ?::date, interval '1 day') AS d
                """, roomTypeId, ratePlanId, amount, from, to);
    }
}
