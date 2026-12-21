package com.ssafy.hotelpms.operations.housekeeping.dto;

import java.util.List;

public record TaskAssignmentResponse(int savedCount, List<HousekeepingTaskRow> tasks) {
}
