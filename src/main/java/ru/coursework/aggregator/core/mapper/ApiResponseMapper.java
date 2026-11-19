package ru.coursework.aggregator.core.mapper;

import ru.coursework.aggregator.core.model.AggregatedRecord;

import java.util.List;

public interface ApiResponseMapper {
    List<AggregatedRecord> mapToRecords(String rawJson, String queryParamsSummary);
}
