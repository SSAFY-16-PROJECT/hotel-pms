package com.ssafy.hotelpms.ai.proposal.repository;

import com.ssafy.hotelpms.ai.proposal.domain.AiProposal;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AiProposalRepository extends JpaRepository<AiProposal, Long> {

    // 수동 배정 시 대기 중 배정 제안 만료(FR-AI0-05)
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE ai_proposal SET status = 'EXPIRED'
            WHERE status = 'PROPOSED' AND kind = 'ROOM_ASSIGN'
              AND target_type = 'RESERVATION' AND target_id = :reservationId
            """, nativeQuery = true)
    int expireRoomAssign(@Param("reservationId") long reservationId);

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
