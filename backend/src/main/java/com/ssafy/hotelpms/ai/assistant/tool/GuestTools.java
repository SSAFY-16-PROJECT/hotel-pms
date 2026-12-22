package com.ssafy.hotelpms.ai.assistant.tool;

import com.ssafy.hotelpms.ai.assistant.dto.ToolOutput;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.GuestStayCount;
import com.ssafy.hotelpms.operations.guest.service.GuestContractService;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class GuestTools {

    private final GuestContractService guestContractService;
    private final ReservationQueryContract reservationQueryContract;

    @Tool(description = "게스트를 이름으로 찾아 guestId와 지난 숙박 수를 준다. 예약은 guestId로 searchReservations에서 찾는다")
    public GuestSearchResult searchGuests(
            @ToolParam(description = "이름(한글·영문, 일부도 됨)") String name,
            ToolContext context) {
        if (name == null || name.isBlank()) {
            throw new ToolInputException("찾을 이름을 주십시오.");
        }
        List<Long> guestIds = guestContractService.searchGuestIds(name.strip());
        Map<Long, Integer> stays = guestIds.isEmpty() ? Map.of()
                : reservationQueryContract.countStays(guestIds).stream()
                        .collect(Collectors.toMap(GuestStayCount::guestId, GuestStayCount::checkedOutCount));
        List<GuestRow> guests = guestIds.stream()
                .map(guestId -> new GuestRow(guestId, stays.getOrDefault(guestId, 0)))
                .toList();

        ToolSupport.turn(context).add(new ToolOutput("searchGuests", null, guests.size(), List.of(), List.of()));
        return new GuestSearchResult(guests.size(), ToolSupport.head(guests));
    }

    public record GuestSearchResult(int totalCount, List<GuestRow> guests) {
    }

    public record GuestRow(long guestId, int stayCount) {
    }
}
