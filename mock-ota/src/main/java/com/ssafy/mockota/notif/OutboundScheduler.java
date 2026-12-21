package com.ssafy.mockota.notif;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "ota.sender.enabled", havingValue = "true", matchIfMissing = true)
public class OutboundScheduler {

    private final OutboundSender sender;

    public OutboundScheduler(OutboundSender sender) {
        this.sender = sender;
    }

    @Scheduled(fixedDelay = 1000)
    public void poll() {
        sender.pollOnce();
    }
}
