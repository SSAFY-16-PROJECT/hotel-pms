package com.ssafy.hotelpms.ai.proposal;

import static com.ssafy.hotelpms.ai.proposal.ProposalTestData.STD;
import static com.ssafy.hotelpms.ai.proposal.ProposalTestData.STE;
import static com.ssafy.hotelpms.ai.proposal.ProposalTestData.SUP;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.ai.proposal.ProposalTestData.Proposal;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.TouchCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.UpgradeCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.contract.reservation.ReservationSummary;
import com.ssafy.hotelpms.sales.SalesContractService;
import com.ssafy.hotelpms.sales.exception.SalesErrorCode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ProposalApproveApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    SalesContractService salesContract;

    ProposalTestData data;
    MockHttpSession admin;
    long adminId;
    Map<Long, ReservationView> views;
    long guestId;
    long reservationId;
    long roomId;

    @BeforeEach
    void setUp() {
        data = new ProposalTestData(jdbcTemplate);
        data.resetBase();
        admin = data.login("proposal-admin", Role.ADMIN);
        adminId = data.user("proposal-admin", Role.ADMIN);
        views = new ConcurrentHashMap<>();
        doAnswer(invocation -> ((Collection<?>) invocation.getArgument(0)).stream()
                .map(views::get)
                .filter(Objects::nonNull)
                .toList())
                .when(salesContract).findReservations(anyCollection());
        // 판매 쪽 대신: 버전 + 1
        doAnswer(invocation -> {
            TouchCommand command = invocation.getArgument(0);
            return bump(command.reservationId(), views.get(command.reservationId()).roomTypeId());
        }).when(salesContract).touchForAssignment(any());
        doAnswer(invocation -> {
            UpgradeCommand command = invocation.getArgument(0);
            return bump(command.reservationId(), command.newRoomTypeId());
        }).when(salesContract).upgrade(any());

        guestId = data.guest("박지훈");
        reservationId = reservation(STD, "15:00");
        roomId = data.room("6101", STD, "CLEAN");
    }

    @Test
    @DisplayName("고치지 않은 승인: 1위 호실 배정, APPLIED·처리자, 배정에 제안 번호, 예약 버전 기대값, 감사 로그 APPROVE·배정 CREATE(사유 제안 #id), 다음 제안")
    void approve_firstRoom() throws Exception {
        long proposalId = roomAssign(reservationId, 3, roomId);
        long nextReservation = reservation(STD, "18:00");
        long next = roomAssign(nextReservation, 3, data.room("6102", STD, "CLEAN"));

        approve(proposalId, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(proposalId))
                .andExpect(jsonPath("$.data.status").value("APPLIED"))
                .andExpect(jsonPath("$.data.modified").value(false))
                .andExpect(jsonPath("$.data.applyResult").value("6101호를 배정했습니다"))
                .andExpect(jsonPath("$.data.nextProposalId").value(next));

        Map<String, Object> row = proposalRow(proposalId);
        assertThat(row.get("status")).isEqualTo("APPLIED");
        assertThat(row.get("reviewed_by")).isEqualTo(adminId);
        assertThat(row.get("reviewed_at")).isNotNull();
        assertThat(row.get("approved_payload")).isNull();
        assertThat(row.get("apply_result")).isEqualTo("6101호를 배정했습니다");

        Map<String, Object> assignment = jdbcTemplate.queryForMap(
                "SELECT id, room_id, ai_proposal_id, assigned_by FROM room_assignment WHERE reservation_id = ?",
                reservationId);
        assertThat(assignment.get("room_id")).isEqualTo(roomId);
        assertThat(assignment.get("ai_proposal_id")).isEqualTo(proposalId);
        assertThat(assignment.get("assigned_by")).isEqualTo(adminId);

        ArgumentCaptor<TouchCommand> touch = ArgumentCaptor.forClass(TouchCommand.class);
        verify(salesContract).touchForAssignment(touch.capture());
        assertThat(touch.getValue()).isEqualTo(new TouchCommand(reservationId, LocalDate.parse("2026-12-04"),
                adminId, 3));

        Map<String, Object> approveAudit = jdbcTemplate.queryForMap("""
                SELECT actor_type, actor_id, reason, after::text AS after FROM audit_log
                WHERE target_type = 'AI_PROPOSAL' AND target_id = ? AND action = 'APPROVE'
                """, proposalId);
        assertThat(approveAudit.get("actor_type")).isEqualTo("USER");
        assertThat(approveAudit.get("actor_id")).isEqualTo(adminId);
        assertThat(approveAudit.get("reason")).isEqualTo("제안 #" + proposalId);
        assertThat((String) approveAudit.get("after")).contains("APPLIED").contains("6101호를 배정했습니다");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT reason FROM audit_log WHERE target_type = 'ROOM_ASSIGNMENT' AND target_id = ? AND action = 'CREATE'
                """, String.class, assignment.get("id"))).isEqualTo("제안 #" + proposalId);
    }

    @Test
    @DisplayName("다른 호실로 고쳐 승인: approved_payload에 roomId만, 그 호실로 배정, 마지막 제안이면 다음 없음")
    void approve_modifiedRoom() throws Exception {
        long proposalId = roomAssign(reservationId, 3, roomId);
        long other = data.room("6102", STD, "DIRTY");

        approve(proposalId, "{\"roomId\": " + other + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.modified").value(true))
                .andExpect(jsonPath("$.data.applyResult").value("6102호를 배정했습니다"))
                .andExpect(jsonPath("$.data.nextProposalId").value(nullValue()));

        assertThat(jdbcTemplate.queryForObject("SELECT approved_payload::text FROM ai_proposal WHERE id = ?",
                String.class, proposalId)).isEqualTo("{\"roomId\": " + other + "}");
        assertThat(jdbcTemplate.queryForObject("SELECT room_id FROM room_assignment WHERE reservation_id = ?",
                Long.class, reservationId)).isEqualTo(other);
    }

    @Test
    @DisplayName("1위와 같은 호실을 보내면 고치지 않은 승인")
    void approve_sameRoomIsNotModified() throws Exception {
        long proposalId = roomAssign(reservationId, 3, roomId);

        approve(proposalId, "{\"roomId\": " + roomId + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.modified").value(false));
    }

    @Test
    @DisplayName("상위 타입 호실: 계약 ② upgrade, 결과 문구에 무상 업그레이드")
    void approve_upgrade() throws Exception {
        long suite = data.room("6901", STE, "INSPECTED");
        long proposalId = roomAssign(reservationId, 3, suite);

        approve(proposalId, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.applyResult").value("6901호를 배정했습니다(STE 무상 업그레이드)"));
        verify(salesContract).upgrade(any());
    }

    @Test
    @DisplayName("I003: 호실이 그사이 다른 예약에 배정됨 → 롤백, PROPOSED 유지, 배정·감사 로그 없음")
    void approve_roomTaken_staysProposed() throws Exception {
        long proposalId = roomAssign(reservationId, 3, roomId);
        long otherReservation = reservation(STD, "15:00");
        data.assignment(otherReservation, roomId, "2026-12-05", "2026-12-06");

        approve(proposalId, null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("I003"))
                .andExpect(jsonPath("$.message").value("6101호가 그사이 배정되었습니다. 다른 호실을 고르십시오."));

        Map<String, Object> row = proposalRow(proposalId);
        assertThat(row.get("status")).isEqualTo("PROPOSED");
        assertThat(row.get("reviewed_by")).isNull();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM room_assignment WHERE reservation_id = ?",
                Integer.class, reservationId)).isZero();
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM audit_log WHERE target_type = 'AI_PROPOSAL' AND target_id = ?
                """, Integer.class, proposalId)).isZero();
    }

    @Test
    @DisplayName("I004: 고친 호실이 하위 타입·고장 → PROPOSED 유지")
    void approve_roomNotEligible_staysProposed() throws Exception {
        long supReservation = reservation(SUP, "15:00");
        long supRoom = data.room("6301", SUP, "CLEAN");
        long proposalId = roomAssign(supReservation, 3, supRoom);
        long broken = data.room("6302", SUP, "CLEAN");
        data.outOfOrder(broken, "2026-12-05", "2026-12-05");

        approve(proposalId, "{\"roomId\": " + roomId + "}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("I004"))
                .andExpect(jsonPath("$.message").value("6101호에는 배정할 수 없습니다. 다른 호실을 고르십시오."));
        approve(proposalId, "{\"roomId\": " + broken + "}")
                .andExpect(jsonPath("$.code").value("I004"));
        approve(proposalId, "{\"roomId\": 999999999}")
                .andExpect(jsonPath("$.code").value("I004"));

        assertThat(data.status(proposalId)).isEqualTo("PROPOSED");
    }

    @Test
    @DisplayName("I005: 종류에 안 맞는 칸·고장 처리에 값, I006: 하우스키핑 계정이 아닌 담당자")
    void approve_invalidValues() throws Exception {
        long proposalId = roomAssign(reservationId, 3, roomId);
        long outOfOrder = data.proposal(Proposal.of("OUT_OF_ORDER", "ROOM", roomId, null).source("AI-3")
                .expiresAt("2099-01-01T00:00:00+09:00"));
        long task = data.task(data.room("6201", STD, "DIRTY"), "UNASSIGNED", 0);
        long hkProposal = data.proposal(Proposal.of("HK_ASSIGN", "HOUSEKEEPING_TASK", task, 0).source("AI-2")
                .payload("{\"assigneeId\": 999999999}"));

        approve(proposalId, "{\"assigneeId\": " + adminId + "}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("I005"));
        approve(outOfOrder, "{\"roomId\": " + roomId + "}")
                .andExpect(jsonPath("$.code").value("I005"));
        approve(hkProposal, "{\"assigneeId\": " + adminId + "}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("I006"));

        assertThat(data.status(proposalId)).isEqualTo("PROPOSED");
        assertThat(data.status(outOfOrder)).isEqualTo("PROPOSED");
        assertThat(data.status(hkProposal)).isEqualTo("PROPOSED");
    }

    @Test
    @DisplayName("I001 이미 처리됨, I002 대상 버전이 바뀜(EXPIRED), 404")
    void approve_processedExpiredMissing() throws Exception {
        long applied = data.proposal(Proposal.roomAssign(reservationId, 3).status("APPLIED"));
        long otherReservation = reservation(STD, "15:00");
        long stale = roomAssign(otherReservation, 2, roomId);

        approve(applied, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("I001"));
        approve(stale, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("I002"));
        assertThat(data.status(stale)).isEqualTo("EXPIRED");
        approve(stale, null)
                .andExpect(jsonPath("$.code").value("I002"));
        approve(999_999_999L, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));
        verify(salesContract, never()).touchForAssignment(any());
    }

    @Test
    @DisplayName("적용기가 없는 종류(청소 배정): I007, 별도 트랜잭션으로 APPLY_FAILED·사유·처리자")
    void approve_noApplier_applyFailed() throws Exception {
        long task = data.task(data.room("6202", STD, "DIRTY"), "UNASSIGNED", 0);
        long hkProposal = data.proposal(Proposal.of("HK_ASSIGN", "HOUSEKEEPING_TASK", task, 0).source("AI-2"));

        approve(hkProposal, null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("I007"))
                .andExpect(jsonPath("$.message").value("적용하지 못했습니다. 아직 적용할 수 없는 종류입니다."));

        Map<String, Object> row = proposalRow(hkProposal);
        assertThat(row.get("status")).isEqualTo("APPLY_FAILED");
        assertThat(row.get("reviewed_by")).isEqualTo(adminId);
        assertThat(row.get("apply_result")).isEqualTo("적용하지 못했습니다. 아직 적용할 수 없는 종류입니다.");
    }

    @Test
    @DisplayName("계약 거부(S001)는 코드 그대로, APPLY_FAILED. 적용 중 버전 충돌(C004)은 만료 I002")
    void approve_contractRejections() throws Exception {
        long proposalId = roomAssign(reservationId, 3, roomId);
        doThrow(new CustomException(SalesErrorCode.INVALID_STATUS)).when(salesContract).touchForAssignment(any());

        approve(proposalId, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("S001"));
        assertThat(data.status(proposalId)).isEqualTo("APPLY_FAILED");
        assertThat(proposalRow(proposalId).get("apply_result")).isEqualTo(SalesErrorCode.INVALID_STATUS.getMessage());

        long otherReservation = reservation(STD, "15:00");
        long raced = roomAssign(otherReservation, 3, data.room("6102", STD, "CLEAN"));
        // 판매 쪽에서 그사이 예약이 바뀐 경우
        doAnswer(invocation -> {
            TouchCommand command = invocation.getArgument(0);
            bump(command.reservationId(), STD);
            throw new CustomException(CommonErrorCode.STALE_VERSION);
        }).when(salesContract).touchForAssignment(any());

        approve(raced, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("I002"));
        assertThat(data.status(raced)).isEqualTo("EXPIRED");
    }

    @Test
    @DisplayName("동시 승인 5건: 하나만 APPLIED, 나머지는 I001, 배정 1건")
    void approve_concurrently_onlyOne() throws Exception {
        long proposalId = roomAssign(reservationId, 3, roomId);
        List<Callable<MockHttpServletResponse>> tasks = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            tasks.add(() -> approve(proposalId, null).andReturn().getResponse());
        }

        List<MockHttpServletResponse> responses = concurrently(tasks);

        assertThat(responses).filteredOn(response -> response.getStatus() == 200).hasSize(1);
        assertThat(responses).filteredOn(response -> response.getStatus() == 409)
                .allSatisfy(response -> assertThat(response.getContentAsString()).contains("I001"))
                .hasSize(4);
        assertThat(data.status(proposalId)).isEqualTo("APPLIED");
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM room_assignment WHERE reservation_id = ?",
                Integer.class, reservationId)).isEqualTo(1);
    }

    @Test
    @DisplayName("하우스키핑은 403")
    void approve_housekeeping_forbidden() throws Exception {
        long proposalId = roomAssign(reservationId, 3, roomId);

        mockMvc.perform(post("/api/proposals/{id}/approve", proposalId)
                        .session(data.login("proposal-hk", Role.HOUSEKEEPING)))
                .andExpect(status().isForbidden());
    }

    private ResultActions approve(long proposalId, String body) throws Exception {
        var request = post("/api/proposals/{id}/approve", proposalId).session(admin);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request);
    }

    private long roomAssign(long reservation, int version, long... roomIds) {
        StringBuilder rooms = new StringBuilder();
        for (int i = 0; i < roomIds.length; i++) {
            rooms.append(i == 0 ? "" : ", ").append("{\"rank\": %d, \"roomId\": %d}".formatted(i + 1, roomIds[i]));
        }
        ReservationView view = views.get(reservation);
        return data.proposal(Proposal.roomAssign(reservation, version).payload("""
                {"requestedBy": %d, "reservationId": %d, "guestId": %d, "roomTypeCode": "STD",
                 "checkInDate": "2026-12-05", "checkOutDate": "2026-12-07", "eta": "%s", "rooms": [%s]}
                """.formatted(adminId, reservation, guestId, view.eta(), rooms)));
    }

    private Map<String, Object> proposalRow(long proposalId) {
        return jdbcTemplate.queryForMap("""
                SELECT status, reviewed_by, reviewed_at, approved_payload::text AS approved_payload, apply_result
                FROM ai_proposal WHERE id = ?
                """, proposalId);
    }

    // 도착일은 영업일 다음 날(12/5): 대상 영업일(12/4)은 지나지 않음
    private long reservation(long roomTypeId, String eta) {
        long id = data.reservation(guestId, roomTypeId, "2026-12-05", "2026-12-07");
        ReservationView base = ProposalTestData.view(id, guestId, roomTypeId, "2026-12-05", "2026-12-07", 3);
        views.put(id, withEta(base, eta));
        return id;
    }

    private static ReservationView withEta(ReservationView v, String eta) {
        return new ReservationView(v.reservationId(), v.reservationNo(), v.status(), v.source(),
                v.otaReservationNo(), v.guestId(), v.bookedGuestName(), v.bookedRoomTypeId(), v.roomTypeId(),
                v.ratePlanCode(), v.checkInDate(), v.checkOutDate(), v.adults(), v.children(), v.specialRequest(),
                LocalTime.parse(eta), v.cancelPolicy(), v.totalAmount(), v.version());
    }

    private ReservationSummary bump(long reservation, long roomTypeId) {
        ReservationView v = views.get(reservation);
        ReservationView bumped = new ReservationView(v.reservationId(), v.reservationNo(), v.status(), v.source(),
                v.otaReservationNo(), v.guestId(), v.bookedGuestName(), v.bookedRoomTypeId(), roomTypeId,
                v.ratePlanCode(), v.checkInDate(), v.checkOutDate(), v.adults(), v.children(), v.specialRequest(),
                v.eta(), v.cancelPolicy(), v.totalAmount(), v.version() + 1);
        views.put(reservation, bumped);
        return new ReservationSummary(v.reservationId(), v.reservationNo(), v.status(), v.guestId(),
                v.bookedRoomTypeId(), roomTypeId, v.checkInDate(), v.checkOutDate(), bumped.version());
    }

    private static List<MockHttpServletResponse> concurrently(List<Callable<MockHttpServletResponse>> tasks)
            throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch ready = new CountDownLatch(1);
        try {
            List<Future<MockHttpServletResponse>> futures = new ArrayList<>();
            for (Callable<MockHttpServletResponse> task : tasks) {
                futures.add(executor.submit(() -> {
                    ready.await();
                    return task.call();
                }));
            }
            ready.countDown();
            List<MockHttpServletResponse> responses = new ArrayList<>();
            for (Future<MockHttpServletResponse> future : futures) {
                responses.add(future.get());
            }
            return responses;
        } finally {
            executor.shutdown();
        }
    }
}
