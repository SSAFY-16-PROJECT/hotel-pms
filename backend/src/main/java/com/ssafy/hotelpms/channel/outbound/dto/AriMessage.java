package com.ssafy.hotelpms.channel.outbound.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record AriMessage(UUID messageId, String messageType, String hotelCode, long seq, List<Item> items) {

    public record Item(
            String productCode, LocalDate stayDate, int available, long rate, boolean stopSell, int minStay) {
    }
}
