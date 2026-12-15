package com.ssafy.hotelpms.sales.inventory.repository;

import java.time.LocalDate;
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
}
