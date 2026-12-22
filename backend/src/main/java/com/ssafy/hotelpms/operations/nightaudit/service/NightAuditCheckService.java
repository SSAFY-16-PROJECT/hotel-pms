package com.ssafy.hotelpms.operations.nightaudit.service;

import com.ssafy.hotelpms.ai.proposal.service.ProposalExpiryService;
import com.ssafy.hotelpms.common.auth.domain.AppUser;
import com.ssafy.hotelpms.common.auth.repository.AppUserRepository;
import com.ssafy.hotelpms.common.setting.dto.HotelSettingResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.contract.query.SalesQueryContract;
import com.ssafy.hotelpms.contract.reservation.NightRateContract;
import com.ssafy.hotelpms.contract.reservation.NightRateContract.NightRate;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.NoShowPreview;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository.LastRoom;
import com.ssafy.hotelpms.operations.folio.dto.FolioBalance;
import com.ssafy.hotelpms.operations.folio.service.FolioQueryService;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import com.ssafy.hotelpms.operations.frontdesk.service.FrontDeskSummaryService;
import com.ssafy.hotelpms.operations.guest.domain.Guest;
import com.ssafy.hotelpms.operations.guest.domain.GuestNames;
import com.ssafy.hotelpms.operations.guest.repository.GuestRepository;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTask;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskStatus;
import com.ssafy.hotelpms.operations.housekeeping.repository.HousekeepingTaskRepository;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingReservations;
import com.ssafy.hotelpms.operations.nightaudit.domain.NightAuditRun;
import com.ssafy.hotelpms.operations.nightaudit.domain.NightAuditStatus;
import com.ssafy.hotelpms.operations.nightaudit.dto.NightAuditStatusResponse;
import com.ssafy.hotelpms.operations.nightaudit.dto.NightAuditStatusResponse.Arrival;
import com.ssafy.hotelpms.operations.nightaudit.dto.NightAuditStatusResponse.BlockReason;
import com.ssafy.hotelpms.operations.nightaudit.dto.NightAuditStatusResponse.Cleaning;
import com.ssafy.hotelpms.operations.nightaudit.dto.NightAuditStatusResponse.Departure;
import com.ssafy.hotelpms.operations.nightaudit.dto.NightAuditStatusResponse.MissingRate;
import com.ssafy.hotelpms.operations.nightaudit.dto.NightAuditStatusResponse.Passed;
import com.ssafy.hotelpms.operations.nightaudit.dto.NightAuditStatusResponse.Plan;
import com.ssafy.hotelpms.operations.nightaudit.dto.NightAuditStatusResponse.Run;
import com.ssafy.hotelpms.operations.nightaudit.repository.NightAuditRunRepository;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.domain.RoomOutOfOrder;
import com.ssafy.hotelpms.operations.room.repository.RoomOutOfOrderRepository;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NightAuditCheckService {

    private final ReservationQueryContract reservationQueryContract;
    private final RoomTypeQueryContract roomTypeQueryContract;
    private final SalesQueryContract salesQueryContract;
    private final NightRateContract nightRateContract;
    private final NightAuditRunRepository nightAuditRunRepository;
    private final NightAuditGuard nightAuditGuard;
    private final RoomAssignmentRepository roomAssignmentRepository;
    private final RoomRepository roomRepository;
    private final RoomOutOfOrderRepository roomOutOfOrderRepository;
    private final GuestRepository guestRepository;
    private final HousekeepingTaskRepository housekeepingTaskRepository;
    private final AppUserRepository appUserRepository;
    private final FolioQueryService folioQueryService;
    private final ProposalExpiryService proposalExpiryService;
    private final HotelSettingService hotelSettingService;

    @Transactional(readOnly = true)
    public NightAuditStatusResponse findStatus() {
        HotelSettingResponse setting = hotelSettingService.get();
        LocalDate businessDate = setting.currentBusinessDate();
        OffsetDateTime now = StayTimes.now();
        boolean isRunning = nightAuditGuard.isRunning();
        NightAuditRun run = nightAuditRunRepository.findByBusinessDate(businessDate).orElse(null);

        ClosingReservations closing = findReservations(businessDate);
        List<Arrival> arrivals = arrivalsOf(closing);
        List<Cleaning> cleanings = cleaningsInProgress(businessDate);
        List<MissingRate> missingRates = missingRatesOf(closing);
        BlockReason blockReason = blockReason(run, isRunning, closing, cleanings, missingRates);
        return new NightAuditStatusResponse(businessDate, businessDate.plusDays(1), now, setting.nightAuditTime(),
                !isRunning && FrontDeskSummaryService.isBusinessDateBehind(businessDate, setting.nightAuditTime(),
                        now),
                !businessDate.isBefore(now.toLocalDate()), isRunning, runOf(run, isRunning), departuresOf(closing),
                arrivals, cleanings, missingRates,
                new Passed((int) arrivals.stream().filter(arrival -> arrival.roomNo() == null).count(),
                        missingRates.size()),
                List.of(), planOf(closing, arrivals), blockReason == null, blockReason);
    }

    ClosingReservations findReservations(LocalDate businessDate) {
        return ClosingReservations.of(businessDate, reservationQueryContract.findFrontDesk(businessDate));
    }

    List<Departure> departuresOf(ClosingReservations closing) {
        List<ReservationView> departures = closing.departures();
        Map<Long, String> guestNames = guestNames(departures);
        Map<Long, String> roomNos = roomNos(departures);
        Map<Long, FolioBalance> balances = folioQueryService.findBalances(departures);
        return departures.stream()
                .map(reservation -> {
                    FolioBalance balance = balances.get(reservation.reservationId());
                    return new Departure(reservation.reservationId(), reservation.reservationNo(),
                            guestNames.get(reservation.guestId()), roomNos.get(reservation.reservationId()),
                            balance == null ? 0 : balance.balance());
                })
                .toList();
    }

    List<Arrival> arrivalsOf(ClosingReservations closing) {
        List<ReservationView> arrivals = closing.arrivals();
        Map<Long, String> guestNames = guestNames(arrivals);
        Map<Long, String> roomNos = roomNos(arrivals);
        Map<Long, String> typeCodes = roomTypeQueryContract.findRoomTypes().stream()
                .collect(Collectors.toMap(RoomTypeItem::id, RoomTypeItem::code));
        return arrivals.stream()
                .map(reservation -> {
                    NoShowPreview preview = reservationQueryContract.previewNoShow(reservation.reservationId(),
                            closing.businessDate());
                    return new Arrival(reservation.reservationId(), reservation.reservationNo(), reservation.source(),
                            guestNames.get(reservation.guestId()), typeCodes.get(reservation.roomTypeId()),
                            roomNos.get(reservation.reservationId()), reservation.eta(),
                            StayTimes.arrivalAt(reservation.checkInDate(), reservation.eta()),
                            preview.penaltyAmount(), preview.refundAmount());
                })
                .toList();
    }

    List<Cleaning> cleaningsInProgress(LocalDate businessDate) {
        List<HousekeepingTask> tasks = housekeepingTaskRepository.findByBusinessDateAndStatusOrderById(businessDate,
                HousekeepingTaskStatus.IN_PROGRESS);
        Map<Long, String> roomNos = roomRepository
                .findAllById(tasks.stream().map(HousekeepingTask::getRoomId).toList()).stream()
                .collect(Collectors.toMap(Room::getId, Room::getRoomNo));
        Map<Long, String> assigneeNames = appUserRepository
                .findAllById(tasks.stream().map(HousekeepingTask::getAssigneeId).toList()).stream()
                .collect(Collectors.toMap(AppUser::getId, AppUser::getName));
        return tasks.stream()
                .map(task -> new Cleaning(task.getId(), roomNos.get(task.getRoomId()),
                        assigneeNames.get(task.getAssigneeId())))
                .toList();
    }

    List<MissingRate> missingRatesOf(ClosingReservations closing) {
        if (closing.staying().isEmpty()) {
            return List.of();
        }
        Map<Long, List<NightRate>> rates = nightRateContract.findNightRates(idsOf(closing.staying()));
        List<ReservationView> missing = closing.staying().stream()
                .filter(reservation -> rates.getOrDefault(reservation.reservationId(), List.of()).stream()
                        .noneMatch(night -> night.stayDate().equals(closing.businessDate())))
                .toList();
        Map<Long, String> guestNames = guestNames(missing);
        Map<Long, String> roomNos = roomNos(missing);
        return missing.stream()
                .map(reservation -> new MissingRate(reservation.reservationId(), reservation.reservationNo(),
                        guestNames.get(reservation.guestId()), roomNos.get(reservation.reservationId())))
                .toList();
    }

    private static Run runOf(NightAuditRun run, boolean isRunning) {
        if (run == null) {
            return null;
        }
        boolean isAbandoned = run.getStatus() == NightAuditStatus.RUNNING && !isRunning;
        return new Run(run.getId(), isAbandoned ? NightAuditStatus.FAILED : run.getStatus(), run.getAttemptCount(),
                run.getLastError());
    }

    private static BlockReason blockReason(NightAuditRun run, boolean isRunning, ClosingReservations closing,
            List<Cleaning> cleanings, List<MissingRate> missingRates) {
        if (isRunning) {
            return BlockReason.RUNNING;
        }
        if (run != null && run.getStatus() == NightAuditStatus.DONE) {
            return BlockReason.ALREADY_DONE;
        }
        if (!closing.departures().isEmpty()) {
            return BlockReason.DEPARTURES_REMAIN;
        }
        if (!cleanings.isEmpty()) {
            return BlockReason.CLEANING_IN_PROGRESS;
        }
        return missingRates.isEmpty() ? null : BlockReason.ROOM_RATE_MISSING;
    }

    private Plan planOf(ClosingReservations closing, List<Arrival> arrivals) {
        int roomCharges = closing.staying().size();
        int available = countAvailableRooms(closing.businessDate());
        BigDecimal occupancy = available <= 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(roomCharges).divide(BigDecimal.valueOf(available), 4, RoundingMode.HALF_UP);
        long penaltyTotal = arrivals.stream().mapToLong(Arrival::noShowPenalty).sum();
        int overbookings = (int) salesQueryContract.findOpenOverbookings().stream()
                .filter(overbooking -> overbooking.date().equals(closing.businessDate()))
                .count();
        return new Plan(arrivals.size(), penaltyTotal, roomCharges, closing.stayingOver().size(), overbookings,
                proposalExpiryService.countForNightAudit(closing.businessDate()), occupancy);
    }

    private int countAvailableRooms(LocalDate businessDate) {
        Set<Long> outOfOrderRoomIds = roomOutOfOrderRepository.findOverlapping(businessDate, businessDate).stream()
                .map(RoomOutOfOrder::getRoomId)
                .collect(Collectors.toSet());
        long outOfOrder = roomRepository.findAllById(outOfOrderRoomIds).stream().filter(Room::isActive).count();
        return (int) (roomRepository.countByActiveTrue() - outOfOrder);
    }

    Map<Long, String> guestNames(Collection<ReservationView> reservations) {
        return guestRepository.findAllById(reservations.stream().map(ReservationView::guestId).distinct().toList())
                .stream()
                .collect(Collectors.toMap(Guest::getId,
                        guest -> GuestNames.displayName(guest.getNameKo(), guest.getNameEn())));
    }

    private Map<Long, String> roomNos(Collection<ReservationView> reservations) {
        if (reservations.isEmpty()) {
            return Map.of();
        }
        return roomAssignmentRepository.findLastRooms(idsOf(reservations)).stream()
                .collect(Collectors.toMap(LastRoom::getReservationId, LastRoom::getRoomNo));
    }

    private static List<Long> idsOf(Collection<ReservationView> reservations) {
        return reservations.stream().map(ReservationView::reservationId).toList();
    }
}
