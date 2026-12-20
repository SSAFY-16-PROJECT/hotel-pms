package com.ssafy.hotelpms.sales.reservation.repository;

import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class ReservationNoJdbcRepository {

    private final JdbcTemplate jdbcTemplate;

    public int nextNo(LocalDate issueDate) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO reservation_no_counter (issue_date, last_no) VALUES (?, 1)
                ON CONFLICT (issue_date) DO UPDATE SET last_no = reservation_no_counter.last_no + 1
                RETURNING last_no
                """, Integer.class, issueDate);
    }

    public void lockIdempotencyKey(String key) {
        jdbcTemplate.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> {
        }, key);
    }
}
