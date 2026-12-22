package com.ssafy.hotelpms.sales;

import com.ssafy.hotelpms.contract.inventory.RoomCountContract;
import com.ssafy.hotelpms.contract.query.SalesQueryContract;
import com.ssafy.hotelpms.contract.reservation.ArrivalQueryContract;
import com.ssafy.hotelpms.contract.reservation.NightRateContract;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationStatusContract;
import com.ssafy.hotelpms.contract.reservation.ReservationSummary;
import com.ssafy.hotelpms.sales.inventory.service.RoomCountContractService;
import com.ssafy.hotelpms.sales.reservation.service.ReservationChangeContractService;
import com.ssafy.hotelpms.sales.reservation.service.ReservationQueryContractService;
import com.ssafy.hotelpms.sales.reservation.service.ReservationStatusContractService;
import com.ssafy.hotelpms.sales.reservation.service.SalesQueryContractService;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SalesContractService implements
        ReservationStatusContract,
        ReservationChangeContract,
        RoomCountContract,
        NightRateContract,
        ArrivalQueryContract,
        SalesQueryContract,
        ReservationQueryContract {

    private final ReservationStatusContractService statusService;
    private final ReservationChangeContractService changeService;
    private final RoomCountContractService roomCountService;
    private final ReservationQueryContractService queryService;
    private final SalesQueryContractService salesQueryService;

    @Override
    public ReservationSummary checkIn(CheckInCommand command) {
        return statusService.checkIn(command);
    }

    @Override
    public ReservationSummary checkOut(CheckOutCommand command) {
        return statusService.checkOut(command);
    }

    @Override
    public NoShowResult markNoShow(NoShowCommand command) {
        return statusService.markNoShow(command);
    }

    @Override
    public ReservationSummary departEarly(DepartEarlyCommand command) {
        return changeService.departEarly(command);
    }

    @Override
    public ReservationSummary extendStay(ExtendStayCommand command) {
        return changeService.extendStay(command);
    }

    @Override
    public ReservationSummary upgrade(UpgradeCommand command) {
        return changeService.upgrade(command);
    }

    @Override
    public ReservationSummary revertUpgrade(RevertUpgradeCommand command) {
        return changeService.revertUpgrade(command);
    }

    @Override
    public ReservationSummary touchForAssignment(TouchCommand command) {
        return changeService.touchForAssignment(command);
    }

    @Override
    public void reduceForOutOfOrder(OutOfOrderCommand command) {
        roomCountService.reduceForOutOfOrder(command);
    }

    @Override
    public void restoreForOutOfOrder(OutOfOrderCommand command) {
        roomCountService.restoreForOutOfOrder(command);
    }

    @Override
    public void changeRoomCount(RoomCountCommand command) {
        roomCountService.changeRoomCount(command);
    }

    @Override
    public List<RoomCount> findCounts(long roomTypeId, LocalDate from, LocalDate to) {
        return roomCountService.findCounts(roomTypeId, from, to);
    }

    @Override
    public List<ReservationView> findReservations(Collection<Long> reservationIds) {
        return queryService.findReservations(reservationIds);
    }

    @Override
    public List<ReservationView> findFrontDesk(LocalDate businessDate) {
        return queryService.findFrontDesk(businessDate);
    }

    @Override
    public List<ReservationView> findStaying(LocalDate from, LocalDate to) {
        return queryService.findStaying(from, to);
    }

    @Override
    public List<ReservationView> findByGuest(long guestId) {
        return queryService.findByGuest(guestId);
    }

    @Override
    public List<GuestStayCount> countStays(Collection<Long> guestIds) {
        return queryService.countStays(guestIds);
    }

    @Override
    public NoShowPreview previewNoShow(long reservationId, LocalDate businessDate) {
        return statusService.previewNoShow(reservationId, businessDate);
    }

    @Override
    public List<NightRate> findNightRates(long reservationId) {
        return queryService.findNightRates(reservationId);
    }

    @Override
    public Map<Long, List<NightRate>> findNightRates(Collection<Long> reservationIds) {
        return queryService.findNightRates(reservationIds);
    }

    @Override
    public List<Arrival> findArrivals(LocalDate checkInDate) {
        return queryService.findArrivals(checkInDate);
    }

    @Override
    public ReservationPage searchReservations(ReservationSearch condition) {
        return salesQueryService.searchReservations(condition);
    }

    @Override
    public List<Availability> findAvailability(LocalDate from, LocalDate to) {
        return salesQueryService.findAvailability(from, to);
    }

    @Override
    public List<ChannelSales> findChannelSales(LocalDate from, LocalDate to) {
        return salesQueryService.findChannelSales(from, to);
    }

    @Override
    public List<StopSell> findStopSells(LocalDate from, LocalDate to) {
        return salesQueryService.findStopSells(from, to);
    }

    @Override
    public List<OverbookingCase> findOpenOverbookings() {
        return salesQueryService.findOpenOverbookings();
    }
}
