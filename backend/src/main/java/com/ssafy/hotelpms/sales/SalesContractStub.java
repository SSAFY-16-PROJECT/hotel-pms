package com.ssafy.hotelpms.sales;

import com.ssafy.hotelpms.contract.inventory.RoomCountContract;
import com.ssafy.hotelpms.contract.query.SalesQueryContract;
import com.ssafy.hotelpms.contract.reservation.ArrivalQueryContract;
import com.ssafy.hotelpms.contract.reservation.NightRateContract;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationStatusContract;
import com.ssafy.hotelpms.contract.reservation.ReservationSummary;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class SalesContractStub implements
        ReservationStatusContract,
        ReservationChangeContract,
        RoomCountContract,
        NightRateContract,
        ArrivalQueryContract,
        SalesQueryContract,
        ReservationQueryContract {

    @Override
    public ReservationSummary checkIn(CheckInCommand command) {
        return summary(command.reservationId(), "IN_HOUSE");
    }

    @Override
    public ReservationSummary checkOut(CheckOutCommand command) {
        return summary(command.reservationId(), "CHECKED_OUT");
    }

    @Override
    public NoShowResult markNoShow(NoShowCommand command) {
        return new NoShowResult(summary(command.reservationId(), "NO_SHOW"), 0, 0);
    }

    @Override
    public ReservationSummary departEarly(DepartEarlyCommand command) {
        return summary(command.reservationId(), "IN_HOUSE");
    }

    @Override
    public ReservationSummary extendStay(ExtendStayCommand command) {
        return summary(command.reservationId(), "IN_HOUSE");
    }

    @Override
    public ReservationSummary upgrade(UpgradeCommand command) {
        return summary(command.reservationId(), "CONFIRMED");
    }

    @Override
    public ReservationSummary revertUpgrade(RevertUpgradeCommand command) {
        return summary(command.reservationId(), "CONFIRMED");
    }

    @Override
    public ReservationSummary touchForAssignment(TouchCommand command) {
        return summary(command.reservationId(), "CONFIRMED");
    }

    @Override
    public void reduceForOutOfOrder(OutOfOrderCommand command) {
    }

    @Override
    public void restoreForOutOfOrder(OutOfOrderCommand command) {
    }

    @Override
    public void changeRoomCount(RoomCountCommand command) {
    }

    @Override
    public List<RoomCount> findCounts(long roomTypeId, LocalDate from, LocalDate to) {
        return List.of();
    }

    @Override
    public List<ReservationView> findReservations(Collection<Long> reservationIds) {
        return List.of();
    }

    @Override
    public List<ReservationView> findFrontDesk(LocalDate businessDate) {
        return List.of();
    }

    @Override
    public List<ReservationView> findStaying(LocalDate from, LocalDate to) {
        return List.of();
    }

    @Override
    public List<ReservationView> findByGuest(long guestId) {
        return List.of();
    }

    @Override
    public List<GuestStayCount> countStays(Collection<Long> guestIds) {
        return List.of();
    }

    @Override
    public List<NightRate> findNightRates(long reservationId) {
        return List.of();
    }

    @Override
    public Map<Long, List<NightRate>> findNightRates(Collection<Long> reservationIds) {
        return Map.of();
    }

    @Override
    public List<Arrival> findArrivals(LocalDate checkInDate) {
        return List.of();
    }

    @Override
    public List<ReservationItem> searchReservations(ReservationSearch condition) {
        return List.of();
    }

    @Override
    public List<Availability> findAvailability(LocalDate from, LocalDate to) {
        return List.of();
    }

    @Override
    public List<ChannelSales> findChannelSales(LocalDate from, LocalDate to) {
        return List.of();
    }

    @Override
    public List<StopSell> findStopSells(LocalDate from, LocalDate to) {
        return List.of();
    }

    @Override
    public List<OverbookingCase> findOpenOverbookings() {
        return List.of();
    }

    private ReservationSummary summary(long reservationId, String status) {
        LocalDate today = LocalDate.now();
        return new ReservationSummary(reservationId, "R000000-0000", status, 1L, 1L, 1L, today, today.plusDays(1), 0);
    }
}
