package com.ssafy.hotelpms.operations.folio.dto;

import java.time.LocalDate;

public record UnpostedNight(LocalDate stayDate, long roomAmount) {
}
