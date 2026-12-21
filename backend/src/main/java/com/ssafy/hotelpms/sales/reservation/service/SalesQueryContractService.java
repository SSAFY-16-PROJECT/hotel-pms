package com.ssafy.hotelpms.sales.reservation.service;

import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.Availability;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.ChannelSales;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.OverbookingCase;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.ReservationItem;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.ReservationPage;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.ReservationSearch;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.StopSell;
import com.ssafy.hotelpms.sales.exception.SalesErrorCode;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository.InventoryRow;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository;
import com.ssafy.hotelpms.sales.reservation.domain.ReservationSource;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationJdbcRepository.ReservationRow;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationJdbcRepository.SearchCondition;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationJdbcRepository.SourceSales;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationJdbcRepository;
import com.ssafy.hotelpms.sales.roomtype.domain.RoomType;
import com.ssafy.hotelpms.sales.roomtype.repository.RoomTypeRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SalesQueryContractService {

    static final int MAX_ITEMS = 100;

    private final ReservationJdbcRepository reservationJdbcRepository;
    private final InventoryJdbcRepository inventoryJdbcRepository;
    private final RoomTypeRepository roomTypeRepository;

    public ReservationPage searchReservations(ReservationSearch search) {
        String reservationNo = blankToNull(search.reservationNo());
        SearchCondition condition;
        if (reservationNo != null) {
            condition = new SearchCondition(null, List.of(), null, null, null, List.of(), null, null, null,
                    reservationNo);
        } else {
            checkRange(search.from(), search.to());
            List<String> statuses = search.statuses() == null ? List.of() : search.statuses();
            condition = new SearchCondition(null, List.of(), search.from(), search.to(), null, statuses,
                    blankToNull(search.source()), blankToNull(search.roomTypeCode()), search.guestId(), null);
        }
        List<ReservationRow> rows = reservationJdbcRepository.search(condition);
        List<ReservationItem> items = rows.stream()
                .limit(MAX_ITEMS)
                .map(row -> new ReservationItem(row.id(), row.reservationNo(), row.guestId(), row.roomTypeCode(),
                        row.checkInDate(), row.checkOutDate(), row.status(), row.source(), row.totalAmount()))
                .toList();
        return new ReservationPage(rows.size(), items);
    }

    public List<Availability> findAvailability(LocalDate from, LocalDate to) {
        checkRange(from, to);
        return inventoryByDate(from, to, (type, row) -> List.of(new Availability(row.date(), type.getCode(),
                row.actualRooms(), row.soldCount(), row.frontAvailable())));
    }

    public List<ChannelSales> findChannelSales(LocalDate from, LocalDate to) {
        checkRange(from, to);
        Map<String, SourceSales> bySource = reservationJdbcRepository.findSourceSales(from, to).stream()
                .collect(Collectors.toMap(SourceSales::source, Function.identity()));
        return List.of(ReservationSource.FRONT.name(), ReservationSource.MOCK_OTA.name()).stream()
                .map(source -> {
                    SourceSales sales = bySource.get(source);
                    return sales == null
                            ? new ChannelSales(source, 0, 0)
                            : new ChannelSales(source, sales.reservationCount(), sales.revenue());
                })
                .toList();
    }

    public List<StopSell> findStopSells(LocalDate from, LocalDate to) {
        checkRange(from, to);
        return inventoryByDate(from, to, (type, row) -> row.stopSell()
                ? List.of(new StopSell(row.date(), type.getCode()))
                : List.of());
    }

    public List<OverbookingCase> findOpenOverbookings() {
        return reservationJdbcRepository.findOpenOverbookings().stream()
                .map(row -> new OverbookingCase(row.id(), row.stayDate(), row.roomTypeCode(), row.overCount(),
                        row.status()))
                .toList();
    }

    private <T> List<T> inventoryByDate(LocalDate from, LocalDate to, RowMapper<T> mapper) {
        Map<Long, List<InventoryRow>> rowsByType = inventoryJdbcRepository.findRowsByType(from, to);
        List<Dated<T>> results = new ArrayList<>();
        for (RoomType type : roomTypeRepository.findAllByOrderByRankAsc()) {
            if (!type.isOnSale()) {
                continue;
            }
            for (InventoryRow row : rowsByType.getOrDefault(type.getId(), List.of())) {
                mapper.map(type, row).forEach(value -> results.add(new Dated<>(row.date(), type.getRank(), value)));
            }
        }
        return results.stream()
                .sorted(Comparator.comparing(Dated<T>::date).thenComparingInt(Dated::rank))
                .map(Dated::value)
                .toList();
    }

    private static void checkRange(LocalDate from, LocalDate to) {
        List<FieldErrorResponse> errors = new ArrayList<>();
        if (from == null) {
            errors.add(new FieldErrorResponse("from", "시작 날짜가 필요합니다"));
        }
        if (to == null) {
            errors.add(new FieldErrorResponse("to", "끝 날짜가 필요합니다"));
        }
        if (from != null && to != null && to.isBefore(from)) {
            errors.add(new FieldErrorResponse("to", "끝 날짜는 시작 날짜 이후여야 합니다"));
        }
        if (!errors.isEmpty()) {
            CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
            throw new CustomException(errorCode, errorCode.getMessage(), errors);
        }
        if (to.isAfter(from.plusYears(1))) {
            throw new CustomException(SalesErrorCode.RANGE_TOO_LARGE);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private interface RowMapper<T> {
        List<T> map(RoomType type, InventoryRow row);
    }

    private record Dated<T>(LocalDate date, int rank, T value) {
    }
}
