package ru.coursework.aggregator.cli;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.coursework.aggregator.core.http.HttpClientException;
import ru.coursework.aggregator.core.model.AggregatedRecord;
import ru.coursework.aggregator.core.service.AggregationService;

import java.util.List;
import java.util.Objects;

public class CliRunner {
    private static final Logger log = LoggerFactory.getLogger(CliRunner.class);

    private final CliArgsParser argsParser;
    private final AggregationService aggregationService;
    private final ConsolePrinter consolePrinter;

    public CliRunner(
            CliArgsParser argsParser,
            AggregationService aggregationService,
            ConsolePrinter consolePrinter
    ) {
        this.argsParser = Objects.requireNonNull(argsParser, "argsParser must not be null");
        this.aggregationService = Objects.requireNonNull(aggregationService, "aggregationService must not be null");
        this.consolePrinter = Objects.requireNonNull(consolePrinter, "consolePrinter must not be null");
    }

    public int run(String[] args) {
        try {
            CliArguments parsed = argsParser.parse(args);
            if (parsed.commandType() == CliArguments.CommandType.POLL) {
                List<AggregatedRecord> saved = aggregationService.pollAndSave(
                        parsed.queryRequests(),
                        parsed.fileFormat(),
                        parsed.writeMode(),
                        parsed.filePath()
                );
                consolePrinter.printPollSuccess(saved, parsed.filePath());
            } else {
                List<AggregatedRecord> records = aggregationService.readRecords(
                        parsed.filePath(),
                        parsed.fileFormat(),
                        parsed.sourceFilter()
                );
                consolePrinter.printRecords(records, parsed.filePath(), parsed.sourceFilter());
            }
            return 0;
        } catch (IllegalArgumentException | IllegalStateException | HttpClientException e) {
            log.error("CLI command failed: {}", e.getMessage());
            consolePrinter.printError(e.getMessage());
            return 1;
        }
    }
}
