package ru.coursework.aggregator.core.service;

import org.junit.jupiter.api.Test;
import ru.coursework.aggregator.config.PollingProperties;
import ru.coursework.aggregator.core.model.FileFormat;
import ru.coursework.aggregator.core.model.QueryRequest;
import ru.coursework.aggregator.core.source.ApiDataSource;
import ru.coursework.aggregator.core.source.DataSourceRegistry;
import ru.coursework.aggregator.scheduler.PollingScheduler;
import ru.coursework.aggregator.web.dto.StartPollingRequest;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PollingManagementServiceTest {
    @Test
    void requestOverridesOnlySourcesItIncludes() {
        ApiDataSource weather = source("weather");
        ApiDataSource currency = source("currency");
        DataSourceRegistry registry = new DataSourceRegistry(List.of(weather, currency));
        PollingScheduler scheduler = mock(PollingScheduler.class);
        PollingProperties properties = new PollingProperties();
        properties.setFilePath("test-data.json");
        properties.setSources(Map.of(
                "weather", List.of(Map.of("latitude", "52.52")),
                "currency", List.of(Map.of("base", "EUR"))));
        var service = new PollingManagementService(scheduler, mock(AggregationService.class), registry, properties);

        service.startPolling(new StartPollingRequest(
                Map.of("weather", List.of(Map.of("latitude", "35.68"))), "csv", "append"));

        @SuppressWarnings("unchecked")
        var taskCaptor = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(scheduler).start(taskCaptor.capture(), eq(FileFormat.CSV), eq(ru.coursework.aggregator.core.model.WriteMode.APPEND), eq(Path.of("test-data.json")));
        List<QueryRequest> tasks = taskCaptor.getValue();
        assertEquals(2, tasks.size());
        QueryRequest weatherTask = tasks.stream().filter(task -> task.sourceName().equals("weather")).findFirst().orElseThrow();
        QueryRequest currencyTask = tasks.stream().filter(task -> task.sourceName().equals("currency")).findFirst().orElseThrow();
        assertEquals(Map.of("latitude", "35.68"), weatherTask.queryParams());
        assertEquals(Map.of("base", "EUR"), currencyTask.queryParams());
    }

    @Test
    void rejectsInvalidSourceAndTraversalPath() {
        PollingProperties properties = new PollingProperties();
        properties.setSources(Map.of("unknown", List.of(Map.of())));
        var service = new PollingManagementService(mock(PollingScheduler.class), mock(AggregationService.class),
                new DataSourceRegistry(List.of()), properties);
        assertThrows(IllegalArgumentException.class, () -> service.startPolling(null));

        properties.setSources(Map.of("weather", List.of(Map.of())));
        properties.setFilePath("../outside.json");
        var validRegistry = new DataSourceRegistry(List.of(source("weather")));
        var pathService = new PollingManagementService(mock(PollingScheduler.class), mock(AggregationService.class),
                validRegistry, properties);
        assertThrows(IllegalArgumentException.class, () -> pathService.startPolling(null));
    }

    private ApiDataSource source(String name) {
        ApiDataSource source = mock(ApiDataSource.class);
        when(source.getSourceName()).thenReturn(name);
        return source;
    }
}
