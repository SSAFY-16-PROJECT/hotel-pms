package com.ssafy.hotelpms.ai.assistant.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.hotelpms.ai.assistant.domain.AssistantTurn;
import com.ssafy.hotelpms.ai.assistant.dto.ToolOutput;
import com.ssafy.hotelpms.ai.assistant.tool.ReservationTools.AvailabilityResult;
import com.ssafy.hotelpms.ai.assistant.tool.ReservationTools.AvailabilityRow;
import com.ssafy.hotelpms.ai.assistant.tool.ReservationTools.ReservationRow;
import com.ssafy.hotelpms.ai.assistant.tool.ReservationTools.ReservationSearchResult;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.RoomCount;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.GuestStayCount;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import tools.jackson.databind.json.JsonMapper;

class ReservationToolsTest {

    private static final LocalDate FROM = LocalDate.parse("2026-12-21");
    private static final LocalDate TO = LocalDate.parse("2026-12-27");

    ReservationQueryContract reservationQueryContract;
    RoomTypeQueryContract roomTypeQueryContract;
    RoomCountContract roomCountContract;
    ReservationTools tools;
    AssistantTurn turn;
    ToolContext context;

    @BeforeEach
    void setUp() {
        reservationQueryContract = mock(ReservationQueryContract.class);
        roomTypeQueryContract = mock(RoomTypeQueryContract.class);
        roomCountContract = mock(RoomCountContract.class);
        tools = new ReservationTools(reservationQueryContract, roomTypeQueryContract, roomCountContract);
        turn = new AssistantTurn(1L, FROM, UUID.randomUUID());
        context = new ToolContext(Map.of(AssistantTurn.KEY, turn));
        when(roomTypeQueryContract.findRoomTypes()).thenReturn(List.of(
                new RoomTypeItem(1L, "STD", "스탠다드", 1, 3, true),
                new RoomTypeItem(3L, "DLX", "디럭스", 3, 4, true),
                new RoomTypeItem(4L, "STE", "스위트", 4, 4, false)));
        when(reservationQueryContract.countStays(anyCollection()))
                .thenReturn(List.of(new GuestStayCount(71L, 2, FROM.minusMonths(1))));
    }

    @Test
    @DisplayName("기간 검색: 도착일이 기간 안인 확정·투숙 중 예약만, 미리 센 상태별·출처별·재방문 수")
    void searchesByPeriod() {
        when(reservationQueryContract.findStaying(FROM, TO)).thenReturn(List.of(
                view("R0", "IN_HOUSE", "FRONT", 70L, 1L, FROM.minusDays(2)),
                view("R1", "CONFIRMED", "MOCK_OTA", 71L, 3L, FROM),
                view("R2", "CONFIRMED", "FRONT", 72L, 1L, TO),
                view("R3", "IN_HOUSE", "MOCK_OTA", 73L, 3L, FROM.plusDays(1))));

        ReservationSearchResult result = tools.searchReservations(FROM.toString(), TO.toString(), null, null, null,
                null, context);

        assertThat(result.rows()).extracting(ReservationRow::reservationNo).containsExactly("R1", "R2", "R3");
        assertThat(result.totalCount()).isEqualTo(3);
        assertThat(result.statuses()).isEqualTo("CONFIRMED,IN_HOUSE");
        assertThat(result.byStatus()).containsExactlyInAnyOrderEntriesOf(Map.of("CONFIRMED", 2, "IN_HOUSE", 1));
        assertThat(result.bySource()).containsExactlyInAnyOrderEntriesOf(Map.of("MOCK_OTA", 2, "FRONT", 1));
        assertThat(result.revisitCount()).isEqualTo(1);
        assertThat(result.rows().getFirst().stayCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("타입은 현재 타입으로, 출처와 재방문만으로 거른다")
    void filtersByTypeSourceAndRevisit() {
        when(reservationQueryContract.findStaying(FROM, TO)).thenReturn(List.of(
                view("R1", "CONFIRMED", "MOCK_OTA", 71L, 3L, FROM),
                view("R2", "CONFIRMED", "FRONT", 72L, 3L, FROM),
                view("R3", "CONFIRMED", "MOCK_OTA", 73L, 1L, FROM)));

        assertThat(tools.searchReservations(FROM.toString(), TO.toString(), "dlx", null, null, null, context)
                .rows()).extracting(ReservationRow::reservationNo).containsExactly("R1", "R2");
        assertThat(tools.searchReservations(FROM.toString(), TO.toString(), null, "MOCK_OTA", null, true, context)
                .rows()).extracting(ReservationRow::reservationNo).containsExactly("R1");
    }

    @Test
    @DisplayName("게스트 검색은 모든 상태, 기간을 주면 도착일로 거른다")
    void searchesByGuest() {
        when(reservationQueryContract.findByGuest(71L)).thenReturn(List.of(
                view("R9", "CANCELLED", "FRONT", 71L, 1L, FROM.plusDays(3)),
                view("R8", "CHECKED_OUT", "FRONT", 71L, 1L, FROM.minusMonths(1))));

        ReservationSearchResult all = tools.searchReservations(null, null, null, null, 71L, null, context);
        ReservationSearchResult inPeriod = tools.searchReservations(FROM.toString(), TO.toString(), null, null, 71L,
                null, context);

        assertThat(all.statuses()).isEqualTo("ALL");
        assertThat(all.rows()).extracting(ReservationRow::status).containsExactly("CANCELLED", "CHECKED_OUT");
        assertThat(inPeriod.rows()).extracting(ReservationRow::reservationNo).containsExactly("R9");
        verify(reservationQueryContract, never()).findStaying(any(), any());
    }

    @Test
    @DisplayName("기간도 게스트도 없거나, 기간이 1년을 넘거나, 날짜 모양이 틀리면 막는다")
    void rejectsBadInput() {
        assertThatThrownBy(() -> tools.searchReservations(null, null, null, null, null, null, context))
                .isInstanceOf(ToolInputException.class).hasMessageContaining("guestId");
        assertThatThrownBy(() -> tools.searchReservations("2026-01-01", "2027-01-02", null, null, null, null, context))
                .isInstanceOf(ToolInputException.class).hasMessage("기간을 366일 이내로 줄이십시오.");
        assertThatThrownBy(() -> tools.searchReservations("12/21", TO.toString(), null, null, null, null, context))
                .isInstanceOf(ToolInputException.class).hasMessage("날짜는 2026-12-21 모양으로 주십시오.");
        assertThatThrownBy(() -> tools.searchReservations(TO.toString(), FROM.toString(), null, null, null, null,
                context)).isInstanceOf(ToolInputException.class).hasMessage("시작일이 끝일보다 늦습니다.");
        assertThatThrownBy(() -> tools.searchReservations(FROM.toString(), TO.toString(), null, "WEB", null, null,
                context)).isInstanceOf(ToolInputException.class).hasMessageContaining("FRONT");
    }

    @Test
    @DisplayName("화면 링크는 같은 기간·출처·상태의 예약 목록, 결과에 개인정보가 없다")
    void recordsOutputWithoutPersonalData() {
        when(reservationQueryContract.findStaying(FROM, TO)).thenReturn(List.of(
                view("R1", "CONFIRMED", "MOCK_OTA", 71L, 3L, FROM)));

        ReservationSearchResult result = tools.searchReservations(FROM.toString(), TO.toString(), null, "MOCK_OTA",
                null, null, context);

        ToolOutput output = turn.getOutputs().getFirst();
        assertThat(output.links().getFirst().query()).containsExactlyInAnyOrderEntriesOf(Map.of(
                "from", "2026-12-21", "to", "2026-12-27", "source", "MOCK_OTA", "status", "CONFIRMED,IN_HOUSE"));
        String json = JsonMapper.builder().build().writeValueAsString(List.of(result, output));
        assertThat(json).doesNotContain("예약자").doesNotContain("고층 부탁").doesNotContain("OTA-");
    }

    @Test
    @DisplayName("남은 객실: 판매 중인 타입만, 날짜 순, 여러 날 예약 가능한 수, 음수 그대로, 빠진 날 알림")
    void availability() {
        when(roomCountContract.findCounts(1L, FROM, FROM.plusDays(1))).thenReturn(List.of(
                new RoomCount(FROM, 40, 1, 30), new RoomCount(FROM.plusDays(1), 40, 1, 36)));
        when(roomCountContract.findCounts(3L, FROM, FROM.plusDays(1))).thenReturn(List.of(
                new RoomCount(FROM, 12, 0, 13)));

        AvailabilityResult result = tools.findAvailability(FROM.toString(), FROM.plusDays(1).toString(), context);

        assertThat(result.rows()).extracting(AvailabilityRow::date, AvailabilityRow::roomTypeCode,
                        AvailabilityRow::availableRooms)
                .containsExactly(tuple(FROM, "STD", 9),
                        tuple(FROM, "DLX", -1),
                        tuple(FROM.plusDays(1), "STD", 3));
        assertThat(result.minAvailableByType()).containsExactly(entry("STD", 3),
                entry("DLX", -1));
        assertThat(result.typesWithMissingDates()).containsExactly("DLX");
        verify(roomCountContract, never()).findCounts(eq(4L), any(), any());
        assertThat(turn.getOutputs().getFirst().links().getFirst().path()).isEqualTo("/inventory");
    }

    @Test
    @DisplayName("남은 객실은 14일까지, 모든 행을 모델에 준다")
    void availabilityLimit() {
        when(roomCountContract.findCounts(anyLong(), any(), any())).thenAnswer(invocation -> {
            LocalDate from = invocation.getArgument(1);
            return from.datesUntil(((LocalDate) invocation.getArgument(2)).plusDays(1))
                    .map(date -> new RoomCount(date, 10, 0, 5)).toList();
        });

        AvailabilityResult result = tools.findAvailability(FROM.toString(), FROM.plusDays(13).toString(), context);

        assertThat(result.rows()).hasSize(28);
        assertThatThrownBy(() -> tools.findAvailability(FROM.toString(), FROM.plusDays(14).toString(), context))
                .isInstanceOf(ToolInputException.class).hasMessage("기간을 14일 이내로 줄이십시오.");
    }

    private static ReservationView view(String reservationNo, String status, String source, long guestId,
            long roomTypeId, LocalDate checkIn) {
        return new ReservationView(1L, reservationNo, status, source, "OTA-" + reservationNo, guestId, "예약자",
                roomTypeId, roomTypeId, "FLEX", checkIn, checkIn.plusDays(2), 2, 0, "고층 부탁",
                LocalTime.of(15, 0), "FREE_CANCEL", 300000L, 0);
    }
}
