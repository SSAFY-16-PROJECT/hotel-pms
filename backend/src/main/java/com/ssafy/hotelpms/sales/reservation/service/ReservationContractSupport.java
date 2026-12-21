package com.ssafy.hotelpms.sales.reservation.service;

import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import com.ssafy.hotelpms.common.auth.domain.AppUser;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.repository.AppUserRepository;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.reservation.ReservationSummary;
import com.ssafy.hotelpms.sales.exception.SalesErrorCode;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository.InventoryRow;
import com.ssafy.hotelpms.sales.reservation.domain.Reservation;
import com.ssafy.hotelpms.sales.reservation.domain.ReservationStatus;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationRepository;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class ReservationContractSupport {

    private static final String AUDIT_TARGET = "RESERVATION";

    private final ReservationRepository reservationRepository;
    private final InventoryJdbcRepository inventoryJdbcRepository;
    private final AppUserRepository appUserRepository;
    private final AuditLogService auditLogService;

    Reservation lock(long reservationId, Integer expectedVersion, ReservationStatus... allowed) {
        Reservation reservation = reservationRepository.findByIdForUpdate(reservationId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        if (expectedVersion != null && reservation.getVersion() != expectedVersion) {
            throw new CustomException(CommonErrorCode.STALE_VERSION);
        }
        if (!Arrays.asList(allowed).contains(reservation.getStatus())) {
            throw new CustomException(SalesErrorCode.INVALID_STATUS);
        }
        return reservation;
    }

    ReservationSummary summaryAfterFlush(Reservation reservation) {
        reservationRepository.flush();
        return new ReservationSummary(reservation.getId(), reservation.getReservationNo(),
                reservation.getStatus().name(), reservation.getGuestId(), reservation.getBookedRoomTypeId(),
                reservation.getRoomTypeId(), reservation.getCheckInDate(), reservation.getCheckOutDate(),
                reservation.getVersion());
    }

    void takeRooms(long roomTypeId, Collection<LocalDate> dates, Function<List<LocalDate>, String> message) {
        List<InventoryRow> rows = inventoryJdbcRepository.lockRows(roomTypeId, dates);
        Set<LocalDate> open = rows.stream()
                .filter(row -> row.frontAvailable() >= 1)
                .map(InventoryRow::date)
                .collect(Collectors.toSet());
        List<LocalDate> blocked = dates.stream().filter(date -> !open.contains(date)).sorted().toList();
        if (!blocked.isEmpty()) {
            throw new CustomException(SalesErrorCode.NO_INVENTORY, message.apply(blocked), Map.of("dates", blocked));
        }
        inventoryJdbcRepository.addSold(roomTypeId, dates, 1);
    }

    void returnRooms(long roomTypeId, Collection<LocalDate> dates) {
        if (dates.isEmpty()) {
            return;
        }
        inventoryJdbcRepository.lockRows(roomTypeId, dates);
        inventoryJdbcRepository.addSold(roomTypeId, dates, -1);
    }

    void audit(long actorId, AuditAction action, long reservationId, Map<String, Object> before,
            Map<String, Object> after, String reason) {
        auditLogService.record(new AuditEntry(actorOf(actorId), action, AUDIT_TARGET, reservationId, before, after,
                reason));
    }

    private AuditActor actorOf(long actorId) {
        boolean isSystem = appUserRepository.findById(actorId)
                .map(AppUser::getRole)
                .filter(role -> role == Role.SYSTEM)
                .isPresent();
        return isSystem ? AuditActor.system(actorId) : AuditActor.user(actorId);
    }
}
