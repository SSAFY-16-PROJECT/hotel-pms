package com.ssafy.hotelpms.sales.reservation.domain;

import com.ssafy.hotelpms.sales.rate.domain.CancelPolicy;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "reservation")
public class Reservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 20, updatable = false)
    private String reservationNo;

    @Column(nullable = false)
    private long guestId;

    @Column(nullable = false, length = 100)
    private String bookedGuestName;

    @Column(nullable = false)
    private long bookedRoomTypeId;

    @Column(nullable = false)
    private long roomTypeId;

    @Column(nullable = false)
    private long ratePlanId;

    @Column(nullable = false)
    private LocalDate checkInDate;

    @Column(nullable = false)
    private LocalDate checkOutDate;

    @Column(nullable = false)
    private short adults;

    @Column(nullable = false)
    private short children;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, updatable = false)
    private ReservationSource source;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private BookingRoute bookingRoute;

    @Column(length = 40, updatable = false)
    private String otaReservationNo;

    private Integer otaRevision;

    private String specialRequest;

    private LocalTime eta;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CancelPolicy cancelPolicy;

    private Short freeCancelDays;

    @Column(nullable = false)
    private long totalAmount;

    private Long commissionAmount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReservationStatus status;

    private OffsetDateTime cancelledAt;

    private String cancelReason;

    @Column(unique = true, length = 64, updatable = false)
    private String idempotencyKey;

    @Column(length = 64, updatable = false)
    private String requestHash;

    @Version
    private int version;

    @Column(updatable = false)
    private Long createdBy;

    @Column(nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;

    public void cancel(String reason, OffsetDateTime at) {
        this.status = ReservationStatus.CANCELLED;
        this.cancelledAt = at;
        this.cancelReason = reason;
        this.updatedAt = at;
    }

    public void change(ReservationChange change, OffsetDateTime at) {
        this.checkInDate = change.checkInDate();
        this.checkOutDate = change.checkOutDate();
        this.adults = (short) change.adults();
        this.children = (short) change.children();
        if (this.roomTypeId != change.roomTypeId()) {
            this.roomTypeId = change.roomTypeId();
            this.bookedRoomTypeId = change.roomTypeId();
        }
        this.totalAmount = change.totalAmount();
        this.updatedAt = at;
    }

    public void checkIn(Long actualGuestId, OffsetDateTime at) {
        this.status = ReservationStatus.IN_HOUSE;
        if (actualGuestId != null) {
            this.guestId = actualGuestId;
        }
        this.updatedAt = at;
    }

    public void checkOut(OffsetDateTime at) {
        this.status = ReservationStatus.CHECKED_OUT;
        this.updatedAt = at;
    }

    public void markNoShow(OffsetDateTime at) {
        this.status = ReservationStatus.NO_SHOW;
        this.updatedAt = at;
    }

    public void changeRoomType(long roomTypeId, OffsetDateTime at) {
        this.roomTypeId = roomTypeId;
        this.updatedAt = at;
    }

    public void changeCheckOut(LocalDate checkOutDate, long totalAmount, OffsetDateTime at) {
        this.checkOutDate = checkOutDate;
        this.totalAmount = totalAmount;
        this.updatedAt = at;
    }

    public void touch(OffsetDateTime at) {
        this.updatedAt = at;
    }

    public void updateOtaRevision(int revision, OffsetDateTime at) {
        this.otaRevision = revision;
        this.updatedAt = at;
    }

    public boolean isUpgraded() {
        return roomTypeId != bookedRoomTypeId;
    }

    public int nights() {
        return (int) ChronoUnit.DAYS.between(checkInDate, checkOutDate);
    }

    public static Reservation createFront(NewFrontReservation input) {
        Reservation reservation = new Reservation();
        reservation.reservationNo = input.reservationNo();
        reservation.guestId = input.guestId();
        reservation.bookedGuestName = input.bookedGuestName();
        reservation.bookedRoomTypeId = input.roomTypeId();
        reservation.roomTypeId = input.roomTypeId();
        reservation.ratePlanId = input.ratePlanId();
        reservation.checkInDate = input.checkInDate();
        reservation.checkOutDate = input.checkOutDate();
        reservation.adults = (short) input.adults();
        reservation.children = (short) input.children();
        reservation.source = ReservationSource.FRONT;
        reservation.bookingRoute = input.bookingRoute();
        reservation.specialRequest = input.specialRequest();
        reservation.eta = input.eta();
        reservation.cancelPolicy = input.cancelPolicy();
        reservation.freeCancelDays = input.freeCancelDays();
        reservation.totalAmount = input.totalAmount();
        reservation.status = ReservationStatus.CONFIRMED;
        reservation.idempotencyKey = input.idempotencyKey();
        reservation.requestHash = input.requestHash();
        reservation.createdBy = input.createdBy();
        reservation.createdAt = OffsetDateTime.now();
        return reservation;
    }

    public static Reservation createOta(NewOtaReservation input) {
        Reservation reservation = new Reservation();
        reservation.reservationNo = input.reservationNo();
        reservation.guestId = input.guestId();
        reservation.bookedGuestName = input.bookedGuestName();
        reservation.bookedRoomTypeId = input.roomTypeId();
        reservation.roomTypeId = input.roomTypeId();
        reservation.ratePlanId = input.ratePlanId();
        reservation.checkInDate = input.checkInDate();
        reservation.checkOutDate = input.checkOutDate();
        reservation.adults = (short) input.adults();
        reservation.children = (short) input.children();
        reservation.source = ReservationSource.MOCK_OTA;
        reservation.otaReservationNo = input.otaReservationNo();
        reservation.otaRevision = input.otaRevision();
        reservation.specialRequest = input.specialRequest();
        reservation.eta = input.eta();
        reservation.cancelPolicy = input.cancelPolicy();
        reservation.freeCancelDays = input.freeCancelDays();
        reservation.totalAmount = input.totalAmount();
        reservation.commissionAmount = input.commissionAmount();
        reservation.status = ReservationStatus.CONFIRMED;
        reservation.createdAt = OffsetDateTime.now();
        return reservation;
    }

    public record NewOtaReservation(
            String reservationNo,
            long guestId,
            String bookedGuestName,
            long roomTypeId,
            long ratePlanId,
            LocalDate checkInDate,
            LocalDate checkOutDate,
            int adults,
            int children,
            String otaReservationNo,
            int otaRevision,
            String specialRequest,
            LocalTime eta,
            CancelPolicy cancelPolicy,
            Short freeCancelDays,
            long totalAmount,
            long commissionAmount) {
    }

    public record NewFrontReservation(
            String reservationNo,
            long guestId,
            String bookedGuestName,
            long roomTypeId,
            long ratePlanId,
            LocalDate checkInDate,
            LocalDate checkOutDate,
            int adults,
            int children,
            BookingRoute bookingRoute,
            String specialRequest,
            LocalTime eta,
            CancelPolicy cancelPolicy,
            Short freeCancelDays,
            long totalAmount,
            String idempotencyKey,
            String requestHash,
            long createdBy) {
    }

    public record ReservationChange(
            LocalDate checkInDate,
            LocalDate checkOutDate,
            int adults,
            int children,
            long roomTypeId,
            long totalAmount) {
    }
}
