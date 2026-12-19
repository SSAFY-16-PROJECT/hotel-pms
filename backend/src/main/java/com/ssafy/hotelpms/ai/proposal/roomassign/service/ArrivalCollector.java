package com.ssafy.hotelpms.ai.proposal.roomassign.service;

import com.ssafy.hotelpms.ai.llm.domain.ContactMasker;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.ArrivalRequest;
import com.ssafy.hotelpms.contract.reservation.ArrivalQueryContract;
import com.ssafy.hotelpms.contract.reservation.ArrivalQueryContract.Arrival;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.GuestStayCount;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import com.ssafy.hotelpms.operations.guest.domain.Guest;
import com.ssafy.hotelpms.operations.guest.repository.GuestRepository;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// ① 모으기: 영업일 도착 예약 중 CONFIRMED이고 유효 배정이 없는 것(AP-01, D-27)
@Component
@RequiredArgsConstructor
class ArrivalCollector {

    private static final String CONFIRMED = "CONFIRMED";

    private final ArrivalQueryContract arrivalQueryContract;
    private final ReservationQueryContract reservationQueryContract;
    private final RoomAssignmentRepository roomAssignmentRepository;
    private final GuestRepository guestRepository;

    List<ArrivalRequest> collect(LocalDate businessDate, LocalTime checkInTime) {
        List<Arrival> arrivals = arrivalQueryContract.findArrivals(businessDate).stream()
                .filter(arrival -> arrival.checkInDate().equals(businessDate))
                .toList();
        if (arrivals.isEmpty()) {
            return List.of();
        }
        // 예약번호·상태는 ⑦에 없어 ⑭로 읽음
        Map<Long, ReservationView> views = reservationQueryContract.findReservations(
                        arrivals.stream().map(Arrival::reservationId).toList()).stream()
                .collect(Collectors.toMap(ReservationView::reservationId, Function.identity()));
        Set<Long> assigned = assignedReservationIds(arrivals, businessDate);
        List<Arrival> targets = arrivals.stream()
                .filter(arrival -> {
                    ReservationView view = views.get(arrival.reservationId());
                    return view != null && CONFIRMED.equals(view.status());
                })
                .filter(arrival -> !assigned.contains(arrival.reservationId()))
                .toList();
        if (targets.isEmpty()) {
            return List.of();
        }

        List<Long> guestIds = targets.stream().map(Arrival::guestId).distinct().toList();
        Map<Long, String> memos = guestRepository.findAllById(guestIds).stream()
                .filter(guest -> guest.getPreferenceMemo() != null)
                .collect(Collectors.toMap(Guest::getId, Guest::getPreferenceMemo));
        Set<Long> revisits = reservationQueryContract.countStays(guestIds).stream()
                .filter(count -> count.checkedOutCount() > 0)
                .map(GuestStayCount::guestId)
                .collect(Collectors.toSet());

        return targets.stream()
                .map(arrival -> new ArrivalRequest(arrival.reservationId(),
                        views.get(arrival.reservationId()).reservationNo(), arrival.guestId(),
                        arrival.bookedRoomTypeId(), arrival.roomTypeId(), arrival.checkInDate(),
                        arrival.checkOutDate(), arrival.adults() + arrival.children(), arrival.eta(),
                        arrivalAt(arrival, checkInTime), ContactMasker.mask(arrival.specialRequest()),
                        ContactMasker.mask(memos.get(arrival.guestId())), revisits.contains(arrival.guestId()),
                        arrival.version()))
                .sorted(Comparator.comparing(ArrivalRequest::reservationNo))
                .toList();
    }

    // 관리자가 이미 배정한 예약은 건드리지 않음: 숙박 기간에 유효 배정이 하나라도 있으면 뺌
    private Set<Long> assignedReservationIds(List<Arrival> arrivals, LocalDate businessDate) {
        LocalDate lastCheckOut = arrivals.stream().map(Arrival::checkOutDate)
                .max(Comparator.naturalOrder()).orElse(businessDate.plusDays(1));
        Set<Long> reservationIds = arrivals.stream().map(Arrival::reservationId).collect(Collectors.toSet());
        return roomAssignmentRepository.findValidOverlapping(businessDate, lastCheckOut).stream()
                .map(RoomAssignment::getReservationId)
                .filter(reservationIds::contains)
                .collect(Collectors.toSet());
    }

    // 도착 일시(BR-16). ETA가 없으면 체크인 시각에 온다고 봄
    private static OffsetDateTime arrivalAt(Arrival arrival, LocalTime checkInTime) {
        OffsetDateTime arrivalAt = StayTimes.arrivalAt(arrival.checkInDate(), arrival.eta());
        if (arrivalAt != null) {
            return arrivalAt;
        }
        return arrival.checkInDate().atTime(checkInTime).atZone(StayTimes.SEOUL).toOffsetDateTime();
    }
}
