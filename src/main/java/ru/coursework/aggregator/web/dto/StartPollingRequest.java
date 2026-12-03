package ru.coursework.aggregator.web.dto;

import java.util.List;
import java.util.Map;

public record StartPollingRequest(
        Map<String, List<Map<String, String>>> sources,
        String format,
        String writeMode
) {
}
