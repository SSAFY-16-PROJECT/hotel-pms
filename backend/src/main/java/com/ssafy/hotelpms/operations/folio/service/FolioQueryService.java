package com.ssafy.hotelpms.operations.folio.service;

import com.ssafy.hotelpms.common.auth.domain.AppUser;
import com.ssafy.hotelpms.common.auth.repository.AppUserRepository;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.reservation.NightRateContract;
import com.ssafy.hotelpms.contract.reservation.NightRateContract.NightRate;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.folio.domain.Folio;
import com.ssafy.hotelpms.operations.folio.domain.FolioAmounts;
import com.ssafy.hotelpms.operations.folio.domain.FolioItem;
import com.ssafy.hotelpms.operations.folio.domain.FolioLedger;
import com.ssafy.hotelpms.operations.folio.dto.FolioBalance;
import com.ssafy.hotelpms.operations.folio.dto.FolioBrief;
import com.ssafy.hotelpms.operations.folio.dto.FolioItemResponse;
import com.ssafy.hotelpms.operations.folio.dto.FolioResponse;
import com.ssafy.hotelpms.operations.folio.dto.FolioSummaryResponse;
import com.ssafy.hotelpms.operations.folio.dto.UnpostedNight;
import com.ssafy.hotelpms.operations.folio.repository.FolioItemRepository;
import com.ssafy.hotelpms.operations.folio.repository.FolioRepository;
import com.ssafy.hotelpms.operations.nightaudit.service.NightAuditGuard;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FolioQueryService {

    private static final Set<String> NOT_STAYED = Set.of("CANCELLED", "NO_SHOW");

    private final FolioRepository folioRepository;
    private final FolioItemRepository folioItemRepository;
    private final AppUserRepository appUserRepository;
    private final ReservationQueryContract reservationQueryContract;
    private final NightRateContract nightRateContract;
    private final NightAuditGuard nightAuditGuard;

    @Transactional(readOnly = true)
    public FolioResponse findFolio(long reservationId) {
        Folio folio = folioRepository.findByReservationId(reservationId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        ReservationView reservation = reservationQueryContract.findReservations(List.of(reservationId)).stream()
                .findFirst()
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        FolioLedger ledger = FolioLedger.of(
                folioItemRepository.findByFolioIdOrderByBusinessDateAscIdAsc(folio.getId()));

        List<UnpostedNight> unpostedNights = findUnpostedNights(reservation, ledger);
        FolioAmounts amounts = FolioAmounts.of(ledger.balance(),
                unpostedNights.stream().mapToLong(UnpostedNight::roomAmount).sum());
        FolioLedger.Summary summary = ledger.summary();
        Map<Long, String> names = findCreatorNames(ledger.items());
        List<FolioItemResponse> items = ledger.items().stream()
                .map(item -> FolioItemResponses.of(item, ledger, names.get(item.getCreatedBy())))
                .toList();

        return new FolioResponse(folio.getId(), reservationId, reservation.status(), folio.getStatus().name(),
                amounts.balance(), unpostedNights, amounts.unpostedAmount(), amounts.projectedBalance(),
                amounts.amountDue(), amounts.remainingPrepaid(), amounts.maxRefund(), folio.getPreauthAmount(),
                summary.incidentals(), FolioSummaryResponse.from(summary), items,
                nightAuditGuard.isRunning());
    }

    // 폴리오가 없으면 null
    @Transactional(readOnly = true)
    public FolioBrief findBrief(ReservationView reservation) {
        return folioRepository.findByReservationId(reservation.reservationId())
                .map(folio -> {
                    FolioLedger ledger = FolioLedger.of(
                            folioItemRepository.findByFolioIdOrderByBusinessDateAscIdAsc(folio.getId()));
                    FolioAmounts amounts = FolioAmounts.of(ledger.balance(),
                            findUnpostedNights(reservation, ledger).stream()
                                    .mapToLong(UnpostedNight::roomAmount).sum());
                    return new FolioBrief(folio.getId(), folio.getStatus().name(), amounts.balance(),
                            amounts.amountDue(), ledger.prepaidTotal(),
                            ledger.firstPrepaidMethod().map(Enum::name).orElse(null), folio.getPreauthAmount(),
                            ledger.summary().incidentals());
                })
                .orElse(null);
    }

    // 프론트 목록(OP-03·04): 예약별 원장 잔액과 받을 금액. 폴리오가 없는 예약은 빠짐
    // 미전기 객실료는 계약 ⑤ 묶음 조회 한 번
    @Transactional(readOnly = true)
    public Map<Long, FolioBalance> findBalances(Collection<ReservationView> reservations) {
        if (reservations.isEmpty()) {
            return Map.of();
        }
        Map<Long, ReservationView> byId = reservations.stream()
                .collect(Collectors.toMap(ReservationView::reservationId, Function.identity()));
        List<Folio> folios = folioRepository.findByReservationIdIn(byId.keySet());
        Map<Long, List<FolioItem>> items = folioItemRepository.findByFolioIdInOrderByBusinessDateAscIdAsc(
                        folios.stream().map(Folio::getId).toList()).stream()
                .collect(Collectors.groupingBy(FolioItem::getFolioId));
        Map<Long, List<NightRate>> nightRates = nightRateContract.findNightRates(byId.keySet());
        return folios.stream().collect(Collectors.toMap(Folio::getReservationId, folio -> {
            FolioLedger ledger = FolioLedger.of(items.getOrDefault(folio.getId(), List.of()));
            FolioAmounts amounts = FolioAmounts.of(ledger.balance(),
                    unpostedNights(nightRates.getOrDefault(folio.getReservationId(), List.of()),
                            byId.get(folio.getReservationId()), ledger).stream()
                            .mapToLong(UnpostedNight::roomAmount).sum());
            return new FolioBalance(folio.getId(), amounts.balance(), amounts.amountDue());
        }));
    }

    // 미전기 박: 체크아웃일 전 박 중 객실료 항목이 없는 박(FR-B7-03)
    private List<UnpostedNight> findUnpostedNights(ReservationView reservation, FolioLedger ledger) {
        return unpostedNights(nightRateContract.findNightRates(reservation.reservationId()), reservation, ledger);
    }

    private static List<UnpostedNight> unpostedNights(List<NightRate> nightRates, ReservationView reservation,
            FolioLedger ledger) {
        if (NOT_STAYED.contains(reservation.status())) {
            return List.of();
        }
        return nightRates.stream()
                .filter(night -> night.stayDate().isBefore(reservation.checkOutDate()))
                .filter(night -> !ledger.isRoomChargePosted(night.stayDate()))
                .map(night -> new UnpostedNight(night.stayDate(), night.roomAmount()))
                .toList();
    }

    private Map<Long, String> findCreatorNames(List<FolioItem> items) {
        List<Long> userIds = items.stream().map(FolioItem::getCreatedBy).distinct().toList();
        return appUserRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(AppUser::getId, FolioItemResponses::displayName));
    }
}
