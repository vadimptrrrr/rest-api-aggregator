package ru.coursework.aggregator.web.dto;

import java.util.Set;

public record PollingStatusResponse(
        boolean running,
        Set<String> activeSources,
        int n,
        long t
) {
}
