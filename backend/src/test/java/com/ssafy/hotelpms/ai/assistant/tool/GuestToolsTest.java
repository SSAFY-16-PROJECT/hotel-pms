package com.ssafy.hotelpms.ai.assistant.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.hotelpms.ai.assistant.domain.AssistantTurn;
import com.ssafy.hotelpms.ai.assistant.tool.GuestTools.GuestRow;
import com.ssafy.hotelpms.ai.assistant.tool.GuestTools.GuestSearchResult;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.GuestStayCount;
import com.ssafy.hotelpms.operations.guest.service.GuestContractService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;

class GuestToolsTest {

    GuestContractService guestContractService;
    ReservationQueryContract reservationQueryContract;
    GuestTools tools;
    AssistantTurn turn;
    ToolContext context;

    @BeforeEach
    void setUp() {
        guestContractService = mock(GuestContractService.class);
        reservationQueryContract = mock(ReservationQueryContract.class);
        tools = new GuestTools(guestContractService, reservationQueryContract);
        turn = new AssistantTurn(1L, LocalDate.parse("2026-12-21"), UUID.randomUUID());
        context = new ToolContext(Map.of(AssistantTurn.KEY, turn));
    }

    @Test
    @DisplayName("이름으로 찾은 게스트의 번호와 지난 숙박 수만 준다. 숙박 기록이 없으면 0")
    void searchesGuests() {
        when(guestContractService.searchGuestIds("김민수")).thenReturn(List.of(11L, 12L));
        when(reservationQueryContract.countStays(List.of(11L, 12L)))
                .thenReturn(List.of(new GuestStayCount(11L, 3, LocalDate.parse("2026-11-02"))));

        GuestSearchResult result = tools.searchGuests(" 김민수 ", context);

        assertThat(result.totalCount()).isEqualTo(2);
        assertThat(result.guests()).containsExactly(new GuestRow(11L, 3), new GuestRow(12L, 0));
        assertThat(turn.getOutputs().getFirst().table()).isNull();
        assertThat(turn.getOutputs().getFirst().conditions()).isEmpty();
    }

    @Test
    @DisplayName("찾은 게스트가 없으면 숙박 수를 읽지 않는다")
    void noGuests() {
        when(guestContractService.searchGuestIds("없는이름")).thenReturn(List.of());

        assertThat(tools.searchGuests("없는이름", context).totalCount()).isZero();
        verify(reservationQueryContract, never()).countStays(anyCollection());
    }

    @Test
    @DisplayName("이름이 비면 막는다")
    void rejectsBlankName() {
        assertThatThrownBy(() -> tools.searchGuests(" ", context))
                .isInstanceOf(ToolInputException.class)
                .hasMessage("찾을 이름을 주십시오.");
    }
}
