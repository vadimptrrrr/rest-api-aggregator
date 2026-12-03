package ru.coursework.aggregator.config;

import org.junit.jupiter.api.Test;
import ru.coursework.aggregator.TestSupport;
import ru.coursework.aggregator.core.http.HttpDataClient;
import ru.coursework.aggregator.core.model.FileFormat;
import ru.coursework.aggregator.core.storage.CsvDataStorage;
import ru.coursework.aggregator.core.storage.JsonDataStorage;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ScheduledExecutorService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class AppConfigTest {
    @Test
    void assemblesApiAdaptersStorageAndCoreService() {
        AppConfig config = new AppConfig();
        var mapper = config.objectMapper();
        HttpDataClient httpClient = mock(HttpDataClient.class);
        var registry = config.dataSourceRegistry(httpClient, mapper);

        assertEquals("weather", registry.getSource("WEATHER").getSourceName());
        assertEquals("currency", registry.getSource("currency").getSourceName());
        assertEquals("earthquake", registry.getSource("earthquake").getSourceName());

        var storages = config.dataStorageFactory(mapper);
        assertInstanceOf(JsonDataStorage.class, storages.getStorage(FileFormat.JSON));
        assertInstanceOf(CsvDataStorage.class, storages.getStorage(FileFormat.CSV));
        assertTrue(config.aggregationService(registry, storages) != null);
        assertTrue(config.httpDataClient() != null);
    }

    @Test
    void configuresExecutorsFromValidatedPollingProperties() {
        AppConfig config = new AppConfig();
        PollingProperties properties = new PollingProperties();
        properties.setN(3);
        ExecutorService workers = config.pollingExecutorService(properties);
        ScheduledExecutorService delays = config.pollingDelayScheduler();
        try {
            assertEquals(3, ((java.util.concurrent.ThreadPoolExecutor) workers).getCorePoolSize());
            assertFalse(delays.isShutdown());
        } finally {
            workers.shutdownNow();
            delays.shutdownNow();
        }
    }

    @Test
    void propertiesApplyDefaultsAndRejectInvalidLimits() {
        PollingProperties properties = new PollingProperties();
        assertEquals(2, properties.getN());
        assertEquals(10, properties.getT());
        assertEquals("json", properties.getFormat());
        assertEquals("append", properties.getWriteMode());
        assertEquals("data/aggregated_data.json", properties.getFilePath());
        assertEquals(Map.of(), properties.getSources());

        properties.setFormat("csv");
        properties.setWriteMode("overwrite");
        properties.setFilePath("custom.csv");
        properties.setSources(null);
        assertEquals("csv", properties.getFormat());
        assertEquals("overwrite", properties.getWriteMode());
        assertEquals("custom.csv", properties.getFilePath());
        assertEquals(Map.of(), properties.getSources());
        assertThrows(IllegalArgumentException.class, () -> properties.setN(0));
        assertThrows(IllegalArgumentException.class, () -> properties.setT(0));
    }
}
