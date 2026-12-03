package ru.coursework.aggregator.core.model;

import org.junit.jupiter.api.Test;
import ru.coursework.aggregator.core.source.ApiDataSource;
import ru.coursework.aggregator.core.source.DataSourceRegistry;
import ru.coursework.aggregator.core.storage.DataStorage;
import ru.coursework.aggregator.core.storage.DataStorageFactory;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ModelAndRegistryTest {
    @Test
    void parsesEnumsAndRejectsInvalidValues() {
        assertEquals(FileFormat.JSON, FileFormat.fromString(" json "));
        assertEquals(WriteMode.OVERWRITE, WriteMode.fromString("create"));
        assertThrows(IllegalArgumentException.class, () -> FileFormat.fromString(""));
        assertThrows(IllegalArgumentException.class, () -> FileFormat.fromString("xml"));
        assertThrows(IllegalArgumentException.class, () -> WriteMode.fromString(""));
        assertThrows(IllegalArgumentException.class, () -> WriteMode.fromString("merge"));
        assertThrows(IllegalArgumentException.class, () -> new QueryRequest(" ", Map.of()));
        assertEquals("weather", new QueryRequest(" WEATHER ", null).sourceName());
    }

    @Test
    void registryNormalizesAndReportsUnknownSources() {
        ApiDataSource source = mock(ApiDataSource.class);
        when(source.getSourceName()).thenReturn(" Weather ");
        DataSourceRegistry registry = new DataSourceRegistry(List.of(source));
        assertEquals(source, registry.getSource("WEATHER"));
        assertThrows(IllegalArgumentException.class, () -> registry.getSource("unknown"));
        assertThrows(IllegalArgumentException.class, () -> registry.getSource(" "));
    }

    @Test
    void storageFactoryRequiresRegisteredFormat() {
        DataStorage storage = mock(DataStorage.class);
        DataStorageFactory factory = new DataStorageFactory(Map.of(FileFormat.JSON, storage));
        assertEquals(storage, factory.getStorage(FileFormat.JSON));
        assertThrows(IllegalArgumentException.class, () -> factory.getStorage(FileFormat.CSV));
    }
}
