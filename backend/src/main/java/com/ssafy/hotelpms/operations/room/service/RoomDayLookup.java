package com.ssafy.hotelpms.operations.room.service;

import com.ssafy.hotelpms.common.setting.dto.HotelSettingResponse;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.assignment.domain.AssignmentCoverage;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import com.ssafy.hotelpms.operations.guest.domain.Guest;
import com.ssafy.hotelpms.operations.guest.domain.GuestNames;
import com.ssafy.hotelpms.operations.guest.repository.GuestRepository;
import com.ssafy.hotelpms.operations.room.dto.RoomArrival;
import com.ssafy.hotelpms.operations.room.dto.RoomDay;
import com.ssafy.hotelpms.operations.room.dto.RoomStayer;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

// 4.8 공통 계산: 오늘 도착, 투숙 중 호실. 객실 상태·청소 목록이 같이 씀
@Component
@RequiredArgsConstructor
public class RoomDayLookup {

    private static final String CONFIRMED = "CONFIRMED";
    private static final String IN_HOUSE = "IN_HOUSE";

    private final ReservationQueryContract reservationQueryContract;
    private final RoomAssignmentRepository roomAssignmentRepository;
    private final GuestRepository guestRepository;

    @Transactional(readOnly = true)
    public RoomDay find(HotelSettingResponse setting) {
        return find(setting.currentBusinessDate(), setting);
    }

    @Transactional(readOnly = true)
    public RoomDay find(LocalDate businessDate, HotelSettingResponse setting) {
        List<ReservationView> reservations = reservationQueryContract.findFrontDesk(businessDate).stream()
                .filter(reservation -> isArrival(reservation, businessDate) || IN_HOUSE.equals(reservation.status()))
                .toList();
        if (reservations.isEmpty()) {
            return new RoomDay(Map.of(), Map.of());
        }
        Map<Long, AssignmentCoverage> coverages = roomAssignmentRepository.findValidByReservationIds(
                        reservations.stream().map(ReservationView::reservationId).toList()).stream()
                .collect(Collectors.groupingBy(RoomAssignment::getReservationId,
                        Collectors.collectingAndThen(Collectors.toList(), AssignmentCoverage::of)));
        Map<Long, Guest> guests = guestRepository.findAllById(
                        reservations.stream().map(ReservationView::guestId).distinct().toList()).stream()
                .collect(Collectors.toMap(Guest::getId, Function.identity()));

        Map<Long, RoomArrival> arrivals = new HashMap<>();
        Map<Long, RoomStayer> stayers = new HashMap<>();
        for (ReservationView reservation : reservations) {
            AssignmentCoverage coverage = coverages.get(reservation.reservationId());
            if (coverage == null) {
                continue;
            }
            String guestName = nameOf(guests.get(reservation.guestId()));
            if (isArrival(reservation, businessDate)) {
                coverage.on(businessDate).ifPresent(assignment -> arrivals.putIfAbsent(assignment.getRoomId(),
                        new RoomArrival(reservation.reservationId(), reservation.reservationNo(), guestName,
                                reservation.eta(), arrivalAt(reservation, setting))));
            } else {
                stayingRoom(coverage, reservation, businessDate).ifPresent(assignment -> stayers.putIfAbsent(
                        assignment.getRoomId(),
                        new RoomStayer(reservation.reservationId(), reservation.reservationNo(), guestName,
                                reservation.checkOutDate(),
                                StayTimes.at(reservation.checkOutDate(), setting.checkOutTime()))));
            }
        }
        return new RoomDay(arrivals, stayers);
    }

    private static boolean isArrival(ReservationView reservation, LocalDate businessDate) {
        return CONFIRMED.equals(reservation.status()) && reservation.checkInDate().equals(businessDate);
    }

    // ETA가 없으면 체크인 시각에 온다고 봄(4.8)
    private static OffsetDateTime arrivalAt(ReservationView reservation, HotelSettingResponse setting) {
        return reservation.eta() == null
                ? StayTimes.at(reservation.checkInDate(), setting.checkInTime())
                : StayTimes.arrivalAt(reservation.checkInDate(), reservation.eta());
    }

    // 퇴실일에는 마지막 밤 호실
    private static Optional<RoomAssignment> stayingRoom(AssignmentCoverage coverage, ReservationView reservation,
            LocalDate businessDate) {
        LocalDate lastNight = reservation.checkOutDate().minusDays(1);
        return coverage.on(businessDate.isAfter(lastNight) ? lastNight : businessDate);
    }

    private static String nameOf(Guest guest) {
        return guest == null ? null : GuestNames.displayName(guest.getNameKo(), guest.getNameEn());
    }
}
