package ru.coursework.aggregator.core.mapper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ru.coursework.aggregator.core.model.AggregatedRecord;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public class EarthquakeResponseMapper implements ApiResponseMapper {
    private static final String SOURCE_NAME = "earthquake";
    private final ObjectMapper objectMapper;

    public EarthquakeResponseMapper(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    }

    @Override
    public List<AggregatedRecord> mapToRecords(String rawJson, String queryParamsSummary) {
        try {
            JsonNode root = objectMapper.readTree(rawJson);
            JsonNode features = root.path("features");
            JsonNode metadata = root.path("metadata");

            if (features.isMissingNode() || !features.isArray()) {
                throw new IllegalArgumentException("Invalid USGS GeoJSON: missing 'features' array");
            }

            String feedTitle = metadata.path("title").asText("USGS Earthquakes");
            int totalCount = metadata.path("count").asInt(features.size());

            List<AggregatedRecord> records = new ArrayList<>();
            Instant fetchedAt = Instant.now();

            if (features.isEmpty()) {
                Map<String, Object> emptyMetrics = new LinkedHashMap<>();
                emptyMetrics.put("feed_title", feedTitle);
                emptyMetrics.put("count", 0);
                records.add(new AggregatedRecord(
                        UUID.randomUUID().toString(),
                        SOURCE_NAME,
                        queryParamsSummary,
                        fetchedAt,
                        feedTitle + ": no events matching criteria",
                        emptyMetrics
                ));
                return records;
            }

            for (JsonNode feature : features) {
                String eventId = feature.path("id").asText(UUID.randomUUID().toString());
                JsonNode props = feature.path("properties");
                JsonNode coords = feature.path("geometry").path("coordinates");

                double magnitude = props.path("mag").asDouble();
                String place = props.path("place").asText("Unknown location");
                long eventTimeMillis = props.path("time").asLong(0L);
                String status = props.path("status").asText("automatic");
                int tsunami = props.path("tsunami").asInt(0);

                double longitude = coords.size() > 0 ? coords.get(0).asDouble() : 0.0;
                double latitude = coords.size() > 1 ? coords.get(1).asDouble() : 0.0;
                double depthKm = coords.size() > 2 ? coords.get(2).asDouble() : 0.0;

                Map<String, Object> metrics = new LinkedHashMap<>();
                metrics.put("event_id", eventId);
                metrics.put("magnitude", magnitude);
                metrics.put("place", place);
                metrics.put("depth_km", depthKm);
                metrics.put("latitude", latitude);
                metrics.put("longitude", longitude);
                metrics.put("event_time_epoch_ms", eventTimeMillis);
                metrics.put("status", status);
                metrics.put("tsunami_alert", tsunami);
                metrics.put("batch_total_count", totalCount);

                String summary = String.format(
                        Locale.US,
                        "M %.1f earthquake — %s (depth %.1f km)",
                        magnitude, place, depthKm
                );

                records.add(new AggregatedRecord(
                        UUID.randomUUID().toString(),
                        SOURCE_NAME,
                        queryParamsSummary,
                        fetchedAt,
                        summary,
                        metrics
                ));
            }
            return records;
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to parse USGS Earthquake GeoJSON response", e);
        }
    }
}
