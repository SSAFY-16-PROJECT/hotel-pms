package com.ssafy.hotelpms.channel.inbound.repository;

import com.ssafy.hotelpms.channel.inbound.domain.InboundStatus;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class InboundMessageJdbcRepository {

    private static final String HASH = "encode(sha256(convert_to(CAST(? AS jsonb)::text, 'UTF8')), 'hex')";

    private final JdbcTemplate jdbcTemplate;

    public void setLockTimeout() {
        jdbcTemplate.execute("SET LOCAL lock_timeout = '3s'");
    }

    public String hashOf(String payload) {
        return jdbcTemplate.queryForObject("SELECT " + HASH, String.class, payload);
    }

    public void insertReceivedIfAbsent(UUID messageId, String eventType, String otaReservationNo, int revision,
            String payload) {
        jdbcTemplate.update("""
                INSERT INTO inbound_message (message_id, event_type, ota_reservation_no, ota_revision, payload,
                                             payload_hash, status, received_at)
                VALUES (?, ?, ?, ?, CAST(? AS jsonb), %s, 'RECEIVED', now())
                ON CONFLICT (message_id) WHERE status <> 'DUPLICATE' DO NOTHING
                """.formatted(HASH), messageId, eventType, otaReservationNo, revision, payload, payload);
    }

    public Optional<InboundRow> lockActive(UUID messageId) {
        return jdbcTemplate.query("""
                SELECT id, status, payload_hash, response_code, response_body::text AS response_body
                FROM inbound_message
                WHERE message_id = ? AND status <> 'DUPLICATE'
                FOR UPDATE
                """, (rs, rowNum) -> new InboundRow(
                        rs.getLong("id"),
                        InboundStatus.valueOf(rs.getString("status")),
                        rs.getString("payload_hash"),
                        rs.getObject("response_code", Integer.class),
                        rs.getString("response_body")),
                messageId).stream().findFirst();
    }

    public void finish(long id, InboundStatus status, String failReason, Long reservationId, int responseCode,
            String responseBody) {
        jdbcTemplate.update("""
                UPDATE inbound_message
                SET status = ?, fail_reason = ?, reservation_id = ?, response_code = ?,
                    response_body = CAST(? AS jsonb), processed_at = now()
                WHERE id = ?
                """, status.name(), failReason, reservationId, responseCode, responseBody, id);
    }

    public void insertDuplicate(UUID messageId, String eventType, String otaReservationNo, int revision,
            String payload, int responseCode, String responseBody) {
        jdbcTemplate.update("""
                INSERT INTO inbound_message (message_id, event_type, ota_reservation_no, ota_revision, payload,
                                             payload_hash, status, fail_reason, response_code, response_body,
                                             received_at, processed_at)
                VALUES (?, ?, ?, ?, CAST(? AS jsonb), %s, 'DUPLICATE', '중복 수신', ?, CAST(? AS jsonb), now(), now())
                """.formatted(HASH), messageId, eventType, otaReservationNo, revision, payload, payload,
                responseCode, responseBody);
    }

    public void saveFailed(UUID messageId, String eventType, String otaReservationNo, int revision, String payload,
            String failReason, int responseCode, String responseBody) {
        jdbcTemplate.update("""
                INSERT INTO inbound_message (message_id, event_type, ota_reservation_no, ota_revision, payload,
                                             payload_hash, status, fail_reason, response_code, response_body,
                                             received_at, processed_at)
                VALUES (?, ?, ?, ?, CAST(? AS jsonb), %s, 'FAILED', ?, ?, CAST(? AS jsonb), now(), now())
                ON CONFLICT (message_id) WHERE status <> 'DUPLICATE' DO UPDATE
                SET status = 'FAILED', fail_reason = EXCLUDED.fail_reason, response_code = EXCLUDED.response_code,
                    response_body = EXCLUDED.response_body, processed_at = EXCLUDED.processed_at
                """.formatted(HASH), messageId, eventType, otaReservationNo, revision, payload, payload,
                failReason, responseCode, responseBody);
    }

    public record InboundRow(long id, InboundStatus status, String payloadHash, Integer responseCode,
            String responseBody) {
    }
}
