package com.ssafy.hotelpms.operations.frontdesk.service;

import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.dto.HotelSettingResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.guest.GuestContract;
import com.ssafy.hotelpms.contract.guest.GuestContract.GuestInput;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.contract.reservation.ReservationStatusContract;
import com.ssafy.hotelpms.contract.reservation.ReservationStatusContract.CheckInCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationSummary;
import com.ssafy.hotelpms.operations.assignment.domain.AssignmentCoverage;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.folio.domain.Folio;
import com.ssafy.hotelpms.operations.folio.domain.FolioItem;
import com.ssafy.hotelpms.operations.folio.domain.FolioItemCode;
import com.ssafy.hotelpms.operations.folio.repository.FolioItemRepository;
import com.ssafy.hotelpms.operations.folio.repository.FolioRepository;
import com.ssafy.hotelpms.operations.frontdesk.domain.IdentityCheck;
import com.ssafy.hotelpms.operations.frontdesk.domain.Stay;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import com.ssafy.hotelpms.operations.frontdesk.dto.CheckInRequest;
import com.ssafy.hotelpms.operations.frontdesk.dto.CheckInRequest.ActualGuest;
import com.ssafy.hotelpms.operations.frontdesk.dto.CheckInRequest.NameFix;
import com.ssafy.hotelpms.operations.frontdesk.dto.CheckInResponse;
import com.ssafy.hotelpms.operations.frontdesk.repository.StayRepository;
import com.ssafy.hotelpms.operations.guest.domain.Guest;
import com.ssafy.hotelpms.operations.guest.domain.GuestNames;
import com.ssafy.hotelpms.operations.guest.domain.PhoneNumbers;
import com.ssafy.hotelpms.operations.guest.repository.GuestRepository;
import com.ssafy.hotelpms.operations.guest.service.GuestService;
import com.ssafy.hotelpms.operations.nightaudit.service.NightAuditGuard;
import com.ssafy.hotelpms.operations.room.domain.HkStatus;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import com.ssafy.hotelpms.sales.exception.SalesErrorCode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CheckInService {

    private static final String CONFIRMED = "CONFIRMED";
    private static final String EARLY_CHECK_IN_DESCRIPTION = "얼리 체크인";
    private static final int PHONE_MAX_LENGTH = 30;
    private static final int NAME_KO_MAX_LENGTH = 50;
    private static final int NAME_EN_MAX_LENGTH = 100;

    private final ReservationQueryContract reservationQueryContract;
    private final ReservationStatusContract reservationStatusContract;
    private final GuestContract guestContract;
    private final GuestService guestService;
    private final GuestRepository guestRepository;
    private final RoomRepository roomRepository;
    private final RoomAssignmentRepository roomAssignmentRepository;
    private final StayRepository stayRepository;
    private final FolioRepository folioRepository;
    private final FolioItemRepository folioItemRepository;
    private final NightAuditGuard nightAuditGuard;
    private final HotelSettingService hotelSettingService;

    @Transactional
    public CheckInResponse checkIn(long actorId, long reservationId, CheckInRequest request) {
        checkInput(request);
        nightAuditGuard.checkNotRunning();
        ReservationView reservation = reservationQueryContract.findReservations(List.of(reservationId))
                .stream()
                .findFirst()
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        if (!CONFIRMED.equals(reservation.status())) {
            throw new CustomException(SalesErrorCode.INVALID_STATUS);
        }
        HotelSettingResponse setting = hotelSettingService.get();
        LocalDate businessDate = setting.currentBusinessDate();

        Room room = lockReadyRoom(reservation, businessDate);
        Long actualGuestId = settleGuest(actorId, reservation, request);

        OffsetDateTime now = StayTimes.now();
        boolean isEarly = StayTimes.isEarlyCheckIn(reservation.checkInDate(), setting.checkInTime(), now);
        if (request.earlyFee() != null && !isEarly) {
            throw FrontDeskInputs.invalidField("earlyFee", "얼리 체크인일 때만 요금을 받을 수 있습니다");
        }

        ReservationSummary summary = reservationStatusContract.checkIn(new CheckInCommand(reservationId,
                businessDate, actorId, request.version(), actualGuestId));

        Folio folio = folioRepository.findByReservationIdForUpdate(reservationId)
                .orElseThrow(() -> new IllegalStateException("폴리오가 없습니다: reservationId=" + reservationId));
        if (stayRepository.existsById(reservationId)) {
            throw new CustomException(SalesErrorCode.INVALID_STATUS);
        }
        if (!folio.isOpen()) {
            throw new CustomException(OperationsErrorCode.FOLIO_CLOSED);
        }
        if (request.preauthAmount() != null) {
            folio.recordPreauth(request.preauthAmount());
        }
        if (request.earlyFee() != null) {
            folioItemRepository.save(FolioItem.incidental(folio.getId(), FolioItemCode.EARLY_CHECKIN,
                    request.earlyFee(), EARLY_CHECK_IN_DESCRIPTION, businessDate, actorId));
        }
        Stay stay = stayRepository.save(Stay.checkIn(reservationId, actorId, now, isEarly));

        return new CheckInResponse(reservationId, summary.status(), summary.version(),
                actualGuestId == null ? reservation.guestId() : actualGuestId, room.getRoomNo(),
                stay.getCheckedInAt(), stay.isEarlyCheckIn(), folio.getId());
    }

    private static void checkInput(CheckInRequest request) {
        if (!Boolean.TRUE.equals(request.idChecked())) {
            throw FrontDeskInputs.invalidField("idChecked", "신분증 확인이 필요합니다");
        }
        if (request.phone() != null && request.phone().isBlank()) {
            throw FrontDeskInputs.invalidField("phone", "연락처를 입력하십시오");
        }
    }

    private Room lockReadyRoom(ReservationView reservation, LocalDate businessDate) {
        AssignmentCoverage coverage = AssignmentCoverage.of(
                roomAssignmentRepository.findValidByReservationId(reservation.reservationId()));
        if (!coverage.covers(reservation.checkInDate(), reservation.checkOutDate())) {
            throw new CustomException(OperationsErrorCode.NOT_FULLY_ASSIGNED);
        }
        long roomId = coverage.on(reservation.checkInDate()).orElseThrow().getRoomId();
        Room room = roomRepository.findByIdForUpdate(roomId).orElseThrow();
        boolean isClean = room.getHkStatus() == HkStatus.CLEAN || room.getHkStatus() == HkStatus.INSPECTED;
        if (!isClean || roomAssignmentRepository.isPreviousGuestStaying(roomId, reservation.reservationId(),
                businessDate)) {
            throw new CustomException(OperationsErrorCode.ROOM_NOT_READY,
                    "%s호 %s".formatted(room.getRoomNo(), OperationsErrorCode.ROOM_NOT_READY.getMessage()));
        }
        return room;
    }

    private Long settleGuest(long actorId, ReservationView reservation, CheckInRequest request) {
        Guest guest = guestRepository.findById(reservation.guestId())
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        boolean isNameCheckNeeded = !GuestNames.isSameName(reservation.bookedGuestName(), guest.getNameKo(),
                guest.getNameEn());
        if (isNameCheckNeeded && request.identity() == null) {
            throw FrontDeskInputs.invalidField("identity", "같은 사람인지 다른 사람인지 고르십시오");
        }
        boolean isOther = request.identity() == IdentityCheck.OTHER;
        NameFix nameFix = isOther ? null : request.nameFix();
        if (nameFix != null && FrontDeskInputs.isBlank(nameFix.nameKo())
                && FrontDeskInputs.isBlank(nameFix.nameEn())) {
            throw FrontDeskInputs.invalidField("nameFix", "한글 이름과 영문 이름 중 하나 이상 입력하십시오");
        }
        if (request.phone() != null || nameFix != null) {
            guestService.correctAtCheckIn(actorId, guest.getId(), request.phone(),
                    nameFix == null ? null : blankToNull(nameFix.nameKo()),
                    nameFix == null ? null : blankToNull(nameFix.nameEn()));
        }
        return isOther ? findActualGuest(request.actualGuest(), guest.getId()) : null;
    }

    private Long findActualGuest(ActualGuest actualGuest, long bookedGuestId) {
        if (actualGuest == null || FrontDeskInputs.isBlank(actualGuest.name())) {
            throw FrontDeskInputs.invalidField("actualGuest.name", "실제 투숙객 이름을 입력하십시오");
        }
        if (FrontDeskInputs.isBlank(actualGuest.phone())) {
            throw FrontDeskInputs.invalidField("actualGuest.phone", "실제 투숙객 연락처를 입력하십시오");
        }
        String phone = PhoneNumbers.normalize(actualGuest.phone());
        if (phone == null || phone.length() > PHONE_MAX_LENGTH) {
            throw FrontDeskInputs.invalidField("actualGuest.phone", "전화번호를 확인하십시오");
        }
        String name = actualGuest.name().strip();
        boolean isKorean = GuestNames.isKorean(name);
        int maxLength = isKorean ? NAME_KO_MAX_LENGTH : NAME_EN_MAX_LENGTH;
        if (name.length() > maxLength) {
            throw FrontDeskInputs.invalidField("actualGuest.name", maxLength + "자 이내로 입력하십시오");
        }
        long guestId = guestContract.findOrCreate(new GuestInput(isKorean ? name : null, isKorean ? null : name,
                actualGuest.phone(), actualGuest.nationality(), null));
        Guest found = guestRepository.findById(guestId).orElseThrow();
        if (guestId == bookedGuestId || !GuestNames.isSameName(name, found.getNameKo(), found.getNameEn())) {
            throw FrontDeskInputs.invalidField("actualGuest.phone",
                    "다른 게스트가 쓰는 번호입니다. 본인 연락처를 입력하십시오");
        }
        return guestId;
    }

    private static String blankToNull(String value) {
        return FrontDeskInputs.isBlank(value) ? null : value.strip();
    }
}
