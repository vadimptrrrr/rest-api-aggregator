package ru.coursework.aggregator.core.service;

import org.springframework.stereotype.Service;
import ru.coursework.aggregator.config.PollingProperties;
import ru.coursework.aggregator.core.model.AggregatedRecord;
import ru.coursework.aggregator.core.model.FileFormat;
import ru.coursework.aggregator.core.model.QueryRequest;
import ru.coursework.aggregator.core.model.WriteMode;
import ru.coursework.aggregator.core.source.ApiDataSource;
import ru.coursework.aggregator.core.source.DataSourceRegistry;
import ru.coursework.aggregator.scheduler.PollingScheduler;
import ru.coursework.aggregator.web.dto.PollingStatusResponse;
import ru.coursework.aggregator.web.dto.StartPollingRequest;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class PollingManagementService {
    private final PollingScheduler pollingScheduler;
    private final AggregationService aggregationService;
    private final DataSourceRegistry dataSourceRegistry;
    private final PollingProperties properties;

    private volatile FileFormat currentFormat;

    public PollingManagementService(
            PollingScheduler pollingScheduler,
            AggregationService aggregationService,
            DataSourceRegistry dataSourceRegistry,
            PollingProperties properties
    ) {
        this.pollingScheduler = Objects.requireNonNull(pollingScheduler, "pollingScheduler must not be null");
        this.aggregationService = Objects.requireNonNull(aggregationService, "aggregationService must not be null");
        this.dataSourceRegistry = Objects.requireNonNull(dataSourceRegistry, "dataSourceRegistry must not be null");
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
        this.currentFormat = FileFormat.fromString(properties.getFormat());
    }

    public PollingStatusResponse startPolling(StartPollingRequest request) {
        String rawFormat = (request != null && request.format() != null && !request.format().isBlank())
                ? request.format()
                : properties.getFormat();
        String rawWriteMode = (request != null && request.writeMode() != null && !request.writeMode().isBlank())
                ? request.writeMode()
                : properties.getWriteMode();

        FileFormat format = FileFormat.fromString(rawFormat);
        WriteMode writeMode = WriteMode.fromString(rawWriteMode);
        Map<String, List<Map<String, String>>> effectiveSources = new LinkedHashMap<>(properties.getSources());
        if (request != null && request.sources() != null) {
            request.sources().forEach((sourceName, parameterSets) -> {
                effectiveSources.keySet().removeIf(configuredName -> configuredName.equalsIgnoreCase(sourceName));
                effectiveSources.put(sourceName, parameterSets);
            });
        }

        List<QueryRequest> tasks = buildAndValidateTasks(effectiveSources);
        Path filePath = resolveValidatedPath(properties.getFilePath());
        pollingScheduler.start(tasks, format, writeMode, filePath);
        this.currentFormat = format;
        return getStatus();
    }

    public PollingStatusResponse stopPolling() {
        pollingScheduler.stop();
        return getStatus();
    }

    public PollingStatusResponse getStatus() {
        return new PollingStatusResponse(
                pollingScheduler.isRunning(),
                pollingScheduler.getActiveSources(),
                pollingScheduler.getConcurrencyLimitN(),
                pollingScheduler.getIntervalSecondsT()
        );
    }

    public List<AggregatedRecord> readData(String sourceFilter) {
        if (sourceFilter != null && !sourceFilter.isBlank()) {
            dataSourceRegistry.getSource(sourceFilter);
        }
        Path filePath = resolveValidatedPath(properties.getFilePath());
        return aggregationService.readRecords(filePath, currentFormat, sourceFilter);
    }

    private List<QueryRequest> buildAndValidateTasks(Map<String, List<Map<String, String>>> sourcesMap) {
        if (sourcesMap == null || sourcesMap.isEmpty()) {
            throw new IllegalArgumentException("At least one API source must be configured or provided");
        }
        List<QueryRequest> tasks = new ArrayList<>();
        for (Map.Entry<String, List<Map<String, String>>> entry : sourcesMap.entrySet()) {
            String sourceName = entry.getKey();
            ApiDataSource source = dataSourceRegistry.getSource(sourceName);
            List<Map<String, String>> paramSets = entry.getValue();
            if (paramSets == null || paramSets.isEmpty()) {
                throw new IllegalArgumentException("Parameter sets must not be empty for source: " + sourceName);
            }
            for (Map<String, String> paramSet : paramSets) {
                if (tasks.size() >= PollingProperties.MAX_TASK_COUNT) {
                    throw new IllegalArgumentException(
                            "At most " + PollingProperties.MAX_TASK_COUNT + " polling tasks may be configured"
                    );
                }
                source.validateParams(paramSet);
                tasks.add(new QueryRequest(sourceName, paramSet));
            }
        }
        return tasks;
    }

    private Path resolveValidatedPath(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            throw new IllegalArgumentException("Configured filePath must not be blank");
        }
        Path path = Path.of(rawPath).normalize();
        for (Path part : path) {
            if ("..".equals(part.toString())) {
                throw new IllegalArgumentException("Path traversal ('..') is not allowed in filePath");
            }
        }
        return path;
    }
}
