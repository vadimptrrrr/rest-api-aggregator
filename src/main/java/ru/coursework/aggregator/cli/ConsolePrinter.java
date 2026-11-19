package ru.coursework.aggregator.cli;

import ru.coursework.aggregator.core.model.AggregatedRecord;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

public class ConsolePrinter {
    private final PrintStream out;

    public ConsolePrinter(PrintStream out) {
        this.out = Objects.requireNonNull(out, "out stream must not be null");
    }

    public void printPollSuccess(List<AggregatedRecord> records, Path filePath) {
        out.println("Successfully polled and saved " + records.size() + " record(s) to " + filePath.toAbsolutePath());
        for (AggregatedRecord record : records) {
            out.printf("  [%s] (%s) -> %s%n", record.getSourceName(), record.getFetchedAt(), record.getSummary());
        }
    }

    public void printRecords(List<AggregatedRecord> records, Path filePath, String sourceFilter) {
        String filterDesc = (sourceFilter == null || sourceFilter.isBlank()) ? "ALL" : sourceFilter;
        out.println("Reading from " + filePath.toAbsolutePath() + " [source filter: " + filterDesc + "]:");
        if (records.isEmpty()) {
            out.println("  No records found.");
            return;
        }
        for (int i = 0; i < records.size(); i++) {
            AggregatedRecord r = records.get(i);
            out.printf(
                    "%d. [%s] id=%s | time=%s | query=%s%n   Summary: %s%n   Metrics: %s%n",
                    i + 1,
                    r.getSourceName(),
                    r.getId(),
                    r.getFetchedAt(),
                    r.getQueryParams(),
                    r.getSummary(),
                    r.getMetrics()
            );
        }
    }

    public void printError(String message) {
        out.println("Error: " + message);
    }
}
