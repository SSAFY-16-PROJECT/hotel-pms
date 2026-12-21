package com.ssafy.hotelpms.channel.inbound.service;

import com.ssafy.hotelpms.channel.exception.ChannelErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class OtaSignatureVerifier {

    private static final Duration MAX_SKEW = Duration.ofMinutes(5);
    private static final String PREFIX = "sha256=";
    private static final String ALGORITHM = "HmacSHA256";

    private final byte[] secret;

    public OtaSignatureVerifier(@Value("${pms.channel.signing-secret}") String secret) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    public void verify(String sentAt, String signature, byte[] body) {
        if (sentAt == null || signature == null || !isFresh(sentAt)) {
            throw new CustomException(ChannelErrorCode.INVALID_SIGNATURE);
        }
        byte[] expected = sign(sentAt, body).getBytes(StandardCharsets.US_ASCII);
        if (!MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.US_ASCII))) {
            throw new CustomException(ChannelErrorCode.INVALID_SIGNATURE);
        }
    }

    public String sign(String sentAt, byte[] body) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret, ALGORITHM));
            mac.update((sentAt + ".").getBytes(StandardCharsets.UTF_8));
            return PREFIX + HexFormat.of().formatHex(mac.doFinal(body));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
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
