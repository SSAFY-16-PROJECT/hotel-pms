package com.ssafy.hotelpms.operations.frontdesk.service;

import com.ssafy.hotelpms.common.privacy.PersonalInfoMasker;
import com.ssafy.hotelpms.common.setting.dto.HotelSettingResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.contract.query.SalesQueryContract;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.OverbookingCase;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.GuestStayCount;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.assignment.domain.AssignmentCoverage;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.folio.dto.FolioBalance;
import com.ssafy.hotelpms.operations.folio.service.FolioQueryService;
import com.ssafy.hotelpms.operations.frontdesk.domain.Stay;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import com.ssafy.hotelpms.operations.frontdesk.dto.ArrivalItem;
import com.ssafy.hotelpms.operations.frontdesk.dto.ArrivalItem.ArrivalRoom;
import com.ssafy.hotelpms.operations.frontdesk.dto.ArrivalItem.SuggestedRoom;
import com.ssafy.hotelpms.operations.frontdesk.dto.DepartureItem;
import com.ssafy.hotelpms.operations.frontdesk.dto.InHouseItem;
import com.ssafy.hotelpms.operations.frontdesk.repository.StayRepository;
import com.ssafy.hotelpms.operations.guest.domain.Guest;
import com.ssafy.hotelpms.operations.guest.domain.GuestNames;
import com.ssafy.hotelpms.operations.guest.repository.GuestRepository;
import com.ssafy.hotelpms.operations.housekeeping.dto.HousekeepingProgress;
import com.ssafy.hotelpms.operations.housekeeping.service.HousekeepingQueue;
import com.ssafy.hotelpms.operations.room.domain.HkStatus;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.domain.RoomOutOfOrder;
import com.ssafy.hotelpms.operations.room.repository.RoomOutOfOrderRepository;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// FRT-01 목록(OP-02~04). 읽기 전용, 버튼 조건의 최종 판단은 OP-07~09가 다시 함
@Service
@RequiredArgsConstructor
public class FrontDeskQueryService {

    private static final String CONFIRMED = "CONFIRMED";
    private static final String IN_HOUSE = "IN_HOUSE";
    private static final String CHECKED_OUT = "CHECKED_OUT";

    // 호실 번호 순: 층 → 호실 번호, 호실 없으면 맨 아래
    private static final Comparator<Room> ROOM_ORDER = Comparator.nullsLast(
            Comparator.comparing(Room::getFloor).thenComparing(Room::getRoomNo));

    // 체크인 전: 도착 일시 순(미정은 맨 아래), 이어서 체크인 완료: 체크인 시각 순
    private static final Comparator<ArrivalItem> ARRIVAL_ORDER = Comparator
            .comparing((ArrivalItem item) -> !CONFIRMED.equals(item.status()))
            .thenComparing((ArrivalItem item) -> CONFIRMED.equals(item.status()) ? item.arrivalAt()
                    : item.checkedInAt(), Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(ArrivalItem::reservationNo);

    // 추천 호실은 도착이 이른 예약부터 고름
    private static final Comparator<ReservationView> SUGGESTION_ORDER = Comparator
            .comparing((ReservationView reservation) -> !CONFIRMED.equals(reservation.status()))
            .thenComparing((ReservationView reservation) -> StayTimes.arrivalAt(reservation.checkInDate(),
                    reservation.eta()), Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(ReservationView::reservationNo);

    private final ReservationQueryContract reservationQueryContract;
    private final RoomTypeQueryContract roomTypeQueryContract;
    private final SalesQueryContract salesQueryContract;
    private final GuestRepository guestRepository;
    private final RoomRepository roomRepository;
    private final RoomAssignmentRepository roomAssignmentRepository;
    private final RoomOutOfOrderRepository roomOutOfOrderRepository;
    private final StayRepository stayRepository;
    private final HousekeepingQueue housekeepingQueue;
    private final FolioQueryService folioQueryService;
    private final HotelSettingService hotelSettingService;

    // OP-02: 체크인일 = 영업일인 CONFIRMED·IN_HOUSE
    @Transactional(readOnly = true)
    public List<ArrivalItem> findArrivals() {
        LocalDate businessDate = hotelSettingService.get().currentBusinessDate();
        List<ReservationView> reservations = arrivalsOf(reservationQueryContract.findFrontDesk(businessDate),
                businessDate);
        if (reservations.isEmpty()) {
            return List.of();
        }
        List<Long> reservationIds = reservations.stream().map(ReservationView::reservationId).toList();
        Map<Long, AssignmentCoverage> coverages = coverages(reservationIds);
        Map<Long, Room> rooms = roomsOf(coverages.values());
        ArrivalContext context = new ArrivalContext(
                businessDate,
                guests(reservations),
                visitCounts(reservations),
                roomTypes(),
                coverages,
                rooms,
                Set.copyOf(roomAssignmentRepository.findRoomIdsWithGuestLeaving(businessDate)),
                housekeepingQueue.findOpenByRoom(businessDate),
                salesQueryContract.findOpenOverbookings(),
                stays(reservationIds));
        FreeRooms freeRooms = new FreeRooms(context, reservations);
        return reservations.stream()
                .sorted(SUGGESTION_ORDER)
                .map(reservation -> arrivalOf(reservation, context, freeRooms))
                .sorted(ARRIVAL_ORDER)
                .toList();
    }

    static List<ReservationView> arrivalsOf(List<ReservationView> frontDesk, LocalDate businessDate) {
        return frontDesk.stream()
                .filter(reservation -> reservation.checkInDate().equals(businessDate))
                .filter(reservation -> CONFIRMED.equals(reservation.status())
                        || IN_HOUSE.equals(reservation.status()))
                .toList();
    }

    // OP-03: 체크아웃일 = 영업일인 IN_HOUSE·CHECKED_OUT(조기 퇴실 포함)
    // IN_HOUSE는 호실 번호 순, 이어서 CHECKED_OUT은 체크아웃 시각 순
    @Transactional(readOnly = true)
    public List<DepartureItem> findDepartures() {
        HotelSettingResponse setting = hotelSettingService.get();
        LocalDate businessDate = setting.currentBusinessDate();
        List<ReservationView> reservations = departuresOf(reservationQueryContract.findFrontDesk(businessDate),
                businessDate);
        if (reservations.isEmpty()) {
            return List.of();
        }
        List<Long> reservationIds = reservations.stream().map(ReservationView::reservationId).toList();
        Map<Long, AssignmentCoverage> coverages = coverages(reservationIds);
        Map<Long, Room> rooms = roomsOf(coverages.values());
        Map<Long, Guest> guests = guests(reservations);
        Map<Long, RoomTypeItem> roomTypes = roomTypes();
        Map<Long, FolioBalance> balances = folioQueryService.findBalances(reservations);
        Map<Long, Stay> stays = stays(reservationIds);
        OffsetDateTime now = StayTimes.now();

        Comparator<Row<DepartureItem>> order = Comparator
                .comparing((Row<DepartureItem> row) -> !IN_HOUSE.equals(row.item().status()))
                .thenComparing(Row::roomOrder, ROOM_ORDER)
                .thenComparing(row -> row.item().checkedOutAt(), Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(row -> row.item().reservationNo());
        return reservations.stream()
                .map(reservation -> {
                    // 마지막 유효 배정 호실
                    Room room = Optional.ofNullable(coverages.get(reservation.reservationId()))
                            .flatMap(AssignmentCoverage::last)
                            .map(assignment -> rooms.get(assignment.getRoomId()))
                            .orElse(null);
                    boolean isInHouse = IN_HOUSE.equals(reservation.status());
                    Guest guest = guests.get(reservation.guestId());
                    Optional<FolioBalance> balance = Optional.ofNullable(balances.get(reservation.reservationId()));
                    Stay stay = stays.get(reservation.reservationId());
                    DepartureItem item = new DepartureItem(reservation.reservationId(), reservation.reservationNo(),
                            reservation.status(), reservation.source(), reservation.guestId(), nameOf(guest),
                            phoneOf(guest), room == null ? null : room.getRoomNo(),
                            codeOf(roomTypes, reservation.roomTypeId()), reservation.checkInDate(),
                            reservation.checkOutDate(), nights(reservation),
                            balance.map(FolioBalance::folioId).orElse(null),
                            balance.map(FolioBalance::balance).orElse(0L),
                            isInHouse ? StayTimes.lateMinutes(reservation.checkOutDate(), setting.checkOutTime(), now)
                                    : 0,
                            !isInHouse && stay != null ? stay.getCheckedOutAt() : null);
                    return new Row<>(item, isInHouse ? room : null);
                })
                .sorted(order)
                .map(Row::item)
                .toList();
    }

    // OP-04: IN_HOUSE 전부, 호실 번호 순
    @Transactional(readOnly = true)
    public List<InHouseItem> findInHouse() {
        LocalDate businessDate = hotelSettingService.get().currentBusinessDate();
        List<ReservationView> reservations = inHouseOf(reservationQueryContract.findFrontDesk(businessDate));
        if (reservations.isEmpty()) {
            return List.of();
        }
        List<Long> reservationIds = reservations.stream().map(ReservationView::reservationId).toList();
        Map<Long, AssignmentCoverage> coverages = coverages(reservationIds);
        Map<Long, Room> rooms = roomsOf(coverages.values());
        Map<Long, Guest> guests = guests(reservations);
        Map<Long, RoomTypeItem> roomTypes = roomTypes();
        Map<Long, FolioBalance> balances = folioQueryService.findBalances(reservations);

        return reservations.stream()
                .map(reservation -> {
                    Room room = Optional.ofNullable(coverages.get(reservation.reservationId()))
                            .flatMap(coverage -> stayingRoom(coverage, reservation, businessDate))
                            .map(assignment -> rooms.get(assignment.getRoomId()))
                            .orElse(null);
                    Guest guest = guests.get(reservation.guestId());
                    Optional<FolioBalance> balance = Optional.ofNullable(balances.get(reservation.reservationId()));
                    InHouseItem item = new InHouseItem(reservation.reservationId(), reservation.reservationNo(),
                            reservation.source(), reservation.guestId(), nameOf(guest), phoneOf(guest),
                            room == null ? null : room.getId(), room == null ? null : room.getRoomNo(),
                            codeOf(roomTypes, reservation.roomTypeId()), reservation.checkInDate(),
                            reservation.checkOutDate(),
                            (int) Math.max(ChronoUnit.DAYS.between(businessDate, reservation.checkOutDate()), 0),
                            balance.map(FolioBalance::folioId).orElse(null),
                            balance.map(FolioBalance::balance).orElse(0L),
                            balance.map(FolioBalance::amountDue).orElse(0L),
                            room == null ? null : room.getHkStatus().name(),
                            room == null ? null : isClean(room) ? "OC" : "OD");
                    return new Row<>(item, room);
                })
                .sorted(Comparator.comparing((Row<InHouseItem> row) -> row.roomOrder(), ROOM_ORDER)
                        .thenComparing(row -> row.item().reservationNo()))
                .map(Row::item)
                .toList();
    }

    static List<ReservationView> departuresOf(List<ReservationView> frontDesk, LocalDate businessDate) {
        return frontDesk.stream()
                .filter(reservation -> reservation.checkOutDate().equals(businessDate))
                .filter(reservation -> IN_HOUSE.equals(reservation.status())
                        || CHECKED_OUT.equals(reservation.status()))
                .toList();
    }

    static List<ReservationView> inHouseOf(List<ReservationView> frontDesk) {
        return frontDesk.stream().filter(reservation -> IN_HOUSE.equals(reservation.status())).toList();
    }

    // 영업일 밤의 호실. 퇴실일이면 마지막 밤 호실(OP-05와 같은 기준)
    private static Optional<RoomAssignment> stayingRoom(AssignmentCoverage coverage, ReservationView reservation,
            LocalDate businessDate) {
        LocalDate lastNight = reservation.checkOutDate().minusDays(1);
        return coverage.on(businessDate.isAfter(lastNight) ? lastNight : businessDate);
    }

    private ArrivalItem arrivalOf(ReservationView reservation, ArrivalContext context, FreeRooms freeRooms) {
        boolean isConfirmed = CONFIRMED.equals(reservation.status());
        Guest guest = context.guests().get(reservation.guestId());
        String nameKo = guest == null ? null : guest.getNameKo();
        String nameEn = guest == null ? null : guest.getNameEn();
        // 이름 확인 필요: 체크인 전 예약만(FR-B2-05, D-30)
        boolean isNameCheckNeeded = isConfirmed && guest != null
                && !GuestNames.isSameName(reservation.bookedGuestName(), nameKo, nameEn);
        OffsetDateTime arrivalAt = StayTimes.arrivalAt(reservation.checkInDate(), reservation.eta());

        // 호실: 체크인일 밤의 유효 배정
        Room room = Optional.ofNullable(context.coverages().get(reservation.reservationId()))
                .flatMap(coverage -> coverage.on(reservation.checkInDate()))
                .map(assignment -> context.rooms().get(assignment.getRoomId()))
                .orElse(null);
        ArrivalRoom arrivalRoom = room == null ? null : roomOf(room, context);
        SuggestedRoom suggestedRoom = isConfirmed && arrivalRoom != null
                && needsOtherRoom(arrivalRoom, arrivalAt)
                ? freeRooms.pick(room, reservation).orElse(null)
                : null;
        Optional<OverbookingCase> overbooking = room == null
                ? overbookingOf(reservation, context)
                : Optional.empty();

        Stay stay = context.stays().get(reservation.reservationId());
        boolean isInHouse = IN_HOUSE.equals(reservation.status());
        return new ArrivalItem(reservation.reservationId(), reservation.reservationNo(), reservation.status(),
                reservation.source(), reservation.otaReservationNo(), reservation.eta(), arrivalAt,
                reservation.guestId(), GuestNames.displayName(nameKo, nameEn), reservation.bookedGuestName(),
                isNameCheckNeeded, guest == null ? null : PersonalInfoMasker.maskPhone(guest.getPhone()),
                reservation.adults(), reservation.children(),
                context.visitCounts().getOrDefault(reservation.guestId(), 0),
                codeOf(context.roomTypes(), reservation.roomTypeId()),
                codeOf(context.roomTypes(), reservation.bookedRoomTypeId()), reservation.specialRequest(),
                arrivalRoom, suggestedRoom, overbooking.isPresent(),
                overbooking.map(OverbookingCase::caseId).orElse(null),
                isInHouse && stay != null ? stay.getCheckedInAt() : null,
                isInHouse && stay != null ? stay.isEarlyCheckIn() : null);
    }

    private static ArrivalRoom roomOf(Room room, ArrivalContext context) {
        boolean isPreviousGuestStaying = context.leavingRoomIds().contains(room.getId());
        return new ArrivalRoom(room.getId(), room.getRoomNo(), room.getHkStatus().name(),
                isClean(room) && !isPreviousGuestStaying, isPreviousGuestStaying,
                context.housekeeping().get(room.getId()));
    }

    // "204로 변경": 배정 호실이 청소 필요·중이고, 완료 예상이 없거나 도착 일시보다 늦음. 도착 미정이면 판단하지 않음
    private static boolean needsOtherRoom(ArrivalRoom room, OffsetDateTime arrivalAt) {
        if (!HkStatus.DIRTY.name().equals(room.hkStatus()) && !HkStatus.CLEANING.name().equals(room.hkStatus())) {
            return false;
        }
        OffsetDateTime expectedDoneAt = Optional.ofNullable(room.housekeeping())
                .map(HousekeepingProgress::expectedDoneAt)
                .orElse(null);
        if (expectedDoneAt == null) {
            return true;
        }
        return arrivalAt != null && expectedDoneAt.isAfter(arrivalAt);
    }

    // 미배정이고 머무는 날짜·타입에 OPEN 오버부킹 건(FR-A8-04). 여러 건이면 가장 이른 날짜
    private static Optional<OverbookingCase> overbookingOf(ReservationView reservation, ArrivalContext context) {
        String roomTypeCode = codeOf(context.roomTypes(), reservation.roomTypeId());
        return context.openOverbookings().stream()
                .filter(overbooking -> Objects.equals(overbooking.roomTypeCode(), roomTypeCode))
                .filter(overbooking -> !overbooking.date().isBefore(reservation.checkInDate())
                        && overbooking.date().isBefore(reservation.checkOutDate()))
                .min(Comparator.comparing(OverbookingCase::date));
    }

    private Map<Long, AssignmentCoverage> coverages(Collection<Long> reservationIds) {
        return roomAssignmentRepository.findValidByReservationIds(reservationIds).stream()
                .collect(Collectors.groupingBy(RoomAssignment::getReservationId,
                        Collectors.collectingAndThen(Collectors.toList(), AssignmentCoverage::of)));
    }

    private Map<Long, Room> roomsOf(Collection<AssignmentCoverage> coverages) {
        List<Long> roomIds = coverages.stream()
                .flatMap(coverage -> coverage.assignments().stream())
                .map(RoomAssignment::getRoomId)
                .distinct()
                .toList();
        return roomRepository.findAllById(roomIds).stream()
                .collect(Collectors.toMap(Room::getId, Function.identity()));
    }

    private Map<Long, Stay> stays(Collection<Long> reservationIds) {
        return stayRepository.findAllById(reservationIds).stream()
                .collect(Collectors.toMap(Stay::getReservationId, Function.identity()));
    }

    private Map<Long, Guest> guests(List<ReservationView> reservations) {
        return guestRepository.findAllById(reservations.stream().map(ReservationView::guestId).distinct().toList())
                .stream()
                .collect(Collectors.toMap(Guest::getId, Function.identity()));
    }

    // 재방문: 그 게스트의 CHECKED_OUT 예약 수
    private Map<Long, Integer> visitCounts(List<ReservationView> reservations) {
        return reservationQueryContract.countStays(reservations.stream().map(ReservationView::guestId).distinct()
                        .toList()).stream()
                .collect(Collectors.toMap(GuestStayCount::guestId, GuestStayCount::checkedOutCount));
    }

    private Map<Long, RoomTypeItem> roomTypes() {
        return roomTypeQueryContract.findRoomTypes().stream()
                .collect(Collectors.toMap(RoomTypeItem::id, Function.identity()));
    }

    private static String nameOf(Guest guest) {
        return guest == null ? null : GuestNames.displayName(guest.getNameKo(), guest.getNameEn());
    }

    // 가린 연락처(0.5). 뒤 4자리는 보임
    private static String phoneOf(Guest guest) {
        return guest == null ? null : PersonalInfoMasker.maskPhone(guest.getPhone());
    }

    private static int nights(ReservationView reservation) {
        return (int) ChronoUnit.DAYS.between(reservation.checkInDate(), reservation.checkOutDate());
    }

    private static boolean isClean(Room room) {
        return room.getHkStatus() == HkStatus.CLEAN || room.getHkStatus() == HkStatus.INSPECTED;
    }

    private static String codeOf(Map<Long, RoomTypeItem> roomTypes, long roomTypeId) {
        RoomTypeItem type = roomTypes.get(roomTypeId);
        return type == null ? null : type.code();
    }

    // 정렬용: 행과 그 행의 호실
    private record Row<T>(T item, Room roomOrder) {
    }

    private record ArrivalContext(
            LocalDate businessDate,
            Map<Long, Guest> guests,
            Map<Long, Integer> visitCounts,
            Map<Long, RoomTypeItem> roomTypes,
            Map<Long, AssignmentCoverage> coverages,
            Map<Long, Room> rooms,
            Set<Long> leavingRoomIds,
            Map<Long, HousekeepingProgress> housekeeping,
            List<OverbookingCase> openOverbookings,
            Map<Long, Stay> stays) {
    }

    // 추천 호실: 같은 타입, 사용 중, 준비됨(CLEAN·INSPECTED, 이전 손님 없음), 숙박 기간에 고장·다른 배정 없음
    // 층·호실 번호가 가장 낮은 호실. 한 호실을 두 행에 추천하지 않음
    private final class FreeRooms {

        private final ArrivalContext context;
        private final LocalDate fromDate;
        private final LocalDate toDate;
        private final Set<Long> suggested = new HashSet<>();
        private List<Room> activeRooms;
        private List<RoomAssignment> assignments;
        private List<RoomOutOfOrder> outOfOrders;

        private FreeRooms(ArrivalContext context, List<ReservationView> reservations) {
            this.context = context;
            this.fromDate = context.businessDate();
            this.toDate = reservations.stream().map(ReservationView::checkOutDate)
                    .max(Comparator.naturalOrder()).orElse(fromDate.plusDays(1));
        }

        Optional<SuggestedRoom> pick(Room current, ReservationView reservation) {
            load();
            Optional<Room> picked = activeRooms.stream()
                    .filter(room -> room.getRoomTypeId() == current.getRoomTypeId())
                    .filter(room -> !room.getId().equals(current.getId()) && !suggested.contains(room.getId()))
                    .filter(FrontDeskQueryService::isClean)
                    .filter(room -> !context.leavingRoomIds().contains(room.getId()))
                    .filter(room -> isFree(room, reservation))
                    .min(Comparator.comparing(Room::getFloor).thenComparing(Room::getRoomNo));
            picked.ifPresent(room -> suggested.add(room.getId()));
            return picked.map(room -> new SuggestedRoom(room.getId(), room.getRoomNo()));
        }

        // 배정은 끝 날짜 제외, 고장은 포함
        private boolean isFree(Room room, ReservationView reservation) {
            LocalDate checkIn = reservation.checkInDate();
            LocalDate checkOut = reservation.checkOutDate();
            boolean isTaken = assignments.stream()
                    .anyMatch(assignment -> assignment.getRoomId() == room.getId()
                            && assignment.getReservationId() != reservation.reservationId()
                            && assignment.getStartDate().isBefore(checkOut)
                            && assignment.getEndDate().isAfter(checkIn));
            boolean isOutOfOrder = outOfOrders.stream()
                    .anyMatch(outOfOrder -> outOfOrder.getRoomId() == room.getId()
                            && !outOfOrder.getStartDate().isAfter(checkOut.minusDays(1))
                            && !outOfOrder.getEndDate().isBefore(checkIn));
            return !isTaken && !isOutOfOrder;
        }

        private void load() {
            if (activeRooms != null) {
                return;
            }
            activeRooms = roomRepository.findByRoomTypeIdInAndActiveTrue(context.roomTypes().keySet());
            assignments = roomAssignmentRepository.findValidOverlapping(fromDate, toDate);
            outOfOrders = roomOutOfOrderRepository.findOverlapping(fromDate, toDate.minusDays(1));
        }
    }
}
