package com.ssafy.hotelpms.ai.proposal.roomassign.domain;

import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAllocator.Allocation;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

// ROOM_ASSIGN payload(10 5.1). 게스트 이름은 넣지 않고 guestId만, 특별 요청은 가린 값(BR-12)
// rooms는 후보 1~3위: 1위가 배분한 방, 2~3위가 대안
public record RoomAssignPayload(
        long requestedBy,
        long reservationId,
        String reservationNo,
        long guestId,
        String roomTypeCode,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        String eta,
        String specialRequest,
        List<String> preferences,
        boolean preferenceParsed,
        List<Room> rooms) {

    public static RoomAssignPayload of(Allocation allocation, String roomTypeCode, long requestedBy) {
        ArrivalRequest arrival = allocation.arrival();
        List<Room> rooms = new ArrayList<>();
        Stream.concat(Stream.of(allocation.room()), allocation.alternatives().stream())
                .forEach(score -> rooms.add(Room.of(rooms.size() + 1, score)));
        return new RoomAssignPayload(requestedBy, arrival.reservationId(), arrival.reservationNo(),
                arrival.guestId(), roomTypeCode, arrival.checkInDate(), arrival.checkOutDate(),
                arrival.eta() == null ? null : arrival.eta().toString(), arrival.specialRequest(),
                allocation.preference().tags(), allocation.preference().parsed(), rooms);
    }

    public record Room(int rank, long roomId, String roomNo, String roomTypeCode, List<String> matched, int score,
            boolean upgrade) {

        static Room of(int rank, RoomScore score) {
            RoomOption room = score.room();
            return new Room(rank, room.roomId(), room.roomNo(), room.roomTypeCode(), score.matched(), score.score(),
                    room.isUpgrade());
        }
    }
}
