package ru.coursework.aggregator.core.storage;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.CSVRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.coursework.aggregator.core.model.AggregatedRecord;
import ru.coursework.aggregator.core.model.WriteMode;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

public class CsvDataStorage implements DataStorage {
    private static final Logger log = LoggerFactory.getLogger(CsvDataStorage.class);
    private static final String[] HEADERS = {"id", "sourceName", "queryParams", "fetchedAt", "summary", "metrics"};

    @Override
    public synchronized void save(List<AggregatedRecord> records, Path filePath, WriteMode writeMode) {
        Objects.requireNonNull(records, "records must not be null");
        Objects.requireNonNull(filePath, "filePath must not be null");
        Objects.requireNonNull(writeMode, "writeMode must not be null");
        validateFilePath(filePath);

        try {
            Path parent = filePath.getParent();
            if (parent != null && !Files.exists(parent)) {
                Files.createDirectories(parent);
            }

            boolean fileExistsAndNotEmpty = Files.exists(filePath) && Files.size(filePath) > 0;
            boolean appendMode = writeMode == WriteMode.APPEND && fileExistsAndNotEmpty;

            CSVFormat format = appendMode
                    ? CSVFormat.DEFAULT.builder().setSkipHeaderRecord(true).build()
                    : CSVFormat.DEFAULT.builder().setHeader(HEADERS).build();

            try (BufferedWriter writer = Files.newBufferedWriter(
                    filePath,
                    StandardCharsets.UTF_8,
                    appendMode
                            ? new StandardOpenOption[]{StandardOpenOption.CREATE, StandardOpenOption.APPEND}
                            : new StandardOpenOption[]{StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE}
            );
                 CSVPrinter printer = new CSVPrinter(writer, format)) {

                for (AggregatedRecord record : records) {
                    printer.printRecord(
                            record.id(),
                            record.sourceName(),
                            record.queryParams(),
                            record.fetchedAt().toString(),
                            record.summary(),
                            serializeMetrics(record.metrics())
                    );
                }
            }
            log.debug("Wrote {} CSV record(s) to {} (mode={})", records.size(), filePath, writeMode);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to write CSV data to file: " + filePath, e);
        }
    }

    @Override
    public synchronized List<AggregatedRecord> readAll(Path filePath) {
        Objects.requireNonNull(filePath, "filePath must not be null");
        if (!Files.exists(filePath)) {
            return Collections.emptyList();
        }

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader(HEADERS)
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true)
                .setTrim(true)
                .build();

        try (BufferedReader reader = Files.newBufferedReader(filePath, StandardCharsets.UTF_8);
             CSVParser parser = new CSVParser(reader, format)) {

            List<AggregatedRecord> result = new ArrayList<>();
            for (CSVRecord csvRecord : parser) {
                result.add(new AggregatedRecord(
                        csvRecord.get("id"),
                        csvRecord.get("sourceName"),
                        csvRecord.get("queryParams"),
                        Instant.parse(csvRecord.get("fetchedAt")),
                        csvRecord.get("summary"),
                        deserializeMetrics(csvRecord.get("metrics"))
                ));
            }
            return result;
        } catch (IOException | DateTimeParseException e) {
            throw new IllegalStateException("Failed to read CSV data from file: " + filePath, e);
        }
    }

    @Override
    public synchronized List<AggregatedRecord> readBySource(Path filePath, String sourceName) {
        if (sourceName == null || sourceName.isBlank()) {
            return readAll(filePath);
        }
        String normalized = sourceName.trim().toLowerCase();
        return readAll(filePath).stream()
                .filter(r -> r.sourceName().equalsIgnoreCase(normalized))
                .toList();
    }

    private String serializeMetrics(Map<String, Object> metrics) {
        if (metrics == null || metrics.isEmpty()) {
            return "";
        }
        return metrics.entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue())
                .collect(Collectors.joining(";"));
    }

    private Map<String, Object> deserializeMetrics(String serialized) {
        Map<String, Object> metrics = new LinkedHashMap<>();
        if (serialized == null || serialized.isBlank()) {
            return metrics;
        }
        String[] pairs = serialized.split(";");
        for (String pair : pairs) {
            int idx = pair.indexOf('=');
            if (idx > 0) {
                String key = pair.substring(0, idx).trim();
                String value = pair.substring(idx + 1).trim();
                metrics.put(key, parsePrimitiveOrString(value));
            }
        }
        return metrics;
    }

    private Object parsePrimitiveOrString(String value) {
        try {
            if (value.contains(".")) {
                return Double.parseDouble(value);
            }
            return Long.parseLong(value);
        } catch (NumberFormatException ignored) {
            return value;
        }
    }

    private void validateFilePath(Path filePath) {
        Path normalized = filePath.normalize();
        for (Path part : normalized) {
            if ("..".equals(part.toString())) {
                throw new IllegalArgumentException("Path traversal ('..') is not allowed: " + filePath);
            }
        }
        if (Files.isDirectory(normalized)) {
            throw new IllegalArgumentException("File path must not be a directory: " + filePath);
        }
    }
}
