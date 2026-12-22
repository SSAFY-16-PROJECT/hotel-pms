package com.ssafy.hotelpms.channel.outbound.service;

import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableScheduling
@RequiredArgsConstructor
@ConditionalOnProperty(name = "pms.channel.sender-enabled", havingValue = "true")
public class AriSendScheduler {

    private static final Duration PAUSE = Duration.ofSeconds(10);

    private final AriSendService ariSendService;

    private Instant pausedUntil = Instant.EPOCH;

    @Scheduled(fixedDelay = 1000)
    public void run() {
        if (Instant.now().isBefore(pausedUntil)) {
            return;
        }
        if (!ariSendService.sendDue().reachable()) {
            pausedUntil = Instant.now().plus(PAUSE);
        }
    }
}
