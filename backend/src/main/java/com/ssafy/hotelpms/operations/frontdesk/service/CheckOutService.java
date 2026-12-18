package com.ssafy.hotelpms.operations.frontdesk.service;

import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.contract.reservation.ReservationStatusContract;
import com.ssafy.hotelpms.contract.reservation.ReservationStatusContract.CheckOutCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationSummary;
import com.ssafy.hotelpms.operations.assignment.domain.AssignmentCoverage;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.folio.domain.Folio;
import com.ssafy.hotelpms.operations.folio.domain.FolioLedger;
import com.ssafy.hotelpms.operations.folio.repository.FolioItemRepository;
import com.ssafy.hotelpms.operations.folio.repository.FolioRepository;
import com.ssafy.hotelpms.operations.frontdesk.domain.Stay;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import com.ssafy.hotelpms.operations.frontdesk.dto.CheckOutRequest;
import com.ssafy.hotelpms.operations.frontdesk.dto.CheckOutResponse;
import com.ssafy.hotelpms.operations.frontdesk.repository.StayRepository;
import com.ssafy.hotelpms.operations.housekeeping.service.HousekeepingTaskService;
import com.ssafy.hotelpms.operations.nightaudit.service.NightAuditGuard;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import com.ssafy.hotelpms.sales.exception.SalesErrorCode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// OP-09 체크아웃(FR-B4-05, BR-07). 잠금 순서: 예약(계약 ①) → 폴리오 → 호실
@Service
@RequiredArgsConstructor
public class CheckOutService {

    private static final String IN_HOUSE = "IN_HOUSE";

    private final ReservationQueryContract reservationQueryContract;
    private final ReservationStatusContract reservationStatusContract;
    private final FolioRepository folioRepository;
    private final FolioItemRepository folioItemRepository;
    private final StayRepository stayRepository;
    private final RoomAssignmentRepository roomAssignmentRepository;
    private final RoomRepository roomRepository;
    private final HousekeepingTaskService housekeepingTaskService;
    private final ReceiptService receiptService;
    private final NightAuditGuard nightAuditGuard;
    private final HotelSettingService hotelSettingService;

    @Transactional
    public CheckOutResponse checkOut(long actorId, long reservationId, CheckOutRequest request) {
        nightAuditGuard.checkNotRunning();
        ReservationView reservation = reservationQueryContract.findReservations(List.of(reservationId)).stream()
                .findFirst()
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        if (!IN_HOUSE.equals(reservation.status())) {
            throw new CustomException(SalesErrorCode.INVALID_STATUS);
        }
        LocalDate businessDate = hotelSettingService.get().currentBusinessDate();
        ReservationSummary summary = reservationStatusContract.checkOut(new CheckOutCommand(reservationId,
                businessDate, actorId, request.version()));

        // 잔액 확인은 계약 ① 뒤 폴리오 잠금에서: 0이 아니면 전체 되돌림(08 ①)
        Folio folio = folioRepository.findByReservationIdForUpdate(reservationId)
                .orElseThrow(() -> new IllegalStateException("폴리오가 없습니다: reservationId=" + reservationId));
        if (!folio.isOpen()) {
            throw new CustomException(SalesErrorCode.INVALID_STATUS);
        }
        long balance = FolioLedger.of(folioItemRepository.findByFolioIdOrderByBusinessDateAscIdAsc(folio.getId()))
                .balance();
        if (balance != 0) {
            throw new CustomException(OperationsErrorCode.BALANCE_NOT_ZERO,
                    "잔액이 %,d원 남아 있습니다.".formatted(balance), Map.of("balance", balance));
        }
        folio.close();

        OffsetDateTime now = StayTimes.now();
        Stay stay = stayRepository.findById(reservationId)
                .orElseThrow(() -> new IllegalStateException("투숙 기록이 없습니다: reservationId=" + reservationId));
        stay.checkOut(now);

        Room room = dirtyLastRoom(reservationId, businessDate);
        return new CheckOutResponse(reservationId, summary.status(), summary.version(),
                room == null ? null : room.getRoomNo(), now, receiptService.receiptOf(folio, reservation));
    }

    // 마지막 배정 호실: 청소 필요로 바꾸고 퇴실 정비 작업
    private Room dirtyLastRoom(long reservationId, LocalDate businessDate) {
        Long roomId = AssignmentCoverage.of(roomAssignmentRepository.findValidByReservationId(reservationId))
                .last()
                .map(RoomAssignment::getRoomId)
                .orElse(null);
        if (roomId == null) {
            return null;
        }
        Room room = roomRepository.findByIdForUpdate(roomId).orElseThrow();
        room.markDirty();
        housekeepingTaskService.createCheckoutTask(roomId, businessDate);
        return room;
    }
}
