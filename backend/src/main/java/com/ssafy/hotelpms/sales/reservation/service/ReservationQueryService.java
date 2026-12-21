package com.ssafy.hotelpms.sales.reservation.service;

import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.assignment.AssignmentQueryContract;
import com.ssafy.hotelpms.contract.assignment.AssignmentQueryContract.CurrentAssignment;
import com.ssafy.hotelpms.contract.folio.FolioContract;
import com.ssafy.hotelpms.contract.guest.GuestContract;
import com.ssafy.hotelpms.contract.guest.GuestContract.GuestBrief;
import com.ssafy.hotelpms.operations.guest.domain.GuestNames;
import com.ssafy.hotelpms.sales.rate.domain.RatePlan;
import com.ssafy.hotelpms.sales.rate.repository.RatePlanRepository;
import com.ssafy.hotelpms.sales.reservation.domain.CancelDeadline;
import com.ssafy.hotelpms.sales.reservation.domain.Reservation;
import com.ssafy.hotelpms.sales.reservation.domain.ReservationSource;
import com.ssafy.hotelpms.sales.reservation.domain.ReservationStatus;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationDetailResponse;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationDetailResponse.Assignment;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationDetailResponse.Folio;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationDetailResponse.Guest;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationDetailResponse.NightlyRate;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationDetailResponse.TypeRef;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationHistoryItem;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationHistoryItem.Change;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationListResponse;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationListResponse.ArrivalCount;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationListResponse.Item;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationJdbcRepository;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationJdbcRepository.HistoryRow;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationJdbcRepository.ReservationRow;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationJdbcRepository.SearchCondition;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationNightRepository;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationRepository;
import com.ssafy.hotelpms.sales.roomtype.domain.RoomType;
import com.ssafy.hotelpms.sales.roomtype.repository.RoomTypeRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.NullNode;

@Service
@RequiredArgsConstructor
public class ReservationQueryService {

    private static final int MAX_PAGE_SIZE = 200;
    private static final int DEFAULT_RANGE_DAYS = 6;
    private static final Set<String> STATUSES = Arrays.stream(ReservationStatus.values())
            .map(Enum::name).collect(Collectors.toSet());
    private static final Set<String> SOURCES = Arrays.stream(ReservationSource.values())
            .map(Enum::name).collect(Collectors.toSet());

    private final ReservationRepository reservationRepository;
    private final ReservationNightRepository reservationNightRepository;
    private final ReservationJdbcRepository reservationJdbcRepository;
    private final RoomTypeRepository roomTypeRepository;
    private final RatePlanRepository ratePlanRepository;
    private final HotelSettingService hotelSettingService;
    private final GuestContract guestContract;
    private final AssignmentQueryContract assignmentQueryContract;
    private final FolioContract folioContract;
    private final JsonMapper jsonMapper;

    @Transactional(readOnly = true)
    public ReservationListResponse search(ReservationSearchQuery query) {
        List<String> statuses = parseList(query.status());
        validate(query, statuses);
        String keyword = blankToNull(query.q());
        LocalDate from = query.from();
        LocalDate to = query.to();
        if (query.date() == null && !(keyword != null && from == null && to == null)) {
            LocalDate businessDate = hotelSettingService.get().currentBusinessDate();
            from = from != null ? from : businessDate;
            to = to != null ? to : from.plusDays(DEFAULT_RANGE_DAYS);
        }
        List<Long> guestIds = keyword == null ? List.of() : guestContract.searchGuestIds(keyword);
        List<ReservationRow> rows = reservationJdbcRepository.search(new SearchCondition(keyword, guestIds, from, to,
                query.date(), statuses, blankToNull(query.source()), blankToNull(query.type())));

        if (Boolean.TRUE.equals(query.unassigned())) {
            List<Long> confirmedIds = rows.stream()
                    .filter(row -> ReservationStatus.CONFIRMED.name().equals(row.status()))
                    .map(ReservationRow::id)
                    .toList();
            Set<Long> assigned = assignmentQueryContract.findCurrentAssignments(confirmedIds).keySet();
            rows = rows.stream()
                    .filter(row -> ReservationStatus.CONFIRMED.name().equals(row.status()))
                    .filter(row -> !assigned.contains(row.id()))
                    .toList();
        }

        List<ArrivalCount> arrivalCounts = rows.stream()
                .collect(Collectors.groupingBy(ReservationRow::checkInDate, TreeMap::new, Collectors.counting()))
                .entrySet().stream()
                .map(entry -> new ArrivalCount(entry.getKey(), entry.getValue()))
                .toList();

        int page = query.page();
        int size = query.size();
        int fromIndex = (int) Math.min((long) page * size, rows.size());
        List<ReservationRow> pageRows = rows.subList(fromIndex, Math.min(fromIndex + size, rows.size()));
        int totalPages = (int) Math.ceil((double) rows.size() / size);
        return new ReservationListResponse(items(pageRows), page, size, rows.size(), totalPages, arrivalCounts);
    }

    @Transactional(readOnly = true)
    public ReservationDetailResponse findDetail(long id) {
        return detail(reservationRepository.findById(id)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND)));
    }

    @Transactional(readOnly = true)
    public ReservationDetailResponse findDetailByNo(String reservationNo) {
        return detail(reservationRepository.findByReservationNo(reservationNo)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND)));
    }

    @Transactional(readOnly = true)
    public List<ReservationHistoryItem> findHistory(long id) {
        if (!reservationRepository.existsById(id)) {
            throw new CustomException(CommonErrorCode.NOT_FOUND);
        }
        return reservationJdbcRepository.findHistory(id).stream()
                .map(row -> new ReservationHistoryItem(row.id(), row.createdAt(), row.targetType(), row.actorType(),
                        actorName(row),
                        row.action(), changes(row), row.reason()))
                .toList();
    }

    private List<Item> items(List<ReservationRow> rows) {
        List<Long> ids = rows.stream().map(ReservationRow::id).toList();
        Map<Long, GuestBrief> guests = guestContract.findGuestBriefs(
                rows.stream().map(ReservationRow::guestId).collect(Collectors.toCollection(LinkedHashSet::new)));
        Map<Long, CurrentAssignment> assignments = assignmentQueryContract.findCurrentAssignments(ids);
        Map<Long, List<Long>> overbooking = reservationJdbcRepository.findOpenOverbookingCaseIds(ids);
        return rows.stream().map(row -> {
            GuestBrief guest = guests.get(row.guestId());
            CurrentAssignment assignment = assignments.get(row.id());
            return new Item(row.id(), row.reservationNo(), row.guestId(), guestName(guest, row.bookedGuestName()),
                    isNameCheckNeeded(row.status(), row.bookedGuestName(), guest), row.checkInDate(),
                    row.checkOutDate(), (int) ChronoUnit.DAYS.between(row.checkInDate(), row.checkOutDate()),
                    row.roomTypeCode(), assignment == null ? null : assignment.roomNo(), row.adults(),
                    row.children(), row.status(), row.source(), row.otaReservationNo(), row.totalAmount(),
                    row.cancelledAt(), assignment == null && overbooking.containsKey(row.id()));
        }).toList();
    }

    private ReservationDetailResponse detail(Reservation reservation) {
        long id = reservation.getId();
        GuestBrief brief = guestContract.findGuestBriefs(List.of(reservation.getGuestId()))
                .get(reservation.getGuestId());
        Guest guest = brief == null ? null : new Guest(brief.id(), brief.nameKo(), brief.nameEn(),
                brief.nationality(), brief.maskedPhone(), brief.maskedEmail(),
                reservationJdbcRepository.countCheckedOut(brief.id()));
        RoomType roomType = roomTypeRepository.findById(reservation.getRoomTypeId()).orElseThrow();
        RoomType bookedType = roomTypeRepository.findById(reservation.getBookedRoomTypeId()).orElseThrow();
        RatePlan plan = ratePlanRepository.findById(reservation.getRatePlanId()).orElseThrow();
        List<NightlyRate> nights = reservationNightRepository.findByIdReservationIdOrderByIdStayDate(id).stream()
                .map(night -> new NightlyRate(night.getId().getStayDate(), night.getRoomAmount()))
                .toList();
        Folio folio = folioContract.findFolioSummary(id)
                .map(summary -> new Folio(summary.status(), summary.prepaidAmount(), summary.prepaidMethod(),
                        summary.preauthAmount(), summary.balance()))
                .orElse(null);
        CurrentAssignment current = assignmentQueryContract.findCurrentAssignments(List.of(id)).get(id);
        Assignment assignment = current == null ? null : new Assignment(current.roomId(), current.roomNo(),
                current.hkStatus(), current.startDate(), current.endDate());
        List<Long> caseIds = reservationJdbcRepository.findOpenOverbookingCaseIds(List.of(id))
                .getOrDefault(id, List.of());
        boolean affected = assignment == null && !caseIds.isEmpty();
        OffsetDateTime now = OffsetDateTime.now(CancelDeadline.SEOUL);
        return new ReservationDetailResponse(id, reservation.getReservationNo(), reservation.getStatus().name(),
                reservation.getSource().name(), nameOf(reservation.getBookingRoute()),
                reservation.getOtaReservationNo(), reservation.getOtaRevision(), reservation.getCommissionAmount(),
                guest, reservation.getBookedGuestName(),
                isNameCheckNeeded(reservation.getStatus().name(), reservation.getBookedGuestName(), brief),
                typeRef(roomType), typeRef(bookedType), roomType.getId() != (long) bookedType.getId(),
                new TypeRef(plan.getId(), plan.getCode(), plan.getNameKo()), reservation.getCheckInDate(),
                reservation.getCheckOutDate(), reservation.nights(), reservation.getAdults(),
                reservation.getChildren(), reservation.getEta(), reservation.getSpecialRequest(),
                reservation.getCancelPolicy().name(), reservation.getFreeCancelDays(),
                CancelDeadline.of(reservation.getCheckInDate(), reservation.getFreeCancelDays()),
                reservation.getFreeCancelDays() != null
                        && CancelDeadline.isPassed(reservation.getCheckInDate(), reservation.getFreeCancelDays(), now),
                reservation.getTotalAmount(), nights, folio, assignment, affected, caseIds,
                reservation.getCancelledAt(), reservation.getCancelReason(), reservation.getCreatedAt(),
                reservation.getVersion());
    }

    private List<Change> changes(HistoryRow row) {
        if (row.afterJson() == null) {
            return List.of();
        }
        JsonNode before = row.beforeJson() == null
                ? jsonMapper.createObjectNode()
                : jsonMapper.readTree(row.beforeJson());
        JsonNode after = jsonMapper.readTree(row.afterJson());
        Set<String> fields = new LinkedHashSet<>(before.propertyNames());
        fields.addAll(after.propertyNames());
        List<Change> changes = new ArrayList<>();
        for (String field : fields) {
            JsonNode beforeValue = before.has(field) ? before.get(field) : NullNode.getInstance();
            JsonNode afterValue = after.has(field) ? after.get(field) : NullNode.getInstance();
            if (!beforeValue.equals(afterValue)) {
                changes.add(new Change(field, beforeValue, afterValue));
            }
        }
        return changes;
    }

    private static String actorName(HistoryRow row) {
        return switch (row.actorType()) {
            case "SYSTEM" -> "일 마감";
            case "OTA" -> "StayLink";
            case "AI" -> "AI 비서";
            default -> row.actorName();
        };
    }

    private static void validate(ReservationSearchQuery query, List<String> statuses) {
        List<FieldErrorResponse> errors = new ArrayList<>();
        if (!STATUSES.containsAll(statuses)) {
            errors.add(new FieldErrorResponse("status", "예약 상태 값이 올바르지 않습니다"));
        }
        String source = blankToNull(query.source());
        if (source != null && !SOURCES.contains(source)) {
            errors.add(new FieldErrorResponse("source", "출처 값이 올바르지 않습니다"));
        }
        if (query.from() != null && query.to() != null && query.to().isBefore(query.from())) {
            errors.add(new FieldErrorResponse("to", "끝 날짜는 시작 날짜 이후여야 합니다"));
        }
        if (query.page() < 0) {
            errors.add(new FieldErrorResponse("page", "페이지는 0 이상이어야 합니다"));
        }
        if (query.size() < 1 || query.size() > MAX_PAGE_SIZE) {
            errors.add(new FieldErrorResponse("size", "한 페이지는 1건에서 200건 사이입니다"));
        }
        if (!errors.isEmpty()) {
            CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
            throw new CustomException(errorCode, errorCode.getMessage(), errors);
        }
    }

    private static boolean isNameCheckNeeded(String status, String bookedGuestName, GuestBrief guest) {
        return ReservationStatus.CONFIRMED.name().equals(status) && guest != null
                && !GuestNames.isSameName(bookedGuestName, guest.nameKo(), guest.nameEn());
    }

    private static String guestName(GuestBrief guest, String bookedGuestName) {
        if (guest == null) {
            return bookedGuestName;
        }
        return GuestNames.displayName(guest.nameKo(), guest.nameEn());
    }

    private static TypeRef typeRef(RoomType type) {
        return new TypeRef(type.getId(), type.getCode(), type.getNameKo());
    }

    private static String nameOf(Enum<?> value) {
        return value == null ? null : value.name();
    }

    private static List<String> parseList(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split(",")).map(String::strip).filter(item -> !item.isEmpty()).toList();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    public record ReservationSearchQuery(
            String q,
            LocalDate from,
            LocalDate to,
            String status,
            String source,
            Boolean unassigned,
            String type,
            LocalDate date,
            int page,
            int size) {
    }
}
