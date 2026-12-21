package com.ssafy.mockota.notif;

import com.ssafy.mockota.common.SeoulClock;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class OutboundRepository {

    private static final String LOG_SELECT = """
            SELECT l.id, l.created_at, m.event_type, b.ota_reservation_no,
                   (m.payload -> 'reservation' ->> 'revision')::int AS revision,
                   b.status AS booking_status, l.message_id, l.trigger, l.attempt_no,
                   m.status AS message_status, l.http_status,
                   l.response_body -> 'data' ->> 'result' AS pms_result,
                   l.response_body ->> 'code' AS pms_code,
                   l.response_body -> 'data' ->> 'holdReason' AS hold_reason,
                   l.response_body::text AS response_body, l.error,
                   EXISTS (SELECT 1 FROM outbound_log p
                           WHERE p.message_id = l.message_id AND p.id < l.id
                             AND p.http_status BETWEEN 200 AND 299) AS replay
            FROM outbound_log l
            JOIN outbound_message m ON m.message_id = l.message_id
            JOIN booking b ON b.id = m.booking_id
            """;

    private final JdbcTemplate jdbc;

    public OutboundRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(UUID messageId, long bookingId, String eventType, String payload, boolean dispatch) {
        jdbc.update("""
                INSERT INTO outbound_message (message_id, booking_id, event_type, payload, status, next_attempt_at)
                VALUES (?, ?, ?, CAST(? AS jsonb), 'PENDING', CASE WHEN ? THEN now() END)
                """, messageId, bookingId, eventType, payload, dispatch);
    }

    public List<Claimed> claimDue(int limit) {
        return jdbc.query("""
                UPDATE outbound_message m
                SET next_attempt_at = now() + interval '1 minute'
                WHERE m.message_id IN (
                    SELECT message_id FROM outbound_message
                    WHERE status IN ('PENDING', 'RETRY_WAIT') AND next_attempt_at <= now()
                    ORDER BY created_at
                    LIMIT ?
                    FOR UPDATE SKIP LOCKED)
                RETURNING m.message_id, m.attempts, m.payload::text AS payload
                """, (rs, i) -> new Claimed(
                rs.getObject("message_id", UUID.class),
                rs.getInt("attempts"),
                rs.getString("payload")), limit);
    }

    public Optional<MessageRow> find(UUID messageId) {
        return jdbc.query("""
                SELECT m.message_id, b.ota_reservation_no, m.event_type, m.status, m.attempts,
                       m.next_attempt_at, m.created_at, m.payload::text AS payload
                FROM outbound_message m JOIN booking b ON b.id = m.booking_id
                WHERE m.message_id = ?
                """, (rs, i) -> new MessageRow(
                rs.getObject("message_id", UUID.class),
                rs.getString("ota_reservation_no"),
                rs.getString("event_type"),
                rs.getString("status"),
                rs.getInt("attempts"),
                SeoulClock.toSeoul(rs.getObject("next_attempt_at", OffsetDateTime.class)),
                SeoulClock.toSeoul(rs.getObject("created_at", OffsetDateTime.class)),
                rs.getString("payload")), messageId).stream().findFirst();
    }

    public long insertLog(UUID messageId, String trigger, Integer attemptNo, Integer httpStatus,
                          String responseJson, String error) {
        return jdbc.queryForObject("""
                INSERT INTO outbound_log (message_id, trigger, attempt_no, http_status, response_body, error)
                VALUES (?, ?, ?, ?, CAST(? AS jsonb), ?)
                RETURNING id
                """, Long.class, messageId, trigger, attemptNo, httpStatus, responseJson, error);
    }

    public void markSent(UUID messageId, Integer attempts) {
        jdbc.update("""
                UPDATE outbound_message
                SET status = 'SENT', next_attempt_at = NULL, attempts = coalesce(?, attempts)
                WHERE message_id = ?
                """, attempts, messageId);
    }

    public void markRetry(UUID messageId, int attempts, int delaySeconds) {
        jdbc.update("""
                UPDATE outbound_message
                SET status = 'RETRY_WAIT', attempts = ?, next_attempt_at = now() + make_interval(secs => ?)
                WHERE message_id = ?
                """, attempts, delaySeconds, messageId);
    }

    public void markFailed(UUID messageId, int attempts) {
        jdbc.update("""
                UPDATE outbound_message SET status = 'FAILED', attempts = ?, next_attempt_at = NULL
                WHERE message_id = ?
                """, attempts, messageId);
    }

    public Optional<LogRow> findLog(long id) {
        return jdbc.query(LOG_SELECT + " WHERE l.id = ?", (rs, i) -> logRow(rs), id).stream().findFirst();
    }

    public List<LogRow> findLogsOfMessage(UUID messageId) {
        return jdbc.query(LOG_SELECT + " WHERE l.message_id = ? ORDER BY l.id", (rs, i) -> logRow(rs), messageId);
    }

    public List<LogRow> findLogs(LocalDate date, String otaReservationNo, int limit, long offset) {
        List<Object> args = new ArrayList<>();
        String where = where(date, otaReservationNo, args);
        args.add(limit);
        args.add(offset);
        return jdbc.query(LOG_SELECT + where + " ORDER BY l.id DESC LIMIT ? OFFSET ?",
                (rs, i) -> logRow(rs), args.toArray());
    }

    public long countLogs(LocalDate date, String otaReservationNo) {
        List<Object> args = new ArrayList<>();
        String where = where(date, otaReservationNo, args);
        return jdbc.queryForObject("""
                SELECT count(*) FROM outbound_log l
                JOIN outbound_message m ON m.message_id = l.message_id
                JOIN booking b ON b.id = m.booking_id
                """ + where, Long.class, args.toArray());
    }

    private static String where(LocalDate date, String otaReservationNo, List<Object> args) {
        StringBuilder where = new StringBuilder(" WHERE (l.created_at AT TIME ZONE 'Asia/Seoul')::date = ?");
        args.add(date);
        if (otaReservationNo != null && !otaReservationNo.isBlank()) {
            where.append(" AND b.ota_reservation_no = ?");
            args.add(otaReservationNo);
        }
        return where.toString();
    }

    private static LogRow logRow(ResultSet rs) throws SQLException {
        return new LogRow(
                rs.getLong("id"),
                SeoulClock.toSeoul(rs.getObject("created_at", OffsetDateTime.class)),
                rs.getString("event_type"),
                rs.getString("ota_reservation_no"),
                rs.getObject("revision", Integer.class),
                rs.getString("booking_status"),
                rs.getObject("message_id", UUID.class),
                rs.getString("trigger"),
                rs.getObject("attempt_no", Integer.class),
                rs.getString("message_status"),
                rs.getObject("http_status", Integer.class),
                rs.getString("pms_result"),
                rs.getString("pms_code"),
                rs.getString("hold_reason"),
                rs.getString("response_body"),
                rs.getString("error"),
                rs.getBoolean("replay"));
    }

    public record Claimed(UUID messageId, int attempts, String payload) {
    }

    public record MessageRow(
            UUID messageId,
            String otaReservationNo,
            String eventType,
            String status,
            int attempts,
            OffsetDateTime nextAttemptAt,
            OffsetDateTime createdAt,
            String payload) {
    }

    public record LogRow(
            long id,
            OffsetDateTime createdAt,
            String eventType,
            String otaReservationNo,
            Integer revision,
            String bookingStatus,
            UUID messageId,
            String trigger,
            Integer attemptNo,
            String messageStatus,
            Integer httpStatus,
            String pmsResult,
            String pmsCode,
            String holdReason,
            String responseBody,
            String error,
            boolean replay) {
    }
}
