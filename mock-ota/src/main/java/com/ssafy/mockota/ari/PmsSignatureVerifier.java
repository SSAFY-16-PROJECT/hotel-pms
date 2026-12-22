package com.ssafy.mockota.ari;

import com.ssafy.mockota.common.OtaException;
import com.ssafy.mockota.common.OtaProperties;
import com.ssafy.mockota.notif.PmsNotifClient;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class PmsSignatureVerifier {

    private static final Duration MAX_SKEW = Duration.ofMinutes(5);

    private final PmsNotifClient signer;
    private final OtaProperties properties;

    public PmsSignatureVerifier(PmsNotifClient signer, OtaProperties properties) {
        this.signer = signer;
        this.properties = properties;
    }

    public void verify(String sentAt, String signature, byte[] body) {
        if (!properties.signingKeyConfigured() || sentAt == null || signature == null || !isFresh(sentAt)
                || !MessageDigest.isEqual(signer.sign(sentAt, body).getBytes(StandardCharsets.UTF_8),
                        signature.getBytes(StandardCharsets.UTF_8))) {
            throw new OtaException(HttpStatus.UNAUTHORIZED, "L013", "서명이 올바르지 않아요.");
        }
    }

    private static boolean isFresh(String sentAt) {
        try {
            Duration skew = Duration.between(OffsetDateTime.parse(sentAt), OffsetDateTime.now());
            return skew.abs().compareTo(MAX_SKEW) <= 0;
        } catch (DateTimeParseException e) {
            return false;
        }
    }
}
