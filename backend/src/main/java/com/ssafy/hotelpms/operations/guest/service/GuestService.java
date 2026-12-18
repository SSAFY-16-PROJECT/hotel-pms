package com.ssafy.hotelpms.operations.guest.service;

import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.privacy.PersonalInfoMasker;
import com.ssafy.hotelpms.common.response.PageResponse;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.GuestStayCount;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository.LastRoom;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.guest.domain.Guest;
import com.ssafy.hotelpms.operations.guest.domain.GuestNames;
import com.ssafy.hotelpms.operations.guest.domain.GuestSearch;
import com.ssafy.hotelpms.operations.guest.dto.GuestContactResponse;
import com.ssafy.hotelpms.operations.guest.dto.GuestDetailResponse;
import com.ssafy.hotelpms.operations.guest.dto.GuestListItem;
import com.ssafy.hotelpms.operations.guest.dto.GuestReservationItem;
import com.ssafy.hotelpms.operations.guest.dto.UpdateGuestRequest;
import com.ssafy.hotelpms.operations.guest.repository.GuestRepository;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class GuestService {

    private static final String AUDIT_TARGET = "GUEST";
    private static final int MAX_PAGE_SIZE = 200;

    private final GuestRepository guestRepository;
    private final RoomAssignmentRepository roomAssignmentRepository;
    private final ReservationQueryContract reservationQueryContract;
    private final RoomTypeQueryContract roomTypeQueryContract;
    private final AuditLogService auditLogService;

    @Value("${pms.guest.ota-temp-email-domain}")
    private String otaTempEmailDomain;

    @Transactional(readOnly = true)
    public PageResponse<GuestListItem> findGuests(String q, int page, int size) {
        if (page < 0) {
            throw GuestInputs.invalidField("page", "0 이상으로 입력하십시오");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw GuestInputs.invalidField("size", "1~" + MAX_PAGE_SIZE + " 사이로 입력하십시오");
        }
        GuestSearch search = GuestSearch.of(q);
        return PageResponse.from(
                guestRepository.search(search.textPattern(), search.phonePattern(), PageRequest.of(page, size)),
                this::toListItems);
    }

    @Transactional(readOnly = true)
    public GuestDetailResponse findGuest(long guestId) {
        Guest guest = guestRepository.findById(guestId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        return toDetail(guest);
    }

    @Transactional
    public GuestDetailResponse updateGuest(long actorId, long guestId, UpdateGuestRequest request) {
        Guest guest = guestRepository.findByIdForUpdate(guestId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        if (guest.getVersion() != request.version()) {
            throw new CustomException(CommonErrorCode.STALE_VERSION);
        }
        String nameKo = GuestNames.normalizeKo(request.nameKo());
        String nameEn = GuestNames.normalizeEn(request.nameEn());
        GuestInputs.requireName(nameKo, nameEn);
        String phone = request.phone() == null ? guest.getPhone() : GuestInputs.requirePhone(request.phone());
        String email = request.email() == null ? guest.getEmail() : GuestInputs.blankToNull(request.email());
        saveUpdate(actorId, guest, nameKo, nameEn, upperOrNull(request.nationality()), phone, email,
                GuestInputs.blankToNull(request.preferenceMemo()));
        return toDetail(guest);
    }

    // 체크인 때 연락처·신분증 이름 고침(OP-08, FR-B2-04). null인 칸은 그대로
    @Transactional
    public Guest correctAtCheckIn(long actorId, long guestId, String rawPhone, String nameKo, String nameEn) {
        Guest guest = guestRepository.findByIdForUpdate(guestId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        String phone = rawPhone == null ? guest.getPhone() : GuestInputs.requirePhone(rawPhone);
        saveUpdate(actorId, guest,
                nameKo == null ? guest.getNameKo() : GuestNames.normalizeKo(nameKo),
                nameEn == null ? guest.getNameEn() : GuestNames.normalizeEn(nameEn),
                guest.getNationality(), phone, guest.getEmail(), guest.getPreferenceMemo());
        return guest;
    }

    // 감사 로그: 바뀐 칸만, 연락처는 저장 전에 가림(BR-14)
    private void saveUpdate(long actorId, Guest guest, String nameKo, String nameEn, String nationality,
            String phone, String email, String preferenceMemo) {
        boolean isPhoneChanged = !phone.equals(guest.getPhone());
        if (isPhoneChanged && guestRepository.existsByPhoneAndIdNot(phone, guest.getId())) {
            throw new CustomException(OperationsErrorCode.PHONE_IN_USE);
        }
        Map<String, Object> before = auditFields(guest);
        guest.update(nameKo, nameEn, nationality, phone, email, preferenceMemo);
        // 동시 수정 대비: 확인 뒤 같은 번호가 먼저 저장된 경우
        try {
            guestRepository.flush();
        } catch (DataIntegrityViolationException e) {
            if (isPhoneChanged) {
                throw new CustomException(OperationsErrorCode.PHONE_IN_USE);
            }
            throw e;
        }

        Map<String, Object> after = auditFields(guest);
        before.keySet().removeIf(key -> Objects.equals(before.get(key), after.get(key)));
        after.keySet().retainAll(before.keySet());
        if (!before.isEmpty()) {
            auditLogService.record(new AuditEntry(
                    AuditActor.user(actorId), AuditAction.UPDATE, AUDIT_TARGET, guest.getId(), before, after,
                    null));
        }
    }

    // 감사 로그: 조회마다 VIEW_PII(BR-14)
    @Transactional
    public GuestContactResponse findContact(long actorId, long guestId) {
        Guest guest = guestRepository.findById(guestId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        auditLogService.record(new AuditEntry(
                AuditActor.user(actorId), AuditAction.VIEW_PII, AUDIT_TARGET, guestId, null, null, null));
        return new GuestContactResponse(guest.getId(), guest.getPhone(), guest.getEmail());
    }

    private GuestDetailResponse toDetail(Guest guest) {
        GuestStayCount stays = stayCounts(List.of(guest.getId())).get(guest.getId());
        return new GuestDetailResponse(
                guest.getId(),
                guest.getNameKo(),
                guest.getNameEn(),
                guest.getNationality(),
                PersonalInfoMasker.maskPhone(guest.getPhone()),
                PersonalInfoMasker.maskEmail(guest.getEmail()),
                isOtaTempEmail(guest.getEmail()),
                guest.getPreferenceMemo(),
                stays == null ? 0 : stays.checkedOutCount(),
                guest.getVersion(),
                guest.getCreatedAt(),
                reservations(guest.getId()));
    }

    private List<GuestListItem> toListItems(List<Guest> guests) {
        Map<Long, GuestStayCount> stays = stayCounts(guests.stream().map(Guest::getId).toList());
        return guests.stream()
                .map(guest -> {
                    GuestStayCount stay = stays.get(guest.getId());
                    return new GuestListItem(
                            guest.getId(),
                            guest.getNameKo(),
                            guest.getNameEn(),
                            GuestNames.displayName(guest.getNameKo(), guest.getNameEn()),
                            guest.getNationality(),
                            PersonalInfoMasker.maskPhone(guest.getPhone()),
                            PersonalInfoMasker.maskEmail(guest.getEmail()),
                            isOtaTempEmail(guest.getEmail()),
                            stay == null ? 0 : stay.checkedOutCount(),
                            stay == null ? null : stay.lastStayDate());
                })
                .toList();
    }

    private List<GuestReservationItem> reservations(long guestId) {
        List<ReservationView> views = reservationQueryContract.findByGuest(guestId);
        if (views.isEmpty()) {
            return List.of();
        }
        Map<Long, String> typeCodes = roomTypeQueryContract.findRoomTypes().stream()
                .collect(Collectors.toMap(RoomTypeItem::id, RoomTypeItem::code));
        Map<Long, String> roomNos = roomAssignmentRepository
                .findLastRooms(views.stream().map(ReservationView::reservationId).toList()).stream()
                .collect(Collectors.toMap(LastRoom::getReservationId, LastRoom::getRoomNo));
        return views.stream()
                .sorted(Comparator.comparing(ReservationView::checkInDate).reversed()
                        .thenComparing(Comparator.comparing(ReservationView::reservationId).reversed()))
                .map(view -> new GuestReservationItem(
                        view.reservationId(),
                        view.reservationNo(),
                        view.checkInDate(),
                        view.checkOutDate(),
                        typeCodes.get(view.roomTypeId()),
                        roomNos.get(view.reservationId()),
                        view.status(),
                        view.totalAmount()))
                .toList();
    }

    private Map<Long, GuestStayCount> stayCounts(List<Long> guestIds) {
        if (guestIds.isEmpty()) {
            return Map.of();
        }
        return reservationQueryContract.countStays(guestIds).stream()
                .collect(Collectors.toMap(GuestStayCount::guestId, Function.identity()));
    }

    private static Map<String, Object> auditFields(Guest guest) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("nameKo", guest.getNameKo());
        fields.put("nameEn", guest.getNameEn());
        fields.put("nationality", guest.getNationality());
        fields.put("phone", guest.getPhone());
        fields.put("email", guest.getEmail());
        fields.put("preferenceMemo", guest.getPreferenceMemo());
        return fields;
    }

    private static String upperOrNull(String value) {
        String stripped = GuestInputs.blankToNull(value);
        return stripped == null ? null : stripped.toUpperCase(Locale.ROOT);
    }

    // OTA 임시 이메일: 저장 없이 도메인으로 판단(D-41)
    private boolean isOtaTempEmail(String email) {
        return email != null && StringUtils.endsWithIgnoreCase(email, "@" + otaTempEmailDomain);
    }
}
