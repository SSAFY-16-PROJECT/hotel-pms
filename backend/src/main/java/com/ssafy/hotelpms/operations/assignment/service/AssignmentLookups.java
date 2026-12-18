package com.ssafy.hotelpms.operations.assignment.service;

import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.guest.domain.Guest;
import com.ssafy.hotelpms.operations.guest.domain.GuestNames;
import com.ssafy.hotelpms.operations.guest.repository.GuestRepository;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// 예약은 계약 ⑭, 타입은 계약 ⑬으로 읽음(BR-05)
@Component
@RequiredArgsConstructor
class AssignmentLookups {

    private final ReservationQueryContract reservationQueryContract;
    private final RoomTypeQueryContract roomTypeQueryContract;
    private final GuestRepository guestRepository;

    ReservationView reservation(long reservationId) {
        return reservationQueryContract.findReservations(List.of(reservationId)).stream()
                .findFirst()
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
    }

    Map<Long, ReservationView> reservations(Collection<Long> reservationIds) {
        if (reservationIds.isEmpty()) {
            return Map.of();
        }
        return reservationQueryContract.findReservations(reservationIds).stream()
                .collect(Collectors.toMap(ReservationView::reservationId, Function.identity()));
    }

    Map<Long, RoomTypeItem> roomTypes() {
        return roomTypeQueryContract.findRoomTypes().stream()
                .collect(Collectors.toMap(RoomTypeItem::id, Function.identity()));
    }

    Map<Long, String> guestNames(Collection<Long> guestIds) {
        return guestRepository.findAllById(guestIds).stream()
                .collect(Collectors.toMap(Guest::getId,
                        guest -> GuestNames.displayName(guest.getNameKo(), guest.getNameEn())));
    }
}
