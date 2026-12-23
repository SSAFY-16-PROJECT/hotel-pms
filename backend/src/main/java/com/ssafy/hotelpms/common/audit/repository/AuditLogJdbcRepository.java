package com.ssafy.hotelpms.common.audit.repository;

import java.time.OffsetDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class AuditLogJdbcRepository {

    private final NamedParameterJdbcTemplate namedJdbcTemplate;

    public long count(SearchCondition condition) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        return namedJdbcTemplate.queryForObject("SELECT count(*) FROM audit_log a" + where(condition, params),
                params, Long.class);
    }

    public List<AuditLogRow> search(SearchCondition condition, int limit, long offset) {
        MapSqlParameterSource params = new MapSqlParameterSource("limit", limit).addValue("offset", offset);
        String where = where(condition, params);
        return namedJdbcTemplate.query("""
                WITH p AS (
                    SELECT a.*
                    FROM audit_log a
                    %s
                    ORDER BY a.created_at DESC, a.id DESC
                    LIMIT :limit OFFSET :offset
                )
                SELECT p.id, p.created_at, p.actor_type, p.actor_id, u.name AS actor_name, p.action, p.target_type,
                       p.target_id, p.before::text AS before_json, p.after::text AS after_json, p.reason,
                       r.reservation_no, m.room_no, t.code AS room_type_code, rp.code AS rate_plan_code,
                       COALESCE(g.name_ko, g.name_en) AS guest_name
                FROM p
                LEFT JOIN app_user u ON u.id = p.actor_id
                LEFT JOIN ai_proposal ap ON p.target_type = 'AI_PROPOSAL' AND ap.id = p.target_id
                LEFT JOIN room_assignment ra ON p.target_type = 'ROOM_ASSIGNMENT' AND ra.id = p.target_id
                LEFT JOIN folio_item fi ON p.target_type = 'FOLIO_ITEM' AND fi.id = p.target_id
                LEFT JOIN folio f ON f.id = fi.folio_id
                LEFT JOIN room_out_of_order o ON p.target_type = 'ROOM_OUT_OF_ORDER' AND o.id = p.target_id
                LEFT JOIN housekeeping_task h ON h.id = CASE
                    WHEN p.target_type = 'HOUSEKEEPING_TASK' THEN p.target_id
                    WHEN ap.target_type = 'HOUSEKEEPING_TASK' THEN ap.target_id END
                LEFT JOIN overbooking_case oc ON p.target_type = 'OVERBOOKING_CASE' AND oc.id = p.target_id
                LEFT JOIN reservation r ON r.id = CASE
                    WHEN p.target_type = 'RESERVATION' THEN p.target_id
                    WHEN ap.target_type = 'RESERVATION' THEN ap.target_id
                    ELSE COALESCE(ra.reservation_id, f.reservation_id) END
                LEFT JOIN room m ON m.id = CASE
                    WHEN p.target_type = 'ROOM' THEN p.target_id
                    WHEN ap.target_type = 'ROOM' THEN ap.target_id
                    WHEN ap.target_type = 'RESERVATION' THEN (p.after ->> 'roomId')::bigint
                    ELSE COALESCE(ra.room_id, o.room_id, h.room_id) END
                LEFT JOIN room_type t ON t.id = CASE
                    WHEN p.target_type IN ('ROOM_TYPE', 'INVENTORY', 'DAILY_RATE') THEN p.target_id
                    ELSE oc.room_type_id END
                LEFT JOIN rate_plan rp ON p.target_type = 'RATE_PLAN' AND rp.id = p.target_id
                LEFT JOIN guest g ON p.target_type = 'GUEST' AND g.id = p.target_id
                ORDER BY p.created_at DESC, p.id DESC
                """.formatted(where), params, (rs, rowNum) -> new AuditLogRow(rs.getLong("id"),
                        rs.getObject("created_at", OffsetDateTime.class), rs.getString("actor_type"),
                        rs.getObject("actor_id", Long.class), rs.getString("actor_name"), rs.getString("action"),
                        rs.getString("target_type"), rs.getLong("target_id"), rs.getString("before_json"),
                        rs.getString("after_json"), rs.getString("reason"), rs.getString("reservation_no"),
                        rs.getString("room_no"), rs.getString("room_type_code"), rs.getString("rate_plan_code"),
                        rs.getString("guest_name")));
    }

    private static String where(SearchCondition condition, MapSqlParameterSource params) {
        StringBuilder sql = new StringBuilder(" WHERE TRUE");
        if (condition.from() != null) {
            sql.append(" AND a.created_at >= :from");
            params.addValue("from", condition.from());
        }
        if (condition.until() != null) {
            sql.append(" AND a.created_at < :until");
            params.addValue("until", condition.until());
        }
        if (condition.actorType() != null) {
            sql.append(" AND a.actor_type = :actorType");
            params.addValue("actorType", condition.actorType());
        }
        if (condition.actorId() != null) {
            sql.append(" AND a.actor_id = :actorId");
            params.addValue("actorId", condition.actorId());
        }
        if (!condition.actions().isEmpty()) {
            sql.append(" AND a.action IN (:actions)");
            params.addValue("actions", condition.actions());
        }
        if (condition.targetType() != null) {
            sql.append(" AND a.target_type = :targetType");
            params.addValue("targetType", condition.targetType());
        }
        if (condition.targetId() != null) {
            sql.append(" AND a.target_id = :targetId");
            params.addValue("targetId", condition.targetId());
        }
        return sql.toString();
    }

    public record SearchCondition(
            OffsetDateTime from,
            OffsetDateTime until,
            String actorType,
            Long actorId,
            List<String> actions,
            String targetType,
            Long targetId) {
    }

    public record AuditLogRow(
            long id,
            OffsetDateTime createdAt,
            String actorType,
            Long actorId,
            String actorName,
            String action,
            String targetType,
            long targetId,
            String beforeJson,
            String afterJson,
            String reason,
            String reservationNo,
            String roomNo,
            String roomTypeCode,
            String ratePlanCode,
            String guestName) {
    }
}
