package com.ssafy.mockota.notif;

import com.ssafy.mockota.common.OtaException;
import com.ssafy.mockota.common.OtaProperties;
import com.ssafy.mockota.notif.OutboundRepository.Claimed;
import com.ssafy.mockota.notif.OutboundRepository.MessageRow;
import com.ssafy.mockota.notif.PmsNotifClient.SendResult;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class OutboundSender {

    private static final int[] RETRY_DELAYS = {5, 15, 30, 60, 120};
    private static final int BATCH = 20;
    private static final int MAX_ERROR_LENGTH = 500;

    private final OutboundRepository repository;
    private final PmsNotifClient client;
    private final OtaProperties properties;
    private final JsonMapper jsonMapper;

    public OutboundSender(OutboundRepository repository, PmsNotifClient client, OtaProperties properties,
                          JsonMapper jsonMapper) {
        this.repository = repository;
        this.client = client;
        this.properties = properties;
        this.jsonMapper = jsonMapper;
    }

    public int pollOnce() {
        if (!properties.signingKeyConfigured()) {
            return 0;
        }
        int sent = 0;
        for (Claimed message : repository.claimDue(BATCH)) {
            int attemptNo = message.attempts() + 1;
            SendResult result = client.send(message.payload());
            log(message.messageId(), "AUTO", attemptNo, result);
            if (result.success()) {
                repository.markSent(message.messageId(), attemptNo);
            } else if (attemptNo > RETRY_DELAYS.length) {
                repository.markFailed(message.messageId(), attemptNo);
            } else {
                repository.markRetry(message.messageId(), attemptNo, RETRY_DELAYS[attemptNo - 1]);
            }
            sent++;
        }
        return sent;
    }

    public SendLogResponse sendNow(UUID messageId, String trigger) {
        requireSigningKey();
        MessageRow message = repository.find(messageId)
                .orElseThrow(() -> OtaException.notFound("메시지를 찾을 수 없어요."));
        SendResult result = client.send(message.payload());
        long logId = log(messageId, trigger, null, result);
        if (result.success()) {
            repository.markSent(messageId, null);
        } else if ("CONCURRENT".equals(trigger)) {
            repository.markRetry(messageId, 1, RETRY_DELAYS[0]);
        }
        return repository.findLog(logId).map(SendLogResponse::of).orElseThrow();
    }

    public void requireSigningKey() {
        if (!properties.signingKeyConfigured()) {
            throw new OtaException(HttpStatus.UNPROCESSABLE_ENTITY, "L008", "PMS 서명 키가 없어 보낼 수 없어요.");
        }
    }

    private long log(UUID messageId, String trigger, Integer attemptNo, SendResult result) {
        String json = null;
        String error = result.error();
        if (result.body() != null && !result.body().isBlank()) {
            try {
                jsonMapper.readTree(result.body());
                json = result.body();
            } catch (JacksonException e) {
                error = "JSON이 아닌 응답: " + truncate(result.body());
            }
        }
        return repository.insertLog(messageId, trigger, attemptNo, result.httpStatus(), json, error);
    }

    private static String truncate(String value) {
        return value.length() <= MAX_ERROR_LENGTH ? value : value.substring(0, MAX_ERROR_LENGTH);
    }
}
