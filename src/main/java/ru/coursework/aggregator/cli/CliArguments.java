package ru.coursework.aggregator.cli;

import ru.coursework.aggregator.core.model.FileFormat;
import ru.coursework.aggregator.core.model.QueryRequest;
import ru.coursework.aggregator.core.model.WriteMode;

import java.nio.file.Path;
import java.util.List;

public record CliArguments(
        CommandType commandType,
        List<QueryRequest> queryRequests,
        FileFormat fileFormat,
        WriteMode writeMode,
        Path filePath,
        String sourceFilter
) {
    public enum CommandType {
        POLL,
        READ
    }
}
