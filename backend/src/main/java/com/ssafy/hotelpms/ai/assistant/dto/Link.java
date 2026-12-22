package com.ssafy.hotelpms.ai.assistant.dto;

import java.util.Map;

public record Link(String label, String path, Map<String, String> query) {
}
