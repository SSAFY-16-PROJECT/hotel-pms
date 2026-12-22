package com.ssafy.hotelpms.operations.assignment.domain;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public enum RoomChangeReason {
    OUT_OF_ORDER("고장"),
    GUEST_REQUEST("고객 요청"),
    OTHER("기타");

    private final String label;

    public String withText(String text) {
        return text == null || text.isBlank() ? label : label + " · " + text.strip();
    }
}
