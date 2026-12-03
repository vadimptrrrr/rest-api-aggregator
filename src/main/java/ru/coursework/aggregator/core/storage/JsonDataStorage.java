package ru.coursework.aggregator.core.storage;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.coursework.aggregator.core.model.AggregatedRecord;
import ru.coursework.aggregator.core.model.WriteMode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public class JsonDataStorage implements DataStorage {
    private static final Logger log = LoggerFactory.getLogger(JsonDataStorage.class);
    private static final TypeReference<List<AggregatedRecord>> LIST_TYPE = new TypeReference<>() {};
    private final ObjectMapper objectMapper;

    public JsonDataStorage(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    }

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

            List<AggregatedRecord> combined = new ArrayList<>();
            if (writeMode == WriteMode.APPEND && Files.exists(filePath) && Files.size(filePath) > 0) {
                combined.addAll(readAll(filePath));
            }
            combined.addAll(records);

            objectMapper.writerWithDefaultPrettyPrinter().writeValue(filePath.toFile(), combined);
            log.debug("Wrote {} JSON record(s) to {} (mode={})", combined.size(), filePath, writeMode);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to write JSON data to file: " + filePath, e);
        }
    }

    @Override
    public synchronized List<AggregatedRecord> readAll(Path filePath) {
        Objects.requireNonNull(filePath, "filePath must not be null");
        if (!Files.exists(filePath)) {
            return Collections.emptyList();
        }
        try {
            if (Files.size(filePath) == 0) {
                return Collections.emptyList();
            }
            return objectMapper.readValue(filePath.toFile(), LIST_TYPE);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read JSON data from file: " + filePath, e);
        }
    }

    @Override
    public synchronized List<AggregatedRecord> readBySource(Path filePath, String sourceName) {
        if (sourceName == null || sourceName.isBlank()) {
            return readAll(filePath);
        }
        String normalizedSource = sourceName.trim().toLowerCase();
        return readAll(filePath).stream()
                .filter(record -> record.sourceName().equalsIgnoreCase(normalizedSource))
                .toList();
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
