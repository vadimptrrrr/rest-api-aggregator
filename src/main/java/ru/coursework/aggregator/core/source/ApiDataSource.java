package ru.coursework.aggregator.core.source;

import ru.coursework.aggregator.core.model.AggregatedRecord;

import java.util.List;
import java.util.Map;

public interface ApiDataSource {
    String getSourceName();

    void validateParams(Map<String, String> customQueryParams);

    List<AggregatedRecord> fetchRecords(Map<String, String> customQueryParams);
}
