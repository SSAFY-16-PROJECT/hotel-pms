package com.ssafy.hotelpms.operations.nightaudit.service;

import com.ssafy.hotelpms.contract.inventory.RoomCountContract;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.RoomCount;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingResult.ReconcileWarning;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingResult.ReconcileWarning.Kind;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.domain.RoomOutOfOrder;
import com.ssafy.hotelpms.operations.room.repository.RoomOutOfOrderRepository;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class ReconcileStep {

    private static final int DAYS = 365;

    private final RoomCountContract roomCountContract;
    private final RoomTypeQueryContract roomTypeQueryContract;
    private final ReservationQueryContract reservationQueryContract;
    private final RoomOutOfOrderRepository roomOutOfOrderRepository;
    private final RoomRepository roomRepository;

    @Transactional(readOnly = true)
    public List<ReconcileWarning> check(LocalDate businessDate) {
        LocalDate lastDate = businessDate.plusDays(DAYS);
        Map<TypeDate, Integer> soldCounts = countSold(businessDate, lastDate);
        Map<TypeDate, Integer> outOfOrderCounts = countOutOfOrder(businessDate, lastDate);

        List<ReconcileWarning> warnings = new ArrayList<>();
        for (RoomTypeItem type : roomTypeQueryContract.findRoomTypes()) {
            for (RoomCount row : roomCountContract.findCounts(type.id(), businessDate, lastDate)) {
                TypeDate key = new TypeDate(type.id(), row.stayDate());
                addIfDifferent(warnings, Kind.SOLD_COUNT, type, row.stayDate(),
                        soldCounts.getOrDefault(key, 0), row.soldCount());
                addIfDifferent(warnings, Kind.OUT_OF_ORDER_COUNT, type, row.stayDate(),
                        outOfOrderCounts.getOrDefault(key, 0), row.outOfOrderCount());
            }
        }
        return warnings;
    }

    private Map<TypeDate, Integer> countSold(LocalDate from, LocalDate to) {
        Map<TypeDate, Integer> counts = new HashMap<>();
        for (ReservationView reservation : reservationQueryContract.findStaying(from, to)) {
            countDays(counts, reservation.roomTypeId(), later(reservation.checkInDate(), from),
                    earlier(reservation.checkOutDate().minusDays(1), to));
        }
        return counts;
    }

    private Map<TypeDate, Integer> countOutOfOrder(LocalDate from, LocalDate to) {
        List<RoomOutOfOrder> periods = roomOutOfOrderRepository.findOverlapping(from, to);
        Map<Long, Long> typeIds = roomRepository
                .findAllById(periods.stream().map(RoomOutOfOrder::getRoomId).distinct().toList()).stream()
                .collect(Collectors.toMap(Room::getId, Room::getRoomTypeId));
        Map<TypeDate, Integer> counts = new HashMap<>();
        for (RoomOutOfOrder period : periods) {
            countDays(counts, typeIds.get(period.getRoomId()), later(period.getStartDate(), from),
                    earlier(period.getEndDate(), to));
        }
        return counts;
    }

    private static void countDays(Map<TypeDate, Integer> counts, long roomTypeId, LocalDate startDate,
            LocalDate lastDate) {
        startDate.datesUntil(lastDate.plusDays(1))
                .forEach(date -> counts.merge(new TypeDate(roomTypeId, date), 1, Integer::sum));
    }

    private static void addIfDifferent(List<ReconcileWarning> warnings, Kind kind, RoomTypeItem type,
            LocalDate stayDate, int expected, int actual) {
        if (expected != actual) {
            warnings.add(new ReconcileWarning(kind, type.code(), stayDate, expected, actual));
        }
    }

    private static LocalDate later(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalDate earlier(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }

    private record TypeDate(long roomTypeId, LocalDate date) {
    }
}
