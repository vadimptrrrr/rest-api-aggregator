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
import java.util.stream.Collectors;

public class UsgsEarthquakeDataSource implements ApiDataSource {
    public static final String SOURCE_NAME = "earthquake";
    private static final String DEFAULT_BASE_URL = "https://earthquake.usgs.gov/fdsnws/event/1/query";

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
    public List<AggregatedRecord> fetchRecords(Map<String, String> customQueryParams) {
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
