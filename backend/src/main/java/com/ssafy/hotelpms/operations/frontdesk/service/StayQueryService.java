package com.ssafy.hotelpms.operations.frontdesk.service;

import com.ssafy.hotelpms.common.auth.domain.AppUser;
import com.ssafy.hotelpms.common.auth.repository.AppUserRepository;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.privacy.PersonalInfoMasker;
import com.ssafy.hotelpms.common.setting.dto.HotelSettingResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.assignment.domain.AssignmentCoverage;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.folio.service.FolioQueryService;
import com.ssafy.hotelpms.operations.frontdesk.domain.Stay;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import com.ssafy.hotelpms.operations.frontdesk.dto.ReservationStayResponse;
import com.ssafy.hotelpms.operations.frontdesk.dto.ReservationStayResponse.AssignmentHistory;
import com.ssafy.hotelpms.operations.frontdesk.dto.ReservationStayResponse.StayRecord;
import com.ssafy.hotelpms.operations.frontdesk.dto.ReservationStayResponse.StayReservation;
import com.ssafy.hotelpms.operations.frontdesk.dto.ReservationStayResponse.StayRoom;
import com.ssafy.hotelpms.operations.frontdesk.repository.StayRepository;
import com.ssafy.hotelpms.operations.guest.domain.Guest;
import com.ssafy.hotelpms.operations.guest.domain.GuestNames;
import com.ssafy.hotelpms.operations.guest.repository.GuestRepository;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTask;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskStatus;
import com.ssafy.hotelpms.operations.housekeeping.repository.HousekeepingTaskRepository;
import com.ssafy.hotelpms.operations.housekeeping.service.HousekeepingQueue;
import com.ssafy.hotelpms.operations.nightaudit.service.NightAuditGuard;
import com.ssafy.hotelpms.operations.room.domain.HkStatus;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// OP-05: 체크인·체크아웃 다이얼로그가 열 때 한 번에 읽는 값. 최종 판단은 OP-08·09가 다시 함
@Service
@RequiredArgsConstructor
public class StayQueryService {

    private static final String CONFIRMED = "CONFIRMED";
    private static final String IN_HOUSE = "IN_HOUSE";
    private static final String CHECKED_OUT = "CHECKED_OUT";

    private final ReservationQueryContract reservationQueryContract;
    private final RoomTypeQueryContract roomTypeQueryContract;
    private final GuestRepository guestRepository;
    private final RoomRepository roomRepository;
    private final RoomAssignmentRepository roomAssignmentRepository;
    private final StayRepository stayRepository;
    private final HousekeepingTaskRepository housekeepingTaskRepository;
    private final HousekeepingQueue housekeepingQueue;
    private final AppUserRepository appUserRepository;
    private final FolioQueryService folioQueryService;
    private final NightAuditGuard nightAuditGuard;
    private final HotelSettingService hotelSettingService;

    @Transactional(readOnly = true)
    public ReservationStayResponse findStay(long reservationId) {
        ReservationView reservation = reservationQueryContract.findReservations(List.of(reservationId)).stream()
                .findFirst()
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        HotelSettingResponse setting = hotelSettingService.get();
        LocalDate businessDate = setting.currentBusinessDate();
        Map<Long, RoomTypeItem> roomTypes = roomTypeQueryContract.findRoomTypes().stream()
                .collect(Collectors.toMap(RoomTypeItem::id, Function.identity()));

        List<RoomAssignment> history = roomAssignmentRepository.findByReservationIdOrderByAssignedAtAscIdAsc(
                reservationId);
        AssignmentCoverage coverage = AssignmentCoverage.of(history);
        Map<Long, Room> rooms = roomRepository.findAllById(history.stream()
                        .map(RoomAssignment::getRoomId).distinct().toList()).stream()
                .collect(Collectors.toMap(Room::getId, Function.identity()));
        Stay stay = stayRepository.findById(reservationId).orElse(null);
        Map<Long, String> userNames = userNames(history, stay);

        OffsetDateTime now = StayTimes.now();
        boolean isConfirmed = CONFIRMED.equals(reservation.status());
        boolean isInHouse = IN_HOUSE.equals(reservation.status());
        return new ReservationStayResponse(
                businessDate,
                reservationOf(reservation, roomTypes),
                currentRoom(reservation, coverage, businessDate).map(rooms::get)
                        .map(room -> roomOf(room, reservationId, roomTypes, businessDate))
                        .orElse(null),
                coverage.covers(reservation.checkInDate(), reservation.checkOutDate()),
                history.stream().map(assignment -> historyOf(assignment, rooms, roomTypes, userNames)).toList(),
                stay == null ? null : stayOf(stay, userNames),
                folioQueryService.findBrief(reservation),
                isConfirmed && StayTimes.isEarlyCheckIn(reservation.checkInDate(), setting.checkInTime(), now),
                isInHouse ? StayTimes.lateMinutes(reservation.checkOutDate(), setting.checkOutTime(), now) : 0,
                nightAuditGuard.isRunning());
    }

    // 지금 쓰는 호실: 도착 전은 체크인일 밤, 투숙 중은 영업일 밤(퇴실일이면 마지막 밤), 퇴실 뒤는 마지막 배정
    private static Optional<Long> currentRoom(ReservationView reservation, AssignmentCoverage coverage,
            LocalDate businessDate) {
        Optional<RoomAssignment> assignment = switch (reservation.status()) {
            case CONFIRMED -> coverage.on(reservation.checkInDate());
            case IN_HOUSE -> {
                LocalDate lastNight = reservation.checkOutDate().minusDays(1);
                yield coverage.on(businessDate.isAfter(lastNight) ? lastNight : businessDate);
            }
            case CHECKED_OUT -> coverage.last();
            default -> Optional.empty();
        };
        return assignment.map(RoomAssignment::getRoomId);
    }

    private StayReservation reservationOf(ReservationView reservation, Map<Long, RoomTypeItem> roomTypes) {
        Guest guest = guestRepository.findById(reservation.guestId()).orElse(null);
        String nameKo = guest == null ? null : guest.getNameKo();
        String nameEn = guest == null ? null : guest.getNameEn();
        RoomTypeItem roomType = roomTypes.get(reservation.roomTypeId());
        RoomTypeItem bookedType = roomTypes.get(reservation.bookedRoomTypeId());
        // 이름 확인 필요: 체크인 전 예약만(FR-B2-05)
        boolean isNameCheckNeeded = CONFIRMED.equals(reservation.status()) && guest != null
                && !GuestNames.isSameName(reservation.bookedGuestName(), nameKo, nameEn);
        return new StayReservation(reservation.reservationId(), reservation.reservationNo(), reservation.status(),
                reservation.source(), reservation.otaReservationNo(), reservation.version(), reservation.guestId(),
                GuestNames.displayName(nameKo, nameEn), nameKo, nameEn, reservation.bookedGuestName(),
                isNameCheckNeeded, guest == null ? null : PersonalInfoMasker.maskPhone(guest.getPhone()),
                roomType == null ? null : roomType.code(), roomType == null ? null : roomType.nameKo(),
                bookedType == null ? null : bookedType.code(),
                reservation.roomTypeId() != reservation.bookedRoomTypeId(), reservation.ratePlanCode(),
                reservation.cancelPolicy(), reservation.checkInDate(), reservation.checkOutDate(),
                (int) ChronoUnit.DAYS.between(reservation.checkInDate(), reservation.checkOutDate()),
                reservation.adults(), reservation.children(), reservation.eta(),
                StayTimes.arrivalAt(reservation.checkInDate(), reservation.eta()), reservation.specialRequest());
    }

    private StayRoom roomOf(Room room, long reservationId, Map<Long, RoomTypeItem> roomTypes,
            LocalDate businessDate) {
        boolean isPreviousGuestStaying = roomAssignmentRepository.isPreviousGuestStaying(room.getId(),
                reservationId, businessDate);
        boolean isClean = room.getHkStatus() == HkStatus.CLEAN || room.getHkStatus() == HkStatus.INSPECTED;
        Optional<HousekeepingTask> lastCleaned = housekeepingTaskRepository
                .findFirstByRoomIdAndStatusOrderByDoneAtDesc(room.getId(), HousekeepingTaskStatus.DONE);
        RoomTypeItem roomType = roomTypes.get(room.getRoomTypeId());
        return new StayRoom(room.getId(), room.getRoomNo(), roomType == null ? null : roomType.code(),
                room.getHkStatus().name(), isClean && !isPreviousGuestStaying, isPreviousGuestStaying,
                lastCleaned.map(HousekeepingTask::getDoneAt).orElse(null),
                lastCleaned.map(HousekeepingTask::getAssigneeId)
                        .flatMap(appUserRepository::findById).map(AppUser::getName).orElse(null),
                housekeepingQueue.findOpenByRoom(businessDate).get(room.getId()));
    }

    private static AssignmentHistory historyOf(RoomAssignment assignment, Map<Long, Room> rooms,
            Map<Long, RoomTypeItem> roomTypes, Map<Long, String> userNames) {
        Room room = rooms.get(assignment.getRoomId());
        RoomTypeItem roomType = room == null ? null : roomTypes.get(room.getRoomTypeId());
        return new AssignmentHistory(assignment.getId(), room == null ? null : room.getRoomNo(),
                roomType == null ? null : roomType.code(), assignment.getStartDate(), assignment.getEndDate(),
                assignment.getReleasedAt(), userNames.get(assignment.getAssignedBy()), assignment.getAssignedAt(),
                assignment.getAiProposalId());
    }

    private static StayRecord stayOf(Stay stay, Map<Long, String> userNames) {
        return new StayRecord(stay.getIdCheckedAt(), userNames.get(stay.getIdCheckedBy()), stay.getCheckedInAt(),
                stay.getCheckedOutAt(), stay.isEarlyCheckIn(), stay.isEarlyDeparture(), stay.getPenaltyWaived(),
                stay.getWaiveReason());
    }

    private Map<Long, String> userNames(List<RoomAssignment> history, Stay stay) {
        List<Long> userIds = Stream.concat(history.stream().map(RoomAssignment::getAssignedBy),
                        Stream.ofNullable(stay).map(Stay::getIdCheckedBy))
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        return appUserRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(AppUser::getId, AppUser::getName));
    }
}
