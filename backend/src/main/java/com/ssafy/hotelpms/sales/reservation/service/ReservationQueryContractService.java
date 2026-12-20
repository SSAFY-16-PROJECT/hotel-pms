package com.ssafy.hotelpms.sales.reservation.service;

import com.ssafy.hotelpms.contract.reservation.ArrivalQueryContract.Arrival;
import com.ssafy.hotelpms.contract.reservation.NightRateContract.NightRate;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.GuestStayCount;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationViewJdbcRepository;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReservationQueryContractService {

    private final ReservationViewJdbcRepository reservationViewJdbcRepository;

    public List<ReservationView> findReservations(Collection<Long> reservationIds) {
        return reservationViewJdbcRepository.findByIds(reservationIds);
    }

    public List<ReservationView> findFrontDesk(LocalDate businessDate) {
        return reservationViewJdbcRepository.findFrontDesk(businessDate);
    }

    public List<ReservationView> findStaying(LocalDate from, LocalDate to) {
        return reservationViewJdbcRepository.findStaying(from, to);
    }

    public List<ReservationView> findByGuest(long guestId) {
        return reservationViewJdbcRepository.findByGuest(guestId);
    }

    public List<GuestStayCount> countStays(Collection<Long> guestIds) {
        return reservationViewJdbcRepository.countStays(guestIds);
    }

    public List<NightRate> findNightRates(long reservationId) {
        return reservationViewJdbcRepository.findNightRates(List.of(reservationId))
                .getOrDefault(reservationId, List.of());
    }

    public Map<Long, List<NightRate>> findNightRates(Collection<Long> reservationIds) {
        return reservationViewJdbcRepository.findNightRates(reservationIds);
    }

    public List<Arrival> findArrivals(LocalDate checkInDate) {
        return reservationViewJdbcRepository.findArrivals(checkInDate);
    }
}
