package com.ssafy.hotelpms.channel.outbound.service;

import com.ssafy.hotelpms.channel.outbound.dto.AriMessage;
import com.ssafy.hotelpms.channel.outbound.repository.OutboxJdbcRepository;
import com.ssafy.hotelpms.channel.outbound.repository.OutboxJdbcRepository.DueRow;
import com.ssafy.hotelpms.channel.outbound.service.OtaAriClient.Outcome;
import com.ssafy.hotelpms.channel.outbound.service.OtaAriClient.SendResult;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@Service
@RequiredArgsConstructor
public class AriSendService {

    private static final Logger log = LoggerFactory.getLogger(AriSendService.class);
    private static final String MESSAGE_TYPE = "ARI_UPDATE";
    private static final String NO_PRODUCT = "판매 중·판매 중지 상품 없음";
    private static final int BATCH = 100;
    private static final int MAX_ATTEMPTS = 5;
    private static final int RETRY_BASE_SECONDS = 10;

    private final OutboxJdbcRepository outboxRepository;
    private final OtaAriClient client;
    private final HotelSettingService hotelSettingService;
    private final TransactionTemplate transactionTemplate;
    private final JsonMapper jsonMapper;

    public Result sendDue() {
        int sent = 0;
        while (true) {
            Batch batch = transactionTemplate.execute(status -> claim());
            if (batch.claimed() == 0) {
                return new Result(sent, true);
            }
            for (int i = 0; i < batch.messages().size(); i++) {
                Outgoing message = batch.messages().get(i);
                SendResult result = client.send(message.payload());
                if (result.outcome() == Outcome.UNREACHABLE) {
                    postpone(batch.messages().subList(i, batch.messages().size()), result.error());
                    return new Result(sent, false);
                }
                record(message, result);
                if (result.outcome() == Outcome.TIMED_OUT) {
                    postpone(batch.messages().subList(i + 1, batch.messages().size()), result.error());
                    return new Result(sent, false);
                }
                if (result.outcome() == Outcome.OK) {
                    sent++;
                }
            }
        }
    }

    private Batch claim() {
        List<DueRow> rows = outboxRepository.lockDueAri(BATCH);
        if (rows.isEmpty()) {
            return new Batch(0, List.of());
        }
        String hotelCode = hotelSettingService.get().hotelCode();
        Map<Long, List<AriMessage.Item>> items = outboxRepository.findAriItems(rows.stream().map(DueRow::id).toList());
        List<Outgoing> messages = new ArrayList<>();
        for (DueRow row : rows) {
            List<AriMessage.Item> rowItems = items.get(row.id());
            if (rowItems == null) {
                outboxRepository.markSkipped(row.id(), NO_PRODUCT);
                continue;
            }
            UUID messageId = row.messageId() == null ? UUID.randomUUID() : row.messageId();
            long seq = outboxRepository.nextSeq();
            int attempt = Math.min(row.attempts() + 1, MAX_ATTEMPTS);
            String payload = jsonMapper.writeValueAsString(
                    new AriMessage(messageId, MESSAGE_TYPE, hotelCode, seq, rowItems));
            outboxRepository.markSending(row.id(), messageId, seq, payload, attempt);
            messages.add(new Outgoing(row.id(), attempt, payload));
        }
        return new Batch(rows.size(), messages);
    }

    private void record(Outgoing message, SendResult result) {
        if (result.outcome() == Outcome.OK) {
            outboxRepository.markSent(message.id());
        } else if (message.attempt() >= MAX_ATTEMPTS) {
            outboxRepository.markFailed(message.id(), result.error());
            log.warn("재고·요금 전송 실패 outboxId={} {}", message.id(), result.error());
        } else {
            outboxRepository.markRetry(message.id(), message.attempt(),
                    RETRY_BASE_SECONDS << (message.attempt() - 1), result.error());
        }
    }

    private void postpone(List<Outgoing> messages, String error) {
        transactionTemplate.executeWithoutResult(status -> messages.forEach(message ->
                outboxRepository.markRetry(message.id(), message.attempt() - 1, RETRY_BASE_SECONDS, error)));
    }

    public record Result(int sent, boolean reachable) {
    }

    private record Batch(int claimed, List<Outgoing> messages) {
    }

    private record Outgoing(long id, int attempt, String payload) {
    }
}
