package ru.coursework.aggregator.web.dto;

import java.time.Instant;

public record ErrorResponse(
        int status,
        String error,
        Instant timestamp
) {
}
