package com.ssafy.hotelpms.common.audit.service;

import com.ssafy.hotelpms.common.audit.domain.ActorType;
import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditLogItem;
import com.ssafy.hotelpms.common.audit.dto.AuditLogSearchQuery;
import com.ssafy.hotelpms.common.audit.repository.AuditLogJdbcRepository;
import com.ssafy.hotelpms.common.audit.repository.AuditLogJdbcRepository.AuditLogRow;
import com.ssafy.hotelpms.common.audit.repository.AuditLogJdbcRepository.SearchCondition;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import com.ssafy.hotelpms.common.response.PageResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
@RequiredArgsConstructor
public class AuditLogQueryService {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final int MAX_PAGE_SIZE = 200;
    private static final int DEFAULT_RANGE_DAYS = 6;
    private static final Set<String> ACTOR_TYPES = Arrays.stream(ActorType.values())
            .map(Enum::name).collect(Collectors.toSet());
    private static final Set<String> ACTIONS = Arrays.stream(AuditAction.values())
            .map(Enum::name).collect(Collectors.toSet());
    private static final Set<String> TARGET_TYPES = Set.of("RESERVATION", "ROOM", "ROOM_TYPE", "RATE_PLAN",
            "INVENTORY", "DAILY_RATE", "FOLIO_ITEM", "GUEST", "HOTEL_SETTING", "CHANNEL_MAPPING", "AI_PROPOSAL",
            "ROOM_ASSIGNMENT", "ROOM_OUT_OF_ORDER", "HOUSEKEEPING_TASK", "OVERBOOKING_CASE");

    private final AuditLogJdbcRepository auditLogJdbcRepository;
    private final HotelSettingService hotelSettingService;
    private final JsonMapper jsonMapper;

    @Transactional(readOnly = true)
    public PageResponse<AuditLogItem> search(AuditLogSearchQuery query) {
        List<String> actions = parseList(query.action());
        String actorType = blankToNull(query.actorType());
        String targetType = blankToNull(query.targetType());
        validate(query, actorType, actions, targetType);

        LocalDate from = query.from();
        LocalDate to = query.to();
        if (query.targetId() == null) {
            LocalDate businessDate = hotelSettingService.get().currentBusinessDate();
            from = from != null ? from : earlier(businessDate, to).minusDays(DEFAULT_RANGE_DAYS);
            to = to != null ? to : later(businessDate, LocalDate.now(SEOUL));
        }
        SearchCondition condition = new SearchCondition(startOf(from), to == null ? null : startOf(to.plusDays(1)),
                actorType, query.actorId(), actions, targetType, query.targetId());

        long total = auditLogJdbcRepository.count(condition);
        List<AuditLogItem> content = auditLogJdbcRepository
                .search(condition, query.size(), (long) query.page() * query.size()).stream()
                .map(this::item)
                .toList();
        return new PageResponse<>(content, query.page(), query.size(), total,
                (int) Math.ceil((double) total / query.size()));
    }

    private AuditLogItem item(AuditLogRow row) {
        return new AuditLogItem(row.id(), row.createdAt(), row.actorType(), row.actorId(), actorName(row),
                row.action(), row.targetType(), row.targetId(), targetLabel(row), row.reservationNo(), row.roomNo(),
                json(row.beforeJson()), json(row.afterJson()), row.reason());
    }

    private JsonNode json(String value) {
        return value == null ? null : jsonMapper.readTree(value);
    }

    private static String actorName(AuditLogRow row) {
        return switch (row.actorType()) {
            case "SYSTEM" -> "SYSTEM";
            case "OTA" -> "StayLink";
            case "AI" -> "AI";
            default -> row.actorName();
        };
    }

    private static String targetLabel(AuditLogRow row) {
        String label = switch (row.targetType()) {
            case "RESERVATION" -> named("예약 %s", row.reservationNo());
            case "ROOM_ASSIGNMENT" -> named("예약 %s 배정", row.reservationNo());
            case "FOLIO_ITEM" -> named("예약 %s 폴리오", row.reservationNo());
            case "ROOM" -> named("%s호", row.roomNo());
            case "ROOM_OUT_OF_ORDER" -> named("%s호 고장", row.roomNo());
            case "HOUSEKEEPING_TASK" -> named("%s호 청소", row.roomNo());
            case "ROOM_TYPE" -> named("객실 타입 %s", row.roomTypeCode());
            case "INVENTORY" -> named("%s 재고", row.roomTypeCode());
            case "DAILY_RATE" -> named("%s 요금", row.roomTypeCode());
            case "OVERBOOKING_CASE" -> named("%s 오버부킹", row.roomTypeCode());
            case "RATE_PLAN" -> named("요금제 %s", row.ratePlanCode());
            case "GUEST" -> named("게스트 %s", row.guestName());
            case "HOTEL_SETTING" -> "호텔 설정";
            case "AI_PROPOSAL" -> "제안 #" + row.targetId();
            case "CHANNEL_MAPPING" -> "채널 매핑 #" + row.targetId();
            default -> null;
        };
        return label != null ? label : row.targetType() + " #" + row.targetId();
    }

    private static String named(String format, String name) {
        return name == null ? null : format.formatted(name);
    }

    private static void validate(AuditLogSearchQuery query, String actorType, List<String> actions,
            String targetType) {
        List<FieldErrorResponse> errors = new ArrayList<>();
        if (query.from() != null && query.to() != null && query.to().isBefore(query.from())) {
            errors.add(new FieldErrorResponse("to", "끝 날짜는 시작 날짜 이후여야 합니다"));
        }
        if (actorType != null && !ACTOR_TYPES.contains(actorType)) {
            errors.add(new FieldErrorResponse("actorType", "실행자 종류 값이 올바르지 않습니다"));
        }
        if (!ACTIONS.containsAll(actions)) {
            errors.add(new FieldErrorResponse("action", "동작 값이 올바르지 않습니다"));
        }
        if (targetType != null && !TARGET_TYPES.contains(targetType)) {
            errors.add(new FieldErrorResponse("targetType", "대상 종류 값이 올바르지 않습니다"));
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

    private static OffsetDateTime startOf(LocalDate date) {
        return date == null ? null : date.atStartOfDay(SEOUL).toOffsetDateTime();
    }

    private static LocalDate earlier(LocalDate date, LocalDate other) {
        return other != null && other.isBefore(date) ? other : date;
    }

    private static LocalDate later(LocalDate date, LocalDate other) {
        return other.isAfter(date) ? other : date;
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
}
