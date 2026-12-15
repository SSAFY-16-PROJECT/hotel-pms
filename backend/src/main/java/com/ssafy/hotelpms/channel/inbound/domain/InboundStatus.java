package com.ssafy.hotelpms.channel.inbound.domain;

public enum InboundStatus {
    RECEIVED,
    PROCESSED,
    DUPLICATE,
    ON_HOLD,
    FAILED
}
