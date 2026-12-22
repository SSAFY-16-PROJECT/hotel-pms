package com.ssafy.hotelpms.channel.outbound.repository;

import com.ssafy.hotelpms.channel.outbound.domain.OutboxStatus;
import com.ssafy.hotelpms.channel.outbound.dto.AriMessage;
import com.ssafy.hotelpms.sales.roomtype.dto.RoomTypeResponse;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class OutboxJdbcRepository {

    private final JdbcTemplate jdbcTemplate;
    private final NamedParameterJdbcTemplate namedJdbcTemplate;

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

    public void markAri(long roomTypeId, Collection<LocalDate> dates) {
        if (dates.isEmpty()) {
            return;
        }
        markAri("stay_date IN (:dates)", new MapSqlParameterSource("roomTypeId", roomTypeId).addValue("dates", dates));
    }

    public void markAriBetween(long roomTypeId, LocalDate from, LocalDate to) {
        markAri("stay_date BETWEEN :from AND :to", new MapSqlParameterSource("roomTypeId", roomTypeId)
                .addValue("from", from)
                .addValue("to", to));
    }

    public void markAriFrom(long roomTypeId, LocalDate from) {
        markAri("stay_date >= :from", new MapSqlParameterSource("roomTypeId", roomTypeId).addValue("from", from));
    }

    private void markAri(String dateCondition, MapSqlParameterSource params) {
        namedJdbcTemplate.update("""
                INSERT INTO outbox_message (message_type, merge_key, status, attempts, created_at)
                SELECT 'ARI_UPDATE', :keyPrefix || to_char(stay_date, 'YYYY-MM-DD'), 'PENDING', 0, now()
                FROM inventory
                WHERE room_type_id = :roomTypeId AND %s
                ORDER BY stay_date
                ON CONFLICT (merge_key) WHERE status = 'PENDING'
                DO UPDATE SET created_at = outbox_message.created_at
                """.formatted(dateCondition),
                params.addValue("keyPrefix", ariKeyPrefix((long) params.getValue("roomTypeId"))));
    }

    public List<DueRow> lockDueAri(int limit) {
        return jdbcTemplate.query("""
                SELECT id, message_id, attempts
                FROM outbox_message
                WHERE message_type = 'ARI_UPDATE'
                  AND (status = 'PENDING'
                       OR (status = 'RETRY_WAIT' AND next_attempt_at <= now())
                       OR (status = 'SENDING' AND locked_until < now()))
                ORDER BY id
                LIMIT ?
                FOR UPDATE SKIP LOCKED
                """, (rs, rowNum) -> new DueRow(
                        rs.getLong("id"), rs.getObject("message_id", UUID.class), rs.getInt("attempts")),
                limit);
    }

    public Map<Long, List<AriMessage.Item>> findAriItems(List<Long> outboxIds) {
        Map<Long, List<AriMessage.Item>> items = new HashMap<>();
        namedJdbcTemplate.query("""
                SELECT o.id, m.ota_product_code, i.stay_date, i.room_count, i.out_of_order_count, i.sold_count,
                       i.stop_sell, i.min_stay, t.overbook_rate, r.amount,
                       (m.status = 'CLOSED' OR NOT t.on_sale OR NOT p.on_sale
                        OR i.stay_date < (SELECT current_business_date FROM hotel_setting)) AS closed
                FROM outbox_message o
                JOIN inventory i ON i.room_type_id = split_part(o.merge_key, ':', 2)::bigint
                                AND i.stay_date = split_part(o.merge_key, ':', 3)::date
                JOIN channel_mapping m ON m.room_type_id = i.room_type_id AND m.status IN ('ACTIVE', 'CLOSED')
                JOIN room_type t ON t.id = i.room_type_id
                JOIN rate_plan p ON p.id = m.rate_plan_id
                LEFT JOIN daily_rate r ON r.room_type_id = i.room_type_id AND r.rate_plan_id = m.rate_plan_id
                                      AND r.stay_date = i.stay_date
                WHERE o.id IN (:ids)
                ORDER BY o.id, m.ota_product_code
                """, new MapSqlParameterSource("ids", outboxIds), rs -> {
                    int roomCount = rs.getInt("room_count");
                    int limit = roomCount - rs.getInt("out_of_order_count")
                            + RoomTypeResponse.overbookAllowance(roomCount, rs.getBigDecimal("overbook_rate"));
                    Long amount = rs.getObject("amount", Long.class);
                    items.computeIfAbsent(rs.getLong("id"), id -> new ArrayList<>()).add(new AriMessage.Item(
                            rs.getString("ota_product_code"),
                            rs.getObject("stay_date", LocalDate.class),
                            Math.max(0, limit - rs.getInt("sold_count")),
                            amount == null ? 0 : amount,
                            rs.getBoolean("stop_sell") || rs.getBoolean("closed") || amount == null,
                            rs.getInt("min_stay")));
                });
        return items;
    }

    public long nextSeq() {
        return jdbcTemplate.queryForObject("SELECT nextval('outbox_seq')", Long.class);
    }

    public void markSending(long id, UUID messageId, long seq, String payload, int attempts) {
        jdbcTemplate.update("""
                UPDATE outbox_message
                SET status = 'SENDING', message_id = ?, seq = ?, payload = CAST(? AS jsonb), attempts = ?,
                    next_attempt_at = NULL, locked_until = now() + interval '2 minutes'
                WHERE id = ?
                """, messageId, seq, payload, attempts, id);
    }

    public void markSent(long id) {
        jdbcTemplate.update("""
                UPDATE outbox_message
                SET status = 'SENT', locked_until = NULL, last_error = NULL, sent_at = now()
                WHERE id = ?
                """, id);
    }

    public void markRetry(long id, int attempts, int delaySeconds, String error) {
        jdbcTemplate.update("""
                UPDATE outbox_message
                SET status = 'RETRY_WAIT', attempts = ?, locked_until = NULL, last_error = ?,
                    next_attempt_at = now() + make_interval(secs => ?)
                WHERE id = ?
                """, attempts, error, delaySeconds, id);
    }

    public void markFailed(long id, String error) {
        finish(id, OutboxStatus.FAILED, error);
    }

    public void markSkipped(long id, String reason) {
        finish(id, OutboxStatus.SKIPPED, reason);
    }

    private void finish(long id, OutboxStatus status, String error) {
        jdbcTemplate.update("""
                UPDATE outbox_message
                SET status = ?, locked_until = NULL, next_attempt_at = NULL, last_error = ?
                WHERE id = ?
                """, status.name(), error, id);
    }

    private static String ariKeyPrefix(long roomTypeId) {
        return "ARI:" + roomTypeId + ":";
    }

    public record AriState(String status, int attempts) {
    }

    public record DueRow(long id, UUID messageId, int attempts) {
    }
}
