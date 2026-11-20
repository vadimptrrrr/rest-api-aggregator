package ru.coursework.aggregator.core.source;

import ru.coursework.aggregator.core.http.HttpDataClient;
import ru.coursework.aggregator.core.mapper.ApiResponseMapper;
import ru.coursework.aggregator.core.model.AggregatedRecord;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

public class UsgsEarthquakeDataSource implements ApiDataSource {
    public static final String SOURCE_NAME = "earthquake";
    private static final String DEFAULT_BASE_URL = "https://earthquake.usgs.gov/fdsnws/event/1/query";
    private static final Set<String> ALLOWED_ORDER_BY = Set.of("time", "time-asc", "magnitude", "magnitude-asc");

    private final HttpDataClient httpClient;
    private final ApiResponseMapper responseMapper;
    private final String baseUrl;

    public UsgsEarthquakeDataSource(HttpDataClient httpClient, ApiResponseMapper responseMapper) {
        this(httpClient, responseMapper, DEFAULT_BASE_URL);
    }

    public UsgsEarthquakeDataSource(HttpDataClient httpClient, ApiResponseMapper responseMapper, String baseUrl) {
        this.httpClient = Objects.requireNonNull(httpClient, "httpClient must not be null");
        this.responseMapper = Objects.requireNonNull(responseMapper, "responseMapper must not be null");
        this.baseUrl = Objects.requireNonNull(baseUrl, "baseUrl must not be null");
    }

    @Override
    public String getSourceName() {
        return SOURCE_NAME;
    }

    @Override
    public void validateParams(Map<String, String> customQueryParams) {
        if (customQueryParams == null || customQueryParams.isEmpty()) {
            return;
        }
        if (customQueryParams.containsKey("format") && !"geojson".equalsIgnoreCase(customQueryParams.get("format"))) {
            throw new IllegalArgumentException(
                    "Invalid 'format' for earthquake: '" + customQueryParams.get("format") + "'. Only 'geojson' is supported"
            );
        }
        if (customQueryParams.containsKey("minmagnitude")) {
            String rawMag = customQueryParams.get("minmagnitude");
            try {
                double mag = Double.parseDouble(rawMag);
                if (Double.isNaN(mag) || mag < -2.0 || mag > 10.0) {
                    throw new IllegalArgumentException(
                            "Parameter 'minmagnitude' must be between -2.0 and 10.0, got: " + rawMag
                    );
                }
            } catch (NumberFormatException | NullPointerException e) {
                throw new IllegalArgumentException(
                        "Parameter 'minmagnitude' must be a valid number, got: '" + rawMag + "'"
                );
            }
        }
        if (customQueryParams.containsKey("limit")) {
            String rawLimit = customQueryParams.get("limit");
            try {
                int limit = Integer.parseInt(rawLimit);
                if (limit < 1 || limit > 20000) {
                    throw new IllegalArgumentException(
                            "Parameter 'limit' for earthquake must be between 1 and 20000, got: " + rawLimit
                    );
                }
            } catch (NumberFormatException | NullPointerException e) {
                throw new IllegalArgumentException(
                        "Parameter 'limit' for earthquake must be a valid integer, got: '" + rawLimit + "'"
                );
            }
        }
        if (customQueryParams.containsKey("orderby")) {
            String orderBy = customQueryParams.get("orderby");
            if (orderBy == null || !ALLOWED_ORDER_BY.contains(orderBy)) {
                throw new IllegalArgumentException(
                        "Invalid 'orderby' for earthquake: '" + orderBy + "'. Allowed: " + ALLOWED_ORDER_BY
                );
            }
        }
    }

    @Override
    public List<AggregatedRecord> fetchRecords(Map<String, String> customQueryParams) {
        validateParams(customQueryParams);

        Map<String, String> effectiveParams = new LinkedHashMap<>();
        effectiveParams.put("format", "geojson");
        effectiveParams.put("minmagnitude", "4.5");
        effectiveParams.put("limit", "3");
        effectiveParams.put("orderby", "time");

        if (customQueryParams != null && !customQueryParams.isEmpty()) {
            effectiveParams.putAll(customQueryParams);
        }

        String queryString = buildQueryString(effectiveParams);
        URI uri = URI.create(baseUrl + "?" + queryString);
        String rawJson = httpClient.get(uri);
        return responseMapper.mapToRecords(rawJson, queryString);
    }

    private String buildQueryString(Map<String, String> params) {
        return params.entrySet().stream()
                .map(entry -> encode(entry.getKey()) + "=" + encode(entry.getValue()))
                .collect(Collectors.joining("&"));
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
