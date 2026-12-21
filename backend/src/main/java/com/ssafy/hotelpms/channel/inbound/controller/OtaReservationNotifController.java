package com.ssafy.hotelpms.channel.inbound.controller;

import com.ssafy.hotelpms.channel.inbound.service.ReservationNotifService;
import com.ssafy.hotelpms.channel.inbound.service.ReservationNotifService.NotifReply;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/ota")
public class OtaReservationNotifController {

    private static final MediaType JSON_UTF8 = new MediaType(MediaType.APPLICATION_JSON, StandardCharsets.UTF_8);

    private final ReservationNotifService reservationNotifService;

    @PostMapping("/reservation-notifs")
    public ResponseEntity<String> receive(
            @RequestHeader(value = "X-Sent-At", required = false) String sentAt,
            @RequestHeader(value = "X-Signature", required = false) String signature,
            @RequestBody(required = false) byte[] body) {
        NotifReply reply = reservationNotifService.receive(sentAt, signature, body == null ? new byte[0] : body);
        return ResponseEntity.status(reply.status()).contentType(JSON_UTF8).body(reply.body());
    }
}
