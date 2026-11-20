package ru.coursework.aggregator.core.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record QueryRequest(String sourceName, Map<String, String> queryParams) {
    public QueryRequest {
        if (sourceName == null || sourceName.isBlank()) {
            throw new IllegalArgumentException("Source name must not be blank");
        }
        sourceName = sourceName.trim().toLowerCase();
        queryParams = queryParams == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(queryParams));
    }
}
