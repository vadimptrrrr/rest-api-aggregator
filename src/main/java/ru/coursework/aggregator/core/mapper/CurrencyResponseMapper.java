package ru.coursework.aggregator.core.mapper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ru.coursework.aggregator.core.model.AggregatedRecord;

import java.io.IOException;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.UUID;

public class CurrencyResponseMapper implements ApiResponseMapper {
    private static final String SOURCE_NAME = "currency";
    private final ObjectMapper objectMapper;

    public CurrencyResponseMapper(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    }

    @Override
    public List<AggregatedRecord> mapToRecords(String rawJson, String queryParamsSummary) {
        try {
            JsonNode root = objectMapper.readTree(rawJson);
            JsonNode ratesNode = root.path("rates");

            if (ratesNode.isMissingNode() || !ratesNode.isObject() || ratesNode.isEmpty()) {
                throw new IllegalArgumentException("Invalid Frankfurter JSON: missing or empty 'rates' object");
            }

            double amount = root.path("amount").asDouble(1.0);
            String base = root.path("base").asText("EUR");
            String date = root.path("date").asText("");

            Map<String, Object> metrics = new LinkedHashMap<>();
            metrics.put("base", base);
            metrics.put("amount", amount);
            metrics.put("date", date);

            StringJoiner rateJoiner = new StringJoiner(", ");
            Iterator<Map.Entry<String, JsonNode>> fields = ratesNode.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                String targetCurrency = entry.getKey();
                double rateValue = entry.getValue().asDouble();
                metrics.put("rate_" + targetCurrency, rateValue);
                rateJoiner.add(String.format(Locale.US, "%s=%.4f", targetCurrency, rateValue));
            }

            String summary = String.format(
                    Locale.US,
                    "Exchange rates for %.2f %s (date %s): %s",
                    amount, base, date, rateJoiner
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
            throw new IllegalArgumentException("Failed to parse Frankfurter JSON response", e);
        }
    }
}
