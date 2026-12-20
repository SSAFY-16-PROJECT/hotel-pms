package com.ssafy.hotelpms.sales.reservation.repository;

import com.ssafy.hotelpms.contract.reservation.ArrivalQueryContract.Arrival;
import com.ssafy.hotelpms.contract.reservation.NightRateContract.NightRate;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.GuestStayCount;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class ReservationViewJdbcRepository {

    private static final String VIEW_SELECT = """
            SELECT r.id, r.reservation_no, r.status, r.source, r.ota_reservation_no, r.guest_id,
                   r.booked_guest_name, r.booked_room_type_id, r.room_type_id, rp.code AS rate_plan_code,
                   r.check_in_date, r.check_out_date, r.adults, r.children, r.special_request, r.eta,
                   r.cancel_policy, r.total_amount, r.version
            FROM reservation r
            JOIN rate_plan rp ON rp.id = r.rate_plan_id
            """;

    private final NamedParameterJdbcTemplate namedJdbcTemplate;

    public List<ReservationView> findByIds(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return namedJdbcTemplate.query(VIEW_SELECT + " WHERE r.id IN (:ids) ORDER BY r.id",
                new MapSqlParameterSource("ids", ids), (rs, rowNum) -> view(rs));
    }

    public List<ReservationView> findFrontDesk(LocalDate businessDate) {
        return namedJdbcTemplate.query(VIEW_SELECT + """
                 WHERE (r.check_in_date = :date AND r.status IN ('CONFIRMED', 'IN_HOUSE'))
                    OR (r.check_out_date = :date AND r.status IN ('IN_HOUSE', 'CHECKED_OUT'))
                    OR r.status = 'IN_HOUSE'
                 ORDER BY r.check_in_date, r.reservation_no
                """, new MapSqlParameterSource("date", businessDate), (rs, rowNum) -> view(rs));
    }

    public List<ReservationView> findStaying(LocalDate from, LocalDate to) {
        return namedJdbcTemplate.query(VIEW_SELECT + """
                 WHERE r.status IN ('CONFIRMED', 'IN_HOUSE')
                   AND r.check_in_date <= :to AND r.check_out_date > :from
                 ORDER BY r.check_in_date, r.reservation_no
                """, new MapSqlParameterSource("from", from).addValue("to", to), (rs, rowNum) -> view(rs));
    }

    public List<ReservationView> findByGuest(long guestId) {
        return namedJdbcTemplate.query(VIEW_SELECT + " WHERE r.guest_id = :guestId ORDER BY r.check_in_date DESC",
                new MapSqlParameterSource("guestId", guestId), (rs, rowNum) -> view(rs));
    }

    public List<GuestStayCount> countStays(Collection<Long> guestIds) {
        if (guestIds.isEmpty()) {
            return List.of();
        }
        return namedJdbcTemplate.query("""
                SELECT guest_id,
                       count(*) FILTER (WHERE status = 'CHECKED_OUT') AS checked_out_count,
                       max(check_in_date) FILTER (WHERE status IN ('IN_HOUSE', 'CHECKED_OUT')) AS last_stay_date
                FROM reservation
                WHERE guest_id IN (:guestIds)
                GROUP BY guest_id
                ORDER BY guest_id
                """, new MapSqlParameterSource("guestIds", guestIds), (rs, rowNum) -> new GuestStayCount(
                        rs.getLong("guest_id"),
                        rs.getInt("checked_out_count"),
                        rs.getObject("last_stay_date", LocalDate.class)));
    }

    public Map<Long, List<NightRate>> findNightRates(Collection<Long> reservationIds) {
        if (reservationIds.isEmpty()) {
            return Map.of();
        }
        return namedJdbcTemplate.query("""
                        SELECT reservation_id, stay_date, room_amount
                        FROM reservation_night
                        WHERE reservation_id IN (:ids)
                        ORDER BY reservation_id, stay_date
                        """, new MapSqlParameterSource("ids", reservationIds),
                        (rs, rowNum) -> Map.entry(rs.getLong("reservation_id"),
                                new NightRate(rs.getObject("stay_date", LocalDate.class), rs.getLong("room_amount"))))
                .stream()
                .collect(Collectors.groupingBy(Map.Entry::getKey, LinkedHashMap::new,
                        Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
    }

    public List<Arrival> findArrivals(LocalDate checkInDate) {
        return namedJdbcTemplate.query("""
                SELECT id, guest_id, booked_room_type_id, room_type_id, check_in_date, check_out_date,
                       adults, children, special_request, eta, version
                FROM reservation
                WHERE check_in_date = :date AND status = 'CONFIRMED'
                ORDER BY reservation_no
                """, new MapSqlParameterSource("date", checkInDate), (rs, rowNum) -> new Arrival(
                        rs.getLong("id"),
                        rs.getLong("guest_id"),
                        rs.getLong("booked_room_type_id"),
                        rs.getLong("room_type_id"),
                        rs.getObject("check_in_date", LocalDate.class),
                        rs.getObject("check_out_date", LocalDate.class),
                        rs.getInt("adults"),
                        rs.getInt("children"),
                        rs.getString("special_request"),
                        rs.getObject("eta", LocalTime.class),
                        rs.getInt("version")));
    }

    private static ReservationView view(ResultSet rs) throws SQLException {
        return new ReservationView(
                rs.getLong("id"),
                rs.getString("reservation_no"),
                rs.getString("status"),
                rs.getString("source"),
                rs.getString("ota_reservation_no"),
                rs.getLong("guest_id"),
                rs.getString("booked_guest_name"),
                rs.getLong("booked_room_type_id"),
                rs.getLong("room_type_id"),
                rs.getString("rate_plan_code"),
                rs.getObject("check_in_date", LocalDate.class),
                rs.getObject("check_out_date", LocalDate.class),
                rs.getInt("adults"),
                rs.getInt("children"),
                rs.getString("special_request"),
                rs.getObject("eta", LocalTime.class),
                rs.getString("cancel_policy"),
                rs.getLong("total_amount"),
                rs.getInt("version"));
    }
}
