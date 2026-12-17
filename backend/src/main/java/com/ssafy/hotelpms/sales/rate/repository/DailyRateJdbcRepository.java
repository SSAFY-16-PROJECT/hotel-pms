package com.ssafy.hotelpms.sales.rate.repository;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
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

    public int createRatesOnInventoryDates(long roomTypeId, long ratePlanId, LocalDate from, long amount) {
        return jdbcTemplate.update("""
                INSERT INTO daily_rate (room_type_id, rate_plan_id, stay_date, amount)
                SELECT room_type_id, ?, stay_date, ?
                FROM inventory
                WHERE room_type_id = ? AND stay_date >= ?
                """, ratePlanId, amount, roomTypeId, from);
    }

    public Map<LocalDate, Map<Long, Long>> findAmounts(long roomTypeId, LocalDate from, LocalDate to) {
        Map<LocalDate, Map<Long, Long>> amounts = new HashMap<>();
        jdbcTemplate.query("""
                SELECT stay_date, rate_plan_id, amount
                FROM daily_rate
                WHERE room_type_id = ? AND stay_date BETWEEN ? AND ?
                """, rs -> {
                    amounts.computeIfAbsent(rs.getObject("stay_date", LocalDate.class), date -> new HashMap<>())
                            .put(rs.getLong("rate_plan_id"), rs.getLong("amount"));
                }, roomTypeId, from, to);
        return amounts;
    }
}
