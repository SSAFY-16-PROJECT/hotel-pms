package com.ssafy.mockota.booking;

import com.ssafy.mockota.booking.BookingResponse.NightAmount;
import com.ssafy.mockota.common.SeoulClock;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class BookingRepository {

    private static final String BOOKING_COLUMNS = """
            id, ota_reservation_no, revision, product_code, check_in, check_out, adults, children,
            guest_name, phone, email, email_hidden, nationality, eta, special_request,
            total_amount, commission_amount, status, created_at, updated_at, cancelled_at, cancel_reason
            """;

    private final JdbcTemplate jdbc;

    public BookingRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<ProductRow> findProduct(String code) {
        return jdbc.query("""
                SELECT code, name, max_occupancy, cancel_policy, free_cancel_days, active
                FROM product WHERE code = ?
                """, (rs, i) -> productRow(rs), code).stream().findFirst();
    }

    public List<ProductRow> findProducts() {
        return jdbc.query("""
                SELECT code, name, max_occupancy, cancel_policy, free_cancel_days, active
                FROM product ORDER BY code
                """, (rs, i) -> productRow(rs));
    }

    public Map<String, LocalDate[]> ariRanges() {
        Map<String, LocalDate[]> ranges = new LinkedHashMap<>();
        jdbc.query("SELECT product_code, min(stay_date) AS from_date, max(stay_date) AS to_date FROM ari GROUP BY product_code",
                rs -> {
                    ranges.put(rs.getString("product_code"), new LocalDate[] {
                            rs.getObject("from_date", LocalDate.class), rs.getObject("to_date", LocalDate.class)});
                });
        return ranges;
    }

    public Map<LocalDate, AriRow> lockAri(String productCode, LocalDate from, LocalDate to) {
        Map<LocalDate, AriRow> rows = new LinkedHashMap<>();
        jdbc.query("""
                SELECT stay_date, available, rate, stop_sell, min_stay FROM ari
                WHERE product_code = ? AND stay_date >= ? AND stay_date < ?
                ORDER BY stay_date FOR UPDATE
                """, rs -> {
            rows.put(rs.getObject("stay_date", LocalDate.class), new AriRow(rs.getInt("available"),
                    rs.getLong("rate"), rs.getBoolean("stop_sell"), rs.getInt("min_stay")));
        }, productCode, from, to);
        return rows;
    }

    public void takeAri(String productCode, LocalDate from, LocalDate to) {
        jdbc.update("""
                UPDATE ari SET available = greatest(available - 1, 0)
                WHERE product_code = ? AND stay_date >= ? AND stay_date < ?
                """, productCode, from, to);
    }

    public void releaseAri(String productCode, LocalDate from, LocalDate to) {
        if (!from.isBefore(to)) {
            return;
        }
        jdbc.update("""
                UPDATE ari SET available = available + 1
                WHERE product_code = ? AND stay_date >= ? AND stay_date < ?
                """, productCode, from, to);
    }

    public Optional<Long> insertIfAbsent(NewBooking b) {
        return jdbc.queryForList("""
                INSERT INTO booking (ota_reservation_no, revision, product_code, check_in, check_out, adults, children,
                                     guest_name, phone, email, email_hidden, nationality, eta, special_request,
                                     total_amount, commission_amount, status)
                VALUES (?, 1, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'CONFIRMED')
                ON CONFLICT (ota_reservation_no) DO NOTHING
                RETURNING id
                """, Long.class,
                b.otaReservationNo(), b.productCode(), b.checkIn(), b.checkOut(), b.adults(), b.children(),
                b.guestName(), b.phone(), b.email(), b.emailHidden(), b.nationality(), b.eta(), b.specialRequest(),
                b.totalAmount(), b.commissionAmount()).stream().findFirst();
    }

    public void insertNights(long bookingId, List<NightAmount> nights) {
        jdbc.batchUpdate("INSERT INTO booking_night (booking_id, stay_date, amount) VALUES (?, ?, ?)",
                nights, nights.size(), (ps, night) -> {
                    ps.setLong(1, bookingId);
                    ps.setObject(2, night.stayDate());
                    ps.setLong(3, night.amount());
                });
    }

    public Optional<BookingRow> findById(long id) {
        return jdbc.query("SELECT " + BOOKING_COLUMNS + " FROM booking WHERE id = ?",
                (rs, i) -> bookingRow(rs), id).stream().findFirst();
    }

    public Optional<BookingRow> findByNo(String otaReservationNo) {
        return jdbc.query("SELECT " + BOOKING_COLUMNS + " FROM booking WHERE ota_reservation_no = ?",
                (rs, i) -> bookingRow(rs), otaReservationNo).stream().findFirst();
    }

    public Optional<BookingRow> lockByNo(String otaReservationNo) {
        return jdbc.query("SELECT " + BOOKING_COLUMNS + " FROM booking WHERE ota_reservation_no = ? FOR UPDATE",
                (rs, i) -> bookingRow(rs), otaReservationNo).stream().findFirst();
    }

    public void cancel(long id, String reason) {
        jdbc.update("""
                UPDATE booking
                SET status = 'CANCELLED', cancel_reason = ?, cancelled_at = now(), updated_at = now(),
                    revision = revision + 1
                WHERE id = ?
                """, reason, id);
    }

    public List<NightAmount> findNights(long bookingId) {
        return jdbc.query("SELECT stay_date, amount FROM booking_night WHERE booking_id = ? ORDER BY stay_date",
                (rs, i) -> new NightAmount(rs.getObject("stay_date", LocalDate.class), rs.getLong("amount")),
                bookingId);
    }

    private static ProductRow productRow(ResultSet rs) throws SQLException {
        return new ProductRow(
                rs.getString("code"),
                rs.getString("name"),
                rs.getInt("max_occupancy"),
                rs.getString("cancel_policy"),
                rs.getObject("free_cancel_days", Integer.class),
                rs.getBoolean("active"));
    }

    private static BookingRow bookingRow(ResultSet rs) throws SQLException {
        return new BookingRow(
                rs.getLong("id"),
                rs.getString("ota_reservation_no"),
                rs.getInt("revision"),
                rs.getString("product_code"),
                rs.getObject("check_in", LocalDate.class),
                rs.getObject("check_out", LocalDate.class),
                rs.getInt("adults"),
                rs.getInt("children"),
                rs.getString("guest_name"),
                rs.getString("phone"),
                rs.getString("email"),
                rs.getBoolean("email_hidden"),
                rs.getString("nationality"),
                rs.getObject("eta", LocalTime.class),
                rs.getString("special_request"),
                rs.getLong("total_amount"),
                rs.getLong("commission_amount"),
                rs.getString("status"),
                SeoulClock.toSeoul(rs.getObject("created_at", OffsetDateTime.class)),
                SeoulClock.toSeoul(rs.getObject("updated_at", OffsetDateTime.class)),
                SeoulClock.toSeoul(rs.getObject("cancelled_at", OffsetDateTime.class)),
                rs.getString("cancel_reason"));
    }

    public record AriRow(int available, long rate, boolean stopSell, int minStay) {

        public boolean open() {
            return !stopSell && available >= 1;
        }
    }

    public record ProductRow(
            String code,
            String name,
            int maxOccupancy,
            String cancelPolicy,
            Integer freeCancelDays,
            boolean active) {
    }

    public record NewBooking(
            String otaReservationNo,
            String productCode,
            LocalDate checkIn,
            LocalDate checkOut,
            int adults,
            int children,
            String guestName,
            String phone,
            String email,
            boolean emailHidden,
            String nationality,
            LocalTime eta,
            String specialRequest,
            long totalAmount,
            long commissionAmount) {
    }

    public record BookingRow(
            long id,
            String otaReservationNo,
            int revision,
            String productCode,
            LocalDate checkIn,
            LocalDate checkOut,
            int adults,
            int children,
            String guestName,
            String phone,
            String email,
            boolean emailHidden,
            String nationality,
            LocalTime eta,
            String specialRequest,
            long totalAmount,
            long commissionAmount,
            String status,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            OffsetDateTime cancelledAt,
            String cancelReason) {
    }
}
