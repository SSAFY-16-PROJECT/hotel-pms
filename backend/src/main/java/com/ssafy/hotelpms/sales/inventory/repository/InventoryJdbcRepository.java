package com.ssafy.hotelpms.sales.inventory.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class InventoryJdbcRepository {

    private final JdbcTemplate jdbcTemplate;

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

    public int createEmptyRows(long roomTypeId, LocalDate from, LocalDate to) {
        return jdbcTemplate.update("""
                INSERT INTO inventory (room_type_id, stay_date, room_count, out_of_order_count, sold_count,
                                       stop_sell, min_stay)
                SELECT ?, d::date, 0, 0, 0, false, 1
                FROM generate_series(?::date, ?::date, interval '1 day') AS d
                """, roomTypeId, from, to);
    }
}
