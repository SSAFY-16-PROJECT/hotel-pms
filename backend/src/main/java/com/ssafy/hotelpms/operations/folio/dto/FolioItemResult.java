package com.ssafy.hotelpms.operations.folio.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

public record FolioItemResult(@JsonUnwrapped FolioItemResponse item, long balance) {
}
