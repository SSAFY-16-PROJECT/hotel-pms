package com.ssafy.hotelpms.common.setting.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.ssafy.hotelpms.common.setting.domain.HotelSetting;
import java.time.LocalDate;
import java.time.LocalTime;

public record HotelSettingResponse(
        String hotelCode,
        String name,
        LocalDate currentBusinessDate,
        @JsonFormat(pattern = "HH:mm") LocalTime checkInTime,
        @JsonFormat(pattern = "HH:mm") LocalTime checkOutTime,
        @JsonFormat(pattern = "HH:mm") LocalTime nightAuditTime,
        int version) {

    public static HotelSettingResponse from(HotelSetting setting) {
        return new HotelSettingResponse(
                setting.getHotelCode(),
                setting.getName(),
                setting.getCurrentBusinessDate(),
                setting.getCheckInTime(),
                setting.getCheckOutTime(),
                setting.getNightAuditTime(),
                setting.getVersion());
    }
}
