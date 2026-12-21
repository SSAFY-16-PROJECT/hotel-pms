package com.ssafy.mockota.notif;

import com.ssafy.mockota.common.OtaProperties;
import com.ssafy.mockota.common.SeoulClock;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

@Component
public class PmsNotifClient {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final String ALGORITHM = "HmacSHA256";

    private final OtaProperties properties;
    private final HttpClient httpClient;

    public PmsNotifClient(OtaProperties properties) {
        this.properties = properties;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    public SendResult send(String payload) {
        byte[] body = payload.getBytes(StandardCharsets.UTF_8);
        String sentAt = OffsetDateTime.now(SeoulClock.ZONE).truncatedTo(ChronoUnit.SECONDS)
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        HttpRequest request = HttpRequest.newBuilder(URI.create(properties.notifUrl()))
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .header("X-Sent-At", sentAt)
                .header("X-Signature", sign(sentAt, body))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        try {
            HttpResponse<String> response = httpClient.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new SendResult(response.statusCode(), response.body(), null);
        } catch (HttpTimeoutException e) {
            return new SendResult(null, null, "시간 초과(10초)");
        } catch (IOException e) {
            return new SendResult(null, null, "연결 실패: " + e.getClass().getSimpleName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new SendResult(null, null, "중단됨");
        }
    }

    public String sign(String sentAt, byte[] body) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(properties.pms().signingKey().getBytes(StandardCharsets.UTF_8), ALGORITHM));
            mac.update((sentAt + ".").getBytes(StandardCharsets.UTF_8));
            return "sha256=" + HexFormat.of().formatHex(mac.doFinal(body));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public record SendResult(Integer httpStatus, String body, String error) {

        public boolean success() {
            return httpStatus != null && httpStatus >= 200 && httpStatus < 300;
        }
    }
}
