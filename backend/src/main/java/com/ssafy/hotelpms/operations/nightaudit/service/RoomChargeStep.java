package com.ssafy.hotelpms.operations.nightaudit.service;

import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.reservation.NightRateContract;
import com.ssafy.hotelpms.contract.reservation.NightRateContract.NightRate;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.folio.domain.Folio;
import com.ssafy.hotelpms.operations.folio.domain.FolioItem;
import com.ssafy.hotelpms.operations.folio.domain.FolioLedger;
import com.ssafy.hotelpms.operations.folio.repository.FolioItemRepository;
import com.ssafy.hotelpms.operations.folio.repository.FolioRepository;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingReservations;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingResult.Failure;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingResult.PostingError;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class RoomChargeStep {

    private final NightRateContract nightRateContract;
    private final FolioRepository folioRepository;
    private final FolioItemRepository folioItemRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public List<PostingError> apply(ClosingReservations closing, long actorId) {
        if (closing.staying().isEmpty()) {
            return List.of();
        }
        LocalDate businessDate = closing.businessDate();
        List<Long> reservationIds = closing.staying().stream().map(ReservationView::reservationId).toList();
        Map<Long, Folio> folios = folioRepository.findByReservationIdsForUpdate(reservationIds).stream()
                .collect(Collectors.toMap(Folio::getReservationId, Function.identity()));
        Map<Long, List<FolioItem>> items = folioItemRepository
                .findByFolioIdInOrderByBusinessDateAscIdAsc(folios.values().stream().map(Folio::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(FolioItem::getFolioId));
        Map<Long, List<NightRate>> rates = nightRateContract.findNightRates(reservationIds);

        List<PostingError> errors = new ArrayList<>();
        for (ReservationView reservation : closing.staying()) {
            Folio folio = folios.get(reservation.reservationId());
            if (folio == null || !folio.isOpen()) {
                throw failed("열린 폴리오 없음", reservation);
            }
            if (FolioLedger.of(items.getOrDefault(folio.getId(), List.of())).isRoomChargePosted(businessDate)) {
                errors.add(new PostingError(reservation.reservationId(), reservation.reservationNo(),
                        "이미 전기된 박이라 건너뜀"));
                continue;
            }
            folioItemRepository.save(FolioItem.roomCharge(folio.getId(),
                    amountOf(reservation, rates, businessDate), businessDate, actorId));
        }
        return errors;
    }

    private static long amountOf(ReservationView reservation, Map<Long, List<NightRate>> rates,
            LocalDate businessDate) {
        return rates.getOrDefault(reservation.reservationId(), List.of()).stream()
                .filter(night -> night.stayDate().equals(businessDate))
                .findFirst()
                .map(NightRate::roomAmount)
                .orElseThrow(() -> failed("객실료 요금 없음", reservation));
    }

    private static CustomException failed(String message, ReservationView reservation) {
        return new CustomException(OperationsErrorCode.NA_FAILED, message, Failure.of(message, reservation));
    }
}
