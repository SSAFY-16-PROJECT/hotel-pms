package com.ssafy.hotelpms.ai.proposal.service;

import com.ssafy.hotelpms.ai.proposal.domain.AiProposal;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalStatus;
import com.ssafy.hotelpms.ai.proposal.repository.AiProposalRepository;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTask;
import com.ssafy.hotelpms.operations.housekeeping.repository.HousekeepingTaskRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 제안 만료(FR-AI0-05, D-36). 스케줄러 없이 읽을 때·승인할 때 그 자리에서 바꿈
@Service
@RequiredArgsConstructor
public class ProposalExpiryService {

    private static final String RESERVATION = "RESERVATION";
    private static final String HOUSEKEEPING_TASK = "HOUSEKEEPING_TASK";

    private final AiProposalRepository aiProposalRepository;
    private final ReservationQueryContract reservationQueryContract;
    private final HousekeepingTaskRepository housekeepingTaskRepository;
    private final HotelSettingService hotelSettingService;

    // 목록·건수 앞(AP-03, AP-04). 만료한 수를 돌려줌
    @Transactional
    public int expireStale() {
        List<AiProposal> proposed = aiProposalRepository.findByStatus(ProposalStatus.PROPOSED);
        List<Long> staleIds = findStale(proposed).stream().map(AiProposal::getId).toList();
        return staleIds.isEmpty() ? 0 : aiProposalRepository.expireAll(staleIds);
    }

    // 상세·승인·거절 앞(AP-05~AP-08). PROPOSED가 아니면 아무것도 안 함. true면 이번에 만료함
    @Transactional
    public boolean expireIfStale(long proposalId) {
        return aiProposalRepository.findById(proposalId)
                .filter(proposal -> proposal.getStatus() == ProposalStatus.PROPOSED)
                .filter(proposal -> !findStale(List.of(proposal)).isEmpty())
                .map(proposal -> aiProposalRepository.expireAll(List.of(proposal.getId())) > 0)
                .orElse(false);
    }

    // 승인 트랜잭션 안 다시 검사용. 상태를 바꾸지 않음(롤백되므로 만료는 부른 쪽이 따로 씀)
    @Transactional(readOnly = true)
    public boolean isStale(AiProposal proposal) {
        return !findStale(List.of(proposal)).isEmpty();
    }

    // 일 마감 ⑤(FR-B8-03): 마감 트랜잭션 안에서 부름. 지난 날짜 제안도 함께(안전장치)
    @Transactional(propagation = Propagation.MANDATORY)
    public int expireForNightAudit(LocalDate closingBusinessDate) {
        return aiProposalRepository.expireUpToBusinessDate(closingBusinessDate);
    }

    private List<AiProposal> findStale(List<AiProposal> proposals) {
        if (proposals.isEmpty()) {
            return List.of();
        }
        LocalDate businessDate = hotelSettingService.get().currentBusinessDate();
        OffsetDateTime now = OffsetDateTime.now();
        Map<Long, Integer> reservationVersions = reservationVersions(targetIds(proposals, RESERVATION));
        Map<Long, Integer> taskVersions = taskVersions(targetIds(proposals, HOUSEKEEPING_TASK));
        return proposals.stream()
                .filter(proposal -> isOverdue(proposal, businessDate, now)
                        || isVersionChanged(proposal, reservationVersions, taskVersions))
                .toList();
    }

    private static boolean isOverdue(AiProposal proposal, LocalDate businessDate, OffsetDateTime now) {
        boolean pastDeadline = proposal.getExpiresAt() != null && proposal.getExpiresAt().isBefore(now);
        boolean pastBusinessDate = proposal.getTargetBusinessDate() != null
                && proposal.getTargetBusinessDate().isBefore(businessDate);
        return pastDeadline || pastBusinessDate;
    }

    // 버전 없는 대상(호실)은 보지 않음. 대상을 읽지 못하면(예약은 지우지 않으므로 계약 stub일 때뿐) 만료하지 않고,
    // 승인 때 적용기가 대상 없음으로 실패시킴
    private static boolean isVersionChanged(AiProposal proposal, Map<Long, Integer> reservationVersions,
            Map<Long, Integer> taskVersions) {
        if (proposal.getTargetVersion() == null || proposal.getTargetId() == null) {
            return false;
        }
        Map<Long, Integer> versions = switch (proposal.getTargetType()) {
            case RESERVATION -> reservationVersions;
            case HOUSEKEEPING_TASK -> taskVersions;
            default -> Map.of();
        };
        Integer current = versions.get(proposal.getTargetId());
        return current != null && !current.equals(proposal.getTargetVersion());
    }

    private static List<Long> targetIds(Collection<AiProposal> proposals, String targetType) {
        return proposals.stream()
                .filter(proposal -> targetType.equals(proposal.getTargetType()) && proposal.getTargetVersion() != null)
                .map(AiProposal::getTargetId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    // 예약 버전은 계약 ⑭로 읽음(BR-05)
    private Map<Long, Integer> reservationVersions(List<Long> reservationIds) {
        if (reservationIds.isEmpty()) {
            return Map.of();
        }
        return reservationQueryContract.findReservations(reservationIds).stream()
                .collect(Collectors.toMap(ReservationView::reservationId, ReservationView::version));
    }

    private Map<Long, Integer> taskVersions(List<Long> taskIds) {
        if (taskIds.isEmpty()) {
            return Map.of();
        }
        return housekeepingTaskRepository.findAllById(taskIds).stream()
                .collect(Collectors.toMap(HousekeepingTask::getId, HousekeepingTask::getVersion));
    }
}
