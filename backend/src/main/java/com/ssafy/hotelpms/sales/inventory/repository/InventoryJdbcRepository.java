package com.ssafy.hotelpms.sales.inventory.repository;

import com.ssafy.hotelpms.channel.outbound.repository.OutboxJdbcRepository;
import com.ssafy.hotelpms.channel.overbooking.repository.OverbookingCaseJdbcRepository;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class InventoryJdbcRepository {

    private final JdbcTemplate jdbcTemplate;
    private final NamedParameterJdbcTemplate namedJdbcTemplate;
    private final OutboxJdbcRepository outboxJdbcRepository;
    private final OverbookingCaseJdbcRepository overbookingCaseJdbcRepository;

    public Map<Long, Integer> findRoomCounts(LocalDate stayDate) {
        return jdbcTemplate.query(
                        "SELECT room_type_id, room_count FROM inventory WHERE stay_date = ?",
                        (rs, rowNum) -> Map.entry(rs.getLong("room_type_id"), rs.getInt("room_count")),
                        stayDate)
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    public int findRoomCount(long roomTypeId, LocalDate stayDate) {
        List<Integer> counts = jdbcTemplate.queryForList(
                "SELECT room_count FROM inventory WHERE room_type_id = ? AND stay_date = ?",
                Integer.class, roomTypeId, stayDate);
        return counts.isEmpty() ? 0 : counts.getFirst();
    }

    public List<InventoryRow> findRows(long roomTypeId, LocalDate from, LocalDate to) {
        return jdbcTemplate.query("""
                SELECT stay_date, room_count, out_of_order_count, sold_count, stop_sell, min_stay
                FROM inventory
                WHERE room_type_id = ? AND stay_date BETWEEN ? AND ?
                ORDER BY stay_date
                """, (rs, rowNum) -> new InventoryRow(
                        rs.getObject("stay_date", LocalDate.class),
                        rs.getInt("room_count"),
                        rs.getInt("out_of_order_count"),
                        rs.getInt("sold_count"),
                        rs.getBoolean("stop_sell"),
                        rs.getInt("min_stay")),
                roomTypeId, from, to);
    }

    public int createEmptyRows(long roomTypeId, LocalDate from, LocalDate to) {
        return jdbcTemplate.update("""
                INSERT INTO inventory (room_type_id, stay_date, room_count, out_of_order_count, sold_count,
                                       stop_sell, min_stay)
                SELECT ?, d::date, 0, 0, 0, false, 1
                FROM generate_series(?::date, ?::date, interval '1 day') AS d
                """, roomTypeId, from, to);
    }

    public Optional<LocalDate> findLastDate(long roomTypeId) {
        return Optional.ofNullable(jdbcTemplate.queryForObject(
                "SELECT max(stay_date) FROM inventory WHERE room_type_id = ?", LocalDate.class, roomTypeId));
    }

    public void extendRows(long roomTypeId, LocalDate openedDate, LocalDate lastDate) {
        jdbcTemplate.update("""
                INSERT INTO inventory (room_type_id, stay_date, room_count, out_of_order_count, sold_count,
                                       stop_sell, min_stay)
                SELECT i.room_type_id, d::date, i.room_count,
                       LEAST(i.room_count, (SELECT count(*)
                                            FROM room_out_of_order o
                                            JOIN room r ON r.id = o.room_id
                                            WHERE r.room_type_id = i.room_type_id AND o.released_at IS NULL
                                              AND d::date BETWEEN o.start_date AND o.end_date)),
                       0, false, 1
                FROM inventory i, generate_series(?::date + 1, ?::date, interval '1 day') AS d
                WHERE i.room_type_id = ? AND i.stay_date = ?
                """, openedDate, lastDate, roomTypeId, openedDate);
        outboxJdbcRepository.markAriBetween(roomTypeId, openedDate.plusDays(1), lastDate);
    }

    public List<InventoryRow> lockRows(long roomTypeId, Collection<LocalDate> dates) {
        if (dates.isEmpty()) {
            return List.of();
        }
        return namedJdbcTemplate.query("""
                SELECT stay_date, room_count, out_of_order_count, sold_count, stop_sell, min_stay
                FROM inventory
                WHERE room_type_id = :roomTypeId AND stay_date IN (:dates)
                ORDER BY stay_date
                FOR UPDATE
                """, new MapSqlParameterSource("roomTypeId", roomTypeId).addValue("dates", dates),
                (rs, rowNum) -> new InventoryRow(
                        rs.getObject("stay_date", LocalDate.class),
                        rs.getInt("room_count"),
                        rs.getInt("out_of_order_count"),
                        rs.getInt("sold_count"),
                        rs.getBoolean("stop_sell"),
                        rs.getInt("min_stay")));
    }

    public void addSold(long roomTypeId, Collection<LocalDate> dates, int count) {
        namedJdbcTemplate.update("""
                UPDATE inventory SET sold_count = sold_count + :count, updated_at = now()
                WHERE room_type_id = :roomTypeId AND stay_date IN (:dates)
                """, new MapSqlParameterSource("roomTypeId", roomTypeId)
                .addValue("dates", dates)
                .addValue("count", count));
        outboxJdbcRepository.markAri(roomTypeId, dates);
        overbookingCaseJdbcRepository.recheck(roomTypeId, dates);
    }

    public List<InventoryRow> lockRowsFrom(long roomTypeId, LocalDate from) {
        return jdbcTemplate.query("""
                SELECT stay_date, room_count, out_of_order_count, sold_count, stop_sell, min_stay
                FROM inventory
                WHERE room_type_id = ? AND stay_date >= ?
                ORDER BY stay_date
                FOR UPDATE
                """, (rs, rowNum) -> new InventoryRow(
                        rs.getObject("stay_date", LocalDate.class),
                        rs.getInt("room_count"),
                        rs.getInt("out_of_order_count"),
                        rs.getInt("sold_count"),
                        rs.getBoolean("stop_sell"),
                        rs.getInt("min_stay")),
                roomTypeId, from);
    }

    public void addRoomCount(long roomTypeId, LocalDate from, int delta) {
        jdbcTemplate.update("""
                UPDATE inventory SET room_count = room_count + ?, updated_at = now()
                WHERE room_type_id = ? AND stay_date >= ?
                """, delta, roomTypeId, from);
        outboxJdbcRepository.markAriFrom(roomTypeId, from);
        overbookingCaseJdbcRepository.recheckFrom(roomTypeId, from);
    }

    public void addOutOfOrder(long roomTypeId, LocalDate from, LocalDate to, int delta) {
        jdbcTemplate.update("""
                UPDATE inventory
                SET out_of_order_count = GREATEST(out_of_order_count + ?, 0), updated_at = now()
                WHERE room_type_id = ? AND stay_date BETWEEN ? AND ?
                """, delta, roomTypeId, from, to);
        outboxJdbcRepository.markAriBetween(roomTypeId, from, to);
        overbookingCaseJdbcRepository.recheckBetween(roomTypeId, from, to);
    }

    public void updateStopSell(long roomTypeId, Collection<LocalDate> dates, boolean stopSell) {
        update(roomTypeId, dates, "stop_sell", stopSell);
    }

    public void updateMinStay(long roomTypeId, Collection<LocalDate> dates, int minStay) {
        update(roomTypeId, dates, "min_stay", minStay);
    }

    private void update(long roomTypeId, Collection<LocalDate> dates, String column, Object value) {
        if (dates.isEmpty()) {
            return;
        }
        namedJdbcTemplate.update("UPDATE inventory SET " + column + """
                 = :value, updated_at = now()
                WHERE room_type_id = :roomTypeId AND stay_date IN (:dates)
                """, new MapSqlParameterSource("roomTypeId", roomTypeId)
                .addValue("dates", dates)
                .addValue("value", value));
        outboxJdbcRepository.markAri(roomTypeId, dates);
    }

    public Map<Long, List<InventoryRow>> findRowsByType(LocalDate from, LocalDate to) {
        return jdbcTemplate.query("""
                SELECT room_type_id, stay_date, room_count, out_of_order_count, sold_count, stop_sell, min_stay
                FROM inventory
                WHERE stay_date BETWEEN ? AND ?
                ORDER BY room_type_id, stay_date
                """, (rs, rowNum) -> Map.entry(rs.getLong("room_type_id"), new InventoryRow(
                        rs.getObject("stay_date", LocalDate.class),
                        rs.getInt("room_count"),
                        rs.getInt("out_of_order_count"),
                        rs.getInt("sold_count"),
                        rs.getBoolean("stop_sell"),
                        rs.getInt("min_stay"))),
                from, to).stream()
                .collect(Collectors.groupingBy(Map.Entry::getKey,
                        Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
    }

    public record InventoryRow(
            LocalDate date, int roomCount, int outOfOrderCount, int soldCount, boolean stopSell, int minStay) {

        public int actualRooms() {
            return roomCount - outOfOrderCount;
        }

        public int frontAvailable() {
            return actualRooms() - soldCount;
        }
    }
}
