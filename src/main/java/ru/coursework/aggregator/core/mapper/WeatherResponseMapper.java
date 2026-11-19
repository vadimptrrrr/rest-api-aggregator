package ru.coursework.aggregator.core.mapper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ru.coursework.aggregator.core.model.AggregatedRecord;

import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public class WeatherResponseMapper implements ApiResponseMapper {
    private static final String SOURCE_NAME = "weather";
    private final ObjectMapper objectMapper;

    public WeatherResponseMapper(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    }

    @Override
    public List<AggregatedRecord> mapToRecords(String rawJson, String queryParamsSummary) {
        try {
            JsonNode root = objectMapper.readTree(rawJson);
            JsonNode current = root.path("current");
            JsonNode units = root.path("current_units");

            if (current.isMissingNode() || current.isNull()) {
                throw new IllegalArgumentException("Invalid Open-Meteo JSON: missing 'current' object");
            }

            double latitude = root.path("latitude").asDouble();
            double longitude = root.path("longitude").asDouble();
            String timezone = root.path("timezone").asText("UTC");
            double elevation = root.path("elevation").asDouble(0.0);
            double generationTimeMs = root.path("generationtime_ms").asDouble(0.0);

            double temp = current.path("temperature_2m").asDouble();
            int humidity = current.path("relative_humidity_2m").asInt();
            double windSpeed = current.path("wind_speed_10m").asDouble();
            String observationTime = current.path("time").asText("");
            String tempUnit = units.path("temperature_2m").asText("°C");
            String windUnit = units.path("wind_speed_10m").asText("km/h");

            Map<String, Object> metrics = new LinkedHashMap<>();
            metrics.put("latitude", latitude);
            metrics.put("longitude", longitude);
            metrics.put("timezone", timezone);
            metrics.put("elevation_m", elevation);
            metrics.put("temperature", temp);
            metrics.put("relative_humidity_pct", humidity);
            metrics.put("wind_speed", windSpeed);
            metrics.put("observation_time", observationTime);
            metrics.put("generationtime_ms", generationTimeMs);

            String summary = String.format(
                    Locale.US,
                    "Weather at (%.2f, %.2f) [%s]: %.1f %s, humidity %d%%, wind %.1f %s",
                    latitude, longitude, timezone, temp, tempUnit, humidity, windSpeed, windUnit
            );

            AggregatedRecord record = new AggregatedRecord(
                    UUID.randomUUID().toString(),
                    SOURCE_NAME,
                    queryParamsSummary,
                    Instant.now(),
                    summary,
                    metrics
            );
            return List.of(record);
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to parse Open-Meteo JSON response", e);
        }
    }
}
