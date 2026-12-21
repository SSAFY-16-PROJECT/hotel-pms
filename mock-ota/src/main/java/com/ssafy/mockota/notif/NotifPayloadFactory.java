package com.ssafy.mockota.notif;

import com.ssafy.mockota.booking.BookingRepository.BookingRow;
import com.ssafy.mockota.booking.BookingResponse.NightAmount;
import com.ssafy.mockota.common.OtaProperties;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class NotifPayloadFactory {

    private static final DateTimeFormatter ETA_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    private final JsonMapper jsonMapper;
    private final OtaProperties properties;

    public NotifPayloadFactory(JsonMapper jsonMapper, OtaProperties properties) {
        this.jsonMapper = jsonMapper;
        this.properties = properties;
    }

    public String build(UUID messageId, String eventType, BookingRow booking, List<NightAmount> nights) {
        Map<String, Object> guest = new LinkedHashMap<>();
        guest.put("name", booking.guestName());
        guest.put("phone", booking.phone());
        guest.put("email", booking.email());
        guest.put("nationality", booking.nationality());

        Map<String, Object> reservation = new LinkedHashMap<>();
        reservation.put("otaReservationNo", booking.otaReservationNo());
        reservation.put("revision", booking.revision());
        reservation.put("productCode", booking.productCode());
        reservation.put("checkInDate", booking.checkIn().toString());
        reservation.put("checkOutDate", booking.checkOut().toString());
        reservation.put("adults", booking.adults());
        reservation.put("children", booking.children());
        reservation.put("eta", booking.eta() == null ? null : booking.eta().format(ETA_FORMAT));
        reservation.put("specialRequest", booking.specialRequest());
        reservation.put("totalAmount", booking.totalAmount());
        reservation.put("commissionAmount", booking.commissionAmount());
        reservation.put("nights", nights.stream()
                .map(n -> Map.of("stayDate", n.stayDate().toString(), "amount", n.amount()))
                .toList());
        reservation.put("guest", guest);
        reservation.put("cancelReason", "CANCEL".equals(eventType) ? booking.cancelReason() : null);

        Map<String, Object> message = new LinkedHashMap<>();
        message.put("messageId", messageId.toString());
        message.put("messageType", "RESERVATION_NOTIF");
        message.put("hotelCode", properties.hotel().code());
        message.put("eventType", eventType);
        message.put("reservation", reservation);
        return jsonMapper.writeValueAsString(message);
    }
}
