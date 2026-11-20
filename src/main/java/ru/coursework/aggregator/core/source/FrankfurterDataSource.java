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
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public class FrankfurterDataSource implements ApiDataSource {
    public static final String SOURCE_NAME = "currency";
    private static final String DEFAULT_BASE_URL = "https://api.frankfurter.dev/v1/latest";
    private static final Pattern CURRENCY_CODE_PATTERN = Pattern.compile("[A-Za-z]{3}");
    private static final Pattern SYMBOLS_PATTERN = Pattern.compile("[A-Za-z]{3}(,[A-Za-z]{3})*");

    private final HttpDataClient httpClient;
    private final ApiResponseMapper responseMapper;
    private final String baseUrl;

    public FrankfurterDataSource(HttpDataClient httpClient, ApiResponseMapper responseMapper) {
        this(httpClient, responseMapper, DEFAULT_BASE_URL);
    }

    public FrankfurterDataSource(HttpDataClient httpClient, ApiResponseMapper responseMapper, String baseUrl) {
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
        if (customQueryParams.containsKey("base")) {
            String base = customQueryParams.get("base");
            if (base == null || !CURRENCY_CODE_PATTERN.matcher(base.trim()).matches()) {
                throw new IllegalArgumentException(
                        "Invalid 'base' currency code: '" + base + "'. Expected 3-letter ISO code (e.g., EUR, USD, GBP)"
                );
            }
        }
        if (customQueryParams.containsKey("symbols")) {
            String symbols = customQueryParams.get("symbols");
            if (symbols == null || !SYMBOLS_PATTERN.matcher(symbols.trim()).matches()) {
                throw new IllegalArgumentException(
                        "Invalid 'symbols' currency list: '" + symbols + "'. Expected comma-separated 3-letter ISO codes (e.g., USD,EUR,JPY)"
                );
            }
        }
        if (customQueryParams.containsKey("amount")) {
            String rawAmount = customQueryParams.get("amount");
            try {
                double amount = Double.parseDouble(rawAmount);
                if (Double.isNaN(amount) || Double.isInfinite(amount) || amount <= 0) {
                    throw new IllegalArgumentException(
                            "Parameter 'amount' for currency must be positive, got: " + rawAmount
                    );
                }
            } catch (NumberFormatException | NullPointerException e) {
                throw new IllegalArgumentException(
                        "Parameter 'amount' for currency must be a valid number, got: '" + rawAmount + "'"
                );
            }
        }
    }

    @Override
    public List<AggregatedRecord> fetchRecords(Map<String, String> customQueryParams) {
        validateParams(customQueryParams);

        Map<String, String> effectiveParams = new LinkedHashMap<>();
        effectiveParams.put("base", "EUR");
        effectiveParams.put("symbols", "USD,GBP,JPY,CHF");
        effectiveParams.put("amount", "100");

        if (customQueryParams != null && !customQueryParams.isEmpty()) {
            effectiveParams.putAll(customQueryParams);
        }
        effectiveParams.computeIfPresent("base", (k, v) -> v.trim().toUpperCase());
        effectiveParams.computeIfPresent("symbols", (k, v) -> v.trim().toUpperCase());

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
