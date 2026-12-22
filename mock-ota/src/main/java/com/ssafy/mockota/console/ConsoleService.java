package com.ssafy.mockota.console;

import com.ssafy.mockota.ari.AriRepository;
import com.ssafy.mockota.ari.AriRepository.ProductAri;
import com.ssafy.mockota.booking.BookingCreateRequest;
import com.ssafy.mockota.booking.BookingRepository;
import com.ssafy.mockota.booking.BookingService;
import com.ssafy.mockota.booking.BookingService.Created;
import com.ssafy.mockota.common.OtaException;
import com.ssafy.mockota.common.OtaProperties;
import com.ssafy.mockota.common.SeoulClock;
import com.ssafy.mockota.console.ConsoleResponses.MessageDetail;
import com.ssafy.mockota.console.ConsoleResponses.Page;
import com.ssafy.mockota.console.ConsoleResponses.Product;
import com.ssafy.mockota.console.ConsoleResponses.Send;
import com.ssafy.mockota.console.ConsoleResponses.Settings;
import com.ssafy.mockota.notif.OutboundRepository;
import com.ssafy.mockota.notif.OutboundRepository.LogRow;
import com.ssafy.mockota.notif.OutboundRepository.MessageRow;
import com.ssafy.mockota.notif.OutboundSender;
import com.ssafy.mockota.notif.SendLogResponse;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
public class ConsoleService {

    private static final String BOOKING_MODE = "NOTIFY_AFTER_CONFIRM";

    private final BookingService bookingService;
    private final BookingRepository bookings;
    private final AriRepository ariRepository;
    private final OutboundRepository outbound;
    private final OutboundSender sender;
    private final OtaProperties properties;
    private final JsonMapper jsonMapper;

    public ConsoleService(BookingService bookingService, BookingRepository bookings,
                          AriRepository ariRepository, OutboundRepository outbound,
                          OutboundSender sender, OtaProperties properties, JsonMapper jsonMapper) {
        this.bookingService = bookingService;
        this.bookings = bookings;
        this.ariRepository = ariRepository;
        this.outbound = outbound;
        this.sender = sender;
        this.properties = properties;
        this.jsonMapper = jsonMapper;
    }

    public Settings settings() {
        return new Settings(properties.hotel().code(), properties.notifUrl(), properties.signingKeyConfigured(),
                properties.commissionRate(), BOOKING_MODE);
    }

    public List<Product> products() {
        Map<String, LocalDate[]> ranges = bookings.ariRanges();
        return bookings.findProducts().stream().map(p -> {
            LocalDate[] range = ranges.get(p.code());
            return new Product(p.code(), p.name(), p.maxOccupancy(), p.cancelPolicy(), p.freeCancelDays(),
                    p.active(), p.active() ? "ON_SALE" : "INACTIVE",
                    range == null ? null : range[0], range == null ? null : range[1]);
        }).toList();
    }

    public List<ProductAri> ari(LocalDate stayDate) {
        return ariRepository.findByDate(stayDate == null ? SeoulClock.today() : stayDate);
    }

    public Page<SendLogResponse> messages(LocalDate date, String otaReservationNo, int page, int size) {
        LocalDate day = date == null ? SeoulClock.today() : date;
        long total = outbound.countLogs(day, otaReservationNo);
        List<SendLogResponse> content = outbound.findLogs(day, otaReservationNo, size, (long) page * size).stream()
                .map(SendLogResponse::of)
                .toList();
        return new Page<>(content, page, size, total, (int) ((total + size - 1) / size));
    }

    public MessageDetail message(UUID messageId) {
        MessageRow message = outbound.find(messageId)
                .orElseThrow(() -> OtaException.notFound("메시지를 찾을 수 없어요."));
        List<Send> sends = outbound.findLogsOfMessage(messageId).stream()
                .map(row -> Send.of(SendLogResponse.of(row), parse(row)))
                .toList();
        return new MessageDetail(message.messageId(), message.otaReservationNo(), message.eventType(),
                message.status(), message.attempts(), message.nextAttemptAt(), message.createdAt(),
                jsonMapper.readTree(message.payload()), sends);
    }

    public SendLogResponse resend(UUID messageId) {
        return sender.sendNow(messageId, "RESEND");
    }

    public ConcurrentBookingResponse concurrent(ConcurrentBookingRequest request) {
        sender.requireSigningKey();
        List<Created> created = new ArrayList<>();
        for (int n = 1; n <= request.count(); n++) {
            createIfOpen(new BookingCreateRequest(
                    request.productCode(),
                    request.stayDate(),
                    request.stayDate().plusDays(1),
                    2,
                    0,
                    "동시 예약 " + n,
                    "010-9000-00%02d".formatted(n),
                    null,
                    true,
                    null,
                    null,
                    null)).ifPresent(created::add);
        }
        int soldOut = request.count() - created.size();
        List<ConcurrentBookingResponse.Result> results = new ArrayList<>(sendTogether(created));
        results.addAll(Collections.nCopies(soldOut,
                new ConcurrentBookingResponse.Result(null, null, null, "예약 마감")));
        return new ConcurrentBookingResponse(request.count(), created.size(), soldOut, results);
    }

    private Optional<Created> createIfOpen(BookingCreateRequest request) {
        try {
            return Optional.of(bookingService.create(request, false));
        } catch (OtaException e) {
            if (BookingService.SOLD_OUT.equals(e.getCode())) {
                return Optional.empty();
            }
            throw e;
        }
    }

    private List<ConcurrentBookingResponse.Result> sendTogether(List<Created> created) {
        if (created.isEmpty()) {
            return List.of();
        }

        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(created.size())) {
            List<CompletableFuture<ConcurrentBookingResponse.Result>> futures = created.stream()
                    .map(c -> CompletableFuture.supplyAsync(() -> {
                        await(start);
                        SendLogResponse log = sender.sendNow(c.messageId(), "CONCURRENT");
                        return new ConcurrentBookingResponse.Result(c.booking().otaReservationNo(), c.messageId(),
                                log.httpStatus(), log.resultLabel());
                    }, pool))
                    .toList();
            start.countDown();
            return futures.stream().map(CompletableFuture::join).toList();
        }
    }

    private JsonNode parse(LogRow row) {
        return row.responseBody() == null ? null : jsonMapper.readTree(row.responseBody());
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
