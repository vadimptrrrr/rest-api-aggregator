package ru.coursework.aggregator.core.storage;

import ru.coursework.aggregator.core.model.AggregatedRecord;
import ru.coursework.aggregator.core.model.WriteMode;

import java.nio.file.Path;
import java.util.List;

public interface DataStorage {
    void save(List<AggregatedRecord> records, Path filePath, WriteMode writeMode);

    List<AggregatedRecord> readAll(Path filePath);

    List<AggregatedRecord> readBySource(Path filePath, String sourceName);
}
