package com.ssafy.hotelpms.sales.reservation.dto;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

public record ReservationDetailResponse(
        long id,
        String reservationNo,
        String status,
        String source,
        String bookingRoute,
        String otaReservationNo,
        Integer otaRevision,
        Long commissionAmount,
        Guest guest,
        String bookedGuestName,
        boolean nameCheckNeeded,
        TypeRef roomType,
        TypeRef bookedRoomType,
        boolean upgraded,
        TypeRef ratePlan,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        int nights,
        int adults,
        int children,
        LocalTime eta,
        String specialRequest,
        String cancelPolicy,
        Short freeCancelDays,
        OffsetDateTime freeCancelDeadline,
        boolean freeCancelDeadlinePassed,
        long totalAmount,
        List<NightlyRate> nightlyRates,
        Folio folio,
        Assignment assignment,
        boolean overbookingAffected,
        List<Long> overbookingCaseIds,
        OffsetDateTime cancelledAt,
        String cancelReason,
        OffsetDateTime createdAt,
        int version) {

    public record Guest(long id, String nameKo, String nameEn, String nationality, String phone, String email,
                        int visitCount) {
    }

    public record TypeRef(long id, String code, String nameKo) {
    }

    public record NightlyRate(LocalDate stayDate, long roomAmount) {
    }

    public record Folio(String status, long prepaidAmount, String prepaidMethod, Long preauthAmount, long balance) {
    }

    public record Assignment(long roomId, String roomNo, String hkStatus, LocalDate startDate, LocalDate endDate) {
    }
}
