package com.ssafy.hotelpms.channel.outbound.domain;

public enum OutboxStatus {
    PENDING,
    SENDING,
    SENT,
    RETRY_WAIT,
    FAILED,
    SKIPPED
}
