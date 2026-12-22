package com.ssafy.mockota.booking;

import com.ssafy.mockota.booking.BookingRepository.AriRow;
import com.ssafy.mockota.booking.BookingRepository.BookingRow;
import com.ssafy.mockota.booking.BookingRepository.NewBooking;
import com.ssafy.mockota.booking.BookingRepository.ProductRow;
import com.ssafy.mockota.booking.BookingResponse.NightAmount;
import com.ssafy.mockota.common.FieldErrorResponse;
import com.ssafy.mockota.common.OtaException;
import com.ssafy.mockota.common.OtaProperties;
import com.ssafy.mockota.common.SeoulClock;
import com.ssafy.mockota.notif.NotifPayloadFactory;
import com.ssafy.mockota.notif.OutboundRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BookingService {

    public static final String SOLD_OUT = "L001";

    private static final int MAX_NIGHTS = 30;
    private static final int BOOKING_WINDOW_DAYS = 365;
    private static final int MAX_GUESTS = 4;
    private static final Pattern PHONE_CHARS = Pattern.compile("[0-9\\-\\s]+");
    private static final Pattern MOBILE = Pattern.compile("01[016789]\\d{7,8}");
    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");

    private final BookingRepository bookings;
    private final OutboundRepository outbound;
    private final NotifPayloadFactory payloadFactory;
    private final OtaProperties properties;

    public BookingService(BookingRepository bookings, OutboundRepository outbound,
                          NotifPayloadFactory payloadFactory, OtaProperties properties) {
        this.bookings = bookings;
        this.outbound = outbound;
        this.payloadFactory = payloadFactory;
        this.properties = properties;
    }

    @Transactional
    public Created create(BookingCreateRequest request, boolean dispatch) {
        validate(request);
        ProductRow product = bookings.findProduct(request.productCode())
                .orElseThrow(() -> OtaException.notFound("객실을 찾을 수 없어요."));
        if (!product.active()) {
            throw new OtaException(HttpStatus.UNPROCESSABLE_ENTITY, "L004", "지금은 예약할 수 없는 객실이에요.");
        }
        if (request.adults() + request.childCount() > product.maxOccupancy()) {
            throw new OtaException(HttpStatus.UNPROCESSABLE_ENTITY, "L005",
                    "이 객실은 최대 %d명까지 묵을 수 있어요.".formatted(product.maxOccupancy()));
        }

        Map<LocalDate, AriRow> ari = bookings.lockAri(product.code(), request.checkIn(), request.checkOut());
        checkAvailable(request, ari);
        List<NightAmount> nights = request.checkIn().datesUntil(request.checkOut())
                .map(date -> new NightAmount(date, ari.get(date).rate()))
                .toList();
        bookings.takeAri(product.code(), request.checkIn(), request.checkOut());

        long total = nights.stream().mapToLong(NightAmount::amount).sum();
        long commission = properties.commissionRate().multiply(BigDecimal.valueOf(total))
                .setScale(0, RoundingMode.HALF_UP).longValueExact();

        long bookingId = insertWithNewNumber(request, total, commission);
        bookings.insertNights(bookingId, nights);
        BookingRow booking = bookings.findById(bookingId).orElseThrow();

        UUID messageId = UUID.randomUUID();
        outbound.insert(messageId, bookingId, "NEW", payloadFactory.build(messageId, "NEW", booking, nights), dispatch);
        return new Created(toResponse(booking, product, nights), messageId);
    }

    @Transactional(readOnly = true)
    public BookingResponse get(String otaReservationNo) {
        BookingRow booking = bookings.findByNo(otaReservationNo)
                .orElseThrow(() -> OtaException.notFound("예약을 찾을 수 없어요."));
        return toResponse(booking);
    }

    @Transactional
    public BookingResponse cancel(String otaReservationNo, BookingCancelRequest request) {
        BookingRow booking = bookings.lockByNo(otaReservationNo)
                .orElseThrow(() -> OtaException.notFound("예약을 찾을 수 없어요."));
        if (booking.revision() != request.revision()) {
            throw new OtaException(HttpStatus.CONFLICT, "C004", "그사이 예약이 바뀌었어요. 다시 불러와 주세요.");
        }
        if ("CANCELLED".equals(booking.status())) {
            throw new OtaException(HttpStatus.CONFLICT, "L006", "이미 취소된 예약이에요.");
        }
        LocalDate today = SeoulClock.today();
        if (!booking.checkOut().isAfter(today)) {
            throw new OtaException(HttpStatus.UNPROCESSABLE_ENTITY, "L011", "이미 끝난 숙박은 바꿀 수 없어요.");
        }
        bookings.cancel(booking.id(), request.reasonOrDefault());
        LocalDate releaseFrom = booking.checkIn().isAfter(today) ? booking.checkIn() : today;
        bookings.releaseAri(booking.productCode(), releaseFrom, booking.checkOut());

        BookingRow cancelled = bookings.findById(booking.id()).orElseThrow();
        List<NightAmount> nights = bookings.findNights(booking.id());
        UUID messageId = UUID.randomUUID();
        outbound.insert(messageId, booking.id(), "CANCEL",
                payloadFactory.build(messageId, "CANCEL", cancelled, nights), true);
        return toResponse(cancelled);
    }

    private long insertWithNewNumber(BookingCreateRequest request, long total, long commission) {
        while (true) {
            String digits = "%08d".formatted(ThreadLocalRandom.current().nextInt(100_000_000));
            String email = request.hideEmail()
                    ? "sl-" + digits + "@" + properties.guest().tempEmailDomain()
                    : request.email().trim();
            Optional<Long> id = bookings.insertIfAbsent(new NewBooking(
                    "SL-" + digits,
                    request.productCode(),
                    request.checkIn(),
                    request.checkOut(),
                    request.adults(),
                    request.childCount(),
                    request.guestName().trim(),
                    request.phone().trim(),
                    email,
                    request.hideEmail(),
                    request.nationality(),
                    request.eta(),
                    blankToNull(request.specialRequest()),
                    total,
                    commission));
            if (id.isPresent()) {
                return id.get();
            }
        }
    }

    private void checkAvailable(BookingCreateRequest request, Map<LocalDate, AriRow> ari) {
        AriRow arrival = ari.get(request.checkIn());
        if (arrival != null && ChronoUnit.DAYS.between(request.checkIn(), request.checkOut()) < arrival.minStay()) {
            throw new OtaException(HttpStatus.UNPROCESSABLE_ENTITY, "L003",
                    "%d박 이상 예약할 수 있어요".formatted(arrival.minStay()), Map.of("minStay", arrival.minStay()));
        }
        List<LocalDate> closed = request.checkIn().datesUntil(request.checkOut())
                .filter(date -> !ari.containsKey(date) || !ari.get(date).open())
                .toList();
        if (!closed.isEmpty()) {
            throw new OtaException(HttpStatus.UNPROCESSABLE_ENTITY, SOLD_OUT, "방금 마감됐어요. 다른 객실을 골라 주세요.",
                    Map.of("dates", closed));
        }
    }

    private void validate(BookingCreateRequest request) {
        List<FieldErrorResponse> errors = new ArrayList<>();
        LocalDate today = SeoulClock.today();
        LocalDate last = today.plusDays(BOOKING_WINDOW_DAYS);
        if (request.checkIn().isBefore(today) || request.checkIn().isAfter(last)) {
            errors.add(new FieldErrorResponse("checkIn", "오늘부터 1년 안의 날짜를 골라 주세요."));
        }
        if (!request.checkOut().isAfter(request.checkIn())) {
            errors.add(new FieldErrorResponse("checkOut", "체크아웃은 체크인 다음 날부터 고를 수 있어요."));
        } else if (ChronoUnit.DAYS.between(request.checkIn(), request.checkOut()) > MAX_NIGHTS
                || request.checkOut().isAfter(last)) {
            errors.add(new FieldErrorResponse("checkOut", "30박 이내, 1년 안의 날짜를 골라 주세요."));
        }
        if (request.adults() + request.childCount() > MAX_GUESTS) {
            errors.add(new FieldErrorResponse("children", "인원은 4명까지예요."));
        }
        String phone = request.phone().trim();
        if (!PHONE_CHARS.matcher(phone).matches() || !MOBILE.matcher(phone.replaceAll("[\\-\\s]", "")).matches()) {
            errors.add(new FieldErrorResponse("phone", "휴대폰 번호를 확인해 주세요."));
        }
        if (!request.hideEmail()) {
            if (request.email() == null || request.email().isBlank()) {
                errors.add(new FieldErrorResponse("email", "이메일을 입력해 주세요"));
            } else if (!EMAIL.matcher(request.email().trim()).matches()) {
                errors.add(new FieldErrorResponse("email", "이메일을 확인해 주세요"));
            }
        }
        if (!errors.isEmpty()) {
            throw OtaException.invalid(errors);
        }
    }

    private BookingResponse toResponse(BookingRow booking) {
        ProductRow product = bookings.findProduct(booking.productCode()).orElseThrow();
        return toResponse(booking, product, bookings.findNights(booking.id()));
    }

    private static BookingResponse toResponse(BookingRow b, ProductRow product, List<NightAmount> nights) {
        return new BookingResponse(
                b.otaReservationNo(),
                b.revision(),
                b.status(),
                b.productCode(),
                product.name(),
                product.cancelPolicy(),
                product.freeCancelDays(),
                product.freeCancelDays() == null ? null
                        : b.checkIn().minusDays(product.freeCancelDays()).atTime(LocalTime.of(23, 59))
                                .atZone(SeoulClock.ZONE).toOffsetDateTime(),
                b.checkIn(),
                b.checkOut(),
                (int) ChronoUnit.DAYS.between(b.checkIn(), b.checkOut()),
                b.adults(),
                b.children(),
                b.guestName(),
                b.emailHidden(),
                b.nationality(),
                b.eta(),
                b.specialRequest(),
                nights,
                b.totalAmount(),
                b.commissionAmount(),
                b.createdAt(),
                b.updatedAt(),
                b.cancelledAt(),
                b.cancelReason());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    public record Created(BookingResponse booking, UUID messageId) {
    }
}
