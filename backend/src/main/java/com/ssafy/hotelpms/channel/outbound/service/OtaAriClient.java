package com.ssafy.hotelpms.channel.outbound.service;

import com.ssafy.hotelpms.channel.inbound.service.OtaSignatureVerifier;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class OtaAriClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    private final URI url;
    private final OtaSignatureVerifier signatureVerifier;
    private final HttpClient httpClient;

    public OtaAriClient(@Value("${pms.channel.ota-base-url}") String baseUrl,
            OtaSignatureVerifier signatureVerifier) {
        this.url = URI.create(baseUrl + "/api/channel/ari-updates");
        this.signatureVerifier = signatureVerifier;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    public SendResult send(String payload) {
        byte[] body = payload.getBytes(StandardCharsets.UTF_8);
        String sentAt = OffsetDateTime.now(ZONE).truncatedTo(ChronoUnit.SECONDS)
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        HttpRequest request = HttpRequest.newBuilder(url)
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .header("X-Sent-At", sentAt)
                .header("X-Signature", signatureVerifier.sign(sentAt, body))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        try {
            int status = httpClient.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            return status >= 200 && status < 300 ? SendResult.ok() : SendResult.rejected("HTTP " + status);
        } catch (HttpConnectTimeoutException e) {
            return SendResult.unreachable("연결 실패");
        } catch (HttpTimeoutException e) {
            return SendResult.timedOut();
        } catch (IOException e) {
            return SendResult.unreachable("연결 실패");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return SendResult.unreachable("중단됨");
        }
    }

    public enum Outcome {
        OK, REJECTED, TIMED_OUT, UNREACHABLE
    }

    public record SendResult(Outcome outcome, String error) {

        static SendResult ok() {
            return new SendResult(Outcome.OK, null);
        }

        static SendResult rejected(String error) {
            return new SendResult(Outcome.REJECTED, error);
        }

        static SendResult timedOut() {
            return new SendResult(Outcome.TIMED_OUT, "타임아웃");
        }

        static SendResult unreachable(String error) {
            return new SendResult(Outcome.UNREACHABLE, error);
        }
    }
}
