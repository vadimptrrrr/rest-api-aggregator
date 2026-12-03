package ru.coursework.aggregator.core.service;

import org.junit.jupiter.api.Test;
import ru.coursework.aggregator.core.model.AggregatedRecord;
import ru.coursework.aggregator.core.model.FileFormat;
import ru.coursework.aggregator.core.model.QueryRequest;
import ru.coursework.aggregator.core.model.WriteMode;
import ru.coursework.aggregator.core.source.ApiDataSource;
import ru.coursework.aggregator.core.source.DataSourceRegistry;
import ru.coursework.aggregator.core.storage.DataStorage;
import ru.coursework.aggregator.core.storage.DataStorageFactory;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AggregationServiceTest {
    @Test
    void validatesAllRequestsFetchesSavesAndReads() {
        ApiDataSource source = mock(ApiDataSource.class);
        when(source.getSourceName()).thenReturn("weather");
        DataSourceRegistry registry = new DataSourceRegistry(List.of(source));
        DataStorage storage = mock(DataStorage.class);
        DataStorageFactory factory = new DataStorageFactory(Map.of(FileFormat.JSON, storage));
        AggregationService service = new AggregationService(registry, factory);
        var record = new AggregatedRecord("id", "weather", "x=1", Instant.EPOCH, "summary", Map.of());
        var request = new QueryRequest("weather", Map.of("x", "1"));
        when(source.fetchRecords(request.queryParams())).thenReturn(List.of(record));
        when(storage.readBySource(Path.of("file.json"), "weather")).thenReturn(List.of(record));

        assertEquals(List.of(record), service.pollAndSave(List.of(request), FileFormat.JSON, WriteMode.APPEND, Path.of("file.json")));
        verify(source).validateParams(request.queryParams());
        verify(storage).save(List.of(record), Path.of("file.json"), WriteMode.APPEND);
        assertEquals(List.of(record), service.readRecords(Path.of("file.json"), FileFormat.JSON, "weather"));
        assertThrows(IllegalArgumentException.class,
                () -> service.pollAndSave(List.of(), FileFormat.JSON, WriteMode.APPEND, Path.of("file.json")));
    }
}
