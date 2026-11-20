package ru.coursework.aggregator.core.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.coursework.aggregator.core.model.AggregatedRecord;
import ru.coursework.aggregator.core.model.FileFormat;
import ru.coursework.aggregator.core.model.QueryRequest;
import ru.coursework.aggregator.core.model.WriteMode;
import ru.coursework.aggregator.core.source.ApiDataSource;
import ru.coursework.aggregator.core.source.DataSourceRegistry;
import ru.coursework.aggregator.core.storage.DataStorage;
import ru.coursework.aggregator.core.storage.DataStorageFactory;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class AggregationService {
    private static final Logger log = LoggerFactory.getLogger(AggregationService.class);

    private final DataSourceRegistry dataSourceRegistry;
    private final DataStorageFactory dataStorageFactory;

    public AggregationService(DataSourceRegistry dataSourceRegistry, DataStorageFactory dataStorageFactory) {
        this.dataSourceRegistry = Objects.requireNonNull(dataSourceRegistry, "dataSourceRegistry must not be null");
        this.dataStorageFactory = Objects.requireNonNull(dataStorageFactory, "dataStorageFactory must not be null");
    }

    public List<AggregatedRecord> pollAndSave(
            List<QueryRequest> requests,
            FileFormat format,
            WriteMode writeMode,
            Path filePath
    ) {
        Objects.requireNonNull(requests, "requests must not be null");
        if (requests.isEmpty()) {
            throw new IllegalArgumentException("At least one API source request must be provided");
        }

        for (QueryRequest request : requests) {
            ApiDataSource source = dataSourceRegistry.getSource(request.sourceName());
            source.validateParams(request.queryParams());
        }

        log.info("Starting poll for {} source(s), format={}, mode={}, file={}",
                requests.size(), format, writeMode, filePath);

        List<AggregatedRecord> collectedRecords = new ArrayList<>();
        for (QueryRequest request : requests) {
            ApiDataSource source = dataSourceRegistry.getSource(request.sourceName());
            List<AggregatedRecord> records = source.fetchRecords(request.queryParams());
            log.info("Fetched {} record(s) from source '{}'", records.size(), request.sourceName());
            collectedRecords.addAll(records);
        }

        DataStorage storage = dataStorageFactory.getStorage(format);
        storage.save(collectedRecords, filePath, writeMode);
        log.info("Saved {} total record(s) to {}", collectedRecords.size(), filePath);
        return collectedRecords;
    }

    public List<AggregatedRecord> readRecords(Path filePath, FileFormat format, String optionalSourceFilter) {
        log.info("Reading records from {} (format={}, sourceFilter={})",
                filePath, format, optionalSourceFilter);
        DataStorage storage = dataStorageFactory.getStorage(format);
        if (optionalSourceFilter == null || optionalSourceFilter.isBlank()) {
            return storage.readAll(filePath);
        }
        return storage.readBySource(filePath, optionalSourceFilter);
    }
}
