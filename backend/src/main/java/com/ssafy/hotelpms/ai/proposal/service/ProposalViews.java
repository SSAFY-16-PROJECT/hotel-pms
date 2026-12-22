package com.ssafy.hotelpms.ai.proposal.service;

import com.ssafy.hotelpms.ai.proposal.domain.AiProposal;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalKind;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalPayload;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalStatus;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalDetail;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalDetail.AffectedReservation;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalDetail.RoomRef;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalItem;
import com.ssafy.hotelpms.common.auth.domain.AppUser;
import com.ssafy.hotelpms.common.auth.repository.AppUserRepository;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import com.ssafy.hotelpms.operations.guest.domain.Guest;
import com.ssafy.hotelpms.operations.guest.domain.GuestNames;
import com.ssafy.hotelpms.operations.guest.repository.GuestRepository;
import com.ssafy.hotelpms.operations.room.domain.HkStatus;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
public class ProposalViews {

    static final String PASS = "PASS";
    static final String CLEANING_NEEDED = "CLEANING_NEEDED";
    static final String UPGRADE = "UPGRADE";
    private static final int MAX_ALTERNATIVES = 2;

    private final JsonMapper jsonMapper;
    private final AppUserRepository appUserRepository;
    private final GuestRepository guestRepository;
    private final RoomRepository roomRepository;
    private final RoomTypeQueryContract roomTypeQueryContract;
    private final ReservationQueryContract reservationQueryContract;
    private final RoomAssignmentRepository roomAssignmentRepository;
    private final HotelSettingService hotelSettingService;

    public List<ProposalItem> toItems(List<AiProposal> proposals) {
        if (proposals.isEmpty()) {
            return List.of();
        }
        List<Parsed> parsed = proposals.stream().map(this::parse).toList();
        Lookups lookups = lookups(parsed);
        return parsed.stream().map(p -> toItem(p, lookups)).toList();
    }

    public ProposalItem toItem(AiProposal proposal) {
        return toItems(List.of(proposal)).getFirst();
    }

    Parsed parse(AiProposal proposal) {
        return new Parsed(proposal, payload(proposal.getPayload()), payload(proposal.getApprovedPayload()));
    }

    ProposalPayload payload(String json) {
        return ProposalPayload.of(json == null ? null : jsonMapper.readTree(json));
    }

    private ProposalItem toItem(Parsed p, Lookups lookups) {
        AiProposal proposal = p.proposal();
        return new ProposalItem(proposal.getId(), proposal.getKind().name(), proposal.getSourceFeature(),
                proposal.getBatchId(), proposal.getStatus().name(), proposal.getStatus() == ProposalStatus.PROPOSED,
                proposal.getTargetType(), proposal.getTargetId(), proposal.getTargetBusinessDate(),
                proposal.getReason(), detail(p, lookups), !p.approved().isEmpty(), proposal.getApplyResult(),
                lookups.userName(p.payload().longValue("requestedBy")), lookups.userName(proposal.getReviewedBy()),
                proposal.getReviewedAt(), proposal.getCreatedAt(), proposal.getExpiresAt());
    }

    private ProposalDetail detail(Parsed p, Lookups lookups) {
        return switch (p.proposal().getKind()) {
            case ROOM_ASSIGN -> roomAssign(p, lookups);
            case HK_ASSIGN -> hkAssign(p, lookups);
            case OUT_OF_ORDER -> outOfOrder(p, lookups);
            case ROOM_MOVE -> roomMove(p, lookups);
        };
    }

    private ProposalDetail.RoomAssign roomAssign(Parsed p, Lookups lookups) {
        ProposalPayload payload = p.payload();
        List<ProposalPayload> rooms = payload.list("rooms");
        Long firstRoomId = rooms.isEmpty() ? null : rooms.getFirst().longValue("roomId");
        Long approvedRoomId = p.approved().longValue("roomId");
        Long effectiveRoomId = approvedRoomId != null ? approvedRoomId : firstRoomId;
        String typeCode = payload.text("roomTypeCode");
        RoomTypeItem upgradeType = upgradeType(lookups, effectiveRoomId, typeCode);
        return new ProposalDetail.RoomAssign(payload.longValue("reservationId"), payload.text("reservationNo"),
                payload.longValue("guestId"), lookups.guestName(payload.longValue("guestId")), typeCode,
                payload.date("checkInDate"), payload.date("checkOutDate"), payload.time("eta"),
                arrivalAt(payload), payload.text("specialRequest"), firstRoomId,
                lookups.roomNo(firstRoomId, rooms.isEmpty() ? null : rooms.getFirst().text("roomNo")),
                alternatives(rooms, lookups), check(lookups, effectiveRoomId, upgradeType),
                upgradeType == null ? null : upgradeType.code(), payload.bool("preferenceParsed"),
                lookups.roomNo(approvedRoomId, null));
    }

    private ProposalDetail.HkAssign hkAssign(Parsed p, Lookups lookups) {
        ProposalPayload payload = p.payload();
        Long assigneeId = payload.longValue("assigneeId");
        Long roomId = payload.longValue("roomId");
        return new ProposalDetail.HkAssign(payload.longValue("taskId"), roomId,
                lookups.roomNo(roomId, payload.text("roomNo")), payload.intValue("floor"), payload.text("taskType"),
                payload.text("priority"), assigneeId, lookups.userName(assigneeId), payload.intValue("seq"),
                payload.text("memoSummary"), lookups.userName(p.approved().longValue("assigneeId")));
    }

    private ProposalDetail.OutOfOrder outOfOrder(Parsed p, Lookups lookups) {
        ProposalPayload payload = p.payload();
        Long roomId = payload.longValue("roomId");
        List<AffectedReservation> affected = payload.list("affectedReservations").stream()
                .map(item -> new AffectedReservation(item.longValue("reservationId"), item.text("reservationNo"),
                        lookups.guestNameOfReservation(item.longValue("reservationId")), item.text("status"),
                        item.longValue("roomMoveProposalId")))
                .toList();
        LocalDate endDate = payload.date("endDate");
        return new ProposalDetail.OutOfOrder(roomId, lookups.roomNo(roomId, payload.text("roomNo")),
                payload.text("roomTypeCode"), payload.date("startDate"), endDate,
                endDate == null ? null : endDate.plusDays(1), payload.text("outReason"), affected.size(), affected);
    }

    private ProposalDetail.RoomMove roomMove(Parsed p, Lookups lookups) {
        ProposalPayload payload = p.payload();
        List<ProposalPayload> rooms = payload.list("rooms");
        Long firstRoomId = rooms.isEmpty() ? null : rooms.getFirst().longValue("roomId");
        Long fromRoomId = payload.longValue("fromRoomId");
        LocalDate moveDate = payload.date("moveDate");
        LocalDate checkOutDate = payload.date("checkOutDate");
        Integer remainingNights = moveDate == null || checkOutDate == null
                ? null : (int) ChronoUnit.DAYS.between(moveDate, checkOutDate);
        return new ProposalDetail.RoomMove(payload.longValue("reservationId"), payload.text("reservationNo"),
                payload.longValue("guestId"), lookups.guestName(payload.longValue("guestId")),
                payload.text("reservationStatus"), fromRoomId, lookups.roomNo(fromRoomId, payload.text("fromRoomNo")),
                firstRoomId, lookups.roomNo(firstRoomId, rooms.isEmpty() ? null : rooms.getFirst().text("roomNo")),
                alternatives(rooms, lookups), moveDate, checkOutDate, remainingNights, payload.text("cause"),
                lookups.roomNo(p.approved().longValue("roomId"), null));
    }

    private static List<RoomRef> alternatives(List<ProposalPayload> rooms, Lookups lookups) {
        return rooms.stream()
                .skip(1)
                .limit(MAX_ALTERNATIVES)
                .filter(room -> room.longValue("roomId") != null)
                .map(room -> new RoomRef(room.longValue("roomId"),
                        lookups.roomNo(room.longValue("roomId"), room.text("roomNo"))))
                .toList();
    }

    private static RoomTypeItem upgradeType(Lookups lookups, Long roomId, String reservationTypeCode) {
        Room room = roomId == null ? null : lookups.rooms().get(roomId);
        if (room == null || reservationTypeCode == null) {
            return null;
        }
        RoomTypeItem roomType = lookups.roomTypes().get(room.getRoomTypeId());
        RoomTypeItem reservationType = lookups.roomTypes().values().stream()
                .filter(type -> type.code().equals(reservationTypeCode))
                .findFirst()
                .orElse(null);
        if (roomType == null || reservationType == null || roomType.rank() <= reservationType.rank()) {
            return null;
        }
        return roomType;
    }

    private static String check(Lookups lookups, Long roomId, RoomTypeItem upgradeType) {
        if (upgradeType != null) {
            return UPGRADE;
        }
        Room room = roomId == null ? null : lookups.rooms().get(roomId);
        if (room != null && (!isReady(room.getHkStatus()) || lookups.leavingRoomIds().contains(roomId))) {
            return CLEANING_NEEDED;
        }
        return PASS;
    }

    Set<Long> leavingRoomIds() {
        return Set.copyOf(roomAssignmentRepository.findRoomIdsWithGuestLeaving(
                hotelSettingService.get().currentBusinessDate()));
    }

    static boolean isReady(HkStatus hkStatus) {
        return hkStatus == HkStatus.CLEAN || hkStatus == HkStatus.INSPECTED;
    }

    private static OffsetDateTime arrivalAt(ProposalPayload payload) {
        LocalDate checkInDate = payload.date("checkInDate");
        return checkInDate == null ? null : StayTimes.arrivalAt(checkInDate, payload.time("eta"));
    }

    private Lookups lookups(List<Parsed> parsed) {
        Set<Long> userIds = new HashSet<>();
        Set<Long> guestIds = new HashSet<>();
        Set<Long> roomIds = new HashSet<>();
        Set<Long> affectedReservationIds = new HashSet<>();
        for (Parsed p : parsed) {
            ProposalPayload payload = p.payload();
            userIds.add(payload.longValue("requestedBy"));
            userIds.add(p.proposal().getReviewedBy());
            userIds.add(payload.longValue("assigneeId"));
            userIds.add(p.approved().longValue("assigneeId"));
            guestIds.add(payload.longValue("guestId"));
            roomIds.add(payload.longValue("roomId"));
            roomIds.add(payload.longValue("fromRoomId"));
            roomIds.add(p.approved().longValue("roomId"));
            payload.list("rooms").forEach(room -> roomIds.add(room.longValue("roomId")));
            if (p.proposal().getKind() == ProposalKind.OUT_OF_ORDER) {
                payload.list("affectedReservations")
                        .forEach(item -> affectedReservationIds.add(item.longValue("reservationId")));
            }
        }
        Map<Long, Long> guestOfReservation = guestOfReservation(nonNull(affectedReservationIds));
        guestIds.addAll(guestOfReservation.values());
        return new Lookups(
                appUserRepository.findAllById(nonNull(userIds)).stream()
                        .collect(Collectors.toMap(AppUser::getId, AppUser::getName)),
                guestRepository.findAllById(nonNull(guestIds)).stream()
                        .collect(Collectors.toMap(Guest::getId,
                                guest -> GuestNames.displayName(guest.getNameKo(), guest.getNameEn()))),
                guestOfReservation,
                roomRepository.findAllById(nonNull(roomIds)).stream()
                        .collect(Collectors.toMap(Room::getId, Function.identity())),
                roomTypeQueryContract.findRoomTypes().stream()
                        .collect(Collectors.toMap(RoomTypeItem::id, Function.identity())),
                leavingRoomIds());
    }

    private Map<Long, Long> guestOfReservation(List<Long> reservationIds) {
        if (reservationIds.isEmpty()) {
            return Map.of();
        }
        return reservationQueryContract.findReservations(reservationIds).stream()
                .collect(Collectors.toMap(ReservationView::reservationId, ReservationView::guestId));
    }

    private static List<Long> nonNull(Collection<Long> ids) {
        return ids.stream().filter(Objects::nonNull).toList();
    }

    record Parsed(AiProposal proposal, ProposalPayload payload, ProposalPayload approved) {
    }

    record Lookups(
            Map<Long, String> userNames,
            Map<Long, String> guestNames,
            Map<Long, Long> guestOfReservation,
            Map<Long, Room> rooms,
            Map<Long, RoomTypeItem> roomTypes,
            Set<Long> leavingRoomIds) {

        String userName(Long userId) {
            return userId == null ? null : userNames.get(userId);
        }

        String guestName(Long guestId) {
            return guestId == null ? null : guestNames.get(guestId);
        }

        String guestNameOfReservation(Long reservationId) {
            return reservationId == null ? null : guestName(guestOfReservation.get(reservationId));
        }

        String roomNo(Long roomId, String fallback) {
            if (roomId == null) {
                return fallback;
            }
            Room room = rooms.get(roomId);
            return room == null ? fallback : room.getRoomNo();
        }
    }
}
