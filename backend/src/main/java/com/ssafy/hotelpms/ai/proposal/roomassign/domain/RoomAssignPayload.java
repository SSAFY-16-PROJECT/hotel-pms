package com.ssafy.hotelpms.ai.proposal.roomassign.domain;

import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAllocator.Allocation;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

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
