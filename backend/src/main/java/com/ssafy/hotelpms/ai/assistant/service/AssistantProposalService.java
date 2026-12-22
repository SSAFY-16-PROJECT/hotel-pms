package com.ssafy.hotelpms.ai.assistant.service;

import com.ssafy.hotelpms.ai.assistant.domain.AssistantTurn;
import com.ssafy.hotelpms.ai.assistant.domain.OutOfOrderPayload;
import com.ssafy.hotelpms.ai.assistant.domain.OutOfOrderPayload.AffectedReservation;
import com.ssafy.hotelpms.ai.assistant.domain.OutOfOrderPayload.InventoryImpact;
import com.ssafy.hotelpms.ai.assistant.domain.RoomMovePayload;
import com.ssafy.hotelpms.ai.assistant.domain.RoomMovePayload.RoomChoice;
import com.ssafy.hotelpms.ai.assistant.tool.ToolInputException;
import com.ssafy.hotelpms.ai.llm.config.AiProperties;
import com.ssafy.hotelpms.ai.proposal.domain.AiProposal;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalKind;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalTarget;
import com.ssafy.hotelpms.ai.proposal.repository.AiProposalRepository;
import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.assignment.dto.RoomCandidatesResponse;
import com.ssafy.hotelpms.operations.assignment.dto.RoomCandidatesResponse.CandidateRoom;
import com.ssafy.hotelpms.operations.assignment.service.RoomCandidateService;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.dto.AssignedReservation;
import com.ssafy.hotelpms.operations.room.dto.OutOfOrderImpactResponse;
import com.ssafy.hotelpms.operations.room.service.RoomOutOfOrderService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service
@RequiredArgsConstructor
public class AssistantProposalService {

    static final String SOURCE_FEATURE = "AI-3";
    private static final String AUDIT_TARGET = "AI_PROPOSAL";
    private static final int MAX_CHOICES = 3;

    private final AiProposalRepository aiProposalRepository;
    private final RoomOutOfOrderService roomOutOfOrderService;
    private final RoomCandidateService roomCandidateService;
    private final ReservationQueryContract reservationQueryContract;
    private final AuditLogService auditLogService;
    private final AiProperties properties;
    private final Clock llmClock;
    private final JsonMapper jsonMapper;

    @Transactional
    public OutOfOrderProposals proposeOutOfOrder(AssistantTurn turn, Room room, LocalDate startDate,
            LocalDate endDate, String reason) {
        OutOfOrderImpactResponse impact = roomOutOfOrderService.findImpact(room.getId(), startDate, endDate);

        List<AffectedReservation> affected = new ArrayList<>();
        List<Long> moveIds = new ArrayList<>();
        List<String> unmovable = new ArrayList<>();
        Set<Long> taken = new HashSet<>();
        for (AssignedReservation assigned : distinct(impact.assignedReservations())) {
            Optional<Long> moveId = moveChoice(assigned.reservationId(), taken).choice()
                    .map(choice -> {
                        taken.add(choice.rooms().getFirst().roomId());
                        return saveRoomMove(turn, choice, RoomMovePayload.CAUSE_OUT_OF_ORDER);
                    });
            moveId.ifPresentOrElse(moveIds::add, () -> unmovable.add(assigned.reservationNo()));
            affected.add(new AffectedReservation(assigned.reservationId(), assigned.reservationNo(),
                    assigned.status(), moveId.orElse(null)));
        }

        OutOfOrderPayload payload = new OutOfOrderPayload(room.getId(), room.getRoomNo(), impact.roomTypeCode(),
                startDate, endDate, reason, affected,
                impact.days().stream()
                        .map(day -> new InventoryImpact(day.stayDate(), impact.roomTypeCode(), -1))
                        .toList(),
                impact.overbookingDates(), turn.getUserId());
        StringBuilder text = new StringBuilder("%s호 %s, %s~%s 판매 중지".formatted(room.getRoomNo(), reason,
                startDate, endDate));
        if (!moveIds.isEmpty()) {
            text.append(". 객실 변경 %d건을 먼저 승인하십시오".formatted(moveIds.size()));
        }
        if (!unmovable.isEmpty()) {
            text.append(". 옮길 호실이 없는 예약 %d건".formatted(unmovable.size()));
        }
        aiProposalRepository.expireOpen(ProposalKind.OUT_OF_ORDER.name(), "ROOM", room.getId());
        long outOfOrderId = save(turn, ProposalTarget.outOfOrder(room.getId(), turn.getBusinessDate()), payload,
                text.toString(), Map.of("roomId", room.getId()));

        turn.addProposal(outOfOrderId);
        moveIds.forEach(turn::addProposal);
        return new OutOfOrderProposals(outOfOrderId, moveIds, unmovable);
    }

    @Transactional
    public long proposeRoomMove(AssistantTurn turn, long reservationId, String toRoomNo) {
        MoveLookup lookup = moveChoice(reservationId, Set.of());
        MoveChoice choice = lookup.choice().orElseThrow(() -> new ToolInputException(lookup.failure()));
        if (toRoomNo != null && !toRoomNo.isBlank()) {
            choice = choice.preferring(toRoomNo.strip());
        }
        long id = saveRoomMove(turn, choice, RoomMovePayload.CAUSE_REQUEST);
        turn.addProposal(id);
        return id;
    }

    private MoveLookup moveChoice(long reservationId, Set<Long> taken) {
        RoomCandidatesResponse candidates;
        try {
            candidates = roomCandidateService.findCandidates(reservationId);
        } catch (CustomException e) {
            if (e.getErrorCode() == OperationsErrorCode.NO_NIGHTS_TO_SHORTEN) {
                return MoveLookup.fail(e.getMessage());
            }
            return MoveLookup.fail("체크인 전이거나 투숙 중인 예약만 객실을 바꿀 수 있습니다.");
        }
        if (candidates.reservation().currentRoomId() == null) {
            return MoveLookup.fail("호실이 배정되지 않은 예약입니다. 객실 배정을 쓰십시오.");
        }
        List<RoomChoice> sameType = rooms(candidates.sameType().rooms(), candidates.sameType().roomTypeCode(),
                false, taken);
        List<RoomChoice> choices = !sameType.isEmpty() ? sameType : candidates.upperTypes().stream()
                .flatMap(group -> rooms(group.rooms(), group.roomTypeCode(), true, taken).stream())
                .toList();
        Optional<ReservationView> view = reservationQueryContract.findReservations(List.of(reservationId)).stream()
                .findFirst();
        if (choices.isEmpty() || view.isEmpty()) {
            return MoveLookup.fail("옮길 수 있는 준비된 호실이 없습니다.");
        }
        return new MoveLookup(Optional.of(new MoveChoice(candidates, view.get(), choices)), null);
    }

    private long saveRoomMove(AssistantTurn turn, MoveChoice choice, String cause) {
        RoomCandidatesResponse candidates = choice.candidates();
        ReservationView view = choice.view();
        List<RoomChoice> rooms = ranked(choice.rooms());
        RoomMovePayload payload = new RoomMovePayload(view.reservationId(), view.reservationNo(), view.guestId(),
                view.status(), candidates.reservation().currentRoomId(), candidates.reservation().currentRoomNo(),
                candidates.fromDate(), view.checkOutDate(), cause, null, rooms, turn.getUserId());
        String from = candidates.reservation().currentRoomNo();
        String to = rooms.getFirst().roomNo();
        String reason = RoomMovePayload.CAUSE_OUT_OF_ORDER.equals(cause)
                ? "%s호 고장으로 %s호로 이동".formatted(from, to)
                : "%s호에서 %s호로 객실 변경 요청".formatted(from, to);
        aiProposalRepository.expireOpen(ProposalKind.ROOM_MOVE.name(), "RESERVATION", view.reservationId());
        return save(turn, ProposalTarget.roomMove(view.reservationId(), view.version(), turn.getBusinessDate()),
                payload, reason, Map.of("reservationId", view.reservationId(), "roomId", rooms.getFirst().roomId()));
    }

    private long save(AssistantTurn turn, ProposalTarget target, Object payload, String reason,
            Map<String, Object> auditFields) {
        OffsetDateTime expiresAt = OffsetDateTime.now(llmClock).plus(properties.proposalTtl());
        AiProposal proposal = aiProposalRepository.save(AiProposal.propose(target, SOURCE_FEATURE,
                turn.getBatchId(), jsonMapper.writeValueAsString(payload), reason, expiresAt));
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("kind", proposal.getKind().name());
        after.put("batchId", turn.getBatchId());
        after.putAll(auditFields);
        auditLogService.record(new AuditEntry(AuditActor.ai(), AuditAction.CREATE, AUDIT_TARGET, proposal.getId(),
                null, after, null));
        return proposal.getId();
    }

    private static List<RoomChoice> rooms(List<CandidateRoom> rooms, String typeCode, boolean upgrade,
            Set<Long> taken) {
        return rooms.stream()
                .filter(room -> !taken.contains(room.roomId()))
                .map(room -> new RoomChoice(0, room.roomId(), room.roomNo(), typeCode, upgrade))
                .toList();
    }

    private static List<RoomChoice> ranked(List<RoomChoice> rooms) {
        List<RoomChoice> top = rooms.stream().limit(MAX_CHOICES).toList();
        List<RoomChoice> ranked = new ArrayList<>();
        for (int i = 0; i < top.size(); i++) {
            RoomChoice room = top.get(i);
            ranked.add(new RoomChoice(i + 1, room.roomId(), room.roomNo(), room.roomTypeCode(), room.upgrade()));
        }
        return ranked;
    }

    private static List<AssignedReservation> distinct(List<AssignedReservation> assigned) {
        Map<Long, AssignedReservation> byReservation = new LinkedHashMap<>();
        assigned.forEach(item -> byReservation.putIfAbsent(item.reservationId(), item));
        return List.copyOf(byReservation.values());
    }

    public record OutOfOrderProposals(long outOfOrderProposalId, List<Long> roomMoveProposalIds,
            List<String> unmovableReservationNos) {
    }

    private record MoveLookup(Optional<MoveChoice> choice, String failure) {

        static MoveLookup fail(String failure) {
            return new MoveLookup(Optional.empty(), failure);
        }
    }

    private record MoveChoice(RoomCandidatesResponse candidates, ReservationView view, List<RoomChoice> rooms) {

        MoveChoice preferring(String roomNo) {
            RoomChoice wanted = rooms.stream()
                    .filter(room -> room.roomNo().equals(roomNo))
                    .findFirst()
                    .orElseThrow(() -> new ToolInputException("%s호로는 옮길 수 없습니다. 옮길 수 있는 호실: %s".formatted(
                            roomNo, String.join(", ", rooms.stream().limit(MAX_CHOICES).map(RoomChoice::roomNo)
                                    .toList()))));
            return new MoveChoice(candidates, view, Stream.concat(Stream.of(wanted),
                    rooms.stream().filter(room -> room != wanted)).toList());
        }
    }
}
