package com.ssafy.hotelpms.operations.frontdesk.service;

import com.ssafy.hotelpms.ai.proposal.repository.AiProposalRepository;
import com.ssafy.hotelpms.common.setting.dto.HotelSettingResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.RoomCount;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.contract.query.SalesQueryContract;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.OverbookingCase;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.assignment.domain.AssignmentCoverage;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import com.ssafy.hotelpms.operations.frontdesk.dto.FrontDeskSummaryResponse;
import com.ssafy.hotelpms.operations.frontdesk.dto.FrontDeskSummaryResponse.Occupancy;
import com.ssafy.hotelpms.operations.frontdesk.dto.FrontDeskSummaryResponse.OverbookingBand;
import com.ssafy.hotelpms.operations.frontdesk.dto.FrontDeskSummaryResponse.TabCount;
import com.ssafy.hotelpms.operations.frontdesk.dto.FrontDeskSummaryResponse.UnassignedGuest;
import com.ssafy.hotelpms.operations.guest.domain.Guest;
import com.ssafy.hotelpms.operations.guest.domain.GuestNames;
import com.ssafy.hotelpms.operations.guest.repository.GuestRepository;
import com.ssafy.hotelpms.operations.nightaudit.service.NightAuditGuard;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.domain.RoomOutOfOrder;
import com.ssafy.hotelpms.operations.room.repository.RoomOutOfOrderRepository;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// OP-01: FRT-01 한 줄 요약·경고 띠. 화면이 30초마다 다시 부름(D-42)
@Service
@RequiredArgsConstructor
public class FrontDeskSummaryService {

    private static final String CONFIRMED = "CONFIRMED";
    private static final String IN_HOUSE = "IN_HOUSE";

    private final ReservationQueryContract reservationQueryContract;
    private final RoomTypeQueryContract roomTypeQueryContract;
    private final SalesQueryContract salesQueryContract;
    private final RoomCountContract roomCountContract;
    private final RoomRepository roomRepository;
    private final RoomOutOfOrderRepository roomOutOfOrderRepository;
    private final RoomAssignmentRepository roomAssignmentRepository;
    private final GuestRepository guestRepository;
    private final AiProposalRepository aiProposalRepository;
    private final NightAuditGuard nightAuditGuard;
    private final HotelSettingService hotelSettingService;

    @Transactional(readOnly = true)
    public FrontDeskSummaryResponse findSummary() {
        HotelSettingResponse setting = hotelSettingService.get();
        LocalDate businessDate = setting.currentBusinessDate();
        OffsetDateTime now = StayTimes.now();

        List<ReservationView> frontDesk = reservationQueryContract.findFrontDesk(businessDate);
        List<ReservationView> arrivals = FrontDeskQueryService.arrivalsOf(frontDesk, businessDate);
        List<ReservationView> departures = FrontDeskQueryService.departuresOf(frontDesk, businessDate);
        List<ReservationView> inHouse = FrontDeskQueryService.inHouseOf(frontDesk);
        Map<Long, AssignmentCoverage> coverages = coverages(frontDesk.stream()
                .map(ReservationView::reservationId).distinct().toList());

        List<OverbookingCase> openCases = salesQueryContract.findOpenOverbookings().stream()
                .filter(overbooking -> !overbooking.date().isBefore(businessDate))
                .sorted(Comparator.comparing(OverbookingCase::date).thenComparing(OverbookingCase::roomTypeCode))
                .toList();
        boolean isNightAuditRunning = nightAuditGuard.isRunning();

        return new FrontDeskSummaryResponse(
                businessDate,
                occupancy(inHouse, coverages, businessDate),
                new TabCount(arrivals.size(), count(arrivals, CONFIRMED)),
                new TabCount(departures.size(), count(departures, IN_HOUSE)),
                inHouse.size(),
                (int) departures.stream()
                        .filter(reservation -> IN_HOUSE.equals(reservation.status()))
                        .filter(reservation -> StayTimes.lateMinutes(reservation.checkOutDate(),
                                setting.checkOutTime(), now) > 0)
                        .count(),
                // 숙박 기간에 유효 배정이 하나도 없는 체크인 전 도착. "오늘 도착 자동 배정 N"
                (int) arrivals.stream()
                        .filter(reservation -> CONFIRMED.equals(reservation.status()))
                        .filter(reservation -> !coverages.containsKey(reservation.reservationId()))
                        .count(),
                openCases.size(),
                aiProposalRepository.countProposedRoomAssign(businessDate),
                bands(openCases),
                !isNightAuditRunning && isBusinessDateBehind(businessDate, setting.nightAuditTime(), now),
                isNightAuditRunning);
    }

    // 영업일 < (서울 현재 일시 − 마감 시각)의 날짜. 마감 시각 02:00이면 12/5 02:00부터 12/4가 밀림
    public static boolean isBusinessDateBehind(LocalDate businessDate, LocalTime nightAuditTime, OffsetDateTime now) {
        LocalDate auditDay = now.atZoneSameInstant(StayTimes.SEOUL)
                .minusHours(nightAuditTime.getHour())
                .minusMinutes(nightAuditTime.getMinute())
                .toLocalDate();
        return businessDate.isBefore(auditDay);
    }

    // 점유: 영업일 밤 유효 배정의 예약이 IN_HOUSE인 호실. 판매 가능: 사용 중 − 영업일에 고장
    private Occupancy occupancy(List<ReservationView> inHouse, Map<Long, AssignmentCoverage> coverages,
            LocalDate businessDate) {
        int occupied = (int) inHouse.stream()
                .map(reservation -> coverages.get(reservation.reservationId()))
                .filter(Objects::nonNull)
                .flatMap(coverage -> coverage.on(businessDate).stream())
                .map(RoomAssignment::getRoomId)
                .distinct()
                .count();
        Set<Long> outOfOrderRoomIds = roomOutOfOrderRepository.findOverlapping(businessDate, businessDate).stream()
                .map(RoomOutOfOrder::getRoomId)
                .collect(Collectors.toSet());
        int outOfOrderActive = (int) roomRepository.findAllById(outOfOrderRoomIds).stream()
                .filter(Room::isActive)
                .count();
        int available = (int) roomRepository.countByActiveTrue() - outOfOrderActive;
        BigDecimal rate = available <= 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(occupied).divide(BigDecimal.valueOf(available), 4, RoundingMode.HALF_UP);
        return new Occupancy(occupied, available, rate);
    }

    // 경고 띠: OPEN 건마다 한 줄, 숙박일 순. 판매·실제 객실 수는 계약 ③, 미배정 손님은 계약 ⑭ findStaying
    private List<OverbookingBand> bands(List<OverbookingCase> openCases) {
        if (openCases.isEmpty()) {
            return List.of();
        }
        Map<String, Long> roomTypeIds = roomTypeQueryContract.findRoomTypes().stream()
                .collect(Collectors.toMap(RoomTypeItem::code, RoomTypeItem::id));
        Map<LocalDate, List<ReservationView>> staying = new HashMap<>();
        openCases.stream().map(OverbookingCase::date).distinct()
                .forEach(date -> staying.put(date, reservationQueryContract.findStaying(date, date).stream()
                        .filter(reservation -> CONFIRMED.equals(reservation.status()))
                        .toList()));
        List<ReservationView> confirmed = staying.values().stream().flatMap(List::stream).toList();
        Map<Long, AssignmentCoverage> coverages = coverages(confirmed.stream()
                .map(ReservationView::reservationId).distinct().toList());
        Map<Long, String> guestNames = guestRepository.findAllById(confirmed.stream()
                        .map(ReservationView::guestId).distinct().toList()).stream()
                .collect(Collectors.toMap(Guest::getId,
                        guest -> GuestNames.displayName(guest.getNameKo(), guest.getNameEn())));

        return openCases.stream()
                .map(overbooking -> {
                    Long roomTypeId = roomTypeIds.get(overbooking.roomTypeCode());
                    Optional<RoomCount> count = roomTypeId == null ? Optional.empty()
                            : roomCountContract.findCounts(roomTypeId, overbooking.date(), overbooking.date()).stream()
                                    .filter(roomCount -> roomCount.stayDate().equals(overbooking.date()))
                                    .findFirst();
                    List<UnassignedGuest> unassigned = staying.get(overbooking.date()).stream()
                            .filter(reservation -> Objects.equals(reservation.roomTypeId(), roomTypeId))
                            .filter(reservation -> Optional.ofNullable(coverages.get(reservation.reservationId()))
                                    .flatMap(coverage -> coverage.on(overbooking.date()))
                                    .isEmpty())
                            .map(reservation -> new UnassignedGuest(reservation.reservationId(),
                                    guestNames.get(reservation.guestId())))
                            .toList();
                    return new OverbookingBand(overbooking.caseId(), overbooking.date(), overbooking.roomTypeCode(),
                            overbooking.overCount(), count.map(RoomCount::soldCount).orElse(0),
                            count.map(roomCount -> roomCount.roomCount() - roomCount.outOfOrderCount()).orElse(0),
                            unassigned);
                })
                .toList();
    }

    private Map<Long, AssignmentCoverage> coverages(Collection<Long> reservationIds) {
        if (reservationIds.isEmpty()) {
            return Map.of();
        }
        return roomAssignmentRepository.findValidByReservationIds(reservationIds).stream()
                .collect(Collectors.groupingBy(RoomAssignment::getReservationId,
                        Collectors.collectingAndThen(Collectors.toList(), AssignmentCoverage::of)));
    }

    private static int count(List<ReservationView> reservations, String status) {
        return (int) reservations.stream().filter(reservation -> status.equals(reservation.status())).count();
    }
}
