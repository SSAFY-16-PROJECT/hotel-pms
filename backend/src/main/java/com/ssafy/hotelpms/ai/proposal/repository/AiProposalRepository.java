package com.ssafy.hotelpms.ai.proposal.repository;

import com.ssafy.hotelpms.ai.proposal.domain.AiProposal;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalStatus;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AiProposalRepository extends JpaRepository<AiProposal, Long>, JpaSpecificationExecutor<AiProposal> {

    // 수동 배정 시 대기 중 배정 제안 만료(FR-AI0-05)
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE ai_proposal SET status = 'EXPIRED'
            WHERE status = 'PROPOSED' AND kind = 'ROOM_ASSIGN'
              AND target_type = 'RESERVATION' AND target_id = :reservationId
            """, nativeQuery = true)
    int expireRoomAssign(@Param("reservationId") long reservationId);

    // 객실 자동 배정 다시 실행(AP-01): 그 영업일의 대기 중 배정 제안을 모두 만료
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE ai_proposal SET status = 'EXPIRED'
            WHERE status = 'PROPOSED' AND kind = 'ROOM_ASSIGN' AND target_business_date = :businessDate
            """, nativeQuery = true)
    int expireRoomAssignOn(@Param("businessDate") LocalDate businessDate);

    List<AiProposal> findByStatus(ProposalStatus status);

    List<AiProposal> findByBatchIdOrderByIdAsc(UUID batchId);

    // 만료 검사에 걸린 행. 그사이 처리된 행은 건드리지 않음
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE ai_proposal SET status = 'EXPIRED'
            WHERE id IN (:ids) AND status = 'PROPOSED'
            """, nativeQuery = true)
    int expireAll(@Param("ids") Collection<Long> ids);

    // 승인: PROPOSED일 때만 APPROVED(0행이면 이미 처리됨). 커밋 전에 APPLIED로 바뀜(D-37)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE ai_proposal
            SET status = 'APPROVED', reviewed_by = :reviewedBy, reviewed_at = now(),
                approved_payload = CAST(:approvedPayload AS jsonb)
            WHERE id = :id AND status = 'PROPOSED'
            """, nativeQuery = true)
    int approve(@Param("id") long id, @Param("reviewedBy") long reviewedBy,
            @Param("approvedPayload") String approvedPayload);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE ai_proposal SET status = 'APPLIED', apply_result = :applyResult
            WHERE id = :id AND status = 'APPROVED'
            """, nativeQuery = true)
    int markApplied(@Param("id") long id, @Param("applyResult") String applyResult);

    // 승인 트랜잭션을 되돌린 뒤 별도 트랜잭션에서
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE ai_proposal
            SET status = 'APPLY_FAILED', reviewed_by = :reviewedBy, reviewed_at = now(),
                approved_payload = CAST(:approvedPayload AS jsonb), apply_result = :applyResult
            WHERE id = :id AND status = 'PROPOSED'
            """, nativeQuery = true)
    int markApplyFailed(@Param("id") long id, @Param("reviewedBy") long reviewedBy,
            @Param("approvedPayload") String approvedPayload, @Param("applyResult") String applyResult);

    // 거절: PROPOSED일 때만(0행이면 건너뜀). 데이터는 바뀌지 않음
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE ai_proposal
            SET status = 'REJECTED', reviewed_by = :reviewedBy, reviewed_at = now(), apply_result = :applyResult
            WHERE id = :id AND status = 'PROPOSED'
            """, nativeQuery = true)
    int reject(@Param("id") long id, @Param("reviewedBy") long reviewedBy, @Param("applyResult") String applyResult);

    // 일 마감 ⑤: 마감하는 영업일까지가 대상인 제안
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE ai_proposal SET status = 'EXPIRED'
            WHERE status = 'PROPOSED' AND target_business_date <= :businessDate
            """, nativeQuery = true)
    int expireUpToBusinessDate(@Param("businessDate") LocalDate businessDate);

    // FRT-01 "기존 제안 N건": 대상 영업일이 오늘인 대기 중 객실 배정 제안
    @Query(value = """
            SELECT count(*) FROM ai_proposal
            WHERE status = 'PROPOSED' AND kind = 'ROOM_ASSIGN' AND target_business_date = :businessDate
            """, nativeQuery = true)
    int countProposedRoomAssign(@Param("businessDate") LocalDate businessDate);

    // 제안 호실: 고쳐 둔 호실, 없으면 1순위 후보
    @Query(value = """
            SELECT id AS proposalId, target_id AS reservationId,
                   COALESCE((approved_payload ->> 'roomId')::bigint,
                            (payload -> 'rooms' -> 0 ->> 'roomId')::bigint) AS roomId,
                   (payload ->> 'guestId')::bigint AS guestId
            FROM ai_proposal
            WHERE status = 'PROPOSED' AND kind IN ('ROOM_ASSIGN', 'ROOM_MOVE') AND target_type = 'RESERVATION'
            ORDER BY id
            """, nativeQuery = true)
    List<ProposedRoom> findProposedRooms();

    interface ProposedRoom {

        Long getProposalId();

        Long getReservationId();

        Long getRoomId();

        Long getGuestId();
    }
}
