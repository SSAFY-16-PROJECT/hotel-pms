package com.ssafy.hotelpms.sales.rate.repository;

import com.ssafy.hotelpms.channel.outbound.repository.OutboxJdbcRepository;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class DailyRateJdbcRepository {

    private final JdbcTemplate jdbcTemplate;
    private final NamedParameterJdbcTemplate namedJdbcTemplate;
    private final OutboxJdbcRepository outboxJdbcRepository;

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

    public void extendRates(long roomTypeId, LocalDate openedDate, LocalDate lastDate) {
        jdbcTemplate.update("""
                INSERT INTO daily_rate (room_type_id, rate_plan_id, stay_date, amount)
                SELECT r.room_type_id, r.rate_plan_id, d::date, r.amount
                FROM generate_series(?::date + 1, ?::date, interval '1 day') AS d
                JOIN daily_rate r ON r.room_type_id = ?
                                 AND r.stay_date = d::date - 7 * ((d::date - ?::date - 1) / 7 + 1)
                ON CONFLICT DO NOTHING
                """, openedDate, lastDate, roomTypeId, openedDate);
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

    public Map<Long, Map<Long, Map<LocalDate, Long>>> findAmountsByType(LocalDate from, LocalDate to) {
        Map<Long, Map<Long, Map<LocalDate, Long>>> amounts = new HashMap<>();
        jdbcTemplate.query("""
                SELECT room_type_id, rate_plan_id, stay_date, amount
                FROM daily_rate
                WHERE stay_date BETWEEN ? AND ?
                """, rs -> {
                    amounts.computeIfAbsent(rs.getLong("room_type_id"), id -> new HashMap<>())
                            .computeIfAbsent(rs.getLong("rate_plan_id"), id -> new HashMap<>())
                            .put(rs.getObject("stay_date", LocalDate.class), rs.getLong("amount"));
                }, from, to);
        return amounts;
    }

    public List<RateRow> lockRates(long roomTypeId, Collection<Long> ratePlanIds, Collection<LocalDate> dates) {
        return findRates(roomTypeId, ratePlanIds, dates, " FOR UPDATE");
    }

    public List<RateRow> findRates(long roomTypeId, Collection<Long> ratePlanIds, Collection<LocalDate> dates) {
        return findRates(roomTypeId, ratePlanIds, dates, "");
    }

    public void updateAmounts(long roomTypeId, List<RateRow> rows, long actorId) {
        jdbcTemplate.batchUpdate("""
                UPDATE daily_rate SET amount = ?, updated_by = ?, updated_at = now()
                WHERE room_type_id = ? AND rate_plan_id = ? AND stay_date = ?
                """, rows, rows.size(), (ps, row) -> {
                    ps.setLong(1, row.amount());
                    ps.setLong(2, actorId);
                    ps.setLong(3, roomTypeId);
                    ps.setLong(4, row.ratePlanId());
                    ps.setObject(5, row.date());
                });
        outboxJdbcRepository.markAri(roomTypeId, rows.stream().map(RateRow::date).distinct().toList());
    }

    private List<RateRow> findRates(long roomTypeId, Collection<Long> ratePlanIds, Collection<LocalDate> dates,
            String lock) {
        if (ratePlanIds.isEmpty() || dates.isEmpty()) {
            return List.of();
        }
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("roomTypeId", roomTypeId)
                .addValue("ratePlanIds", ratePlanIds)
                .addValue("dates", dates);
        return namedJdbcTemplate.query("""
                SELECT stay_date, rate_plan_id, amount
                FROM daily_rate
                WHERE room_type_id = :roomTypeId AND rate_plan_id IN (:ratePlanIds) AND stay_date IN (:dates)
                ORDER BY stay_date, rate_plan_id
                """ + lock, params, (rs, rowNum) -> new RateRow(
                        rs.getObject("stay_date", LocalDate.class), rs.getLong("rate_plan_id"), rs.getLong("amount")));
    }

    public record RateRow(LocalDate date, long ratePlanId, long amount) {
    }
}
