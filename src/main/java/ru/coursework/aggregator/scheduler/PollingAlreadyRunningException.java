package ru.coursework.aggregator.scheduler;

public class PollingAlreadyRunningException extends RuntimeException {
    public PollingAlreadyRunningException(String message) {
        super(message);
    }
}
