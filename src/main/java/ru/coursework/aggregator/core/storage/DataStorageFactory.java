package ru.coursework.aggregator.core.storage;

import ru.coursework.aggregator.core.model.FileFormat;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

public class DataStorageFactory {
    private final Map<FileFormat, DataStorage> storages;

    public DataStorageFactory(Map<FileFormat, DataStorage> storages) {
        Objects.requireNonNull(storages, "storages map must not be null");
        this.storages = Collections.unmodifiableMap(new EnumMap<>(storages));
    }

    public DataStorage getStorage(FileFormat format) {
        Objects.requireNonNull(format, "format must not be null");
        DataStorage storage = storages.get(format);
        if (storage == null) {
            throw new IllegalArgumentException("No DataStorage registered for format: " + format);
        }
        return storage;
    }
}
