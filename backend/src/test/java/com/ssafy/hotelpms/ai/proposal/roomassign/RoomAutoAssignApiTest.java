package com.ssafy.hotelpms.ai.proposal.roomassign;

import static com.ssafy.hotelpms.ai.proposal.roomassign.RoomAutoAssignTestData.BUSINESS_DATE;
import static com.ssafy.hotelpms.ai.proposal.roomassign.RoomAutoAssignTestData.DLX;
import static com.ssafy.hotelpms.ai.proposal.roomassign.RoomAutoAssignTestData.STD;
import static com.ssafy.hotelpms.ai.proposal.roomassign.RoomAutoAssignTestData.SUP;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.ai.proposal.roomassign.RoomAutoAssignTestData.Booking;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAssignReasons;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.RoomCount;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.TouchCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.UpgradeCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.GuestStayCount;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

// LLM은 고정 응답(ChatModel 목). 키를 넣어 LLM 모듈을 켜되 실제 GMS는 부르지 않는다
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@TestPropertySource(properties = "spring.ai.openai.api-key=test-key")
class RoomAutoAssignApiTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final LocalDate DEC_06 = BUSINESS_DATE.plusDays(2);

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    SalesContractService salesContract;

    @MockitoBean
    ChatModel chatModel;

    RoomAutoAssignTestData data;
    MockHttpSession admin;
    long adminId;
    Map<Long, Booking> bookings;
    Set<Long> revisitGuests;
    Map<Long, Integer> remainingByType;

    @BeforeEach
    void setUp() {
        data = new RoomAutoAssignTestData(jdbcTemplate);
        data.resetBase();
        admin = data.login("auto-assign-admin", Role.ADMIN);
        adminId = data.user("auto-assign-admin", Role.ADMIN);
        bookings = new ConcurrentHashMap<>();
        revisitGuests = new HashSet<>();
        remainingByType = new HashMap<>();
        jdbcTemplate.update("DELETE FROM ai_call_log");
        // 따로 정하지 않은 테스트는 LLM이 늘 실패: 1회 다시 보낸 뒤 규칙 결과로 물러남(FR-AI-06)
        when(chatModel.call(any(Prompt.class))).thenThrow(new IllegalStateException("GMS unavailable"));

        doAnswer(invocation -> bookings.values().stream()
                .filter(booking -> booking.checkIn().equals(invocation.getArgument(0)))
                .map(Booking::arrival)
                .toList())
                .when(salesContract).findArrivals(any());
        doAnswer(invocation -> ((Collection<?>) invocation.getArgument(0)).stream()
                .map(bookings::get)
                .filter(Objects::nonNull)
                .map(Booking::view)
                .toList())
                .when(salesContract).findReservations(anyCollection());
        doAnswer(invocation -> ((Collection<?>) invocation.getArgument(0)).stream()
                .map(id -> (Long) id)
                .filter(revisitGuests::contains)
                .map(id -> new GuestStayCount(id, 2, BUSINESS_DATE.minusMonths(3)))
                .toList())
                .when(salesContract).countStays(anyCollection());
        // 상위 타입 남은 수: 기간 중 매일 같은 값
        doAnswer(invocation -> {
            long typeId = invocation.getArgument(0);
            LocalDate from = invocation.getArgument(1);
            LocalDate to = invocation.getArgument(2);
            int remaining = remainingByType.getOrDefault(typeId, 0);
            return from.datesUntil(to.plusDays(1)).map(date -> new RoomCount(date, 10, 0, 10 - remaining)).toList();
        }).when(salesContract).findCounts(anyLong(), any(), any());
        // 승인 적용 때 판매 쪽 대신: 버전 + 1
        doAnswer(invocation -> {
            TouchCommand command = invocation.getArgument(0);
            Booking booking = bookings.get(command.reservationId());
            return booking.summary(booking.roomTypeId(), booking.version() + 1);
        }).when(salesContract).touchForAssignment(any());
        doAnswer(invocation -> {
            UpgradeCommand command = invocation.getArgument(0);
            Booking booking = bookings.get(command.reservationId());
            return booking.summary(command.newRoomTypeId(), booking.version() + 1);
        }).when(salesContract).upgrade(any());
    }

    @AfterEach
    void tearDown() {
        data.restoreOtherRooms();
    }

    @Test
    @DisplayName("미배정 도착 예약이 없으면 I008")
    void noArrivals_I008() throws Exception {
        run()
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("I008"))
                .andExpect(jsonPath("$.message").value("미배정 도착 예약이 없습니다."));
    }

    @Test
    @DisplayName("관리자가 배정한 예약, CONFIRMED가 아닌 예약, 오늘 도착이 아닌 예약은 대상이 아니다(D-27)")
    void excludesAssignedAndOtherStatuses() throws Exception {
        long room = data.room("7101", STD, "CLEAN", "{}");
        Booking assigned = booking(STD, BUSINESS_DATE, DEC_06, null, null, "CONFIRMED");
        data.assignment(assigned.reservationId(), room, BUSINESS_DATE, DEC_06);
        booking(STD, BUSINESS_DATE, DEC_06, null, null, "CANCELLED");
        booking(STD, BUSINESS_DATE.plusDays(1), DEC_06, null, null, "CONFIRMED");

        run().andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("I008"));
    }

    @Test
    @DisplayName("예약마다 ROOM_ASSIGN 제안 하나: 대상 버전·영업일, 묶음 id 하나, 후보 1~3위, 이유, 감사 로그 CREATE(AI)")
    void createsProposals() throws Exception {
        data.room("7901", STD, "CLEAN", "{HIGH_FLOOR,FAR_ELEVATOR}");
        data.room("7902", STD, "CLEAN", "{HIGH_FLOOR}");
        data.room("7101", STD, "DIRTY", "{LOW_FLOOR}");
        data.room("7102", STD, "CLEAN", "{LOW_FLOOR,NEAR_ELEVATOR}");
        Booking first = booking(STD, BUSINESS_DATE, DEC_06, "늦게 도착, 010-1234-5678로 연락", LocalTime.of(20, 0),
                "CONFIRMED");
        Booking second = booking(STD, BUSINESS_DATE, BUSINESS_DATE.plusDays(1), null, null, "CONFIRMED");

        String body = run()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.targetBusinessDate").value("2026-12-04"))
                .andExpect(jsonPath("$.data.createdCount").value(2))
                .andExpect(jsonPath("$.data.upgradeCount").value(0))
                .andExpect(jsonPath("$.data.expiredCount").value(0))
                .andExpect(jsonPath("$.data.unassignable").isEmpty())
                // LLM이 실패하면 요청이 있는 예약은 해석 실패로 물러남
                .andExpect(jsonPath("$.data.preferenceParsed").value(false))
                .andReturn().getResponse().getContentAsString();
        String batchId = JsonPath.read(body, "$.data.batchId");

        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT id, kind, source_feature, batch_id::text AS batch_id, target_type, target_id, target_version,
                       target_business_date, status, reason, payload::text AS payload
                FROM ai_proposal ORDER BY target_id
                """);
        assertThat(rows).hasSize(2);
        assertThat(rows).allSatisfy(row -> {
            assertThat(row.get("kind")).isEqualTo("ROOM_ASSIGN");
            assertThat(row.get("source_feature")).isEqualTo("AI-1");
            assertThat(row.get("batch_id")).isEqualTo(batchId);
            assertThat(row.get("target_type")).isEqualTo("RESERVATION");
            assertThat(row.get("target_business_date").toString()).isEqualTo("2026-12-04");
            assertThat(row.get("status")).isEqualTo("PROPOSED");
        });
        Map<String, Object> firstRow = rows.getFirst();
        assertThat(firstRow.get("target_id")).isEqualTo(first.reservationId());
        assertThat(firstRow.get("target_version")).isEqualTo(3);
        assertThat((String) firstRow.get("reason")).startsWith(RoomAssignReasons.PARSE_FAILED + ". 선호 없음 → ");
        assertThat((String) rows.get(1).get("reason")).startsWith("선호 없음 → ");

        String payload = (String) firstRow.get("payload");
        assertThat(JsonPath.<Integer>read(payload, "$.requestedBy").longValue()).isEqualTo(adminId);
        assertThat(JsonPath.<Integer>read(payload, "$.guestId").longValue()).isEqualTo(first.guestId());
        assertThat(JsonPath.<String>read(payload, "$.reservationNo")).isEqualTo("R-RAS-" + first.reservationId());
        assertThat(JsonPath.<String>read(payload, "$.roomTypeCode")).isEqualTo("STD");
        assertThat(JsonPath.<String>read(payload, "$.checkInDate")).isEqualTo("2026-12-04");
        assertThat(JsonPath.<String>read(payload, "$.checkOutDate")).isEqualTo("2026-12-06");
        assertThat(JsonPath.<String>read(payload, "$.eta")).isEqualTo("20:00");
        assertThat(JsonPath.<String>read(payload, "$.specialRequest")).isEqualTo("늦게 도착, [연락처]로 연락");
        assertThat(JsonPath.<Boolean>read(payload, "$.preferenceParsed")).isFalse();
        assertThat(JsonPath.<List<Integer>>read(payload, "$.rooms[*].rank")).containsExactly(1, 2, 3);
        assertThat(JsonPath.<List<Boolean>>read(payload, "$.rooms[*].upgrade")).containsOnly(false);
        assertThat(payload).doesNotContain("자동").doesNotContain("8210250");

        // 두 예약이 서로 다른 방, 1위끼리 겹치지 않음
        List<String> firstRooms = rows.stream()
                .map(row -> JsonPath.<String>read((String) row.get("payload"), "$.rooms[0].roomNo"))
                .toList();
        assertThat(firstRooms).doesNotHaveDuplicates();

        assertThat(jdbcTemplate.queryForList("""
                SELECT actor_type FROM audit_log
                WHERE target_type = 'AI_PROPOSAL' AND action = 'CREATE' AND target_id IN (?, ?)
                """, String.class, firstRow.get("id"), rows.get(1).get("id"))).containsExactly("AI", "AI");
    }

    @Test
    @DisplayName("다른 예약이 배정된 호실, 고장 호실, 사용 안 하는 호실은 후보가 아니다(BR-13)")
    void respectsRules() throws Exception {
        long taken = data.room("7201", STD, "CLEAN", "{}");
        long broken = data.room("7202", STD, "CLEAN", "{}");
        data.room("7203", STD, "CLEAN", "{}");
        jdbcTemplate.update("UPDATE room SET active = false WHERE room_no = '7203'");
        long free = data.room("7204", STD, "DIRTY", "{}");
        Booking other = booking(STD, BUSINESS_DATE.minusDays(1), DEC_06, null, null, "IN_HOUSE");
        data.assignment(other.reservationId(), taken, BUSINESS_DATE.minusDays(1), DEC_06);
        data.outOfOrder(broken, BUSINESS_DATE.plusDays(1), BUSINESS_DATE.plusDays(1));
        Booking target = booking(STD, BUSINESS_DATE, DEC_06, null, null, "CONFIRMED");

        run().andExpect(status().isOk()).andExpect(jsonPath("$.data.createdCount").value(1));

        String payload = payloadOf(target.reservationId());
        assertThat(JsonPath.<List<Integer>>read(payload, "$.rooms[*].roomId"))
                .containsExactly((int) free);
    }

    @Test
    @DisplayName("같은 타입이 없으면 남은 수가 있는 상위 타입으로 업그레이드 제안, 그마저 없으면 배정 불가(UC-21 4a, 4e)")
    void upgradesOrUnassignable() throws Exception {
        data.room("7301", STD, "CLEAN", "{}");
        data.room("7401", SUP, "CLEAN", "{}");
        data.room("7501", DLX, "CLEAN", "{}");
        remainingByType.put(SUP, 1);
        Booking first = booking(STD, BUSINESS_DATE, DEC_06, null, null, "CONFIRMED");
        Booking second = booking(STD, BUSINESS_DATE, DEC_06, null, null, "CONFIRMED");
        Booking third = booking(STD, BUSINESS_DATE, DEC_06, null, null, "CONFIRMED");

        run()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.createdCount").value(2))
                .andExpect(jsonPath("$.data.upgradeCount").value(1))
                .andExpect(jsonPath("$.data.unassignable.length()").value(1))
                .andExpect(jsonPath("$.data.unassignable[0].reason").value("NO_ROOM"));

        List<String> reasons = jdbcTemplate.queryForList("SELECT reason FROM ai_proposal ORDER BY id", String.class);
        assertThat(reasons).anySatisfy(reason ->
                assertThat(reason).startsWith("같은 타입 빈 방 없음 → SUP 무상 업그레이드 74층 7401호"));
        assertThat(jdbcTemplate.queryForList("SELECT target_id FROM ai_proposal", Long.class))
                .hasSize(2)
                .isSubsetOf(first.reservationId(), second.reservationId(), third.reservationId());
    }

    @Test
    @DisplayName("다시 실행하면 이 영업일의 대기 중 배정 제안을 만료하고 새로 만든다")
    void rerunExpiresOld() throws Exception {
        data.room("7601", STD, "CLEAN", "{}");
        booking(STD, BUSINESS_DATE, DEC_06, null, null, "CONFIRMED");
        run().andExpect(status().isOk());

        run()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.createdCount").value(1))
                .andExpect(jsonPath("$.data.expiredCount").value(1));

        assertThat(jdbcTemplate.queryForList("SELECT status FROM ai_proposal ORDER BY id", String.class))
                .containsExactly("EXPIRED", "PROPOSED");
    }

    @Test
    @DisplayName("재방문 게스트는 이유에 우대를 적고, 청소가 끝난 방을 먼저 받는다")
    void revisitAndReadiness() throws Exception {
        data.room("7701", STD, "CLEAN", "{}");
        data.room("7801", STD, "DIRTY", "{}");
        Booking newcomer = booking(STD, BUSINESS_DATE, DEC_06, null, null, "CONFIRMED");
        Booking regular = booking(STD, BUSINESS_DATE, DEC_06, null, null, "CONFIRMED");
        revisitGuests.add(regular.guestId());

        run().andExpect(status().isOk()).andExpect(jsonPath("$.data.preferenceParsed").value(true));

        assertThat(JsonPath.<String>read(payloadOf(regular.reservationId()), "$.rooms[0].roomNo")).isEqualTo("7701");
        assertThat(reasonOf(regular.reservationId())).isEqualTo("선호 없음 → 77층 7701호, 청소 완료, 재방문 우대");
        assertThat(reasonOf(newcomer.reservationId())).isEqualTo("선호 없음 → 78층 7801호, 청소 확인 필요");
    }

    @Test
    @DisplayName("이전 손님이 퇴실 전인 방은 청소 완료이고 선호가 맞아도 빈 방보다 뒤로 미룬다")
    void guestStayingRoomComesAfterVacantRoom() throws Exception {
        stayingRoom("7801", "{HIGH_FLOOR}");
        data.room("7101", STD, "DIRTY", "{}");
        Booking target = booking(STD, BUSINESS_DATE, DEC_06, "고층 부탁", null, "CONFIRMED");
        llmAnswers(id -> List.of("HIGH_FLOOR"), row -> "요청 반영 → " + row.get("room"));

        run().andExpect(status().isOk()).andExpect(jsonPath("$.data.createdCount").value(1));

        assertThat(JsonPath.<List<String>>read(payloadOf(target.reservationId()), "$.rooms[*].roomNo"))
                .containsExactly("7101", "7801");
    }

    @Test
    @DisplayName("같은 타입에 빈 방이 없으면 업그레이드 대신 퇴실 전인 방을 제안하고 이유에 적는다")
    void guestStayingRoomIsLastChoice() throws Exception {
        stayingRoom("7801", "{}");
        data.room("7401", SUP, "CLEAN", "{}");
        remainingByType.put(SUP, 1);
        Booking target = booking(STD, BUSINESS_DATE, DEC_06, null, null, "CONFIRMED");
        llmAnswers(id -> List.of(), row -> "바로 입실 가능 → " + row.get("room"));

        run()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.createdCount").value(1))
                .andExpect(jsonPath("$.data.upgradeCount").value(0));

        assertThat(reasonOf(target.reservationId())).isEqualTo("선호 없음 → 78층 7801호, 이전 손님 퇴실 전");
        long proposalId = jdbcTemplate.queryForObject("SELECT id FROM ai_proposal", Long.class);
        mockMvc.perform(get("/api/proposals/{id}", proposalId).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.detail.check").value("CLEANING_NEEDED"))
                .andExpect(jsonPath("$.data.candidates[0].readiness").value("AFTER_CLEANING"));
    }

    @Test
    @DisplayName("만든 제안을 승인하면 1위 호실로 배정되고 배정에 제안 id가 남는다")
    void approveAppliesFirstRoom() throws Exception {
        long room = data.room("7901", STD, "CLEAN", "{}");
        Booking target = booking(STD, BUSINESS_DATE, DEC_06, null, null, "CONFIRMED");
        run().andExpect(status().isOk());
        long proposalId = jdbcTemplate.queryForObject("SELECT id FROM ai_proposal", Long.class);

        mockMvc.perform(post("/api/proposals/{id}/approve", proposalId).session(admin))
                .andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForObject("SELECT status FROM ai_proposal WHERE id = ?", String.class,
                proposalId)).isEqualTo("APPLIED");
        Map<String, Object> assignment = jdbcTemplate.queryForMap(
                "SELECT room_id, ai_proposal_id FROM room_assignment WHERE reservation_id = ? AND released_at IS NULL",
                target.reservationId());
        assertThat(assignment.get("room_id")).isEqualTo(room);
        assertThat(assignment.get("ai_proposal_id")).isEqualTo(proposalId);
    }

    @Test
    @DisplayName("하우스키핑 계정은 실행할 수 없다")
    void housekeepingForbidden() throws Exception {
        MockHttpSession housekeeper = data.login("auto-assign-hk", Role.HOUSEKEEPING);

        mockMvc.perform(post("/api/ai/room-assignments").session(housekeeper))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("LLM이 요청을 선호 태그로 풀면 맞는 호실을 고르고, LLM이 쓴 한 줄을 이유로 저장한다(FR-AI1-02, 06)")
    void llmInterpretsAndExplains() throws Exception {
        data.room("7901", STD, "CLEAN", "{HIGH_FLOOR,FAR_ELEVATOR}");
        data.room("7101", STD, "CLEAN", "{LOW_FLOOR,NEAR_ELEVATOR}");
        Booking quiet = booking(STD, BUSINESS_DATE, DEC_06, "조용한 방 부탁, 늦으면 010-1234-5678", null,
                "CONFIRMED");
        Booking plain = booking(STD, BUSINESS_DATE, DEC_06, null, null, "CONFIRMED");
        llmAnswers(id -> id == quiet.reservationId() ? List.of("HIGH_FLOOR", "FAR_ELEVATOR", "AWAY_FROM_ROAD")
                : List.of(), row -> "요청 반영 → " + row.get("room"));

        String body = run()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.createdCount").value(2))
                .andExpect(jsonPath("$.data.preferenceParsed").value(true))
                .andReturn().getResponse().getContentAsString();
        String batchId = JsonPath.read(body, "$.data.batchId");

        assertThat(JsonPath.<String>read(payloadOf(quiet.reservationId()), "$.rooms[0].roomNo")).isEqualTo("7901");
        assertThat(JsonPath.<Boolean>read(payloadOf(quiet.reservationId()), "$.preferenceParsed")).isTrue();
        assertThat(reasonOf(quiet.reservationId())).isEqualTo("요청 반영 → 79층 7901호");
        assertThat(reasonOf(plain.reservationId())).isEqualTo("요청 반영 → 71층 7101호");

        // 해석은 요청 글이 있는 예약만, 가린 값으로(BR-12)
        ArgumentCaptor<Prompt> prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, times(2)).call(prompts.capture());
        String interpretInput = prompts.getAllValues().getFirst().getUserMessage().getText();
        assertThat(interpretInput).contains("[연락처]").contains(String.valueOf(quiet.reservationId()))
                .doesNotContain(String.valueOf(plain.reservationId()));

        // 호출마다 기록: 기능, 모델, 묶음, 요청한 관리자. 이름·전화는 남지 않음(FR-AI-05)
        List<Map<String, Object>> logs = jdbcTemplate.queryForList("""
                SELECT feature, model, success, cached, batch_id::text AS batch_id, created_by, input_summary
                FROM ai_call_log ORDER BY id
                """);
        assertThat(logs).hasSize(2).allSatisfy(log -> {
            assertThat(log.get("feature")).isEqualTo("AI-1");
            assertThat(log.get("model")).isEqualTo("gpt-6.1-sol");
            assertThat(log.get("success")).isEqualTo(true);
            assertThat(log.get("cached")).isEqualTo(false);
            assertThat(log.get("batch_id")).isEqualTo(batchId);
            assertThat(log.get("created_by")).isEqualTo(adminId);
            assertThat((String) log.get("input_summary")).doesNotContain("010-1234").doesNotContain("자동");
        });
    }

    @Test
    @DisplayName("LLM 이유가 배정 호실을 적지 않으면 그 예약은 정형 문장을 쓴다")
    void invalidLlmReasonFallsBack() throws Exception {
        data.room("7901", STD, "CLEAN", "{HIGH_FLOOR,FAR_ELEVATOR}");
        Booking quiet = booking(STD, BUSINESS_DATE, DEC_06, "조용한 방", null, "CONFIRMED");
        llmAnswers(id -> List.of("HIGH_FLOOR", "FAR_ELEVATOR"), row -> "조용하고 좋은 방입니다");

        run().andExpect(status().isOk()).andExpect(jsonPath("$.data.preferenceParsed").value(true));

        assertThat(reasonOf(quiet.reservationId())).isEqualTo("고층·엘리베이터 원거리 요청 → 79층 7901호, 청소 완료");
    }

    @Test
    @DisplayName("LLM이 실패하면 1회 다시 보낸 뒤 규칙 결과로 제안하고, 실패한 호출도 모두 기록한다(FR-AI-06)")
    void llmFailureFallsBack() throws Exception {
        data.room("7901", STD, "CLEAN", "{}");
        Booking target = booking(STD, BUSINESS_DATE, DEC_06, "고층 부탁", null, "CONFIRMED");

        run().andExpect(status().isOk())
                .andExpect(jsonPath("$.data.createdCount").value(1))
                .andExpect(jsonPath("$.data.preferenceParsed").value(false));

        assertThat(reasonOf(target.reservationId())).isEqualTo(RoomAssignReasons.PARSE_FAILED
                + ". 선호 없음 → 79층 7901호, 청소 완료");
        // 해석 2번 + 이유 2번
        verify(chatModel, times(4)).call(any(Prompt.class));
        assertThat(jdbcTemplate.queryForList("SELECT success FROM ai_call_log", Boolean.class))
                .hasSize(4).containsOnly(false);
    }

    @Test
    @DisplayName("하루 호출 상한에 닿았으면 LLM을 부르지 않고 규칙 결과로 제안한다(FR-AI-08)")
    void dailyLimitSkipsLlm() throws Exception {
        jdbcTemplate.update("""
                INSERT INTO ai_call_log (feature, model, success, cached, created_at)
                SELECT 'AI-3', 'gpt-4.1', true, false, now() FROM generate_series(1, 300)
                """);
        data.room("7901", STD, "CLEAN", "{}");
        Booking target = booking(STD, BUSINESS_DATE, DEC_06, "욕조 있는 방", null, "CONFIRMED");

        run().andExpect(status().isOk()).andExpect(jsonPath("$.data.preferenceParsed").value(false));

        verify(chatModel, never()).call(any(Prompt.class));
        assertThat(reasonOf(target.reservationId())).startsWith(RoomAssignReasons.PARSE_FAILED);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM ai_call_log", Long.class)).isEqualTo(300);
    }

    // 해석 요청이면 예약 id별 태그를, 이유 요청이면 받은 사실(row)로 만든 문장을 돌려주는 고정 응답
    private void llmAnswers(Function<Long, List<String>> tags, Function<Map<String, Object>, String> reason) {
        when(chatModel.call(any(Prompt.class))).thenAnswer(invocation -> {
            Prompt prompt = invocation.getArgument(0);
            List<Map<String, Object>> rows = JsonPath.read(prompt.getUserMessage().getText(), "$");
            boolean interpret = prompt.getSystemMessage().getText().contains("태그 중 요청에 해당하는");
            List<Map<String, Object>> items = rows.stream().map(row -> {
                long id = ((Number) row.get("reservationId")).longValue();
                return interpret
                        ? Map.<String, Object>of("reservationId", id, "tags", tags.apply(id))
                        : Map.<String, Object>of("reservationId", id, "reason", reason.apply(row));
            }).toList();
            String text = JSON.writeValueAsString(Map.of("items", items));
            return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
        });
    }

    private void stayingRoom(String roomNo, String features) {
        long roomId = data.room(roomNo, STD, "CLEAN", features);
        Booking stayer = booking(STD, BUSINESS_DATE.minusDays(2), BUSINESS_DATE, null, null, "IN_HOUSE");
        data.assignment(stayer.reservationId(), roomId, BUSINESS_DATE.minusDays(2), BUSINESS_DATE);
        data.checkedIn(stayer.reservationId(), adminId);
    }

    private ResultActions run() throws Exception {
        return mockMvc.perform(post("/api/ai/room-assignments").session(admin));
    }

    private Booking booking(long roomTypeId, LocalDate checkIn, LocalDate checkOut, String specialRequest,
            LocalTime eta, String status) {
        long guestId = data.guest("자동", null);
        long reservationId = data.reservation(guestId, roomTypeId, checkIn, checkOut);
        Booking booking = new Booking(reservationId, guestId, roomTypeId, checkIn, checkOut, status, specialRequest,
                eta, 3);
        bookings.put(reservationId, booking);
        return booking;
    }

    private String payloadOf(long reservationId) {
        return jdbcTemplate.queryForObject("""
                SELECT payload::text FROM ai_proposal WHERE target_id = ? AND status = 'PROPOSED'
                """, String.class, reservationId);
    }

    private String reasonOf(long reservationId) {
        return jdbcTemplate.queryForObject("""
                SELECT reason FROM ai_proposal WHERE target_id = ? AND status = 'PROPOSED'
                """, String.class, reservationId);
    }
}
