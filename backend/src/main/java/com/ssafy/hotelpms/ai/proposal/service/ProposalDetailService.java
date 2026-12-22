package com.ssafy.hotelpms.ai.proposal.service;

import com.ssafy.hotelpms.ai.proposal.domain.AiProposal;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalKind;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalPayload;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalDetail;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalDetailResponse;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalDetailResponse.BatchItem;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalDetailResponse.Candidate;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalDetailResponse.Checks;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalDetailResponse.Cleaning;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalDetailResponse.Overlap;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalItem;
import com.ssafy.hotelpms.ai.proposal.repository.AiProposalRepository;
import com.ssafy.hotelpms.ai.proposal.repository.AiProposalRepository.ProposedRoom;
import com.ssafy.hotelpms.ai.proposal.service.ProposalViews.Parsed;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.guest.domain.Guest;
import com.ssafy.hotelpms.operations.guest.domain.GuestNames;
import com.ssafy.hotelpms.operations.guest.repository.GuestRepository;
import com.ssafy.hotelpms.operations.housekeeping.dto.HousekeepingProgress;
import com.ssafy.hotelpms.operations.housekeeping.service.HousekeepingQueue;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.domain.RoomOutOfOrder;
import com.ssafy.hotelpms.operations.room.repository.RoomOutOfOrderRepository;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
@RequiredArgsConstructor
public class ProposalDetailService {

    static final String TYPE = "TYPE";
    static final String DATES = "DATES";
    static final String OUT_OF_ORDER = "OUT_OF_ORDER";
    static final String CLEAN = "CLEAN";
    static final String READY = "READY";
    static final String AFTER_CLEANING = "AFTER_CLEANING";
    private static final int MAX_CANDIDATES = 3;

    private final ProposalExpiryService expiryService;
    private final AiProposalRepository aiProposalRepository;
    private final ProposalViews proposalViews;
    private final JsonMapper jsonMapper;
    private final ReservationQueryContract reservationQueryContract;
    private final RoomTypeQueryContract roomTypeQueryContract;
    private final RoomRepository roomRepository;
    private final RoomAssignmentRepository roomAssignmentRepository;
    private final RoomOutOfOrderRepository roomOutOfOrderRepository;
    private final HousekeepingQueue housekeepingQueue;
    private final GuestRepository guestRepository;
    private final HotelSettingService hotelSettingService;

    public ProposalDetailResponse findProposal(long proposalId) {
        expiryService.expireIfStale(proposalId);
        return read(proposalId);
    }

    private ProposalDetailResponse read(long proposalId) {
        AiProposal proposal = aiProposalRepository.findById(proposalId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        ProposalItem item = proposalViews.toItem(proposal);
        Parsed parsed = proposalViews.parse(proposal);
        boolean hasRooms = proposal.getKind() == ProposalKind.ROOM_ASSIGN
                || proposal.getKind() == ProposalKind.ROOM_MOVE;
        RoomContext context = hasRooms ? roomContext(proposal, parsed) : null;
        return new ProposalDetailResponse(item, json(proposal.getPayload()), json(proposal.getApprovedPayload()),
                editable(proposal.getKind()), context == null ? null : checks(proposal, context),
                context == null ? null : candidates(context), batch(proposal));
    }

    static String editable(ProposalKind kind) {
        return switch (kind) {
            case ROOM_ASSIGN, ROOM_MOVE -> "roomId";
            case HK_ASSIGN -> "assigneeId";
            case OUT_OF_ORDER -> null;
        };
    }

    private Checks checks(AiProposal proposal, RoomContext context) {
        Room room = context.rooms().get(context.targetRoomId());
        List<String> passed = new ArrayList<>();
        Cleaning cleaning = null;
        if (room != null) {
            if (context.fitsType(room)) {
                passed.add(TYPE);
            }
            if (!context.isTaken(room.getId())) {
                passed.add(DATES);
            }
            if (!context.isOutOfOrder(room.getId())) {
                passed.add(OUT_OF_ORDER);
            }
            boolean ready = ProposalViews.isReady(room.getHkStatus());
            if (ready && proposal.getKind() == ProposalKind.ROOM_MOVE) {
                passed.add(CLEAN);
            }
            if (!ready) {
                HousekeepingProgress progress = housekeepingQueue
                        .findOpenByRoom(hotelSettingService.get().currentBusinessDate()).get(room.getId());
                cleaning = new Cleaning(room.getRoomNo(), room.getHkStatus().name(),
                        progress == null ? null : progress.assigneeName(),
                        progress == null ? null : progress.queuePosition());
            }
        }
        return new Checks(passed, cleaning, overlaps(proposal, context));
    }

    private List<Overlap> overlaps(AiProposal proposal, RoomContext context) {
        Set<Long> roomIds = context.roomIds();
        List<ProposedRoom> others = aiProposalRepository.findProposedRooms().stream()
                .filter(other -> !other.getProposalId().equals(proposal.getId()))
                .filter(other -> other.getRoomId() != null && roomIds.contains(other.getRoomId()))
                .toList();
        Map<Long, String> guestNames = guestRepository.findAllById(others.stream()
                        .map(ProposedRoom::getGuestId).filter(Objects::nonNull).distinct().toList())
                .stream()
                .collect(Collectors.toMap(Guest::getId,
                        guest -> GuestNames.displayName(guest.getNameKo(), guest.getNameEn())));
        return others.stream()
                .map(other -> new Overlap(roomNo(context, other.getRoomId()), other.getProposalId(),
                        guestNames.get(other.getGuestId())))
                .toList();
    }

    private List<Candidate> candidates(RoomContext context) {
        Set<Long> leavingRoomIds = proposalViews.leavingRoomIds();
        return context.payloadRooms().stream()
                .limit(MAX_CANDIDATES)
                .filter(room -> room.longValue("roomId") != null)
                .map(candidate -> {
                    long roomId = candidate.longValue("roomId");
                    Room room = context.rooms().get(roomId);
                    Integer rank = candidate.intValue("rank");
                    return new Candidate(rank == null ? 0 : rank, roomId,
                            room == null ? candidate.text("roomNo") : room.getRoomNo(),
                            room == null ? candidate.text("roomTypeCode") : context.typeCode(room),
                            candidate.texts("matched"),
                            room != null && ProposalViews.isReady(room.getHkStatus())
                                    && !leavingRoomIds.contains(roomId) ? READY : AFTER_CLEANING,
                            room != null && room.isActive() && !context.isTaken(roomId)
                                    && !context.isOutOfOrder(roomId));
                })
                .toList();
    }

    private List<BatchItem> batch(AiProposal proposal) {
        if (proposal.getKind() != ProposalKind.OUT_OF_ORDER && proposal.getKind() != ProposalKind.ROOM_MOVE) {
            return List.of();
        }
        List<AiProposal> members = aiProposalRepository.findByBatchIdOrderByIdAsc(proposal.getBatchId()).stream()
                .filter(member -> !member.getId().equals(proposal.getId()))
                .toList();
        return proposalViews.toItems(members).stream()
                .map(member -> new BatchItem(member.id(), member.kind(), member.status(), title(member)))
                .toList();
    }

    static String title(ProposalItem item) {
        return switch (item.detail()) {
            case ProposalDetail.RoomAssign d -> d.reservationNo() + " 객실 배정";
            case ProposalDetail.HkAssign d -> d.roomNo() + "호 청소 배정";
            case ProposalDetail.OutOfOrder d -> d.roomNo() + "호 고장 처리";
            case ProposalDetail.RoomMove d ->
                    d.reservationNo() + " 객실 변경(" + d.fromRoomNo() + " → " + d.roomNo() + ")";
        };
    }

    private RoomContext roomContext(AiProposal proposal, Parsed parsed) {
        ProposalPayload payload = parsed.payload();
        long reservationId = proposal.getTargetId();
        ReservationView reservation = reservationQueryContract.findReservations(List.of(reservationId)).stream()
                .findFirst().orElse(null);
        LocalDate start = proposal.getKind() == ProposalKind.ROOM_MOVE
                ? payload.date("moveDate")
                : reservation != null ? reservation.checkInDate() : payload.date("checkInDate");
        LocalDate end = reservation != null ? reservation.checkOutDate() : payload.date("checkOutDate");
        List<ProposalPayload> payloadRooms = payload.list("rooms");
        Long approvedRoomId = parsed.approved().longValue("roomId");
        Long firstRoomId = payloadRooms.isEmpty() ? null : payloadRooms.getFirst().longValue("roomId");
        Long targetRoomId = approvedRoomId != null ? approvedRoomId : firstRoomId;

        Set<Long> roomIds = new HashSet<>();
        payloadRooms.stream().limit(MAX_CANDIDATES).map(room -> room.longValue("roomId"))
                .filter(Objects::nonNull).forEach(roomIds::add);
        if (targetRoomId != null) {
            roomIds.add(targetRoomId);
        }
        Map<Long, Room> rooms = roomRepository.findAllById(roomIds).stream()
                .collect(Collectors.toMap(Room::getId, Function.identity()));
        Set<Long> taken = start == null || end == null ? Set.of()
                : roomAssignmentRepository.findValidOverlapping(start, end).stream()
                        .filter(assignment -> assignment.getReservationId() != reservationId)
                        .map(RoomAssignment::getRoomId)
                        .collect(Collectors.toSet());
        Set<Long> outOfOrder = start == null || end == null ? Set.of()
                : roomOutOfOrderRepository.findOverlapping(start, end.minusDays(1)).stream()
                        .map(RoomOutOfOrder::getRoomId)
                        .collect(Collectors.toSet());
        Map<Long, RoomTypeItem> roomTypes = roomTypeQueryContract.findRoomTypes().stream()
                .collect(Collectors.toMap(RoomTypeItem::id, Function.identity()));
        return new RoomContext(reservation, payloadRooms, targetRoomId, roomIds, rooms, taken, outOfOrder,
                roomTypes);
    }

    private static String roomNo(RoomContext context, Long roomId) {
        Room room = context.rooms().get(roomId);
        return room == null ? null : room.getRoomNo();
    }

    private JsonNode json(String value) {
        return value == null ? null : jsonMapper.readTree(value);
    }

    record RoomContext(
            ReservationView reservation,
            List<ProposalPayload> payloadRooms,
            Long targetRoomId,
            Set<Long> roomIds,
            Map<Long, Room> rooms,
            Set<Long> taken,
            Set<Long> outOfOrder,
            Map<Long, RoomTypeItem> roomTypes) {

        boolean isTaken(long roomId) {
            return taken.contains(roomId);
        }

        boolean isOutOfOrder(long roomId) {
            return outOfOrder.contains(roomId);
        }

        String typeCode(Room room) {
            RoomTypeItem type = roomTypes.get(room.getRoomTypeId());
            return type == null ? null : type.code();
        }

        boolean fitsType(Room room) {
            if (reservation == null) {
                return false;
            }
            RoomTypeItem roomType = roomTypes.get(room.getRoomTypeId());
            RoomTypeItem bookedType = roomTypes.get(reservation.bookedRoomTypeId());
            return roomType != null && bookedType != null && roomType.rank() >= bookedType.rank()
                    && reservation.adults() + reservation.children() <= roomType.maxOccupancy();
        }
    }
}
