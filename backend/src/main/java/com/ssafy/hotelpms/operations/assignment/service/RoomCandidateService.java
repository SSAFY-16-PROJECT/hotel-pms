package com.ssafy.hotelpms.operations.assignment.service;

import com.ssafy.hotelpms.ai.proposal.repository.AiProposalRepository;
import com.ssafy.hotelpms.ai.proposal.repository.AiProposalRepository.ProposedRoom;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.RoomCount;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.assignment.domain.AssignmentCoverage;
import com.ssafy.hotelpms.operations.assignment.domain.CandidateMode;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import com.ssafy.hotelpms.operations.assignment.domain.UnavailableReason;
import com.ssafy.hotelpms.operations.assignment.dto.RoomCandidatesResponse;
import com.ssafy.hotelpms.operations.assignment.dto.RoomCandidatesResponse.CandidateReservation;
import com.ssafy.hotelpms.operations.assignment.dto.RoomCandidatesResponse.CandidateRoom;
import com.ssafy.hotelpms.operations.assignment.dto.RoomCandidatesResponse.ProposalRef;
import com.ssafy.hotelpms.operations.assignment.dto.RoomCandidatesResponse.SameTypeGroup;
import com.ssafy.hotelpms.operations.assignment.dto.RoomCandidatesResponse.UnavailableRoom;
import com.ssafy.hotelpms.operations.assignment.dto.RoomCandidatesResponse.UpperTypeGroup;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import com.ssafy.hotelpms.operations.housekeeping.dto.HousekeepingProgress;
import com.ssafy.hotelpms.operations.housekeeping.service.HousekeepingQueue;
import com.ssafy.hotelpms.operations.room.domain.HkStatus;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.domain.RoomOutOfOrder;
import com.ssafy.hotelpms.operations.room.repository.RoomOutOfOrderRepository;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import com.ssafy.hotelpms.sales.exception.SalesErrorCode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// OP-06: 화면용 값, 저장 때 OP-07이 다시 검사(BR-13)
@Service
@RequiredArgsConstructor
public class RoomCandidateService {

    private static final String CONFIRMED = "CONFIRMED";
    private static final String IN_HOUSE = "IN_HOUSE";

    private static final Comparator<CandidateRoom> CANDIDATE_ORDER = Comparator
            .comparing((CandidateRoom room) -> !room.ready())
            .thenComparing(CandidateRoom::floor)
            .thenComparing(CandidateRoom::roomNo);

    private final AssignmentLookups lookups;
    private final RoomCountContract roomCountContract;
    private final RoomRepository roomRepository;
    private final RoomAssignmentRepository roomAssignmentRepository;
    private final RoomOutOfOrderRepository roomOutOfOrderRepository;
    private final HousekeepingQueue housekeepingQueue;
    private final AiProposalRepository aiProposalRepository;
    private final HotelSettingService hotelSettingService;

    @Transactional(readOnly = true)
    public RoomCandidatesResponse findCandidates(long reservationId) {
        ReservationView reservation = lookups.reservation(reservationId);
        LocalDate businessDate = hotelSettingService.get().currentBusinessDate();
        CandidateMode mode;
        LocalDate fromDate;
        long sameTypeId;
        if (CONFIRMED.equals(reservation.status())) {
            mode = CandidateMode.ASSIGN;
            fromDate = reservation.checkInDate();
            sameTypeId = reservation.bookedRoomTypeId();
        } else if (IN_HOUSE.equals(reservation.status())) {
            if (!reservation.checkOutDate().isAfter(businessDate)) {
                throw new CustomException(OperationsErrorCode.NO_NIGHTS_TO_SHORTEN);
            }
            mode = CandidateMode.MOVE;
            fromDate = businessDate;
            sameTypeId = reservation.roomTypeId();
        } else {
            throw new CustomException(SalesErrorCode.INVALID_STATUS);
        }
        LocalDate toDate = reservation.checkOutDate();

        Map<Long, RoomTypeItem> roomTypes = lookups.roomTypes();
        Room currentRoom = currentRoom(reservationId, fromDate);
        Candidates candidates = new Candidates(reservationId, mode == CandidateMode.MOVE, fromDate, toDate,
                currentRoom == null ? null : currentRoom.getId(), businessDate);

        RoomTypeItem sameType = roomTypes.get(sameTypeId);
        SameTypeGroup sameTypeGroup = new SameTypeGroup(sameTypeId, sameType == null ? null : sameType.code(),
                sameType == null ? null : sameType.nameKo(), candidates.rooms(sameTypeId),
                candidates.unavailable(sameTypeId));

        Map<Long, String> guestNames = lookups.guestNames(List.of(reservation.guestId()));
        CandidateReservation candidateReservation = new CandidateReservation(reservation.reservationId(),
                reservation.reservationNo(), guestNames.get(reservation.guestId()),
                codeOf(roomTypes, reservation.roomTypeId()), codeOf(roomTypes, reservation.bookedRoomTypeId()),
                reservation.checkInDate(), toDate,
                (int) ChronoUnit.DAYS.between(reservation.checkInDate(), toDate), reservation.eta(),
                StayTimes.arrivalAt(reservation.checkInDate(), reservation.eta()), reservation.adults(),
                reservation.children(), reservation.specialRequest(),
                currentRoom == null ? null : currentRoom.getId(),
                currentRoom == null ? null : currentRoom.getRoomNo(), reservation.version());

        List<UpperTypeGroup> upperTypes = upperTypes(reservation, roomTypes, sameType, fromDate, toDate, candidates);
        return new RoomCandidatesResponse(mode, fromDate, toDate, candidateReservation, sameTypeGroup, upperTypes,
                sameTypeGroup.rooms().size(), upperTypes.stream().mapToInt(group -> group.rooms().size()).sum());
    }

    // 상위 타입: 순위가 더 크고 최대 인원이 예약 인원 이상(FR-B4-02, D-34)
    private List<UpperTypeGroup> upperTypes(ReservationView reservation, Map<Long, RoomTypeItem> roomTypes,
            RoomTypeItem baseType, LocalDate fromDate, LocalDate toDate, Candidates candidates) {
        int guests = reservation.adults() + reservation.children();
        return roomTypes.values().stream()
                .filter(type -> type.rank() > baseType.rank() && type.maxOccupancy() >= guests)
                .sorted(Comparator.comparingInt(RoomTypeItem::rank))
                .map(type -> {
                    int remaining = remaining(type.id(), fromDate, toDate);
                    // 이미 그 타입이면 재고를 차지하고 있어 남은 수를 보지 않음
                    boolean isSellable = remaining > 0 || type.id() == reservation.roomTypeId();
                    return new UpperTypeGroup(type.id(), type.code(), type.nameKo(), type.maxOccupancy(), remaining,
                            isSellable ? candidates.rooms(type.id()) : List.of(), candidates.unavailable(type.id()));
                })
                .toList();
    }

    // 기간 중 프론트 남은 수의 최솟값(BR-03). 재고 행이 없는 날은 0
    private int remaining(long roomTypeId, LocalDate fromDate, LocalDate toDate) {
        Map<LocalDate, Integer> byDate = roomCountContract.findCounts(roomTypeId, fromDate, toDate.minusDays(1))
                .stream()
                .collect(Collectors.toMap(RoomCount::stayDate,
                        count -> count.roomCount() - count.outOfOrderCount() - count.soldCount()));
        return Math.max(fromDate.datesUntil(toDate).mapToInt(date -> byDate.getOrDefault(date, 0)).min().orElse(0),
                0);
    }

    private Room currentRoom(long reservationId, LocalDate night) {
        return AssignmentCoverage.of(roomAssignmentRepository.findValidByReservationId(reservationId))
                .on(night)
                .flatMap(assignment -> roomRepository.findById(assignment.getRoomId()))
                .orElse(null);
    }

    private static String codeOf(Map<Long, RoomTypeItem> roomTypes, long roomTypeId) {
        RoomTypeItem type = roomTypes.get(roomTypeId);
        return type == null ? null : type.code();
    }

    // 사유는 하나: 다른 배정 → 고장 → 청소 미완료 순
    private final class Candidates {

        private final long reservationId;
        private final boolean isMove;
        private final Long currentRoomId;
        private final Map<Long, RoomAssignment> blockingAssignments;
        private final Map<Long, RoomOutOfOrder> outOfOrders;
        private final Map<Long, ReservationView> blockingReservations;
        private final Map<Long, String> guestNames;
        private final Map<Long, HousekeepingProgress> housekeeping;
        private final List<ProposedRoom> proposals;
        private final Set<Long> leavingRoomIds;

        private Candidates(long reservationId, boolean isMove, LocalDate fromDate, LocalDate toDate,
                Long currentRoomId, LocalDate businessDate) {
            this.reservationId = reservationId;
            this.isMove = isMove;
            this.currentRoomId = currentRoomId;
            this.blockingAssignments = roomAssignmentRepository.findValidOverlapping(fromDate, toDate).stream()
                    .filter(assignment -> assignment.getReservationId() != reservationId)
                    .collect(Collectors.toMap(RoomAssignment::getRoomId, assignment -> assignment,
                            (first, second) -> first));
            // 배정은 끝 날짜 제외, 고장은 포함
            this.outOfOrders = roomOutOfOrderRepository.findOverlapping(fromDate, toDate.minusDays(1)).stream()
                    .collect(Collectors.toMap(RoomOutOfOrder::getRoomId, outOfOrder -> outOfOrder,
                            (first, second) -> first));
            this.blockingReservations = lookups.reservations(blockingAssignments.values().stream()
                    .map(RoomAssignment::getReservationId).distinct().toList());
            this.proposals = aiProposalRepository.findProposedRooms();
            this.guestNames = lookups.guestNames(Stream.concat(
                            blockingReservations.values().stream().map(ReservationView::guestId),
                            proposals.stream().map(ProposedRoom::getGuestId).filter(Objects::nonNull))
                    .distinct().toList());
            this.housekeeping = housekeepingQueue.findOpenByRoom(businessDate);
            this.leavingRoomIds = Set.copyOf(roomAssignmentRepository.findRoomIdsWithGuestLeaving(businessDate));
        }

        private List<Room> roomsOf(long roomTypeId) {
            return roomRepository.findByRoomTypeIdInAndActiveTrue(List.of(roomTypeId)).stream()
                    .filter(room -> !room.getId().equals(currentRoomId))
                    .toList();
        }

        List<CandidateRoom> rooms(long roomTypeId) {
            return roomsOf(roomTypeId).stream()
                    .filter(room -> unavailableReason(room) == null)
                    .map(this::candidateOf)
                    .sorted(CANDIDATE_ORDER)
                    .toList();
        }

        List<UnavailableRoom> unavailable(long roomTypeId) {
            return roomsOf(roomTypeId).stream()
                    .filter(room -> unavailableReason(room) != null)
                    .sorted(Comparator.comparing(Room::getFloor).thenComparing(Room::getRoomNo))
                    .map(this::unavailableOf)
                    .toList();
        }

        private UnavailableReason unavailableReason(Room room) {
            RoomAssignment assignment = blockingAssignments.get(room.getId());
            if (assignment != null) {
                ReservationView other = blockingReservations.get(assignment.getReservationId());
                return other != null && IN_HOUSE.equals(other.status())
                        ? UnavailableReason.IN_HOUSE : UnavailableReason.ASSIGNED;
            }
            if (outOfOrders.containsKey(room.getId())) {
                return UnavailableReason.OUT_OF_ORDER;
            }
            if (isMove && !isReady(room)) {
                return UnavailableReason.NOT_READY;
            }
            return null;
        }

        private CandidateRoom candidateOf(Room room) {
            List<ProposalRef> others = new ArrayList<>();
            boolean proposedForThis = false;
            for (ProposedRoom proposal : proposals) {
                if (!room.getId().equals(proposal.getRoomId())) {
                    continue;
                }
                if (proposal.getReservationId() == reservationId) {
                    proposedForThis = true;
                } else {
                    others.add(new ProposalRef(proposal.getProposalId(), proposal.getReservationId(),
                            guestNames.get(proposal.getGuestId())));
                }
            }
            return new CandidateRoom(room.getId(), room.getRoomNo(), room.getFloor(), room.getHkStatus().name(),
                    isReady(room), List.copyOf(room.getFeatures()), housekeeping.get(room.getId()),
                    proposedForThis, others);
        }

        private UnavailableRoom unavailableOf(Room room) {
            UnavailableReason reason = unavailableReason(room);
            RoomAssignment assignment = blockingAssignments.get(room.getId());
            ReservationView other = assignment == null ? null
                    : blockingReservations.get(assignment.getReservationId());
            RoomOutOfOrder outOfOrder = outOfOrders.get(room.getId());
            return new UnavailableRoom(room.getId(), room.getRoomNo(), reason,
                    other == null ? null : other.reservationNo(),
                    other == null ? null : guestNames.get(other.guestId()),
                    reason == UnavailableReason.OUT_OF_ORDER ? outOfOrder.getEndDate() : null,
                    reason == UnavailableReason.NOT_READY ? room.getHkStatus().name() : null);
        }

        private boolean isReady(Room room) {
            boolean isClean = room.getHkStatus() == HkStatus.CLEAN || room.getHkStatus() == HkStatus.INSPECTED;
            return isClean && !leavingRoomIds.contains(room.getId());
        }
    }
}
