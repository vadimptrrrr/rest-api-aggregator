package ru.coursework.aggregator;

import ru.coursework.aggregator.cli.CliRunner;
import ru.coursework.aggregator.config.AppAssembler;

public final class Main {
    public static void main(String[] args) {
        CliRunner runner = AppAssembler.assembleCliRunner();
        int exitCode = runner.run(args);
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }
}
