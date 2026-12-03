package ru.coursework.aggregator.cli;

import ru.coursework.aggregator.core.model.FileFormat;
import ru.coursework.aggregator.core.model.QueryRequest;
import ru.coursework.aggregator.core.model.WriteMode;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class CliArgsParser {

    public CliArguments parse(String[] args) {
        if (args == null || args.length == 0) {
            throw new IllegalArgumentException("No arguments provided. Use --command=poll or --command=read");
        }

        Map<String, String> options = new LinkedHashMap<>();
        List<String> rawParams = new ArrayList<>();

        for (String arg : args) {
            if (!arg.startsWith("--") || !arg.contains("=")) {
                throw new IllegalArgumentException("Invalid argument syntax: '" + arg + "'. Expected --key=value");
            }
            int idx = arg.indexOf('=');
            String key = arg.substring(2, idx).trim().toLowerCase();
            String value = arg.substring(idx + 1).trim();
            if ("param".equals(key)) {
                rawParams.add(value);
            } else {
                options.put(key, value);
            }
        }

        String commandStr = options.getOrDefault("command", "poll").toUpperCase();
        CliArguments.CommandType commandType = switch (commandStr) {
            case "POLL" -> CliArguments.CommandType.POLL;
            case "READ" -> CliArguments.CommandType.READ;
            default -> throw new IllegalArgumentException("Unsupported --command=" + commandStr + ". Allowed: poll, read");
        };

        FileFormat format = FileFormat.fromString(options.getOrDefault("format", "json"));
        String defaultFileName = format == FileFormat.JSON ? "aggregated_data.json" : "aggregated_data.csv";
        String rawFile = options.getOrDefault("file", defaultFileName);
        if (rawFile.isBlank()) {
            throw new IllegalArgumentException("File path must not be empty");
        }
        Path filePath = Path.of(rawFile).normalize();
        for (Path part : filePath) {
            if ("..".equals(part.toString())) {
                throw new IllegalArgumentException("Path traversal ('..') is not allowed in --file");
            }
        }

        if (commandType == CliArguments.CommandType.READ) {
            String sourceFilter = options.get("source");
            return new CliArguments(commandType, List.of(), format, WriteMode.OVERWRITE, filePath, sourceFilter);
        }

        String sourcesRaw = options.get("sources");
        if (sourcesRaw == null || sourcesRaw.isBlank()) {
            throw new IllegalArgumentException("Missing required parameter --sources=weather,currency,earthquake for poll command");
        }

        WriteMode writeMode = WriteMode.fromString(options.getOrDefault("mode", "overwrite"));
        Map<String, Map<String, String>> customParamsBySource = parseCustomParams(rawParams);

        List<QueryRequest> requests = new ArrayList<>();
        for (String sourceToken : sourcesRaw.split(",")) {
            String sourceName = sourceToken.trim().toLowerCase();
            if (!sourceName.isEmpty()) {
                Map<String, String> params = customParamsBySource.getOrDefault(sourceName, Map.of());
                requests.add(new QueryRequest(sourceName, params));
            }
        }

        if (requests.isEmpty()) {
            throw new IllegalArgumentException("At least one valid API source must be specified in --sources");
        }

        return new CliArguments(commandType, requests, format, writeMode, filePath, null);
    }

    private Map<String, Map<String, String>> parseCustomParams(List<String> rawParams) {
        Map<String, Map<String, String>> result = new LinkedHashMap<>();
        for (String raw : rawParams) {
            int colonIdx = raw.indexOf(':');
            if (colonIdx <= 0 || colonIdx == raw.length() - 1) {
                throw new IllegalArgumentException(
                        "Invalid --param format: '" + raw + "'. Expected --param=sourceName:key1=val1;key2=val2"
                );
            }
            String sourceName = raw.substring(0, colonIdx).trim().toLowerCase();
            String pairsPart = raw.substring(colonIdx + 1).trim();

            Map<String, String> paramMap = result.computeIfAbsent(sourceName, k -> new LinkedHashMap<>());
            for (String pair : pairsPart.split(";")) {
                int eqIdx = pair.indexOf('=');
                if (eqIdx > 0) {
                    paramMap.put(pair.substring(0, eqIdx).trim(), pair.substring(eqIdx + 1).trim());
                }
            }
        }
        return result;
    }
}
