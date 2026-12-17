package com.ssafy.hotelpms.channel.outbound.repository;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class OutboxJdbcRepository {

    private final JdbcTemplate jdbcTemplate;

    public Map<LocalDate, AriState> findLatestAri(long roomTypeId, LocalDate from, LocalDate to) {
        Map<LocalDate, AriState> states = new HashMap<>();
        jdbcTemplate.query("""
                SELECT DISTINCT ON (merge_key) split_part(merge_key, ':', 3)::date AS stay_date, status, attempts
                FROM outbox_message
                WHERE message_type = 'ARI_UPDATE' AND merge_key LIKE ?
                  AND split_part(merge_key, ':', 3)::date BETWEEN ? AND ?
                ORDER BY merge_key, id DESC
                """, rs -> {
                    states.put(rs.getObject("stay_date", LocalDate.class),
                            new AriState(rs.getString("status"), rs.getInt("attempts")));
                }, ariKeyPrefix(roomTypeId) + "%", from, to);
        return states;
    }

    public OffsetDateTime findLastAriSentAt(long roomTypeId) {
        return jdbcTemplate.queryForObject("""
                SELECT max(sent_at) FROM outbox_message
                WHERE message_type = 'ARI_UPDATE' AND status = 'SENT' AND merge_key LIKE ?
                """, OffsetDateTime.class, ariKeyPrefix(roomTypeId) + "%");
    }

    private static String ariKeyPrefix(long roomTypeId) {
        return "ARI:" + roomTypeId + ":";
    }

    public record AriState(String status, int attempts) {
    }
}
