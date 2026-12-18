package com.ssafy.hotelpms.operations.frontdesk.service;

import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.assignment.domain.AssignmentCoverage;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.folio.domain.Folio;
import com.ssafy.hotelpms.operations.folio.domain.FolioItemLabels;
import com.ssafy.hotelpms.operations.folio.domain.FolioLedger;
import com.ssafy.hotelpms.operations.folio.repository.FolioItemRepository;
import com.ssafy.hotelpms.operations.folio.repository.FolioRepository;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import com.ssafy.hotelpms.operations.frontdesk.dto.ReceiptResponse;
import com.ssafy.hotelpms.operations.frontdesk.dto.ReceiptResponse.ReceiptItem;
import com.ssafy.hotelpms.operations.guest.domain.GuestNames;
import com.ssafy.hotelpms.operations.guest.repository.GuestRepository;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// OP-20 영수증: 폴리오 항목 전체, 영업일 순(FR-B7-06)
@Service
@RequiredArgsConstructor
public class ReceiptService {

    private static final String CHECKED_OUT = "CHECKED_OUT";

    private final FolioRepository folioRepository;
    private final FolioItemRepository folioItemRepository;
    private final ReservationQueryContract reservationQueryContract;
    private final RoomAssignmentRepository roomAssignmentRepository;
    private final RoomRepository roomRepository;
    private final GuestRepository guestRepository;
    private final HotelSettingService hotelSettingService;

    @Transactional(readOnly = true)
    public ReceiptResponse findReceipt(long folioId) {
        Folio folio = folioRepository.findById(folioId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        ReservationView reservation = reservationQueryContract.findReservations(List.of(folio.getReservationId()))
                .stream()
                .findFirst()
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        if (!CHECKED_OUT.equals(reservation.status())) {
            throw new CustomException(OperationsErrorCode.RECEIPT_NOT_READY);
        }
        return receiptOf(folio, reservation);
    }

    // 체크아웃(OP-09)이 같은 트랜잭션에서 씀
    ReceiptResponse receiptOf(Folio folio, ReservationView reservation) {
        FolioLedger ledger = FolioLedger.of(folioItemRepository.findByFolioIdOrderByBusinessDateAscIdAsc(
                folio.getId()));
        List<ReceiptItem> items = ledger.items().stream()
                .map(item -> new ReceiptItem(item.getBusinessDate(), FolioItemLabels.of(item), item.getAmount(),
                        ledger.isAdjusted(item.getId())))
                .toList();
        String guestName = guestRepository.findById(reservation.guestId())
                .map(guest -> GuestNames.displayName(guest.getNameKo(), guest.getNameEn()))
                .orElse(null);
        return new ReceiptResponse(folio.getId(), hotelSettingService.get().name(), StayTimes.now(),
                reservation.reservationNo(), guestName, roomNos(reservation.reservationId()),
                reservation.checkInDate(), reservation.checkOutDate(),
                (int) ChronoUnit.DAYS.between(reservation.checkInDate(), reservation.checkOutDate()), items,
                ledger.balance());
    }

    // 쓴 호실: 유효 배정 순, 객실 변경이 있으면 둘 이상
    private List<String> roomNos(long reservationId) {
        List<RoomAssignment> assignments = AssignmentCoverage.of(
                roomAssignmentRepository.findValidByReservationId(reservationId)).assignments();
        Map<Long, Room> rooms = roomRepository.findAllById(assignments.stream()
                        .map(RoomAssignment::getRoomId).distinct().toList()).stream()
                .collect(Collectors.toMap(Room::getId, Function.identity()));
        return assignments.stream()
                .map(assignment -> rooms.get(assignment.getRoomId()).getRoomNo())
                .distinct()
                .toList();
    }
}
