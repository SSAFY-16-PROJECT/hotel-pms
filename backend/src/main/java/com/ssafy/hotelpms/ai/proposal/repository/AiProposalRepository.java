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

    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE ai_proposal SET status = 'EXPIRED'
            WHERE status = 'PROPOSED' AND kind = 'ROOM_ASSIGN'
              AND target_type = 'RESERVATION' AND target_id = :reservationId
            """, nativeQuery = true)
    int expireRoomAssign(@Param("reservationId") long reservationId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE ai_proposal SET status = 'EXPIRED'
            WHERE status = 'PROPOSED' AND kind = 'ROOM_ASSIGN' AND target_business_date = :businessDate
            """, nativeQuery = true)
    int expireRoomAssignOn(@Param("businessDate") LocalDate businessDate);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE ai_proposal SET status = 'EXPIRED'
            WHERE status = 'PROPOSED' AND kind = 'HK_ASSIGN' AND target_business_date = :businessDate
            """, nativeQuery = true)
    int expireHkAssignOn(@Param("businessDate") LocalDate businessDate);

    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE ai_proposal SET status = 'EXPIRED'
            WHERE status = 'PROPOSED' AND kind = :kind AND target_type = :targetType AND target_id = :targetId
            """, nativeQuery = true)
    int expireOpen(@Param("kind") String kind, @Param("targetType") String targetType,
            @Param("targetId") long targetId);

    List<AiProposal> findByStatus(ProposalStatus status);

    List<AiProposal> findByBatchIdOrderByIdAsc(UUID batchId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE ai_proposal SET status = 'EXPIRED'
            WHERE id IN (:ids) AND status = 'PROPOSED'
            """, nativeQuery = true)
    int expireAll(@Param("ids") Collection<Long> ids);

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

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE ai_proposal
            SET status = 'APPLY_FAILED', reviewed_by = :reviewedBy, reviewed_at = now(),
                approved_payload = CAST(:approvedPayload AS jsonb), apply_result = :applyResult
            WHERE id = :id AND status = 'PROPOSED'
            """, nativeQuery = true)
    int markApplyFailed(@Param("id") long id, @Param("reviewedBy") long reviewedBy,
            @Param("approvedPayload") String approvedPayload, @Param("applyResult") String applyResult);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE ai_proposal
            SET status = 'REJECTED', reviewed_by = :reviewedBy, reviewed_at = now(), apply_result = :applyResult
            WHERE id = :id AND status = 'PROPOSED'
            """, nativeQuery = true)
    int reject(@Param("id") long id, @Param("reviewedBy") long reviewedBy, @Param("applyResult") String applyResult);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE ai_proposal SET status = 'EXPIRED'
            WHERE status = 'PROPOSED' AND target_business_date <= :businessDate
            """, nativeQuery = true)
    int expireUpToBusinessDate(@Param("businessDate") LocalDate businessDate);

    @Query(value = """
            SELECT count(*) FROM ai_proposal
            WHERE status = 'PROPOSED' AND kind = 'ROOM_ASSIGN' AND target_business_date = :businessDate
            """, nativeQuery = true)
    int countProposedRoomAssign(@Param("businessDate") LocalDate businessDate);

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
