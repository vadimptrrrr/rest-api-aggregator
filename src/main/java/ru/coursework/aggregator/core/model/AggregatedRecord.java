package ru.coursework.aggregator.core.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public record AggregatedRecord(
        @JsonProperty("id") String id,
        @JsonProperty("sourceName") String sourceName,
        @JsonProperty("queryParams") String queryParams,
        @JsonProperty("fetchedAt") Instant fetchedAt,
        @JsonProperty("summary") String summary,
        @JsonProperty("metrics") Map<String, Object> metrics
) {
    @JsonCreator
    public AggregatedRecord {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(sourceName, "sourceName must not be null");
        Objects.requireNonNull(queryParams, "queryParams must not be null");
        Objects.requireNonNull(fetchedAt, "fetchedAt must not be null");
        Objects.requireNonNull(summary, "summary must not be null");
        metrics = metrics == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(metrics));
    }
}
