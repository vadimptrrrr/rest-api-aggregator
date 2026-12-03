package ru.coursework.aggregator.core.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.coursework.aggregator.TestSupport;
import ru.coursework.aggregator.core.model.AggregatedRecord;
import ru.coursework.aggregator.core.model.WriteMode;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DataStorageTest {
    @TempDir
    Path tempDir;

    @Test
    void jsonStorageSupportsAppendFilterAndMissingFiles() {
        var storage = new JsonDataStorage(TestSupport.objectMapper());
        Path path = tempDir.resolve("nested/data.json");
        var first = record("weather", Map.of("value", 1));
        var second = record("currency", Map.of("value", 2));
        assertEquals(List.of(), storage.readAll(path));
        storage.save(List.of(first), path, WriteMode.OVERWRITE);
        storage.save(List.of(second), path, WriteMode.APPEND);
        assertEquals(2, storage.readAll(path).size());
        assertEquals(List.of(first), storage.readBySource(path, " WEATHER "));
        assertThrows(IllegalArgumentException.class,
                () -> storage.save(List.of(first), tempDir, WriteMode.APPEND));
    }

    @Test
    void csvStorageRoundTripsDelimitersUnicodeAndNestedMetrics() throws Exception {
        var storage = new CsvDataStorage(TestSupport.objectMapper());
        Path path = tempDir.resolve("records.csv");
        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("message", "key=value; plus café, newline\nend");
        metrics.put("nested", Map.of("text", "a;b=c"));
        metrics.put("number", 4.25);
        var original = record("weather", metrics);

        storage.save(List.of(original), path, WriteMode.OVERWRITE);
        var loaded = storage.readAll(path);

        assertEquals(original, loaded.get(0));
        storage.save(List.of(record("currency", Map.of("x", 2))), path, WriteMode.APPEND);
        assertEquals(2, storage.readAll(path).size());
        assertEquals(1, storage.readBySource(path, "currency").size());
        assertThrows(IllegalArgumentException.class,
                () -> storage.save(List.of(original), tempDir, WriteMode.APPEND));
        assertTrueFileHasSingleHeader(path);
    }

    private void assertTrueFileHasSingleHeader(Path path) throws Exception {
        String contents = Files.readString(path);
        assertEquals(1, contents.split("id,sourceName", -1).length - 1);
    }

    private AggregatedRecord record(String source, Map<String, Object> metrics) {
        return new AggregatedRecord(source + "-id", source, "params", Instant.parse("2025-01-01T00:00:00Z"),
                "summary", metrics);
    }
}
